package br.os308.shell.vehicle;

import java.util.Set;

/** Texto honesto sobre sinais sem dado atual (desatualizado / indisponível na fonte / sem dados). Vazio = tudo atual. */
public final class DataHealth {
    private DataHealth() {}

    static String label(String id) {
        switch (id) {
            case "speed_kmh": return "velocidade";
            case "rpm": return "rpm";
            case "coolant_temp_c": return "temp. motor";
            case "intake_temp_c": return "temp. ar";
            case "outside_temp_c": return "temp. externa";
            case "fuel_level_pct": return "combustível";
            case "instant_consumption_l100": return "consumo";
            case "odometer_km": return "hodômetro";
            case "reverse": return "ré";
            case "acc_on": return "ACC";
            case "battery_v": return "tensão";
            case "parking_brake": return "freio de mão";
            default: return id.startsWith("doors.") ? "portas" : id.startsWith("lights.") ? "luzes" : id;
        }
    }

    private static void add(StringBuilder b, String head, Set<String> ids) {
        if (ids.isEmpty()) return;
        if (b.length() > 0) b.append("\n");
        b.append(head).append(": ");
        java.util.LinkedHashSet<String> labels = new java.util.LinkedHashSet<>();
        for (String id : ids) labels.add(label(id));
        int n = 0;
        for (String l : labels) {
            if (n == 5) { b.append(" +").append(labels.size() - 5); break; }
            if (n++ > 0) b.append(", ");
            b.append(l);
        }
    }

    /** Qualidade de UM sinal para o Diagnóstico: "válido", "desatualizado", "indisponível" ou "sem dado". Nunca inventa. */
    public static String qualityOf(VehicleSnapshot s, String id, boolean hasValue) {
        if (s.noData.contains(VehicleSnapshot.ALL_SIGNALS) || s.noData.contains(id)) return "sem dado";
        if (s.stale.contains(id)) return "desatualizado";
        if (s.unavailable.contains(id)) return "indisponível";
        return hasValue ? "válido" : "sem dado";
    }

    public static String describe(VehicleSnapshot s) {
        if (s.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return "SEM DADOS do veículo: a fonte (" + s.source + ") não respondeu.";
        StringBuilder b = new StringBuilder();
        add(b, "DESATUALIZADO (sem atualização no prazo)", s.stale);
        add(b, "INDISPONÍVEL na fonte", s.unavailable);
        add(b, "SEM DADOS", s.noData);
        return b.toString();
    }
}
