package br.os308.shell.vehicle;

import br.os308.shell.vehicle.BoardModel.Metric;
import br.os308.shell.vehicle.BoardModel.Reading;
import br.os308.shell.vehicle.BoardModel.State;

/**
 * Séries curtas (últimos 15 min, 1 amostra/s) dos sensores para a aba "Gráficos". Alimentada a cada atualização do
 * {@link BoardFeed} (independe da aba aberta). Só entra dado REAL e atual: simulado nunca é gravado (a série fica em
 * lacuna e {@link #simulatedSeen()} avisa) e a troca de fonte real <-> simulada limpa tudo, para um gráfico nunca juntar
 * os dois. Dado vencido/ausente = lacuna (o gráfico mostra o buraco, não interpola).
 */
public final class SensorCharts {
    public enum Kind {
        RPM("Rotação", "rpm", 0), SPEED("Velocidade", "km/h", 0), COOLANT("Temp. do líquido", "°C", 0),
        MAP("Pressão no coletor (MAP)", "kPa", 0), INTAKE("Temp. de admissão", "°C", 0), VOLT("Tensão", "V", 1),
        CONSUMPTION("Consumo instantâneo", "km/L", 1);

        public final String label, unit;
        public final int decimals;

        Kind(String label, String unit, int decimals) {
            this.label = label;
            this.unit = unit;
            this.decimals = decimals;
        }
    }

    private static final SensorCharts I = new SensorCharts();
    private final SeriesBuffer[] series = new SeriesBuffer[Kind.values().length];
    private final SeriesBuffer load = new SeriesBuffer();   // carga do motor (PID 04): só a tela Motor, fora do enum Kind
    private boolean lastSim;
    private boolean simSeen;

    public SensorCharts() {
        for (int i = 0; i < series.length; i++) series[i] = new SeriesBuffer();
    }

    public static SensorCharts get() { return I; }

    public SeriesBuffer series(Kind k) { return series[k.ordinal()]; }

    /** Carga do motor (%), 1 amostra/s; mesmas regras de série: só real, atual e não simulada. */
    public SeriesBuffer loadSeries() { return load; }

    /** A fonte ativa está simulada (nada foi gravado): a aba explica a ausência de linha. */
    public synchronized boolean simulatedSeen() { return simSeen; }

    public synchronized void clear() {
        for (SeriesBuffer s : series) s.clear();
        load.clear();
        simSeen = false;
    }

    /**
     * Grava o instante. Rotação/velocidade/líquido/consumo vêm das leituras do modelo (só ao vivo e não simuladas); MAP,
     * admissão e tensão do primeiro snapshot real e atual que as tenha.
     */
    public synchronized void feed(long nowMs, BoardModel model, VehicleSnapshot... snaps) {
        boolean sim = model.reading(Metric.SPEED).isSimulated() || model.reading(Metric.RPM).isSimulated();
        if (snaps != null) for (VehicleSnapshot s : snaps) if (s != null && s.simulated && fresh(s, nowMs)) sim = true;
        if (sim != lastSim) {
            load.clear();
            for (SeriesBuffer b : series) b.clear();   // nunca juntar dado real com simulado no mesmo gráfico
            lastSim = sim;
        }
        simSeen = sim;
        if (sim) return;
        put(Kind.RPM, nowMs, model.reading(Metric.RPM));
        put(Kind.SPEED, nowMs, model.reading(Metric.SPEED));
        put(Kind.COOLANT, nowMs, model.reading(Metric.COOLANT));
        put(Kind.CONSUMPTION, nowMs, model.reading(Metric.INST));
        if (snaps == null) return;
        for (VehicleSnapshot s : snaps) {
            if (s == null || s.simulated || !fresh(s, nowMs)) continue;
            pushIfOk(Kind.MAP, nowMs, s.mapKpa, s.stale.contains("map_kpa"));
            pushIfOk(Kind.INTAKE, nowMs, s.intakeTempC, s.stale.contains("intake_temp_c"));
            pushIfOk(Kind.VOLT, nowMs, s.batteryV, s.stale.contains("battery_v"));
            if (s.engineLoadPct != null && !s.stale.contains("engine_load_pct")) load.push(nowMs, s.engineLoadPct);
        }
    }

    private static boolean fresh(VehicleSnapshot s, long nowMs) {
        if (!s.signals.isEmpty()) return s.timestampMs > 0;   // OBD por sinal: campo null = não LIVE (validade do sinal)
        return s.timestampMs > 0 && nowMs - s.timestampMs >= 0 && nowMs - s.timestampMs <= BoardModel.SNAPSHOT_MAX_AGE_MS;
    }

    private void put(Kind k, long nowMs, Reading r) {
        if (r.state == State.LIVE && r.value != null && !r.isSimulated()) series[k.ordinal()].push(nowMs, r.value.floatValue());
    }

    private void pushIfOk(Kind k, long nowMs, Float v, boolean stale) {
        if (v != null && !stale) series[k.ordinal()].push(nowMs, v);
    }
}
