package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Métricas do hero da tela Início (escolhidas no tema: ThemeSpec.METRICS). Valor ausente/não válido = "—"
 * (os campos do VehicleSnapshot ficam null quando stale/indisponível/sem dados). Sem dependência de Android.
 * Consumo SEMPRE em km/L (conversão única em {@link Consumption}); parado/denominador inválido = "—", nunca infinito.
 */
public final class HeroMetrics {
    private HeroMetrics() {}

    public static String label(String id) {
        switch (id) {
            case "speed": return "Velocidade";
            case "range": return "Autonomia";
            case "fuel": return "Combustível";
            case "coolant": return "Motor";
            case "consumption_avg": return "Consumo médio";
            case "trip": return "Viagem";
            case "battery": return "Bateria";
            case "odometer": return "Hodômetro";
            case "rpm": return "Rotação";
            case "outside_temp": return "Externa";
            case "mytrip_avg": return "Média viagem";
            default: return id;
        }
    }

    public static String unit(String id) {
        switch (id) {
            case "speed": return "km/h";
            case "range": case "trip": case "odometer": return "km";
            case "fuel": return "%";
            case "coolant": case "outside_temp": return "°C";
            case "consumption_avg": case "mytrip_avg": return "km/L";
            case "battery": return "V";
            case "rpm": return "rpm";
            default: return "";
        }
    }

    private static Double raw(String id, VehicleSnapshot s) {
        switch (id) {
            case "speed": return Consumption.d(s.speedKmh);
            case "range": return Consumption.d(s.rangeKm);
            case "fuel": return Consumption.d(s.fuelLevelPct);
            case "coolant": return Consumption.d(s.coolantTempC);
            case "consumption_avg": return s.avgKmPerL();
            case "trip": return Consumption.d(s.tripKm);
            case "battery": return Consumption.d(s.batteryV);
            case "odometer": return Consumption.d(s.odometerKm);
            case "rpm": return Consumption.d(s.rpm);
            case "outside_temp": return Consumption.d(s.outsideTempC);
            default: return null;
        }
    }

    private static int decimals(String id) {
        switch (id) {
            case "consumption_avg": case "trip": case "battery": case "outside_temp": case "mytrip_avg": return 1;
            default: return 0;
        }
    }

    /** OBD só vale como segunda fonte se for recente e do mesmo "mundo" (real com real, simulado com simulado). */
    public static final long OBD_MAX_AGE_MS = 15_000;

    /**
     * Mix CAN + OBD (decisão do usuário 2026-12-01): o valor da fonte ativa primeiro; se ela não tiver, o do OBD lido
     * em paralelo. Autonomia, aberturas etc. só vêm do CAN; rpm/temperatura do motor podem vir do OBD.
     */
    public static String value(String id, VehicleSnapshot s, VehicleSnapshot obd, long nowMs) {
        Double f = s == null ? null : raw(id, s);
        if (usable(f) || obd == null || obd == s) return value(id, s);
        if (s != null && s.simulated != obd.simulated) return value(id, s);
        if (nowMs - obd.timestampMs > OBD_MAX_AGE_MS || obd.timestampMs - nowMs > OBD_MAX_AGE_MS) return value(id, s);
        return usable(raw(id, obd)) && !heldStale(id, obd) ? value(id, obd) : value(id, s);
    }

    /** Métrica do {@link BoardModel} que sustenta o item do hero; null = o item não vem do modelo (nível, bateria). */
    static BoardModel.Metric metricOf(String id) {
        switch (id) {
            case "speed": return BoardModel.Metric.SPEED;
            case "rpm": return BoardModel.Metric.RPM;
            case "coolant": return BoardModel.Metric.COOLANT;
            case "outside_temp": return BoardModel.Metric.OUTSIDE;
            case "consumption_avg": return BoardModel.Metric.AVG;
            case "trip": return BoardModel.Metric.TRIP;
            case "range": return BoardModel.Metric.RANGE;
            default: return null;
        }
    }

