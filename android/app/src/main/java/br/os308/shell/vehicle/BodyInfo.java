package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.vehicle.VehicleBodyState.Light;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.OnOff;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/**
 * Estado consolidado da carroceria para a aba Veículo: só o que o provider JÁ publica (portas individuais, porta-malas,
 * capô, faróis, lanternas, setas, ré, freio de mão), cada item com valor e CONFIANÇA ("confirmado", "provável",
 * "não verificado", "indisponível"). O resto fica "indisponível" (luz de freio) — nada é inferido. Desconhecido nunca vira
 * "fechada" nem "apagada". Lógica pura.
 */
public final class BodyInfo {
    private BodyInfo() { }

    public enum Tone { OK, WARN, NONE }

    public static final class Row {
        public final String label, value, note;
        public final Tone tone;

        Row(String label, String value, String note, Tone tone) {
            this.label = label;
            this.value = value;
            this.note = note;
            this.tone = tone;
        }
    }

    private static boolean nwd(VehicleSnapshot s) { return s.source != null && s.source.startsWith("nwd_can"); }

    /** Estado de uma abertura: "ABERTA" / "fechada" / "desconhecida (motivo)" / "não monitorado". */
    public static String openingText(VehicleBodyState b, Opening o) {
        Status st = b.effective(o);
        if (st == Status.OPEN) return "ABERTA";
        if (st == Status.CLOSED) return "fechada";
        VehicleBodyState.Quality q = b.quality(o);
        if (o == Opening.HOOD && q == VehicleBodyState.Quality.UNAVAILABLE) return "não monitorado";
        return q == VehicleBodyState.Quality.STALE ? "desconhecida (desatualizado)"
                : q == VehicleBodyState.Quality.UNAVAILABLE ? "desconhecida (indisponível)" : "desconhecida (sem dado)";
    }

    private static String openingNote(VehicleSnapshot s, Opening o) {
        if (o == Opening.HOOD) return "a caixa da central não fornece o capô: indisponível";
        if (!nwd(s)) return "";
        return o == Opening.FRONT_LEFT || o == Opening.FRONT_RIGHT ? "confirmado em log (DoorInfo)"
                : "provável, não verificado (config. de inversão/blindagem)";
    }

    private static String onOff(OnOff v, String on, String off) { return v == OnOff.ON ? on : v == OnOff.OFF ? off : "desconhecido"; }

    private static Tone toneOf(OnOff v) { return v == OnOff.ON ? Tone.OK : v == OnOff.OFF ? Tone.OK : Tone.NONE; }

    /** Linhas de luzes, ré e freio (as aberturas vêm de {@link #openingText}). */
    public static List<Row> lightRows(VehicleSnapshot s, VehicleBodyState b) {
        List<Row> r = new ArrayList<>();
        boolean n = nwd(s);
        OnOff ill = s.lights.illumination == null ? OnOff.UNKNOWN : s.lights.illumination ? OnOff.ON : OnOff.OFF;
        r.add(new Row("Lanternas (iluminação)", onOff(ill, "ligadas", "apagadas"), n ? "confirmado (sinal ILL)" : "origem " + s.source, toneOf(ill)));
        OnOff head = b.light(Light.HEADLIGHTS);
        r.add(new Row("Faróis", onOff(head, "ligados", "apagados"), n ? "provável: segue o ILL, não distingue baixo/alto" : "origem " + s.source, toneOf(head)));
        r.add(new Row("Seta esquerda", onOff(b.light(Light.TURN_LEFT), "ligada", "apagada"),
                n ? "CarInfo, não verificado em campo" : "origem " + s.source, toneOf(b.light(Light.TURN_LEFT))));
        r.add(new Row("Seta direita", onOff(b.light(Light.TURN_RIGHT), "ligada", "apagada"),
                n ? "CarInfo, não verificado em campo" : "origem " + s.source, toneOf(b.light(Light.TURN_RIGHT))));
        r.add(new Row("Ré", s.reverse == null ? "desconhecida" : s.reverse ? "engatada" : "inativa",
                n ? "confirmado (broadcast da NWD)" : "origem " + s.source, s.reverse == null ? Tone.NONE : Tone.OK));
        r.add(new Row("Luz de freio", "indisponível", "a central não publica este sinal", Tone.NONE));
        if (s.parkingBrake == null) {
            r.add(new Row("Freio de mão", "indisponível", "não confiável: bit lido como 0 com o freio puxado (2026-12-01); não é publicado", Tone.NONE));
        } else {
            r.add(new Row("Freio de mão", s.parkingBrake ? "acionado" : "solto", "NÃO CONFIÁVEL na central; origem " + s.source, Tone.NONE));
        }
        OnOff notice = b.doorNotice();
        r.add(new Row("Aviso de portas da NWD", onOff(notice, "ativo (alguma abertura mudou; qual: n/d)", "sem aviso"),
                "auxiliar: sem aviso NÃO significa tudo fechado", Tone.NONE));
        return r;
    }

    /** Linha de uma abertura para a lista consolidada. */
    public static Row openingRow(VehicleSnapshot s, VehicleBodyState b, Opening o) {
        Status st = b.effective(o);
        return new Row(o.label, openingText(b, o), openingNote(s, o), st == Status.OPEN ? Tone.WARN : st == Status.CLOSED ? Tone.OK : Tone.NONE);
    }

    /** Texto das luzes/ré para o painel compacto (uma linha por item com confiança). */
    public static String lightsText(VehicleSnapshot s, VehicleBodyState b) {
        StringBuilder sb = new StringBuilder();
        for (Row r : lightRows(s, b)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(r.label).append(": ").append(r.value);
        }
        return sb.toString();
    }
}
