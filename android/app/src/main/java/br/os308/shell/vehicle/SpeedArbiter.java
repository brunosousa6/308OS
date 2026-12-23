package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Árbitro puro de velocidade (sem Android, sem relógio próprio: o chamador passa o tempo). Prioridade: CAN confiável &gt; OBD 010D &gt;
 * GPS &gt; indisponível. O CAN é o candidato Raise 0x7D ({@link RaiseSpeedFrame}, PROVÁVEL, não confirmado): só é selecionável em
 * {@link Mode#ON} e depois de passar nos gates: faixa 0..250 km/h, salto temporal plausível entre amostras CAN consecutivas,
 * concordância com o OBD (|Δ| &lt;= max(5 km/h, 10%) quando há OBD recente) e idade &lt;= {@link #STALE_MS}. Em SHADOW o CAN é
 * calculado e logado, nunca selecionado.
 */
public final class SpeedArbiter {
    public enum Mode {
        OFF, SHADOW, ON;

        public static Mode parse(String s) {
            if (s == null) return SHADOW;
            for (Mode m : values()) if (m.name().equalsIgnoreCase(s.trim())) return m;
            return SHADOW;
        }
    }

    public enum Src { CAN, OBD, GPS, NONE }

    /** Mesmo limite de idade da velocidade em {@link NwdCarMerger#SPEED_LIMIT_MS} / CanLatencyProbe. */
    public static final long STALE_MS = NwdCarMerger.SPEED_LIMIT_MS;
    public static final float MAX_KMH = 250f;
    /** Variação máxima plausível entre amostras CAN: folga fixa + taxa (frenagem forte ~ 1 g = ~35 km/h/s). */
    public static final float JUMP_SLACK_KMH = 5f, MAX_RATE_KMH_S = 40f;
    public static final float AGREE_ABS_KMH = 5f, AGREE_REL = 0.10f;

    public static final class Result {
        public final Src src;
        /** Valor selecionado (null se NONE). */
        public final Float selected;
        /** Candidato CAN bruto (null se nenhum / vencido) e o motivo do gate: "ok", "off", "shadow", "faixa", "salto", "discorda", "vencido", "sem". */
        public final Float can;
        public final String canGate;

        Result(Src src, Float selected, Float can, String canGate) {
            this.src = src;
            this.selected = selected;
            this.can = can;
            this.canGate = canGate;
        }

        /** Linha curta de log: {@code can=.. obd=.. gps=.. selected=.. src=..}. */
        public String line(Float obd, Float gps, Mode mode) {
            return "can=" + f(can) + " obd=" + f(obd) + " gps=" + f(gps) + " selected=" + f(selected) + " src=" + src
                    + " mode=" + mode + " gate=" + canGate;
        }

        private static String f(Float v) { return v == null ? "-" : String.format(Locale.ROOT, "%.1f", v); }
    }

    private float canKmh, prevKmh;
    private long canAt = Long.MIN_VALUE, prevAt = Long.MIN_VALUE;
    private boolean canRange, canJump;
    private long movingAt = Long.MIN_VALUE;

    /** Nova amostra CAN (valor e instante monotônico da publicação). Amostra fora de ordem é ignorada. */
    public synchronized void offerCan(float kmh, long atMs) {
        if (canAt != Long.MIN_VALUE && atMs <= canAt) return;
        prevKmh = canKmh;
        prevAt = canAt;
        canKmh = kmh;
        canAt = atMs;
        if (!(kmh <= 0f)) movingAt = atMs;
        canRange = kmh >= 0f && kmh <= MAX_KMH && !Float.isNaN(kmh);
        canJump = true;
        if (prevAt != Long.MIN_VALUE) {
            float dt = (atMs - prevAt) / 1000f;
            canJump = Math.abs(kmh - prevKmh) <= JUMP_SLACK_KMH + MAX_RATE_KMH_S * dt;
        }
    }

    public synchronized void reset() {
        canAt = prevAt = movingAt = Long.MIN_VALUE;
        canKmh = prevKmh = 0f;
    }

    /**
     * Instante da última amostra CAN acima de zero (MIN_VALUE = nenhuma). A caixa se cala com o carro parado, então o silêncio não
     * vira zero; na arrancada ela publica antes do 010D (53 de 53 arrancadas, 21 a 23/12).
     */
    public synchronized long movingAt() { return movingAt; }

    static boolean agree(float a, float b) { return Math.abs(a - b) <= Math.max(AGREE_ABS_KMH, AGREE_REL * Math.max(a, b)); }

    private static boolean fresh(Float v, long at, long now) { return v != null && now - at <= STALE_MS && now >= at; }

    /**
     * Decide a fonte. {@code obdAt/gpsAt} = instante da observação no mesmo relógio de {@code now}; valor null = sem fonte.
     * OBD só vale se recente (&lt;= {@link #STALE_MS}).
     */
    public synchronized Result decide(Mode mode, long now, Float obd, long obdAt, Float gps, long gpsAt) {
        boolean obdOk = fresh(obd, obdAt, now), gpsOk = fresh(gps, gpsAt, now);
        String gate;
        Float can = null;
        if (canAt == Long.MIN_VALUE) gate = "sem";
        else if (now - canAt > STALE_MS || now < canAt) gate = "vencido";
        else {
            can = canKmh;
            if (!canRange) gate = "faixa";
            else if (!canJump) gate = "salto";
            else if (obdOk && !agree(canKmh, obd)) gate = "discorda";
            else if (mode == Mode.OFF) gate = "off";
            else if (mode == Mode.SHADOW) gate = "shadow";
            else gate = "ok";
        }
        if (mode == Mode.ON && "ok".equals(gate)) return new Result(Src.CAN, can, can, gate);
        if (obdOk) return new Result(Src.OBD, obd, can, gate);
        if (gpsOk) return new Result(Src.GPS, gps, can, gate);
        return new Result(Src.NONE, null, can, gate);
    }
}
