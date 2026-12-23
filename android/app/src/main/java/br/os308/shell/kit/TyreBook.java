package br.os308.shell.kit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pneus: liga cada sensor a uma roda, guarda a pressão certa (digitada pelo dono, da etiqueta do carro) e avisa. Pressões em psi.
 * As tampinhas medem a temperatura DELAS, não a do ar do pneu: por isso não corrigimos a leitura quente. Vazamento lento só é
 * calculado com leituras a frio (carro parado há 3 h ou mais).
 */
public final class TyreBook {
    public enum Wheel {
        DE("Dianteira esquerda"), DD("Dianteira direita"), TE("Traseira esquerda"), TD("Traseira direita");
        public final String label;
        Wheel(String label) { this.label = label; }
    }

    public enum State { NO_SENSOR, NO_SIGNAL, CAP_OFF, NO_TARGET, OK, LOW, CRITICAL, LEAKING }

    public static final double KPA_PER_PSI = 6.894757;
    /** Abaixo de 90% do certo: calibrar. Abaixo de 75%: parar assim que for seguro. */
    static final double LOW = 0.90, CRITICAL = 0.75;
    /** Queda rápida: 3 psi ou mais em até 10 minutos. */
    static final double FAST_DROP_PSI = 3;
    /** Sem pressão: tampinha solta, ou pneu vazio. Parado não dá para saber qual; a tela diz os dois. */
    static final double CAP_OFF_PSI = 3;
    static final long FAST_WINDOW_MS = 600_000, COLD_AFTER_MS = 3 * 3_600_000L;
    /** Sensor externo dorme com o carro parado; andando, 15 min calado é falha. */
    static final long SILENT_MS = 15 * 60_000L;
    static final int MAX_COLD = 60;

    private static final class Slot {
        String sensor;
        double target;                                    // psi a frio; 0 = não informado
        Double psi, tempC, battery;
        long at = Long.MIN_VALUE;
        final List<double[]> recent = new ArrayList<>();  // {instante, psi} dos últimos 10 min
        final List<double[]> cold = new ArrayList<>();    // {dia (hora civil), psi}
    }

    private final Map<Wheel, Slot> slots = new EnumMap<>(Wheel.class);

    public TyreBook() { for (Wheel w : Wheel.values()) slots.put(w, new Slot()); }

    /** Liga o sensor à roda. O mesmo sensor em duas rodas é recusado. */
    public synchronized boolean pair(Wheel w, String sensorId) {
        if (sensorId != null) for (Map.Entry<Wheel, Slot> e : slots.entrySet())
            if (e.getKey() != w && sensorId.equals(e.getValue().sensor)) return false;
        double keep = slots.get(w).target;
        Slot s = new Slot();
        s.sensor = sensorId;
        s.target = keep;
        slots.put(w, s);
        return true;
    }

    public synchronized String sensor(Wheel w) { return slots.get(w).sensor; }

    /** Pressão certa a frio, da etiqueta da porta. Fora de 15 a 60 psi é recusada. */
    public synchronized boolean target(Wheel w, double psi) {
        if (!(psi >= 15 && psi <= 60)) return false;
        slots.get(w).target = psi;
        return true;
    }

    /**
     * @param parkedMs há quanto tempo o carro está parado; -1 = não sei (não conta como frio)
     * @param wallDays dias desde 1970, com fração, para a tendência
     */
    public synchronized void onReading(KitPacket.Tyre t, long atMs, long parkedMs, double wallDays) {
        for (Slot s : slots.values()) {
            if (!t.id.equals(s.sensor) || t.kpa == null || atMs <= s.at) continue;
            s.psi = t.kpa / KPA_PER_PSI;
            s.tempC = t.tempC;
            s.battery = t.batteryPct;
            s.at = atMs;
            // tampinha fora: o que vier depois é outra medida. Sem isto, tirar ar para acertar pareceria vazamento
            if (s.psi < CAP_OFF_PSI) { s.recent.clear(); s.cold.clear(); continue; }
            s.recent.add(new double[] {atMs, s.psi});
            while (!s.recent.isEmpty() && atMs - s.recent.get(0)[0] > FAST_WINDOW_MS) s.recent.remove(0);
            if (parkedMs >= COLD_AFTER_MS && (s.cold.isEmpty() || wallDays - s.cold.get(s.cold.size() - 1)[0] >= 0.25)) {
                // encheu o pneu: a tendência recomeça, senão a calibragem pareceria um pneu que se enche sozinho
                if (!s.cold.isEmpty() && s.psi - s.cold.get(s.cold.size() - 1)[1] >= 2) s.cold.clear();
                s.cold.add(new double[] {wallDays, s.psi});
                if (s.cold.size() > MAX_COLD) s.cold.remove(0);
            }
        }
    }

    public synchronized Double psi(Wheel w) { return slots.get(w).psi; }

    public synchronized Double tempC(Wheel w) { return slots.get(w).tempC; }

    public synchronized Double battery(Wheel w) { return slots.get(w).battery; }

    /** Quanto falta (positivo) ou sobra (negativo) para o certo; null sem leitura ou sem alvo. Só faz sentido com o pneu frio. */
    public synchronized Double missingPsi(Wheel w) {
        Slot s = slots.get(w);
        return s.psi == null || s.target == 0 ? null : s.target - s.psi;
    }

    /** psi por semana (negativo = perdendo), com 4 leituras a frio ou mais em pelo menos 7 dias; senão null. */
    public synchronized Double weeklyTrend(Wheel w) {
        List<double[]> c = slots.get(w).cold;
        if (c.size() < 4 || c.get(c.size() - 1)[0] - c.get(0)[0] < 7) return null;
        double mx = 0, my = 0, sxy = 0, sxx = 0;
        for (double[] p : c) { mx += p[0] / c.size(); my += p[1] / c.size(); }
        for (double[] p : c) { sxy += (p[0] - mx) * (p[1] - my); sxx += (p[0] - mx) * (p[0] - mx); }
        return 7 * sxy / sxx;
    }

    public synchronized State state(Wheel w, boolean moving, long nowMs) {
        Slot s = slots.get(w);
        if (s.sensor == null) return State.NO_SENSOR;
        if (s.psi == null || (moving && nowMs - s.at > SILENT_MS)) return State.NO_SIGNAL;
        if (s.psi < CAP_OFF_PSI) return moving ? State.CRITICAL : State.CAP_OFF;
        double top = s.psi;
        for (double[] p : s.recent) if (nowMs - p[0] <= FAST_WINDOW_MS) top = Math.max(top, p[1]);
        if (top - s.psi >= FAST_DROP_PSI) return State.LEAKING;
        if (s.target == 0) return State.NO_TARGET;
        return s.psi < CRITICAL * s.target ? State.CRITICAL : s.psi < LOW * s.target ? State.LOW : State.OK;
    }
}
