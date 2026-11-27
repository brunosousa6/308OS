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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 308 Media — informações de reprodução de qualquer player (Spotify, YouTube Music, rádio NWD se publicar sessão).
 * Sem acesso a notificações, usa teclas de mídia (AudioManager) e mostra estado SIMULADO.
 */
public final class MediaHub {
    public static final class NowPlaying {
        public String title, artist, album, app;
        public Bitmap art;
        public boolean playing;
        public long positionMs, durationMs;
        public boolean simulated;
    }

    public interface Listener { void onMedia(NowPlaying np); }

    private static MediaHub instance;
    private final Context app;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private MediaController controller;
    private MediaSessionManager msm;
    private final NowPlaying simulated = new NowPlaying();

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
        simulated.title = "Faixa de demonstração";
        simulated.artist = "308 OS — modo simulado";
        simulated.album = "Conceda acesso a notificações para ver o player real";
        simulated.app = "simulado";
        simulated.durationMs = 215_000;
        simulated.simulated = true;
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
        bind();
        handler.removeCallbacks(simTick);
        handler.postDelayed(simTick, 1000);
    }

    public void stop() {
        handler.removeCallbacks(simTick);
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessionsListener); } catch (Exception ignored) { }
        }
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
            if (controller == null && simulated.playing) {
                simulated.positionMs = (simulated.positionMs + 1000) % simulated.durationMs;
            }
            publish();
            handler.postDelayed(this, 1000);
        }
    };

    public NowPlaying current() {
        if (controller == null) return simulated;
        NowPlaying np = new NowPlaying();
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
        NowPlaying np = current();
        for (Listener l : listeners) l.onMedia(np);
    }

    public void addListener(Listener l) { listeners.add(l); l.onMedia(current()); }
    public void removeListener(Listener l) { listeners.remove(l); }

    public void playPause() {
        if (controller != null) {
            PlaybackState st = controller.getPlaybackState();
            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) controller.getTransportControls().pause();
            else controller.getTransportControls().play();
        } else {
            sendKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            simulated.playing = !simulated.playing;
            publish();
        }
    }

    public void next() {
        if (controller != null) controller.getTransportControls().skipToNext(); else { sendKey(KeyEvent.KEYCODE_MEDIA_NEXT); simulated.positionMs = 0; }
    }

    public void previous() {
        if (controller != null) controller.getTransportControls().skipToPrevious(); else { sendKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); simulated.positionMs = 0; }
    }

    private void sendKey(int code) {
        long t = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }
}
