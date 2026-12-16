package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Agrega observações reais entre transições confirmadas de ignição. */
public final class ElectricHistory {
    public static final double LOW_V = 11.8;
    public static final double HIGH_V = 15.0;
    public static final int MAX_CYCLES = 30;

    public enum Source { SEM_FONTE, MCU, BATTERY_SYSFS, RAISE, OBD_PID_0142, OBD_ATRV }

    public interface Persistence {
        String load();
        void save(String json);
    }

    public interface EventSink {
        void onVoltageOutsideLimits(Source source, double volts);
    }

    public static final class Cycle {
        public final long startedAtMs;
        public final int samples;
        public final Double min, max, mean;
        public final Source source;

        private Cycle(long startedAtMs, int samples, Double min, Double max, Double mean, Source source) {
            this.startedAtMs = startedAtMs;
            this.samples = samples;
            this.min = min;
            this.max = max;
            this.mean = mean;
            this.source = source;
        }
    }

    private final Persistence persistence;
    private final EventSink events;
    private final List<Cycle> completed = new ArrayList<>();
    private Cycle active;
    private Double currentVolts;

    public ElectricHistory(Persistence persistence, EventSink events) {
        this.persistence = persistence;
        this.events = events;
        restore(persistence.load());
    }

    /** Estado desconhecido é ignorado. Um OFF repetido pode tentar novamente uma gravação que falhou. */
    public synchronized void onIgnition(Boolean on, long wallMs) {
        if (Boolean.TRUE.equals(on) && active == null) {
            active = new Cycle(wallMs, 0, null, null, null, Source.SEM_FONTE);
        } else if (Boolean.FALSE.equals(on) && active != null) {
            List<Cycle> next = new ArrayList<>(completed);
            append(next, active);
            persistence.save(encode(next));
            completed.clear();
            completed.addAll(next);
            active = null;
            currentVolts = null;
        }
    }

    /**
     * Recebe cada leitura fresca uma vez. Uma origem por ciclo mantém a média comparável.
     * Uma leitura ausente, inválida ou de outra origem limpa somente a leitura atual.
     */
    public synchronized void observe(Source source, Double volts) {
        currentVolts = null;
        if (active == null || source == null || source == Source.SEM_FONTE || !valid(volts)) return;
        if (active.samples != 0 && active.source != source) return;

        int count = active.samples + 1;
        double min = count == 1 ? volts : Math.min(active.min, volts);
        double max = count == 1 ? volts : Math.max(active.max, volts);
        double mean = count == 1 ? volts : active.mean + (volts - active.mean) / count;
        active = new Cycle(active.startedAtMs, count, min, max, mean, source);
        currentVolts = volts;
        if (volts < LOW_V || volts > HIGH_V) events.onVoltageOutsideLimits(source, volts);
    }

    public synchronized Cycle currentCycle() { return active; }
    public synchronized Double currentVolts() { return currentVolts; }
    public synchronized Source currentSource() { return currentVolts == null ? Source.SEM_FONTE : active.source; }
    public synchronized List<Cycle> completedCycles() { return new ArrayList<>(completed); }

    private static boolean valid(Double volts) {
        return volts != null && volts > 0 && !volts.isInfinite();
    }

    private static void append(List<Cycle> cycles, Cycle cycle) {
        if (cycles.size() == MAX_CYCLES) cycles.remove(0);
        cycles.add(cycle);
    }

    private static String encode(List<Cycle> cycles) {
        StringBuilder out = new StringBuilder("[");
        for (Cycle c : cycles) {
            if (out.length() > 1) out.append(',');
            out.append("{\"startedAtMs\":").append(c.startedAtMs)
                    .append(",\"samples\":").append(c.samples)
                    .append(",\"min\":").append(c.min)
                    .append(",\"max\":").append(c.max)
                    .append(",\"mean\":").append(c.mean)
                    .append(",\"source\":\"").append(c.source).append("\"}");
        }
        return out.append(']').toString();
    }

    private void restore(String json) {
        if (json == null || json.isEmpty()) return;
        Object parsed;
        try {
            parsed = TwinJson.parse(json);
        } catch (TwinException e) {
            return;
        }
        if (!(parsed instanceof List)) return;
        for (Object item : (List<?>) parsed) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> row = (Map<?, ?>) item;
            Object start = row.get("startedAtMs"), count = row.get("samples"), name = row.get("source");
            if (!(start instanceof Long) || !(count instanceof Long) || !(name instanceof String)) continue;
            long samples = (Long) count;
            if (samples < 0 || samples > Integer.MAX_VALUE) continue;
            Source source;
            try {
                source = Source.valueOf((String) name);
            } catch (IllegalArgumentException e) {
                continue;
            }
            Double min = voltage(row.get("min")), max = voltage(row.get("max")), mean = voltage(row.get("mean"));
            if (samples == 0) {
                if (source == Source.SEM_FONTE && row.get("min") == null && row.get("max") == null && row.get("mean") == null) {
                    append(completed, new Cycle((Long) start, 0, null, null, null, source));
                }
            } else if (source != Source.SEM_FONTE && valid(min) && valid(max) && valid(mean) && min <= mean && mean <= max) {
                append(completed, new Cycle((Long) start, (int) samples, min, max, mean, source));
            }
        }
    }

    private static Double voltage(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : null;
    }
}