    /**
     * Início lendo a MESMA base das demais telas (BoardModel: fusão CAN+OBD por sinal, validade por sinal): só leitura AO
     * VIVO (vencida vira "—"). Hodômetro: o real e atual do modelo. Nível e bateria seguem o caminho por snapshot.
     */
    public static String value(String id, BoardModel model, VehicleSnapshot s, VehicleSnapshot obd, long nowMs) {
        return value(id, model, s, obd, nowMs, Long.MIN_VALUE);
    }

    /**
     * Autonomia da Início (VC41 A3): vem de {@link RangePresenter}, que mostra o último número VÁLIDO retido (com a idade na
     * legenda) em vez de apagá-lo ao vencer o TTL; só "range" (as demais métricas seguem "—" quando não ao vivo).
     * {@code nowMono} = relógio monotônico atual (mesma base do {@code update} do modelo); {@code Long.MIN_VALUE} = sem
     * envelhecimento extra desde o último update.
     */
    public static RangePresenter rangePresenter(BoardModel model, long nowMono) {
        if (model == null) return RangePresenter.of(null);
        return RangePresenter.of(model.readingAt(BoardModel.Metric.RANGE, nowMono), null, model.raise() == null ? null : model.raise().range);
    }

    public static String value(String id, BoardModel model, VehicleSnapshot s, VehicleSnapshot obd, long nowMs, long nowMono) {
        if (model == null) return value(id, s, obd, nowMs);
        if ("range".equals(id)) {
            RangePresenter p = rangePresenter(model, nowMono);
            return p.hasValue() ? p.number : "—";
        }
        BoardModel.Metric m = metricOf(id);
        if (m != null) {
            BoardModel.Reading r = model.reading(m);
            return r.state == BoardModel.State.LIVE && r.value != null ? fmt(id, r.value) : "—";
        }
        if ("odometer".equals(id)) {
            Double o = model.odometerKm(nowMs);
            return o == null ? "—" : fmt(id, o);
        }
        return value(id, s, obd, nowMs);
    }

    /**
     * "Média viagem" da Home (emulador aprovado 2026-12-06): média de Minha viagem (km ÷ L), a mesma da tela Viagens;
     * "~" quando parte dos litros é estimada; "—" sem viagem ou sem base.
     */
    public static String myTripAvg(MyTrip t) {
        Double a = t == null ? null : t.avgKmPerL();
        if (a == null || a.isNaN() || a.isInfinite() || a <= 0) return "—";
        return fmt("mytrip_avg", a) + (t.estimatedL() > 0 ? "~" : "");
    }

    private static String fmt(String id, double f) {
        int d = decimals(id);
        return d == 0 ? String.valueOf(Math.round(f)) : String.format(Locale.US, "%." + d + "f", f).replace('.', ',');
    }

    /** Valor do OBD segurado pelo provedor (velho, não atual): não vale como leitura ao vivo. */
    private static boolean heldStale(String id, VehicleSnapshot o) {
        String sig;
        switch (id) {
            case "speed": sig = "speed_kmh"; break;
            case "rpm": sig = "rpm"; break;
            case "coolant": sig = "coolant_temp_c"; break;
            case "battery": sig = "battery_v"; break;
            case "fuel": sig = "fuel_level_pct"; break;
            case "outside_temp": sig = "outside_temp_c"; break;
            default: return false;
        }
        return o.stale.contains(sig);
    }

    private static boolean usable(Double f) { return f != null && !f.isNaN() && !f.isInfinite(); }

    /** Valor formatado em pt-BR ("1,5"), ou "—". */
    public static String value(String id, VehicleSnapshot s) {
        Double f = s == null ? null : raw(id, s);
        if (f == null || f.isNaN() || f.isInfinite()) return "—";
        int d = decimals(id);
        return d == 0 ? String.valueOf(Math.round(f)) : String.format(Locale.US, "%." + d + "f", f).replace('.', ',');
    }

    /** Consumo instantâneo em km/L formatado ("12,3") ou "—" (parado, inválido ou sem dado). */
    public static String instantConsumption(VehicleSnapshot s) {
        return s == null ? "—" : Consumption.format(s.instantKmPerL());
    }
}
