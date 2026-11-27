package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Métricas do hero da tela Início (escolhidas no tema: ThemeSpec.METRICS). Valor ausente/não válido = "—"
 * (os campos do VehicleSnapshot ficam null quando stale/indisponível/sem dados). Sem dependência de Android.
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
            default: return id;
        }
    }

    public static String unit(String id) {
        switch (id) {
            case "speed": return "km/h";
            case "range": case "trip": case "odometer": return "km";
            case "fuel": return "%";
            case "coolant": case "outside_temp": return "°C";
            case "consumption_avg": return "L/100";
            case "battery": return "V";
            case "rpm": return "rpm";
            default: return "";
        }
    }

    private static Float raw(String id, VehicleSnapshot s) {
        switch (id) {
            case "speed": return s.speedKmh;
            case "range": return s.rangeKm;
            case "fuel": return s.fuelLevelPct;
            case "coolant": return s.coolantTempC;
            case "consumption_avg": return s.avgConsumptionL100;
            case "trip": return s.tripKm;
            case "battery": return s.batteryV;
            case "odometer": return s.odometerKm;
            case "rpm": return s.rpm;
            case "outside_temp": return s.outsideTempC;
            default: return null;
        }
    }

    private static int decimals(String id) {
        switch (id) {
            case "consumption_avg": case "trip": case "battery": case "outside_temp": return 1;
            default: return 0;
        }
    }

    /** Valor formatado em pt-BR ("1,5"), ou "—". */
    public static String value(String id, VehicleSnapshot s) {
        Float f = s == null ? null : raw(id, s);
        if (f == null) return "—";
        int d = decimals(id);
        return d == 0 ? String.valueOf(Math.round(f)) : String.format(Locale.US, "%." + d + "f", f).replace('.', ',');
    }
}
