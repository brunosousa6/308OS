package br.os308.shell.radar;

import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;

import br.os308.shell.core.Prefs;
import br.os308.shell.vehicle.SpeedSample;
import br.os308.shell.vehicle.VehicleApi;

/**
 * C23 (D3): liga a base de radares (RadarStore) ao GPS e à {@link RadarAlertPolicy}. Uma instância por Activity, dona do
 * ciclo: {@link #setVisible} (onResume/onPause do Shell) é o único gatilho; com a chave {@code radar_enabled} desligada
 * (padrão de fábrica) não lê a base, não liga o GPS e não faz nada além de reler a chave a cada {@value #IDLE_MS} ms.
 *
 * <p>GPS: o mesmo {@code LocationManager.GPS_PROVIDER} e a mesma permissão do mapa, só enquanto a função está ligada, há
 * base utilizável, o Shell está visível e o CAN não informa carro parado ({@link RadarFeed#gpsWanted}). Sem velocidade do
 * CAN, o GPS fica ligado (desconhecido não prova parada) e a política silencia abaixo de 20 km/h.
 * Bipe: um por radar e mais um ao passar do limite (decisão da política), com foco de áudio transitório (MAY_DUCK) e
 * devolvido logo depois; sem foco, sem bipe.
 */
public final class RadarHub implements LocationListener {
    public interface Listener { void onRadar(RadarAlertPolicy.Alert alert); }

    static final long ACTIVE_MS = 1000, IDLE_MS = 2000, BEEP_FOCUS_MS = 450;
    /** Base ausente/recusada: relê a cada ~30 s (tick de 2 s, GPS desligado enquanto não há base). */
    static final int RETRY_TICKS = 15;

    private final Context app;
    private final Prefs prefs;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RadarFeed feed = new RadarFeed();
    private LocationManager lm;
    private AudioManager am;
    private volatile RadarStore.Base base;      // null = ainda não lida; ABSENT/recusada = não utilizável
    private boolean visible, loading, updating;
    private int retryTicks;
    private long lastFixElapsedMs = -1;
    private RadarAlertPolicy.Alert shown = RadarAlertPolicy.NONE;

    private final Runnable tick = new Runnable() {
        @Override public void run() { step(); }
    };
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { /* bipe curto: nada a retomar */ }
    };
    private final Runnable giveBackFocus = new Runnable() {
        @Override public void run() {
            if (am != null) { try { am.abandonAudioFocus(focus); } catch (RuntimeException ignored) { /* nada a devolver */ } }
        }
    };

    public RadarHub(Context ctx, Prefs prefs, Listener l) {
        this.app = ctx.getApplicationContext();
        this.prefs = prefs;
        this.listener = l;
    }

    /** Shell visível (onResume) ou não (onPause). Pausado: GPS desligado e aviso apagado. */
    public void setVisible(boolean v) {
        visible = v;
        handler.removeCallbacks(tick);
        if (v) step();
        else { stopGps(); publish(feed.expire()); }
    }

    private void step() {
        handler.removeCallbacks(tick);
        if (!visible) return;
        if (!prefs.radarEnabled()) {          // padrão de fábrica: nada lido, nada ligado
            base = null;
            stopGps();
            publish(feed.expire());
            handler.postDelayed(tick, IDLE_MS);
            return;
        }
        RadarStore.Base cur = base;
        if (cur != null && !cur.usable() && ++retryTicks >= RETRY_TICKS) { base = null; retryTicks = 0; }   // SD/USB monta depois do boot: tenta de novo
        if (base == null && !loading) loadBase();
        RadarStore.Base b = base;
        boolean want = RadarFeed.gpsWanted(true, b != null && b.usable(), visible, canKmh());
        if (want) startGps(); else { stopGps(); publish(feed.expire()); }
        if (want && updating && lastFixElapsedMs >= 0 && SystemClock.elapsedRealtime() - lastFixElapsedMs > RadarFeed.FIX_MAX_AGE_MS) {
            publish(feed.expire());           // GPS calou: aviso some, não fica velho na tela
        }
        handler.postDelayed(tick, want ? ACTIVE_MS : IDLE_MS);
    }

    /** Velocidade do CAN só quando válida e real (simulada/vencida = null = desconhecida). */
    private static Float canKmh() {
        VehicleApi api = VehicleApi.peek();
        if (api == null) return null;
        SpeedSample s = api.speedSample();
        return s != null && s.valid() ? s.value : null;
    }

    private void loadBase() {
        loading = true;
        File[] vols = new File("/storage").listFiles();
        RadarStore.loadAsync(RadarStore.candidateDirs(Environment.getExternalStorageDirectory(), vols), new RadarStore.Callback() {
            @Override public void onLoaded(final RadarStore.Base b) {
                handler.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        base = prefs.radarEnabled() ? b : null;
                        if (visible) step();
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------- GPS

    private void startGps() {
        if (updating) return;
        if (app.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try {
            if (lm == null) lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null || !lm.getAllProviders().contains(LocationManager.GPS_PROVIDER)) return;
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this, Looper.getMainLooper());
            updating = true;
        } catch (SecurityException | IllegalArgumentException e) {
            updating = false;
        }
    }

    private void stopGps() {
        if (lm != null && updating) {
            try { lm.removeUpdates(this); } catch (SecurityException ignored) { /* nada a remover */ }
        }
        updating = false;
        lastFixElapsedMs = -1;
    }

    @Override public void onLocationChanged(Location l) {
        if (l == null || !visible) return;
        long nowEl = SystemClock.elapsedRealtime();
        lastFixElapsedMs = nowEl;
        long ageMs = l.getElapsedRealtimeNanos() > 0 ? (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1000000L : 0;
        double course = l.hasBearing() ? l.getBearing() : -1;
        double kmh = l.hasSpeed() ? l.getSpeed() * 3.6 : Double.NaN;
        double acc = l.hasAccuracy() ? l.getAccuracy() : 999;
        RadarStore.Base b = base;
        publish(feed.onFix(prefs.radarEnabled(), b, l.getLatitude(), l.getLongitude(), course, kmh, acc, ageMs));
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }

    // ---------------------------------------------------------------- saída

    private void publish(RadarAlertPolicy.Alert a) {
        boolean beep = a.beep;
        boolean changed = a.level != shown.level || a.radar != shown.radar || a.meters != shown.meters;
        shown = a;
        if (changed && listener != null) listener.onRadar(a);
        if (beep) beep();
    }

    private void beep() {
        try {
            if (am == null) am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int r = am.requestAudioFocus(focus, AudioManager.STREAM_NOTIFICATION, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            if (r != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;   // sem foco, sem bipe
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 250);
            handler.postDelayed(new Runnable() {
                @Override public void run() { tg.release(); }
            }, 400);
            handler.removeCallbacks(giveBackFocus);
            handler.postDelayed(giveBackFocus, BEEP_FOCUS_MS);
        } catch (RuntimeException ignored) { /* áudio indisponível: aviso visual basta */ }
    }
}
