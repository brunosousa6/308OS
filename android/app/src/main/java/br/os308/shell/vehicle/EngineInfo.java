package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Linhas da aba "Motor": as mesmas leituras de {@link ObdMetrics#rows} (mesma ordem), cada uma com ORIGEM e ESTADO:
 * ao vivo / vencido há N s / sem leitura (e por quê) / "não suportado pelo veículo". "Não suportado" só quando o perfil do
 * veículo registra o PID como {@code nunca_responde} (confirmado em campo) E nenhuma fonte entregou o valor (a tensão do CAN,
 * por exemplo, aparece mesmo com o PID 0x42 mudo no OBD). PID {@code nao_testado} ou ausente do perfil = "não verificado no
 * carro", nunca "não suportado". Valor de snapshot simulado leva o selo SIMULADO. Lógica pura.
 */
public final class EngineInfo {
    private EngineInfo() { }

    public enum State { LIVE, STALE, MISSING, UNSUPPORTED }

    /** PID OBD-II de cada linha de {@link ObdMetrics#rows} (null = sem PID simples). */
    static final String[] PIDS = {"0x0C", "0x04", "0x05", "0x5C", "0x0F", "0x0B", "0x10", "0x11", "0x0E", "0x06", "0x07",
            "0x52", "0x42", "0x2F", "0x33", "0x1F", "0x21", "0x31", "0x46"};

    /** Id de sinal (chave do VehicleSnapshot.stale) de cada linha de {@link ObdMetrics#rows}, na mesma ordem. */
    static final String[] KEYS = {"rpm", "engine_load_pct", "coolant_temp_c", "oil_temp_c", "intake_temp_c", "map_kpa", "maf_gs",
            "throttle_pct", "timing_advance_deg", "fuel_trim_short_pct", "fuel_trim_long_pct", "ethanol_pct", "battery_v",
            "fuel_level_pct", "baro_kpa", "engine_runtime_s", "mil_distance_km", "clear_distance_km", "outside_temp_c"};

    public static final class Row {
        public final String label, value, unit, origin, status;
        public final State state;
        public final ObdMetrics.Tone tone;

        Row(String label, String value, String unit, String origin, String status, State state, ObdMetrics.Tone tone) {
            this.label = label;
            this.value = value;
            this.unit = unit;
            this.origin = origin;
            this.status = status;
            this.state = state;
            this.tone = tone;
        }
    }

    /**
     * @param sources snapshots por prioridade (null ignorado), p.ex. OBD-II primeiro e a fonte ativa (CAN) depois
     */
    public static List<Row> rows(List<VehicleSnapshot> sources, long nowMs, VehicleProfile profile) {
        List<Row> out = new ArrayList<>();
        List<List<ObdMetrics.Row>> per = new ArrayList<>();
        for (VehicleSnapshot s : sources) per.add(s == null ? null : ObdMetrics.rows(s));
        List<ObdMetrics.Row> base = ObdMetrics.rows(new VehicleSnapshot());
        int n = base.size();
        boolean any = false;
        for (VehicleSnapshot s : sources) if (s != null) any = true;
        for (int i = 0; i < n; i++) {
            Row best = null;
            String label = base.get(i).label, unit = base.get(i).unit;
            for (int k = 0; k < sources.size() && best == null; k++) {
                VehicleSnapshot s = sources.get(k);
                if (s == null) continue;
                ObdMetrics.Row r = per.get(k).get(i);
                String key = i < KEYS.length ? KEYS[i] : null;
                if (key != null && !s.signals.isEmpty()) {                     // OBD por sinal: estado e idade DO SINAL
                    VehicleSnapshot.Signal g = s.signals.get(key);
                    if (g == null || g.ageMs < 0) continue;
                    long sigAge = g.ageMs + Math.max(0, nowMs - s.timestampMs);
                    String org = originText(s);
                    if (g.state == SignalBank.State.LIVE && r.tone != ObdMetrics.Tone.NONE && !"—".equals(r.value)) {
                        best = new Row(r.label, r.value, r.unit, org, org + " • ao vivo", State.LIVE, r.tone);
                    } else if (g.state == SignalBank.State.STALE && s.heldView != null) {
                        ObdMetrics.Row hr = ObdMetrics.rows(s.heldView).get(i);
                        if (hr.tone != ObdMetrics.Tone.NONE && !"—".equals(hr.value))
                            best = new Row(hr.label, hr.value, hr.unit, org, org + " • vencido há " + BoardModel.ageText(sigAge),
                                    State.STALE, ObdMetrics.Tone.NONE);
                    }
                    continue;
                }
                if (r.tone == ObdMetrics.Tone.NONE || "—".equals(r.value)) continue;
                boolean held = key != null && s.stale.contains(key);        // valor segurado pelo provedor (OBD)
                Long readAt = held ? s.readAtMs.get(key) : null;
                long age = nowMs - (readAt != null ? readAt : s.timestampMs);
                String origin = originText(s);
                if (held && readAt == null) continue;                        // vencido sem instante de leitura: não afirmar idade
                if (!held && s.timestampMs > 0 && age >= 0 && age <= BoardModel.SNAPSHOT_MAX_AGE_MS) {
                    best = new Row(r.label, r.value, r.unit, origin, origin + " • ao vivo", State.LIVE, r.tone);
                } else if (s.timestampMs > 0 && age > BoardModel.SNAPSHOT_MAX_AGE_MS && age <= BoardModel.HOLD_MS) {
                    best = new Row(r.label, r.value, r.unit, origin, origin + " • vencido há " + BoardModel.ageText(age), State.STALE,
                            ObdMetrics.Tone.NONE);
                }
            }
            if (best == null) best = missing(label, unit, PIDS[i], any, profile);
            out.add(best);
        }
        return out;
    }

    /** "OBD-II" / "CAN" / "SIMULADO OBD-II"... pela origem declarada do snapshot. */
    static String originText(VehicleSnapshot s) {
        BoardModel.Kind k = BoardModel.kindOf(s);
        String base = k == BoardModel.Kind.CAN ? "CAN" : k == BoardModel.Kind.OBD ? "OBD-II" : "";
        if (s.simulated) return base.isEmpty() ? "SIMULADO" : "SIMULADO " + base;
        return base.isEmpty() ? (s.source == null ? "fonte n/d" : s.source) : base;
    }

    private static Row missing(String label, String unit, String pid, boolean anySource, VehicleProfile profile) {
        String st = pidStatus(profile, pid);
        if ("nunca_responde".equals(st)) {
            return new Row(label, "—", unit, "—", "não suportado pelo veículo", State.UNSUPPORTED, ObdMetrics.Tone.NONE);
        }
        String why = !anySource ? "sem fonte" : "responde_lento".equals(st) ? "sem leitura (responde lento)"
                : "responde".equals(st) ? "sem leitura agora" : "sem leitura (não verificado no carro)";
        return new Row(label, "—", unit, "—", why, State.MISSING, ObdMetrics.Tone.NONE);
    }

    /** Status do PID no perfil ("nunca_responde", "responde", "responde_lento", "nao_testado") ou null se ausente. */
    static String pidStatus(VehicleProfile p, String pid) {
        if (p == null || pid == null) return null;
        for (VehicleProfile.Item it : p.obdPids()) if (pid.equalsIgnoreCase(it.id)) return it.status;
        return null;
    }
}
