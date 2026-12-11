package br.os308.shell.vehicle;

import br.os308.shell.core.KeyValueStore;

/**
 * Destino próprio do 0x7D (candidato de velocidade, PROVÁVEL): não toca {@link NwdTripStore} nem o FrameTap. Guarda o árbitro,
 * o modo (pref {@link #KEY}: OFF | SHADOW padrão | ON) e registra no máximo uma linha a cada {@link #LOG_EVERY_MS} na tag 308os.speed.
 */
public final class RaiseSpeedHub {
    public static final String KEY = "raise_speed_mode", TAG = "308os.speed";
    public static final long LOG_EVERY_MS = 2000;

    /** Leitura de OBD/GPS no momento da decisão (VehicleApi implementa). Valor null = sem fonte. */
    public interface Peers {
        Float obdKmh();

        /** Idade (ms) da observação OBD; &lt; 0 = desconhecida (tratada como vencida). */
        long obdAgeMs();

        Float gpsKmh();

        long gpsAgeMs();
    }

    private static final RaiseSpeedHub INSTANCE = new RaiseSpeedHub();

    public static RaiseSpeedHub get() { return INSTANCE; }

    private final SpeedArbiter arbiter = new SpeedArbiter();
    private volatile SpeedArbiter.Mode mode = SpeedArbiter.Mode.SHADOW;
    private volatile Peers peers;
    private volatile SpeedArbiter.Result last;
    private long lastLogAt = Long.MIN_VALUE;

    public void setMode(KeyValueStore prefs) { mode = SpeedArbiter.Mode.parse(prefs == null ? null : prefs.getString(KEY, "SHADOW")); }

    public void setMode(SpeedArbiter.Mode m) { mode = m; }

    public SpeedArbiter.Mode mode() { return mode; }

    public void setPeers(Peers p) { peers = p; }

    public SpeedArbiter arbiter() { return arbiter; }

    /** Quadro 0x7D aceito pelo leitor (instante monotônico da publicação, "agora" monotônico). */
    public void onCandidate(float kmh, long pubMono, long nowMono) {
        if (mode == SpeedArbiter.Mode.OFF) return;
        arbiter.offerCan(kmh, pubMono);
        evaluate(nowMono);
    }

    /** Decide e loga (limitado). Devolve o resultado (null se sem candidato ainda). */
    public SpeedArbiter.Result evaluate(long nowMono) {
        Peers p = peers;
        Float obd = null, gps = null;
        long obdAt = 0, gpsAt = 0;
        if (p != null) {
            obd = p.obdKmh();
            if (obd != null) { long a = p.obdAgeMs(); if (a < 0) obd = null; else obdAt = nowMono - a; }
            gps = p.gpsKmh();
            if (gps != null) { long a = p.gpsAgeMs(); if (a < 0) gps = null; else gpsAt = nowMono - a; }
        }
        SpeedArbiter.Result r = arbiter.decide(mode, nowMono, obd, obdAt, gps, gpsAt);
        last = r;
        synchronized (this) {
            if (lastLogAt == Long.MIN_VALUE || nowMono - lastLogAt >= LOG_EVERY_MS) {
                lastLogAt = nowMono;
                android.util.Log.i(TAG, r.line(obd, gps, mode));
            }
        }
        return r;
    }

    /** Última decisão (null = nenhuma). */
    public SpeedArbiter.Result last() { return last; }

    /**
     * Amostra CAN selecionada para o contrato C1 (só em ON e com o árbitro escolhendo CAN); null caso contrário. Origem rotulada
     * "provável": nunca "confirmado".
     */
    public SpeedSample selectedSample(long nowMono) {
        if (mode != SpeedArbiter.Mode.ON) return null;
        SpeedArbiter.Result r = evaluate(nowMono);
        if (r.src != SpeedArbiter.Src.CAN || r.selected == null) return null;
        return new SpeedSample(r.selected, false, ORIGIN, 0, SpeedSample.State.VALID, 0, nowMono);
    }

    public static final String ORIGIN = "CAN (provável)";
}
