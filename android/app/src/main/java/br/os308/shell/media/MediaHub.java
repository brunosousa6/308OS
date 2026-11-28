package br.os308.shell.media;

import android.content.ComponentName;
import android.content.Context;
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

/**
 * 308 Media — informações de reprodução de qualquer player (Spotify, YouTube Music, rádio NWD se publicar sessão).
 * Sem sessão de mídia (ou sem acesso a notificações) mostra "Sem mídia" com o motivo; nunca inventa uma faixa.
 * Os botões ainda enviam teclas de mídia (AudioManager), que players/rádio podem tratar.
 * Fonte adicional "NWD (somente exibição)": chamada/Bluetooth/rádio lidos passivamente por {@link NwdMediaMonitor};
 * com ela exibida, os botões só abrem o app NWD correspondente (nada é enviado à central).
 */
public final class MediaHub {
    public static final class NowPlaying {
        public String title, artist, album, app;
        public Bitmap art;
        public boolean playing;
        public long positionMs, durationMs;
        public MediaState.Kind kind = MediaState.Kind.ACTIVE;
        /** Pacote do app NWD da fonte exibida (null = sessão de mídia comum ou sem mídia). */
        public String nwdPackage;
    }

    public interface Listener { void onMedia(NowPlaying np); }

    private static MediaHub instance;
    private final Context app;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private MediaController controller;
    private MediaSessionManager msm;
    private final NwdMediaMonitor nwd;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { publish(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { publish(); }
        @Override public void onSessionDestroyed() { controller = null; bind(); }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener = controllers -> {
        bind();
    };

    private MediaHub(Context c) {
        app = c.getApplicationContext();
        audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        nwd = new NwdMediaMonitor(app, handler, this::publish);
    }

    public static synchronized MediaHub get(Context c) {
        if (instance == null) instance = new MediaHub(c);
        return instance;
    }

    public boolean hasNotificationAccess() {
        String enabled = Settings.Secure.getString(app.getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(app.getPackageName());
    }

    public void start() {
        if (msm == null) msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (hasNotificationAccess()) {
            try {
                msm.addOnActiveSessionsChangedListener(sessionsListener, new ComponentName(app, NotificationService.class));
            } catch (SecurityException ignored) {
            }
        }
        nwd.start();   // idempotente
        bind();
        handler.removeCallbacks(simTick);
        handler.postDelayed(simTick, 1000);   // atualiza a posição da sessão real a 1 Hz
    }

    public void stop() {
        handler.removeCallbacks(simTick);
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessionsListener); } catch (Exception ignored) { }
        }
        nwd.stop();
    }

    private void bind() {
        if (controller != null) controller.unregisterCallback(cb);
        controller = null;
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
        if (controller != null) controller.registerCallback(cb, handler);
        publish();
    }

    private final Runnable simTick = new Runnable() {
        @Override public void run() {
            publish();
            handler.postDelayed(this, 1000);
        }
    };

    public NowPlaying current() {
        NowPlaying np = session();
        NwdMediaDecode.Pick pick = pick(np);
        switch (pick) {
            case CALL: return nwdNow(NwdMediaDecode.callLabel(nwd.call()), "", "Telefone (NWD)", false, Apps.NWD_PHONE);
            case RADIO: {
                String f = nwd.freqLabel();
                return f != null ? nwdNow(f, "", "Rádio (NWD)", true, Apps.NWD_RADIO)
                        : nwdNow("Rádio (NWD)", "Frequência indisponível", "Rádio (NWD)", true, Apps.NWD_RADIO);
            }
            case BLUETOOTH: {
                String t = nwd.title();
                String a = nwd.artist();
                return nwdNow(t != null ? t : "Título indisponível", a != null ? a : "", "Bluetooth (NWD)", true, Apps.NWD_BT_MUSIC);
            }
            default: return np;
        }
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
            np.kind = MediaState.of(hasNotificationAccess(), false);
            np.artist = MediaState.reason(np.kind);
            return np;
        }
        MediaMetadata md = controller.getMetadata();
        if (md != null) {
            np.title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            np.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            np.album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            np.durationMs = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            np.art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (np.art == null) np.art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        }
        PlaybackState st = controller.getPlaybackState();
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

    private void publish() {
        if (listeners.isEmpty()) return;      // sem ouvintes: não monta NowPlaying (metadados/bitmap) à toa; addListener() recalcula
        NowPlaying np = current();
        for (Listener l : listeners) l.onMedia(np);
    }

    public void addListener(Listener l) { listeners.add(l); l.onMedia(current()); }
    public void removeListener(Listener l) { listeners.remove(l); }

    /**
     * Decisão dos botões (pura em {@link NwdMediaDecode#control}). Chamada, rádio (fonte 4) ou A2DP conectado/tocando:
     * abre o app NWD e NUNCA envia tecla de mídia ao sistema. Devolve true se tratou abrindo o app NWD.
     */
    private boolean openNwdApp(NwdMediaDecode.Control c) {
        switch (c) {
            case OPEN_PHONE: Apps.launch(app, Apps.NWD_PHONE); return true;
            case OPEN_RADIO: Apps.launch(app, Apps.NWD_RADIO); return true;
            case OPEN_BLUETOOTH: Apps.launch(app, Apps.NWD_BT_MUSIC); return true;
            default: return false;
        }
    }

    private NwdMediaDecode.Control control() {
        MediaController c = controller;
        PlaybackState st = c == null ? null : c.getPlaybackState();
        boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        return NwdMediaDecode.control(nwd.call(), playing, c != null, nwd.radioSource(), nwd.a2dp());
    }

    public void playPause() {
        NwdMediaDecode.Control c = control();
        if (openNwdApp(c)) return;
        if (c == NwdMediaDecode.Control.SESSION && controller != null) {
            PlaybackState st = controller.getPlaybackState();
            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) controller.getTransportControls().pause();
            else controller.getTransportControls().play();
        } else {
            sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        }
    }

    public void next() {
        NwdMediaDecode.Control c = control();
        if (openNwdApp(c)) return;
        if (c == NwdMediaDecode.Control.SESSION && controller != null) controller.getTransportControls().skipToNext();
        else sendKey(KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    public void previous() {
        NwdMediaDecode.Control c = control();
        if (openNwdApp(c)) return;
        if (c == NwdMediaDecode.Control.SESSION && controller != null) controller.getTransportControls().skipToPrevious();
        else sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    private void sendKey(int code) {
        long t = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }
}
