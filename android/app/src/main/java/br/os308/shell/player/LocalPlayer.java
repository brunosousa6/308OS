package br.os308.shell.player;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import br.os308.shell.audio.AudioPriority;
import br.os308.shell.audio.DspSettings;
import br.os308.shell.audio.OwnAudioSession;
import br.os308.shell.core.KeyValueStore;
import br.os308.shell.media.NwdMediaControl;

/**
 * Player local/USB (onda 4a): fila ({@link PlayQueue}) + prioridade/ducking ({@link AudioPriority}) sobre DOIS motores:
 * (1) motor próprio {@link PlaybackSession}: MediaExtractor -> MediaCodec -> 308 OS Audio DSP ({@code DspChain}) ->
 * AudioTrack, em thread de áudio dedicada; (2) fallback MediaPlayer, SEM DSP, quando o codec/formato não serve
 * (estado consultável: {@link #dspActive()}, {@link #dspNote()}, {@link #telemetry()}). A sessão de áudio é UMA só
 * ({@link OwnAudioSession}) para os dois motores e para o Equalizer do framework.
 * Chamar tudo da main thread (exceto a varredura, que roda em fundo e entrega na main). setDataSource/prepareAsync rodam
 * em thread de fundo (USB lento). Foco de áudio pela API 25 (requestAudioFocus com listener): prompt/navegação = duck,
 * perda transitória = pausa e retoma, perda permanente = pausa. Telefone (btInCall da NWD) pausa e retoma ao desligar.
 * Volume da fonte "mídia" e nível de ducking são persistidos; o volume do rádio/BT é do MCU e não é tocado aqui.
 * Caminho do pendrive nesta central NÃO verificado: varre /storage/* (exceto emulated/self) e o armazenamento externo.
 */
public final class LocalPlayer implements AudioManager.OnAudioFocusChangeListener {
    public interface Listener { void onPlayerChanged(); }

    public static final class Track {
        public final String path, title, folder;
        public final boolean usb;

        Track(String path, boolean usb) {
            this.path = path;
            this.title = AudioFiles.titleOf(path);
            File p = new File(path).getParentFile();
            this.folder = p == null ? "" : p.getName();
            this.usb = usb;
        }
    }

    private static final long PHONE_POLL_MS = 1500;
    private static final String KEY_DSP_ENGINE = "player_dsp_engine";
    private static LocalPlayer instance;

