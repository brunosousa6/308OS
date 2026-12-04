package br.os308.shell.vehicle;

/**
 * Detecta o início e o fim de cada viagem e entrega a viagem concluída a um {@link Sink} (o histórico). Lógica pura.
 * Alimentado pelo {@link BoardModel} a cada atualização (~1 Hz) com os MESMOS dados da viagem local.
 *
 * <p>Regras: a viagem começa com velocidade válida acima de {@link #START_KMH}; termina (1) após {@link #END_IDLE_MS} sem
 * movimento ou sem dado de velocidade (o fim é o último instante em movimento e o combustível/tempo são os desse instante:
 * a espera não infla a viagem), (2) quando a ignição/ACC real passa de ligada para desligada COM o carro parado, ou (3) por
 * {@link #finish} (botão "Zerar viagem"). Dado SIMULADO descarta a viagem aberta e impede que uma comece: nada simulado
 * chega ao histórico. Combustível = estimativa do 308 OS ({@link TripEstimator}); sem vazão de ar válida fica null.
 */
public final class TripRecorder {
    public interface Sink { void onTrip(TripHistory.Entry e); }

    public static final double START_KMH = 5.0, MOVING_KMH = 1.0;
    public static final long END_IDLE_MS = 600_000;

    private final TripEstimator est = new TripEstimator();
    private Sink sink;
    private boolean active;
    /** Viagem aberta restaurada de uma sessão anterior que ainda não recebeu dado real nesta sessão. */
    private boolean restored;
    private long startMs, lastMovingMs;
    private String src = TripHistory.SRC_OTHER;
    private Boolean prevAcc;
    // estado do estimador no último instante em movimento (fim por inatividade usa isto)
    private double snapKm, snapFuel, snapBase;
    private long snapTime;

    public void setSink(Sink s) { sink = s; }

    public boolean active() { return active; }

    public long startMs() { return active ? startMs : -1; }

    /** Distância (km) da viagem aberta; 0 sem viagem aberta. */
    public double openKm() { return active ? est.distKm() : 0; }

    /**
     * @param speed velocidade válida e atual (km/h) ou null; @param maf vazão de ar (g/s) ou null; @param ethanol % de etanol ou null;
     * @param sim algum dado deste instante é simulado; @param cutoff injeção cortada; @param speedSrc origem da velocidade
     * ({@link TripHistory#SRC_CAN}/OBD/OTHER); @param acc ignição/ACC REAL e atual (null = desconhecida; simulada nunca vem aqui)
     */
    public void feed(long nowMs, Double speed, Double maf, Double ethanol, boolean sim, boolean cutoff, String speedSrc, Boolean acc) {
        if (sim) {
            if (active && restored) return;   // restaurada: dado simulado nunca a toca nem a descarta (separado do real)
            drop();
            prevAcc = null;
            return;
        }
        boolean accOff = Boolean.FALSE.equals(acc) && Boolean.TRUE.equals(prevAcc);
        if (acc != null) prevAcc = acc;
        if (active) {
            restored = false;                 // primeiro dado real: segue o fluxo normal
            if (nowMs < lastMovingMs) finishAtLastMoving();   // relógio voltou (sem RTC): fecha no último movimento, sem travar
            else if (nowMs - lastMovingMs > END_IDLE_MS) finishAtLastMoving();
            else if (accOff && (speed == null || speed <= MOVING_KMH)) finish(nowMs);
        }
        if (!active) {
            if (speed == null || !(speed > START_KMH)) return;
            est.reset();
            active = true;
            startMs = nowMs;
            lastMovingMs = nowMs;
            src = speedSrc == null ? TripHistory.SRC_OTHER : speedSrc;
            snapKm = snapFuel = snapBase = 0;
            snapTime = 0;
        }
        est.setEthanolPct(ethanol);
        est.feed(nowMs, speed, maf, false, cutoff);
        if (speed != null && speed > MOVING_KMH) {
            lastMovingMs = nowMs;
            snapKm = est.distKm();
            snapFuel = est.fuelL();
            snapBase = est.baseKm();
            snapTime = est.timeMs();
            if (speedSrc != null && !speedSrc.equals(src)) src = TripHistory.SRC_MIXED;
        }
    }

    /** Fecha a viagem aberta agora ("Zerar viagem", ignição desligada). Sem viagem aberta: nada. */
    public void finish(long nowMs) {
        if (!active) return;
        emit(Math.max(nowMs, startMs + 1), est.distKm(), est.timeMs(), est.fuelL(), est.baseKm());
        drop();
    }

    private void finishAtLastMoving() {
        emit(Math.max(lastMovingMs, startMs + 1), snapKm, snapTime, snapFuel, snapBase);
        drop();
    }

    private void emit(long endMs, double km, long activeMs, double fuelL, double baseKm) {
        Sink s = sink;
        if (s == null) return;
        boolean hasFuel = baseKm > 0;
        long dur = endMs - startMs;
        s.onTrip(new TripHistory.Entry(startMs, endMs, Math.min(activeMs, dur), km, hasFuel ? Double.valueOf(fuelL) : null,
                hasFuel ? Double.valueOf(baseKm) : null, null, src));
    }

    private void drop() {
        active = false;
        restored = false;
        est.reset();
        startMs = lastMovingMs = 0;
        snapKm = snapFuel = snapBase = 0;
        snapTime = 0;
    }

    // ---- persistência da viagem aberta (a central perde a energia com a ignição: a viagem é fechada no próximo início)

    /** Estado da viagem aberta para guardar; null sem viagem aberta ou sem dado para gravar. */
    public String save() {
        if (!active) return null;
        String e = est.save();
        if (e == null) return null;
        return "R1;" + startMs + ";" + lastMovingMs + ";" + src + ";" + snapKm + ";" + snapTime + ";" + snapFuel + ";" + snapBase + ";" + e;
    }

    /** Restaura o que {@link #save} gravou (só sem viagem aberta); texto inválido: false e nada muda. */
    public boolean restore(String s) {
        if (s == null || active) return false;
        String[] p = s.split(";", -1);
        if (p.length != 13 || !"R1".equals(p[0])) return false;
        try {
            long st = Long.parseLong(p[1]), lm = Long.parseLong(p[2]);
            double sk = Double.parseDouble(p[4]), sf = Double.parseDouble(p[6]), sb = Double.parseDouble(p[7]);
            long stime = Long.parseLong(p[5]);
            if (st <= 0 || lm < st || !(sk >= 0) || !(sf >= 0) || !(sb >= 0) || stime < 0 || p[3].isEmpty()) return false;
            est.reset();
            if (!est.restore(p[8] + ";" + p[9] + ";" + p[10] + ";" + p[11] + ";" + p[12])) return false;
            active = true;
            restored = true;
            startMs = st;
            lastMovingMs = lm;
            src = p[3];
            snapKm = sk;
            snapTime = stime;
            snapFuel = sf;
            snapBase = sb;
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
