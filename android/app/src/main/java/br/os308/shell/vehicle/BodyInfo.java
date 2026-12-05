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

    // ------------------------------------------------------------------ itens de carroceria com estado triplo

    /** Estado triplo: SIM (aberta/ligada/engatada), NAO (fechada/apagada/inativa), DESCONHECIDO (nunca vira "fechada"). */
    public enum Tri { SIM, NAO, DESCONHECIDO }

    /**
     * Um item de carroceria do CAN, com estado triplo, ORIGEM e IDADE. Valores numéricos (odômetro, temperatura externa) usam
     * {@link #valueText}; para eles {@code state} é SIM quando há valor e DESCONHECIDO quando não há.
     */
    public static final class Item {
        public final String key, label, valueText, origin, confidence, reason;
        public final Tri state;
        /** Idade da evidência (ms, monotônica); -1 = desconhecida. */
        public final long ageMs;
        /** Estado mantido enquanto a ligação com o serviço da NWD estiver viva (só chega na mudança). */
        public final boolean held;
        /** false = a fonte NÃO fornece este sinal (capô na caixa HiWorld): "não monitorado", nunca "?" nem "fechado". */
        public final boolean monitored;

        Item(String key, String label, Tri state, String valueText, String origin, long ageMs, boolean held, String confidence,
             String reason, boolean monitored) {
            this.key = key;
            this.label = label;
            this.state = state;
            this.valueText = valueText;
            this.origin = origin;
            this.ageMs = ageMs;
            this.held = held;
            this.confidence = confidence;
            this.reason = reason;
            this.monitored = monitored;
        }

        public boolean known() { return state != Tri.DESCONHECIDO; }

        /** "NWD CAN · DoorInfo (só na mudança) · há 12 s · mantido (ligação viva)"; vazio se desconhecido. */
        public String detail() {
            if (!known()) return reason;
            StringBuilder b = new StringBuilder(origin);
            if (ageMs >= 0) b.append(" · ").append(ageText(ageMs));
            if (held) b.append(" · mantido (ligação viva)");
            return b.toString();
        }
    }

    /** "há 5 s" / "há 3 min" / "há 2 h 5 min". */
    public static String ageText(long ageMs) {
        long sec = Math.max(0, ageMs) / 1000;
        if (sec < 60) return "há " + sec + " s";
        long min = sec / 60;
        return min < 60 ? "há " + min + " min" : "há " + (min / 60) + " h " + (min % 60) + " min";
    }

    private static final String C_LOG = "confirmado em log (DoorInfo)";
    private static final String C_PROB_DOOR = "provável, não verificado (inversão/blindagem pela config. do carro)";

    /**
     * Itens de carroceria do CAN a partir do snapshot do provider (portas dianteiras E/D, traseiras E/D, porta-malas, capô,
     * setas, iluminação/faróis, ré, ignição, odômetro, temperatura externa), cada um ABERTO/FECHADO/DESCONHECIDO (ou valor),
     * com origem e idade. Sinal ausente/stale/indisponível = DESCONHECIDO ("?"), nunca "fechado"/"apagado". Pura.
     */
    public static List<Item> items(VehicleSnapshot s) {
        List<Item> r = new ArrayList<>();
        VehicleSnapshot.Doors d = s.doors;
        door(r, s, Opening.FRONT_LEFT, "Porta do motorista", d.frontLeft, C_LOG);
        door(r, s, Opening.FRONT_RIGHT, "Porta do passageiro", d.frontRight, C_LOG);
        door(r, s, Opening.REAR_LEFT, "Porta traseira esquerda", d.rearLeft, C_PROB_DOOR);
        door(r, s, Opening.REAR_RIGHT, "Porta traseira direita", d.rearRight, C_PROB_DOOR);
        door(r, s, Opening.TRUNK, "Porta-malas", d.trunk, C_PROB_DOOR);
        if (s.unavailable.contains(Opening.HOOD.signalId) && d.hood == null) {
            r.add(new Item(Opening.HOOD.signalId, "Capô", Tri.DESCONHECIDO, "não monitorado", "", -1, false,
                    "a caixa da central não fornece o capô", "não monitorado: a caixa não fornece este sinal", false));
        } else {
            door(r, s, Opening.HOOD, "Capô", d.hood, "não verificado");
        }
        onOff(r, s, "lights.turn_left", "Seta esquerda", s.lights.turnLeft, "ligada", "apagada", "confirmado (matriz: piscas)");
        onOff(r, s, "lights.turn_right", "Seta direita", s.lights.turnRight, "ligada", "apagada", "confirmado (matriz: piscas)");
        onOff(r, s, "lights.illumination", "Iluminação / faróis (ILL)", s.lights.illumination, "ligada", "apagada",
                "ILL confirmado; faróis baixo/alto não distinguidos (provável)");
        onOff(r, s, "reverse", "Ré", s.reverse, "engatada", "inativa", "confirmado no código (broadcast); não validado no carro");
        onOff(r, s, "acc_on", "Ignição (ACC)", s.accOn, "ligada", "desligada", "provável (CarInfo mAccStatus)");
        value(r, s, "odometer_km", "Odômetro", s.odometerKm, " km", 0, "confirmado em campo (127192 km)");
        value(r, s, "outside_temp_c", "Temperatura externa", s.outsideTempC, " °C", 1, "confirmado em campo");
        return r;
    }

    private static String why(VehicleSnapshot s, String id) {
        if (s.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return "sem dados da fonte";
        if (s.stale.contains(id)) return "desatualizado: sem evidência atual";
        if (s.unavailable.contains(id)) return "indisponível na fonte";
        return "sem evidência ainda";
    }

    private static String originOf(VehicleSnapshot s, String id) {
        VehicleSnapshot.Evidence e = s.evidence.get(id);
        if (e != null) return e.origin;
        return (s.simulated ? "SIMULADO · " : "") + "fonte " + s.source;
    }

    private static long ageOf(VehicleSnapshot s, String id) {
        VehicleSnapshot.Evidence e = s.evidence.get(id);
        return e == null ? -1 : e.ageMs;
    }

    private static boolean heldOf(VehicleSnapshot s, String id) {
        VehicleSnapshot.Evidence e = s.evidence.get(id);
        return e != null && e.held;
    }

    private static boolean usable(VehicleSnapshot s, String id) {
        return !s.noData.contains(VehicleSnapshot.ALL_SIGNALS) && !s.noData.contains(id) && !s.stale.contains(id)
                && !s.unavailable.contains(id);
    }

    private static void door(List<Item> r, VehicleSnapshot s, Opening o, String label, Boolean v, String conf) {
        String id = o.signalId;
        if (v == null || !usable(s, id)) {
            r.add(new Item(id, label, Tri.DESCONHECIDO, "?", "", -1, false, conf, why(s, id), true));
        } else {
            r.add(new Item(id, label, v ? Tri.SIM : Tri.NAO, v ? "ABERTA" : "fechada", originOf(s, id), ageOf(s, id),
                    heldOf(s, id), conf, "", true));
        }
    }

    private static void onOff(List<Item> r, VehicleSnapshot s, String id, String label, Boolean v, String on, String off, String conf) {
        if (v == null || !usable(s, id)) {
            r.add(new Item(id, label, Tri.DESCONHECIDO, "?", "", -1, false, conf, why(s, id), true));
        } else {
            r.add(new Item(id, label, v ? Tri.SIM : Tri.NAO, v ? on : off, originOf(s, id), ageOf(s, id), heldOf(s, id), conf, "", true));
        }
    }

    private static void value(List<Item> r, VehicleSnapshot s, String id, String label, Float v, String unit, int decimals, String conf) {
        if (v == null || !usable(s, id)) {
            r.add(new Item(id, label, Tri.DESCONHECIDO, "?", "", -1, false, conf, why(s, id), true));
        } else {
            r.add(new Item(id, label, Tri.SIM, String.format(java.util.Locale.US, "%." + decimals + "f", v).replace('.', ',') + unit,
                    originOf(s, id), ageOf(s, id), false, conf, "", true));
        }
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
