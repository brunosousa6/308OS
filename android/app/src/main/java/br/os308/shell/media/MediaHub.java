package br.os308.shell.media;

import android.content.ComponentName;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

import br.os308.shell.core.Apps;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 308 Media — informações de reprodução de qualquer player (Spotify, YouTube Music, rádio NWD se publicar sessão).
 * Sem sessão de mídia (ou sem acesso a notificações) mostra "Sem mídia" com o motivo; nunca inventa uma faixa.
 * Fonte adicional "NWD": chamada/Bluetooth/rádio lidos passivamente por {@link NwdMediaMonitor}. Os comandos diretos da
 * NWD (BT play/pausa/próxima/anterior; rádio seek/busca/banda/predefinida/sintonia) seguem o ADR-008 e passam SEMPRE pelo
 * {@link NwdMediaGuard} via {@link NwdMediaControl}; onde o comando direto não é permitido (chamada, play/pausa do rádio)
 * o botão continua abrindo o app NWD correspondente.
 * Desempenho: só publica quando o NowPlaying muda (igualdade), o tick de 1 Hz só roda quando há algo a atualizar
 * (posição de player tocando ou resultado de comando visível), o acesso a notificações é cacheado por ContentObserver e a
 * capa é reduzida em thread de fundo.
 */
public final class MediaHub {
    /** Lado máximo (px) da capa entregue à UI; o cartão grande tem 160 dp (mdpi = 160 px). */
    static final int ART_MAX_PX = 256;

    /** Rádio como fonte ativa, mas sem frequência lida: quem mostra não pode dizer "ouvindo". */
    public static final String NO_FREQUENCY = "Frequência indisponível";

    public static final class NowPlaying {
        public String title, artist, album, app;
        public Bitmap art;
        public boolean playing;
        public long positionMs, durationMs;
        public MediaState.Kind kind = MediaState.Kind.ACTIVE;
        /** Pacote do app NWD da fonte exibida (null = sessão de mídia comum ou sem mídia). */
        public String nwdPackage;
        /** Pacote da sessão de mídia exibida (null se a fonte exibida não é uma sessão). */
        public String sessionPackage;
        public NwdMediaDecode.Pick pick = NwdMediaDecode.Pick.NONE;
        /** Mostra os controles diretos do rádio / BT (ADR-008; o guarda ainda decide cada comando). */
        public boolean radioControls, btControls;
        /** Resultado do último comando direto ("enviado, aguardando NWD", recusa...); vazio se nenhum. */
        public String note = "";
        public boolean noteWarn;

        /** Igualdade para a UI (posição em segundos; capa por identidade). */
        public boolean sameAs(NowPlaying o) {
            return o != null && eq(title, o.title) && eq(artist, o.artist) && eq(album, o.album) && eq(app, o.app)
                    && art == o.art && playing == o.playing && positionMs / 1000 == o.positionMs / 1000
                    && durationMs == o.durationMs && kind == o.kind && eq(nwdPackage, o.nwdPackage)
                    && eq(sessionPackage, o.sessionPackage) && pick == o.pick && radioControls == o.radioControls
                    && btControls == o.btControls && eq(note, o.note) && noteWarn == o.noteWarn;
        }

