package br.os308.shell.player;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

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
import br.os308.shell.core.KeyValueStore;
import br.os308.shell.media.NwdMediaControl;

/**
 * Player local/USB (onda 4a): MediaPlayer + fila ({@link PlayQueue}) + prioridade/ducking ({@link AudioPriority}).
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

    public boolean isPlaying() { return mp != null && prepared && wantPlay && !pausedByPriority; }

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
        try { return mp != null && prepared ? mp.getCurrentPosition() : 0; } catch (IllegalStateException e) { return 0; }
    }

    public int durationMs() {
        try { return mp != null && prepared ? mp.getDuration() : -1; } catch (IllegalStateException e) { return -1; }
    }

    // ---- volume por fonte (mídia) e ducking

    public int volume() { return prefs == null ? AudioPriority.DEFAULT_MEDIA_VOL : AudioPriority.mediaVolume(prefs); }

    public int duckPercent() { return prefs == null ? AudioPriority.DEFAULT_DUCK_PCT : AudioPriority.duckPercent(prefs); }

    public void setVolume(int pct) { if (prefs != null) AudioPriority.setMediaVolume(prefs, pct); applyGain(); }

    public void setDuckPercent(int pct) { if (prefs != null) AudioPriority.setDuckPercent(prefs, pct); applyGain(); }

    private void applyGain() {
        if (mp == null) return;
        float g = AudioPriority.gain(prio.mediaAction() == AudioPriority.Action.PAUSE ? AudioPriority.Action.PLAY : prio.mediaAction(), volume(), duckPercent());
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
        if (mp == null) setQueue(0, false);   // parado: a fila acompanha a lista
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
        if (mp == null || !prepared) { if (!queue.isEmpty()) startCurrent(); return; }
        if (wantPlay) { wantPlay = false; pausedByPriority = false; try { mp.pause(); } catch (IllegalStateException ignored) { } abandonFocus(); }
        else { wantPlay = true; prio.onFocusRegained(); requestFocus(); applyPriority(); schedulePhone(); }
        changed();
    }

    public void next() { advanceTo(queue.next()); }

    public void previous() { advanceTo(queue.previous(positionMs())); }

    public void seekTo(int ms) {
        try { if (mp != null && prepared) mp.seekTo(Math.max(0, ms)); } catch (IllegalStateException ignored) { }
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
        error = null;
        prio.onFocusRegained();
        wantPlay = true;
        pausedByPriority = false;
        requestFocus();
        final int my = ++gen;
        final MediaPlayer m = new MediaPlayer();
        mp = m;
        prepared = false;
        m.setAudioStreamType(AudioManager.STREAM_MUSIC);
        m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override public void onPrepared(MediaPlayer p) {
                if (my != gen) return;
                prepared = true;
                failStreak = 0;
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
        schedulePhone();
        changed();
    }

    /** Faixa ruim: avisa e pula para a próxima, no máximo para uma volta da fila (evita laço infinito). */
    private void failFile(String msg) {
        error = msg;
        failStreak++;
        if (failStreak >= Math.max(1, queue.size())) { stop(); return; }
        String n = queue.next();
        if (n == null) stop(); else startCurrent();
    }

    private void releasePlayer() {
        gen++;
        prepared = false;
        MediaPlayer old = mp;
        mp = null;
        if (old != null) {
            try { old.reset(); } catch (Exception ignored) { }
            try { old.release(); } catch (Exception ignored) { }
        }
    }

    private void applyPriority() {
        if (mp == null || !prepared) return;
        AudioPriority.Action a = prio.mediaAction();
        try {
            if (a == AudioPriority.Action.PAUSE) {
                if (mp.isPlaying()) { mp.pause(); pausedByPriority = true; }
                else if (wantPlay) pausedByPriority = true;
            } else if (wantPlay) {
                applyGain();
                if (!mp.isPlaying()) mp.start();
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
