package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Linhas da tela "Motor (OBD-II)" a partir do snapshot (puro). Valor null = "—" (nunca inventado). Faixas de alerta
 * simples e conservadoras, só para colorir (não diagnosticam): temperatura alta, tensão baixa/alta, correção de
 * combustível fora de ±10 %.
 */
public final class ObdMetrics {
    private ObdMetrics() { }

    public enum Tone { NORMAL, WARN, NONE }

    public static final class Row {
        public final String label, value, unit;
        public final Tone tone;

        Row(String label, String value, String unit, Tone tone) {
            this.label = label;
            this.value = value;
            this.unit = unit;
            this.tone = tone;
        }
    }

    static String fmt(Float v, int dec) {
        if (v == null) return "—";
        if (dec == 0) return String.valueOf(Math.round(v));
        return String.format(Locale.US, "%." + dec + "f", v).replace('.', ',');
    }

    private static Row row(String label, Float v, int dec, String unit, boolean warn) {
        return new Row(label, fmt(v, dec), unit, v == null ? Tone.NONE : warn ? Tone.WARN : Tone.NORMAL);
    }

    /** "1 h 05 min" / "12 min" / "—". */
    public static String duration(Float seconds) {
        if (seconds == null) return "—";
        int s = Math.round(seconds), h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? String.format(Locale.ROOT, "%d h %02d min", h, m) : m + " min";
    }

    public static List<Row> rows(VehicleSnapshot s) {
        List<Row> r = new ArrayList<>();
        r.add(row("Rotação", s.rpm, 0, "rpm", s.rpm != null && s.rpm > 6000));
        r.add(row("Carga do motor", s.engineLoadPct, 0, "%", false));
        r.add(row("Temp. do motor", s.coolantTempC, 0, "°C", s.coolantTempC != null && s.coolantTempC >= 110));
        r.add(row("Temp. do óleo", s.oilTempC, 0, "°C", s.oilTempC != null && s.oilTempC >= 130));
        r.add(row("Temp. de admissão", s.intakeTempC, 0, "°C", false));
        r.add(row("Pressão no coletor", s.mapKpa, 0, "kPa", false));
        r.add(row("Fluxo de ar (MAF)", s.mafGs, 1, "g/s", false));
        r.add(row("Borboleta", s.throttlePct, 0, "%", false));
        r.add(row("Avanço de ignição", s.timingAdvanceDeg, 1, "°", false));
        r.add(row("Correção curta", s.fuelTrimShortPct, 1, "%", s.fuelTrimShortPct != null && Math.abs(s.fuelTrimShortPct) > 10));
        r.add(row("Correção longa", s.fuelTrimLongPct, 1, "%", s.fuelTrimLongPct != null && Math.abs(s.fuelTrimLongPct) > 10));
        r.add(row("Etanol no tanque", s.ethanolPct, 0, "%", false));
        r.add(row("Bateria", s.batteryV, 1, "V", s.batteryV != null && (s.batteryV < 12.0f || s.batteryV > 15.0f)));
        r.add(row("Nível de combustível", s.fuelLevelPct, 0, "%", s.fuelLevelPct != null && s.fuelLevelPct < 10));
        r.add(row("Pressão atmosférica", s.baroKpa, 0, "kPa", false));
        r.add(new Row("Motor ligado há", duration(s.engineRuntimeS), "", s.engineRuntimeS == null ? Tone.NONE : Tone.NORMAL));
        r.add(row("Km com luz de injeção", s.milDistanceKm, 0, "km", s.milDistanceKm != null && s.milDistanceKm > 0));
        r.add(row("Km desde limpar códigos", s.clearDistanceKm, 0, "km", false));
        r.add(row("Temp. externa", s.outsideTempC, 0, "°C", false));   // PID 0x46 (19ª linha; as 18 primeiras não mudam de lugar)
        return r;
    }

    /** Resumo da luz de injeção e dos códigos. */
    public static String milText(VehicleSnapshot s) {
        if (s.milOn == null) return "Luz de injeção: sem leitura";
        String base = s.milOn ? "Luz de injeção ACESA" : "Luz de injeção apagada";
        if (s.dtcCount != null) base += " · " + s.dtcCount + (s.dtcCount == 1 ? " código" : " códigos");
        return base;
    }
}