        private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }
    }

    public interface Listener { void onMedia(NowPlaying np); }

    private static MediaHub instance;
    private final Context app;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private MediaController controller;
    /** Cópias locais: getMetadata()/getPlaybackState() são chamadas Binder que desserializam (inclusive a capa) a cada uso. */
    private MediaMetadata metadata;
    private PlaybackState playback;
    private MediaSessionManager msm;
    private final NwdMediaMonitor nwd;
    private final NwdMediaControl control;
    private final MediaCommandRouter router = MediaCommandRouter.shared();
    private NowPlaying lastPublished;
    private boolean tickScheduled;
    private boolean radioFreqRequested;
    /** Cache de enabled_notification_listeners (null = ainda não lido). Atualizado por ContentObserver. */
    private Boolean notifAccess;
    private long notifAccessAt, lastRebindAt = -100000;
    private final ContentObserver notifObserver = new ContentObserver(handler) {
        @Override public void onChange(boolean selfChange) {
            notifAccess = null;
            bind();
        }
    };

    // capa reduzida em fundo
    private Bitmap artSrc, artScaled;
    private final ExecutorService artExec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "media-art");
            t.setDaemon(true);
            return t;
        }
    });

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { metadata = m; publish(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { playback = state; publish(); ensureTick(); }
        @Override public void onSessionDestroyed() { controller = null; bind(); }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener = controllers -> {
        bind();
    };

    private MediaHub(Context c) {
        app = c.getApplicationContext();
        audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        nwd = new NwdMediaMonitor(app, handler, new Runnable() {
            @Override public void run() {
                control.onNwdEvent();
                radioFreqRequestedReset();
                publish();
            }
        });
        control = new NwdMediaControl(app, handler, nwd);
        registerSinks();
        control.addListener(new NwdMediaControl.Listener() {
            @Override public void onOutcome(NwdMediaOutcome o) {
                publish();
                ensureTick();
            }
        });
    }

    private void radioFreqRequestedReset() {
        if (!nwd.radioSource()) radioFreqRequested = false;
    }

    public static synchronized MediaHub get(Context c) {
        if (instance == null) instance = new MediaHub(c);
        return instance;
    }

    /** Comandos diretos da NWD (ADR-008) e o estado "enviado, aguardando NWD". */
    public NwdMediaControl control() { return control; }

    /** Permissão concedida (setting lista este componente). Cache curto: não fica preso a leitura antiga. */
    public boolean hasNotificationAccess() {
        long now = android.os.SystemClock.elapsedRealtime();
        Boolean v = notifAccess;
        if (v == null || now - notifAccessAt > 3000) {
            String enabled = Settings.Secure.getString(app.getContentResolver(), "enabled_notification_listeners");
            v = NotificationAccess.isEnabled(enabled, app.getPackageName(), NotificationService.class.getName());
            notifAccess = v;
            notifAccessAt = now;
        }
        return v;
    }

    /** Chamado pelo NotificationService ao conectar: religa a sessão de mídia sem esperar o observer. */
    public void onListenerConnected() {
        handler.post(new Runnable() {
            @Override public void run() {
                notifAccess = null;
                if (msm != null) {
                    try {
                        msm.removeOnActiveSessionsChangedListener(sessionsListener);
                        msm.addOnActiveSessionsChangedListener(sessionsListener, new ComponentName(app, NotificationService.class));
                    } catch (SecurityException ignored) {
                    }
                    bind();
                    publish();
                }
            }
        });
    }

    public boolean listenerEnabled() { return hasNotificationAccess(); }

    /** Permissão ok mas serviço desconectado: pede religação (API 24+). Limitado a 1 pedido / 15 s. */
    public void rebindListener() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastRebindAt < 15000) return;
        lastRebindAt = now;
        try {
            android.service.notification.NotificationListenerService.requestRebind(new ComponentName(app, NotificationService.class));
        } catch (Exception ignored) {
        }
    }

    public NotificationAccess.State notificationState() {
        return NotificationAccess.state(hasNotificationAccess(), NotificationService.isConnected());
    }

    public void start() {
        if (msm == null) {
            msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            app.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor("enabled_notification_listeners"), false, notifObserver);
        }
        if (hasNotificationAccess()) {
            try {
                msm.addOnActiveSessionsChangedListener(sessionsListener, new ComponentName(app, NotificationService.class));
            } catch (SecurityException ignored) {
            }
        }
        nwd.start();   // idempotente
        br.os308.shell.keys.KeyEventReceiver.start(app, new br.os308.shell.keys.KeyEventReceiver.SourceLabel() {   // logger passivo (idempotente)
            @Override public String label() { return activeSourceLabel(); }
        });
        bind();
        ensureTick();
    }

    public void stop() {
        handler.removeCallbacks(simTick);
        tickScheduled = false;
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessionsListener); } catch (Exception ignored) { }
        }
        nwd.stop();
        control.release();
    }

    private void bind() {
        if (controller != null) controller.unregisterCallback(cb);
        controller = null;
        metadata = null;
        playback = null;
        if (msm != null && hasNotificationAccess()) {
            try {
                List<MediaController> list = msm.getActiveSessions(new ComponentName(app, NotificationService.class));
                for (MediaController m : list) {
                    if (controller == null) controller = m;
                    PlaybackState st = m.getPlaybackState();
                    if (st != null && st.getState() == PlaybackState.STATE_PLAYING) { controller = m; break; }
                }
            } catch (SecurityException ignored) {
            }
        }
        if (controller != null) {
            controller.registerCallback(cb, handler);
            metadata = controller.getMetadata();     // uma leitura por (re)ligação; depois só os callbacks atualizam
            playback = controller.getPlaybackState();
        }
        publish();
        ensureTick();
    }

    private boolean isPlaying() {
        PlaybackState st = playback;
        return st != null && st.getState() == PlaybackState.STATE_PLAYING;
    }

    /** Há algo que muda sozinho com o tempo? (posição de player tocando; resultado de comando visível). */
    private boolean needsTick() {
        if (controller != null && isPlaying()) return true;
        NwdMediaOutcome o = control.last();
        return o != null && o.visible(SystemClock.elapsedRealtime());
    }

    private void ensureTick() {
        if (tickScheduled || listeners.isEmpty() || !needsTick()) return;
        tickScheduled = true;
        handler.postDelayed(simTick, 1000);
    }

    private final Runnable simTick = new Runnable() {
        @Override public void run() {
            tickScheduled = false;
            publish();
            ensureTick();
        }
    };

    public NowPlaying current() {
        NowPlaying np = session();
        NwdMediaDecode.Pick pick = pick(np);
        NowPlaying out;
        switch (pick) {
            case CALL:
                out = nwdNow(NwdMediaDecode.callLabel(nwd.call()), "", "Telefone (NWD)", false, Apps.NWD_PHONE);
                break;
            case RADIO: {
                String f = nwd.freqLabel();
                out = f != null ? nwdNow(f, "", "Rádio (NWD)", true, Apps.NWD_RADIO)
                        : nwdNow("Rádio (NWD)", NO_FREQUENCY, "Rádio (NWD)", true, Apps.NWD_RADIO);
                out.radioControls = true;
                break;
            }
            case BLUETOOTH: {
                String t = nwd.title();
                String a = nwd.artist();
                out = nwdNow(t != null ? t : "Título indisponível", a != null ? a : "", "Bluetooth (NWD)", true, Apps.NWD_BT_MUSIC);
                out.btControls = true;
                break;
            }
            default:
                out = np;
                if (controller != null) out.sessionPackage = controller.getPackageName();
                // sem sessão, mas A2DP conectado (pausado): o botão de play do BT pode retomar
                if (controller == null && nwd.call() == NwdMediaDecode.Call.NONE && nwd.a2dp() == NwdMediaDecode.A2dp.CONNECTED
                        && !nwd.radioSource()) {
                    out.btControls = true;
                }
        }
        out.pick = pick;
        NwdMediaOutcome o = control.last();
        if (o != null) {
            out.note = o.message(SystemClock.elapsedRealtime());
            out.noteWarn = o.isWarn();
        }
        return out;
    }

    private NwdMediaDecode.Pick pick(NowPlaying session) {
        boolean present = controller != null;
        return NwdMediaDecode.pick(nwd.call(), present && session.playing, present, nwd.radioSource(), nwd.a2dp());
    }

    private NowPlaying nwdNow(String title, String artist, String label, boolean playing, String pkg) {
        NowPlaying n = new NowPlaying();
        n.title = title;
        n.artist = artist;
        n.app = label;
        n.playing = playing;
        n.nwdPackage = pkg;
        return n;
    }

    private NowPlaying session() {
        NowPlaying np = new NowPlaying();
        if (controller == null) {
            boolean en = hasNotificationAccess();
            boolean conn = NotificationService.isConnected();
            if (en && !conn) rebindListener();
            np.kind = MediaState.of(en, conn, false);
            np.artist = MediaState.reason(np.kind);
            return np;
        }
        MediaMetadata md = metadata;
        if (md != null) {
            np.title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            np.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            np.album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            np.durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            np.art = artFor(art);
        }
        PlaybackState st = playback;
        if (st != null) {
            np.playing = st.getState() == PlaybackState.STATE_PLAYING;
            long pos = st.getPosition();
            if (np.playing && st.getLastPositionUpdateTime() > 0) {
                pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
            }
            np.positionMs = Math.max(0, pos);
        }
        np.app = controller.getPackageName();
        return np;
    }

    /** Capa para a UI: a própria se já é pequena; senão a versão reduzida em fundo (null até ficar pronta). */
    private Bitmap artFor(final Bitmap src) {
        if (src == null) return null;
        if (src.getWidth() <= ART_MAX_PX && src.getHeight() <= ART_MAX_PX) return src;
        if (src == artSrc) return artScaled;
        artSrc = src;
        artScaled = null;
        try {
            artExec.execute(new Runnable() {
                @Override public void run() {
                    int w = src.getWidth(), h = src.getHeight();
                    float k = (float) ART_MAX_PX / Math.max(w, h);
                    final Bitmap small;
                    try {
                        small = Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), true);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        return;
                    }
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (artSrc == src) {
                                artScaled = small;
                                publish();
                            }
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            artSrc = null;
        }
        return null;
    }

    private void publish() {
        if (listeners.isEmpty()) return;      // sem ouvintes: não monta NowPlaying (metadados/bitmap) à toa; addListener() recalcula
        NowPlaying np = current();
        if (np.radioControls && !radioFreqRequested) {
            radioFreqRequested = true;          // uma vez por entrada na fonte rádio; o guarda ainda confere a fonte
            if (nwd.freqLabel() == null) control.radioRequestFrequency();
        }
        if (np.sameAs(lastPublished)) return; // nada mudou para a UI
        lastPublished = np;
        for (Listener l : listeners) l.onMedia(np);
    }

    public void addListener(Listener l) {
        boolean first = listeners.isEmpty();
        listeners.addIfAbsent(l);
        NowPlaying np = current();
        if (first || !np.sameAs(lastPublished)) {   // todos os ouvintes ficam alinhados com o último publicado
            lastPublished = np;
            for (Listener x : listeners) x.onMedia(np);
        } else {
            l.onMedia(lastPublished);
        }
        ensureTick();
    }

    public void removeListener(Listener l) { listeners.remove(l); }

    // ---- comandos: tudo passa pelo MediaCommandRouter (MEDIA-01); estes três são os controles genéricos (cartão da Home/Música)

    public void playPause() { dispatch(MediaCommand.generic(MediaCommand.Action.PLAY_PAUSE)); }

    public void next() { dispatch(MediaCommand.generic(MediaCommand.Action.NEXT)); }

    public void previous() { dispatch(MediaCommand.generic(MediaCommand.Action.PREVIOUS)); }

    /** Ponto único de entrada de comandos de mídia (tela, volante, AA). O destino explícito do comando é respeitado. */
    public MediaCommandRouter.Result dispatch(MediaCommand c) { return router.dispatch(c); }

    /** Fonte ativa para comandos ACTIVE: política pura {@link MediaSourcePolicy} sobre o que a NWD/sessão publicam agora. */
    private final MediaCommandRouter.Policy activePolicy = new MediaCommandRouter.Policy() {
        @Override public MediaCommand.Target resolve(MediaCommand c) {
            MediaController mc = controller;
            if (c.origin == MediaCommand.Origin.STEERING) {
                return MediaSourcePolicy.resolveSteering(c.action, nwd.call(), mc != null && isPlaying(), nwd.radioSource(), nwd.a2dp(),
                        router.isAaPlaying(), router.isAaPaused());
            }
            return MediaSourcePolicy.resolve(c.origin, nwd.call(), mc != null && isPlaying(), mc != null, nwd.radioSource(),
                    nwd.a2dp(), router.isAaPlaying());
        }
    };

    private void registerSinks() {
        router.setPolicy(activePolicy);
        router.setSink(MediaCommand.Target.SESSION, new MediaCommandRouter.Sink() {
            @Override public boolean deliver(MediaCommand c) {
                MediaController mc = controller;
                if (mc == null) return false;
                switch (c.action) {
                    case PLAY_PAUSE: if (isPlaying()) mc.getTransportControls().pause(); else mc.getTransportControls().play(); break;
                    case PLAY: mc.getTransportControls().play(); break;
                    case PAUSE: mc.getTransportControls().pause(); break;
                    case NEXT: mc.getTransportControls().skipToNext(); break;
                    default: mc.getTransportControls().skipToPrevious();
                }
                return true;
            }
        });
        router.setSink(MediaCommand.Target.RADIO, new MediaCommandRouter.Sink() {
            @Override public boolean deliver(MediaCommand c) {
                // ADR-008: sem play/pausa direto de rádio; próxima/anterior = seek (sempre atrás do guarda)
                switch (c.action) {
                    case NEXT: control.radioSeek(true); return true;
                    case PREVIOUS: control.radioSeek(false); return true;
                    default:
                        if (c.origin == MediaCommand.Origin.STEERING) return false;   // volante nunca abre app
                        Apps.launch(app, Apps.NWD_RADIO);
                        return true;
                }
            }
        });
        router.setSink(MediaCommand.Target.BLUETOOTH, new MediaCommandRouter.Sink() {
            @Override public boolean deliver(MediaCommand c) {
                switch (c.action) {
                    case NEXT: control.btNext(); return true;
                    case PREVIOUS: control.btPrevious(); return true;
                    case PLAY: control.btPlayPause(false); return true;
                    case PAUSE: control.btPlayPause(true); return true;
                    default: control.btPlayPause(nwd.a2dp() == NwdMediaDecode.A2dp.PLAYING); return true;
                }
            }
        });
        router.setSink(MediaCommand.Target.PHONE, new MediaCommandRouter.Sink() {
            @Override public boolean deliver(MediaCommand c) {
                if (c.origin == MediaCommand.Origin.STEERING) return false;   // telefone segue nativo
                Apps.launch(app, Apps.NWD_PHONE);
                return true;
            }
        });
        router.setSink(MediaCommand.Target.SYSTEM_KEY, new MediaCommandRouter.Sink() {
            @Override public boolean deliver(MediaCommand c) {
                if (c.origin != MediaCommand.Origin.CARD_GENERIC) return false;
                sendKey(keyOf(c.action));
                return true;
            }
        });
    }

    private static int keyOf(MediaCommand.Action a) {
        switch (a) {
            case PLAY: return KeyEvent.KEYCODE_MEDIA_PLAY;
            case PAUSE: return KeyEvent.KEYCODE_MEDIA_PAUSE;
            case NEXT: return KeyEvent.KEYCODE_MEDIA_NEXT;
            case PREVIOUS: return KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            default: return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        }
    }

    private void sendKey(int code) {
        long t = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }

    /** Fonte ativa para o logger de teclas (texto curto; só diagnóstico). */
    public String activeSourceLabel() {
        MediaController mc = controller;
        return NwdMediaDecode.pick(nwd.call(), mc != null && isPlaying(), mc != null, nwd.radioSource(), nwd.a2dp())
                + "|a2dp=" + nwd.a2dp() + "|radio=" + nwd.radioSource() + "|aa=" + router.isAaPlaying() + "|sess=" + (mc != null);
    }

    // ---- rádio próprio (ADR-013): leitura do estado do rádio da NWD para a RadioScreen
    /** O rádio é a fonte de áudio atual (mcu_current_source == 4). */
    public boolean radioIsSource() { return nwd.radioSource(); }

    /** Frequência atual (FM em 10 kHz) ou null (só leitura; o pedido de reenvio é feito pela tela ao abrir). */
    public Integer radioFrequency() { return nwd.radioFreq(); }

    /** Banda atual (0..2 FM, 3..5 AM) ou null. */
    public Integer radioBand() { return nwd.radioBand(); }
}