    private final Context app;
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final PlayQueue queue = new PlayQueue(new Random());
    private final AudioPriority prio = new AudioPriority();
    private final ExecutorService exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "local-player"); t.setDaemon(true); return t; }
    });
    private final ExecutorService scanExec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "audio-scan"); t.setDaemon(true); return t; }
    });

    private NwdMediaControl ctl;
    private KeyValueStore.Writable prefs;
    private final PlayerStateMachine fsm = new PlayerStateMachine();
    private static final long DSP_PREDECESSOR_WAIT_MS = 5000;
    private PlaybackSession lastDsp;           // última sessão criada (mesmo parada): a próxima espera ela liberar o codec
    private PlaybackSession ps;            // motor próprio (DSP); mutuamente exclusivo com mp
    private PlayerTelemetry last;          // medidores da última sessão encerrada (ou null)
    private long accUnderruns;             // underruns de sessões já encerradas
    private int dspDurationMs = -1;
    private MediaPlayer mp;
    private int gen;                       // invalida callbacks de MediaPlayers antigos
    private boolean prepared, wantPlay, pausedByPriority, hasFocus, scanning;
    private String error;
    private int failStreak;
    private List<Track> library = new ArrayList<>();
    private int filter;                    // 0 todos, 1 interno, 2 USB
    private List<Track> view = new ArrayList<>();

    private final Runnable phonePoll = new Runnable() {
        @Override public void run() {
            if (ctl == null || (!wantPlay && !pausedByPriority)) return;
            prio.setPhoneActive(ctl.btInCall());
            applyPriority();
            main.postDelayed(this, PHONE_POLL_MS);
        }
    };

    private LocalPlayer(Context c) {
        app = c.getApplicationContext();
        am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        // sessão estável: o mesmo ID em todo AudioTrack/MediaPlayer, para o Equalizer do framework não ficar órfão
        if (am != null) OwnAudioSession.adopt(am.generateAudioSessionId());
    }

    public static synchronized LocalPlayer get(Context c) {
        if (instance == null) instance = new LocalPlayer(c);
        return instance;
    }

    /** Idempotente. */
    public void init(NwdMediaControl control, KeyValueStore.Writable p) { ctl = control; prefs = p; }

    public void addListener(Listener l) { listeners.addIfAbsent(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    private void changed() { for (Listener l : listeners) l.onPlayerChanged(); }

    // ---- estado

    public boolean isPlaying() { return (mp != null || ps != null) && prepared && wantPlay && !pausedByPriority; }

    /** ID de sessão de áudio real do player (AudioTrack e MediaPlayer), ou AudioPolicy.NO_SESSION se indisponível. */
    public int audioSessionId() { return OwnAudioSession.id(); }

    /** O DSP está no caminho do som da faixa atual (motor DSP e faixa pronta). false no fallback MediaPlayer. */
    public boolean dspActive() { return ps != null && fsm.dspActive(); }

    /** Motivo de o DSP não estar ativo nesta faixa ("DSP indisponível para esta faixa (...)"), ou null. */
    public String dspNote() { return fsm.dspNote(); }

    public PlayerStateMachine.Engine engine() { return fsm.engine(); }

    /** Liga/desliga o motor DSP (desligado = MediaPlayer, para A/B de CPU/estabilidade). Vale da próxima faixa. */
    public boolean dspEngineEnabled() { return prefs == null || prefs.getBool(KEY_DSP_ENGINE, true); }

    public void setDspEngineEnabled(boolean on) { if (prefs != null) prefs.putBool(KEY_DSP_ENGINE, on); }

    /** Pico/clipping da cadeia e underruns do AudioTrack. Medidores são da faixa atual (ou da última); underruns, acumulados. */
    public PlayerTelemetry telemetry() {
        PlaybackSession s = ps;
        float peak = 0f, gr = 0f;
        long clip = 0, over = 0, u = accUnderruns;
        PcmFormat f = null;
        int bf = 0;
        if (s != null) {
            peak = s.peak(); gr = s.maxGainReductionDb(); clip = s.clipCount(); over = s.overCeilingCount();
            u += s.underruns(); f = s.format(); bf = s.bufferFrames();
        } else if (last != null) {
            peak = last.peak; gr = last.maxGainReductionDb; clip = last.clipCount; over = last.overCeilingCount;
            f = last.format; bf = last.bufferFrames;
        }
        return new PlayerTelemetry(fsm.engine(), s != null && fsm.dspActive(), fsm.dspNote(), f, peak, clip, over, gr, u, bf);
    }

    public boolean isScanning() { return scanning; }

    public String error() { return error; }

    public PlayQueue queue() { return queue; }

    public AudioPriority.Action action() { return prio.mediaAction(); }

    public List<Track> tracks() { return view; }

    public int filter() { return filter; }

    public int libraryCount() { return library.size(); }

    public Track current() {
        String p = queue.current();
        for (Track t : view) if (t.path.equals(p)) return t;
        return null;
    }

    public int positionMs() {
        if (ps != null) return prepared ? ps.positionMs() : 0;
        try { return mp != null && prepared ? mp.getCurrentPosition() : 0; } catch (IllegalStateException e) { return 0; }
    }

    public int durationMs() {
        if (ps != null) return prepared ? dspDurationMs : -1;
        try { return mp != null && prepared ? mp.getDuration() : -1; } catch (IllegalStateException e) { return -1; }
    }

    // ---- volume por fonte (mídia) e ducking

    public int volume() { return prefs == null ? AudioPriority.DEFAULT_MEDIA_VOL : AudioPriority.mediaVolume(prefs); }

    public int duckPercent() { return prefs == null ? AudioPriority.DEFAULT_DUCK_PCT : AudioPriority.duckPercent(prefs); }

    public void setVolume(int pct) { if (prefs != null) AudioPriority.setMediaVolume(prefs, pct); applyGain(); }

    public void setDuckPercent(int pct) { if (prefs != null) AudioPriority.setDuckPercent(prefs, pct); applyGain(); }

    private void applyGain() {
        if (mp == null && ps == null) return;
        float g = AudioPriority.gain(prio.mediaAction() == AudioPriority.Action.PAUSE ? AudioPriority.Action.PLAY : prio.mediaAction(), volume(), duckPercent());
        if (ps != null) { ps.setGain(g); return; }
        try { mp.setVolume(g, g); } catch (IllegalStateException ignored) { /* player liberado */ }
    }

    // ---- varredura (thread de fundo)

    /** Varre armazenamento interno e volumes em /storage em fundo; entrega na main. */
    public void scan() {
        if (scanning) return;
        scanning = true;
        error = null;
        changed();
        scanExec.execute(new Runnable() {
            @Override public void run() {
                final List<Track> out = new ArrayList<>();
                String err = null;
                try {
                    File ext = Environment.getExternalStorageDirectory();
                    if (ext != null) walk(ext, 0, false, out);
                    File[] vols = new File("/storage").listFiles();
                    if (vols != null) for (File v : vols) {
                        String n = v.getName();
                        if (n.equals("emulated") || n.equals("self") || !v.isDirectory()) continue;
                        if (ext != null && v.getAbsolutePath().equals(ext.getAbsolutePath())) continue;
                        walk(v, 0, true, out);
                    }
                } catch (RuntimeException e) {
                    err = "Falha na varredura: " + e.getClass().getSimpleName();
                }
                Collections.sort(out, new Comparator<Track>() {
                    @Override public int compare(Track a, Track b) { return a.path.toLowerCase(Locale.ROOT).compareTo(b.path.toLowerCase(Locale.ROOT)); }
                });
                final String ferr = err;
                main.post(new Runnable() {
                    @Override public void run() {
                        scanning = false;
                        library = out;
                        error = ferr;
                        rebuildView();
                        changed();
                    }
                });
            }
        });
    }

    private static void walk(File dir, int depth, boolean usb, List<Track> out) {
        if (depth > AudioFiles.MAX_DEPTH || out.size() >= AudioFiles.MAX_FILES) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (out.size() >= AudioFiles.MAX_FILES) return;
            String n = f.getName();
            if (f.isDirectory()) { if (!AudioFiles.skipDir(n)) walk(f, depth + 1, usb, out); }
            else if (AudioFiles.isAudio(n)) out.add(new Track(f.getAbsolutePath(), usb));
        }
    }

    /** 0 todos, 1 interno, 2 USB. Não interrompe o que toca. */
    public void setFilter(int f) {
        filter = f < 0 || f > 2 ? 0 : f;
        rebuildView();
        changed();
    }

    private void rebuildView() {
        List<Track> v = new ArrayList<>();
        for (Track t : library) if (filter == 0 || (filter == 2) == t.usb) v.add(t);
        view = v;
        if (mp == null && ps == null) setQueue(0, false);   // parado: a fila acompanha a lista
    }

    private void setQueue(int start, boolean play) {
        List<String> paths = new ArrayList<>(view.size());
        for (Track t : view) paths.add(t.path);
        queue.set(paths, start);
        if (play) startCurrent();
    }

    // ---- comandos

    /** Toca a faixa de índice i da lista visível, com a lista inteira como fila. */
    public void playIndex(int i) {
        if (i < 0 || i >= view.size()) return;
        setQueue(i, true);
    }

    public void toggle() {
        if ((mp == null && ps == null) || !prepared) { if (!queue.isEmpty()) startCurrent(); return; }
        if (wantPlay) { wantPlay = false; pausedByPriority = false; enginePause(); fsm.pause(); abandonFocus(); }
        else { wantPlay = true; prio.onFocusRegained(); requestFocus(); applyPriority(); schedulePhone(); }
        changed();
    }

    public void next() { advanceTo(queue.next()); }

    public void previous() { advanceTo(queue.previous(positionMs())); }

    public void seekTo(int ms) {
        if (!prepared) return;
        if (ps != null) { ps.seekTo(Math.max(0, ms)); return; }
        try { if (mp != null) mp.seekTo(Math.max(0, ms)); } catch (IllegalStateException ignored) { }
    }

    public void setShuffle(boolean on) { queue.setShuffle(on); changed(); }

    public PlayQueue.Repeat cycleRepeat() { PlayQueue.Repeat r = queue.cycleRepeat(); changed(); return r; }

    public void stop() {
        wantPlay = false;
        pausedByPriority = false;
        releasePlayer();
        abandonFocus();
        changed();
    }

    private void advanceTo(String path) {
        if (path == null) { stop(); return; }
        startCurrent();
    }

    // ---- reprodução

    private void startCurrent() {
        final String path = queue.current();
        if (path == null) return;
        releasePlayer();
        last = null;
        error = null;
        prio.onFocusRegained();
        wantPlay = true;
        pausedByPriority = false;
        requestFocus();
        final int my = ++gen;
        final boolean tryDsp = dspEngineEnabled();
        fsm.begin(tryDsp);
        if (tryDsp) startDsp(path, my); else startMediaPlayer(path, 0, my);
        schedulePhone();
        changed();
    }

    /** Motor próprio: abre, decodifica, passa pelo DSP e toca em thread de áudio; eventos voltam à main com checagem de gen. */
    private void startDsp(final String path, final int my) {
        PcmIo.Events ev = new PcmIo.Events() {
            @Override public void onPrepared(final int durationMs, PcmFormat f) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (my != gen || ps == null) return;
                        prepared = true;
                        fsm.onPrepared();
                        dspDurationMs = durationMs;
                        failStreak = 0;
                        applyPriority();
                        changed();
                    }
                });
            }

            @Override public void onEnded() {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (my != gen) return;
                        fsm.onEnded();
                        String n = queue.onTrackEnded();
                        if (n == null) stop(); else startCurrent();
                    }
                });
            }

            @Override public void onFallback(final String reason, final int posMs) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (my != gen || ps == null) return;
                        // DSP indisponível para esta faixa: segue no MediaPlayer (sem DSP) e marca o estado
                        if (!fsm.onMidTrackFallback(reason)) fsm.onDspFallback(reason);
                        dropSession();
                        prepared = false;
                        startMediaPlayer(path, posMs, my);
                        changed();
                    }
                });
            }
        };
        final PlaybackSession s = new PlaybackSession(path, 0, new CodecPcmSource.Factory(),
                new AudioTrackSink.Factory(OwnAudioSession.id()), new ChainDspStage.Factory(DspSettings.get(app)), ev);
        s.after(lastDsp, DSP_PREDECESSOR_WAIT_MS);   // um codec por vez; a espera é na thread de áudio, não na main
        lastDsp = s;
        ps = s;
        prepared = false;
        dspDurationMs = -1;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO); } catch (RuntimeException ignored) { /* mantém a prioridade */ }
                s.run();
            }
        }, "dsp-player");
        t.setDaemon(true);
        t.start();
    }

    /** Fallback (e motor "DSP desligado"): MediaPlayer do framework, sem DSP, na mesma sessão de áudio. */
    private void startMediaPlayer(final String path, final long startMs, final int my) {
        final MediaPlayer m = new MediaPlayer();
        mp = m;
        prepared = false;
        m.setAudioStreamType(AudioManager.STREAM_MUSIC);
        int session = OwnAudioSession.id();
        if (session > 0) { try { m.setAudioSessionId(session); } catch (RuntimeException ignored) { /* mantém a sessão do sistema */ } }
        m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override public void onPrepared(MediaPlayer p) {
                if (my != gen) return;
                prepared = true;
                fsm.onPrepared();
                failStreak = 0;
                if (startMs > 0) { try { p.seekTo((int) startMs); } catch (IllegalStateException ignored) { /* liberado */ } }
                applyPriority();
                changed();
            }
        });
        m.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(MediaPlayer p) {
                if (my != gen) return;
                String n = queue.onTrackEnded();
                if (n == null) stop(); else startCurrent();
            }
        });
        m.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override public boolean onError(MediaPlayer p, int what, int extra) {
                if (my != gen) return true;
                failFile("Não foi possível tocar " + AudioFiles.titleOf(path) + " (erro " + what + "/" + extra + ").");
                return true;
            }
        });
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    m.setDataSource(path);
                    if (my == gen) m.prepareAsync();
                } catch (Exception e) {   // arquivo ausente/USB removido/formato inválido
                    final String msg = "Não foi possível abrir " + AudioFiles.titleOf(path) + " (" + e.getClass().getSimpleName() + ").";
                    main.post(new Runnable() { @Override public void run() { if (my == gen) failFile(msg); } });
                }
            }
        });
    }

    /** Faixa ruim: avisa e pula para a próxima, no máximo para uma volta da fila (evita laço infinito). */
    private void failFile(String msg) {
        error = msg;
        fsm.onFailed();
        failStreak++;
        if (failStreak >= Math.max(1, queue.size())) { stop(); return; }
        String n = queue.next();
        if (n == null) stop(); else startCurrent();
    }

    /** Encerra o motor próprio guardando os medidores e os underruns; a thread libera extractor/codec/track sozinha. */
    private void dropSession() {
        PlaybackSession s = ps;
        if (s == null) return;
        PlayerTelemetry t = telemetry();
        accUnderruns = t.underruns;
        last = t;
        ps = null;
        s.stop();
    }

    private void releasePlayer() {
        gen++;
        prepared = false;
        dropSession();
        MediaPlayer old = mp;
        mp = null;
        if (old != null) {
            try { old.reset(); } catch (Exception ignored) { }
            try { old.release(); } catch (Exception ignored) { }
        }
        fsm.stop();
    }

    private void enginePause() {
        if (ps != null) { ps.pause(); return; }
        try { if (mp != null) mp.pause(); } catch (IllegalStateException ignored) { /* liberado */ }
    }

    private boolean engineIsPlaying() {
        if (ps != null) return ps.isRunning();
        return mp != null && mp.isPlaying();
    }

    private void engineStart() {
        if (ps != null) { ps.resume(); return; }
        if (mp != null) mp.start();
    }

    private void applyPriority() {
        if ((mp == null && ps == null) || !prepared) return;
        AudioPriority.Action a = prio.mediaAction();
        try {
            if (a == AudioPriority.Action.PAUSE) {
                if (engineIsPlaying()) { enginePause(); fsm.pause(); pausedByPriority = true; }
                else if (wantPlay) pausedByPriority = true;
            } else if (wantPlay) {
                applyGain();
                if (!engineIsPlaying()) engineStart();
                fsm.play();
                pausedByPriority = false;
            }
        } catch (IllegalStateException ignored) { /* liberado entre checagens */ }
        if (a != AudioPriority.Action.PAUSE) applyGain();
        changed();
    }

    private void schedulePhone() {
        main.removeCallbacks(phonePoll);
        main.postDelayed(phonePoll, PHONE_POLL_MS);
    }

    // ---- foco de áudio (API 25)

    private void requestFocus() {
        if (hasFocus || am == null) return;
        hasFocus = am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonFocus() {
        if (am != null && hasFocus) am.abandonAudioFocus(this);
        hasFocus = false;
    }

    @Override public void onAudioFocusChange(int change) {
        prio.onFocusChange(change);
        if (change == AudioManager.AUDIOFOCUS_LOSS) { hasFocus = false; wantPlay = false; }
        applyPriority();
    }
}
