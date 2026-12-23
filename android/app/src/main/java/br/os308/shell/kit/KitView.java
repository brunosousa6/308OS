package br.os308.shell.kit;

import java.util.Locale;
import java.util.Map;

/** Textos e ordem da tela "Kit do carro". Puro (sem android). Sem dado vira traço, nunca zero, "ok" ou "livre". */
public final class KitView {
    public static final String OFF = "Kit do carro desligado em Ajustes";
    public static final String NO_NODE = "nenhum módulo no ar";
    public static final String NONE = "—";
    public static final String[] NODES = {"can", "radar_t", "radar_f", "ar"};
    private static final Locale PT = new Locale("pt", "BR");

    public static final String[] GROUPS = {"Movimento", "Tanque e bordo", "Portas", "Freios", "Motor", "Pneus", "Ré", "Ar"};

    private KitView() { }

    public static int group(KitSignal s) {
        switch (s) {
            case KMH: case RPM: case RE: return 0;
            case PORTA_DE: case PORTA_DD: case PORTA_TE: case PORTA_TD: case MALA: return 2;
            case FREIO_MAO: case ABS_FALHA: case RODA_TE: case RODA_TD: case FLUIDO: case PASTILHA: return 3;
            case AGUA: case OLEO: case AR: return 4;
            case RE_1: case RE_2: case RE_3: case RE_4: return 6;
            case CABINE_C: case CABINE_UR: case SAIDA_1: case SAIDA_2: return 7;
            default: return s.net == KitSignal.Net.K ? 4 : 1;
        }
    }

    public static String nodeName(String node) {
        if ("can".equals(node)) return "Leitor CAN";
        if ("radar_t".equals(node)) return "Radar traseiro";
        if ("radar_f".equals(node)) return "Radar dianteiro";
        return "Módulo do ar";
    }

    public static String header(boolean enabled, int online) {
        if (!enabled) return OFF;
        return online == 0 ? NO_NODE : online == 1 ? "1 módulo no ar" : online + " módulos no ar";
    }

    /** Linha do módulo. Calado: só diz que está mudo; estado das redes antigo não aparece. */
    public static String nodeLine(String node, boolean online, String firmware, long lost, long restarts, Map<String, String> status) {
        if (!online) return nodeName(node) + ": mudo, fora do ar";
        StringBuilder b = new StringBuilder(nodeName(node)).append(": no ar · versão ")
                .append(firmware == null || firmware.isEmpty() ? NONE : firmware)
                .append(" · perdidos ").append(lost).append(" · religou ").append(restarts).append('x');
        if (status != null) {
            net(b, "Rede do conforto", status.get("a_kbps"));
            net(b, "Rede do conector", status.get("b_kbps"));
            String k = status.get("k");
            if (k != null) b.append("\nLinha K: ").append(k);
        }
        return b.toString();
    }

    private static void net(StringBuilder b, String name, String kbps) {
        if (kbps == null) return;
        double v;
        try { v = Double.parseDouble(kbps); } catch (NumberFormatException e) { return; }
        b.append('\n').append(name).append(v > 0 ? ": ouvindo a " + Math.round(v) + " kbps" : ": muda");
    }

    public static String offer(String node, String id) { return nodeName(node) + " " + id + ". É o seu?"; }

    /** Trocar módulo já autorizado pede segundo toque. */
    public static boolean needsConfirm(String allowedId, String offeredId) { return allowedId != null && !allowedId.equals(offeredId); }

    public static String value(KitSignal s, Double v) {
        if (v == null) return NONE;
        if (s.bool()) return v != 0 ? "sim" : "não";
        return number(v) + " " + s.unit;
    }

    private static String number(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(PT, "%.1f", v);
    }

    /** Valor do kit; simulado sai marcado. */
    public static String kitText(KitSignal s, Double v, boolean simulated) {
        return "kit: " + value(s, v) + (v != null && simulated ? " (SIMULADO)" : "");
    }

    public static String todayText(KitSignal s, Double v, boolean simulated) {
        return "hoje: " + value(s, v) + (v != null && simulated ? " (SIMULADO)" : "");
    }

    public static String verdict(KitSignal s, KitCompare.Verdict v, int pairs, int toggles, double p90) {
        switch (v) {
            case COLLECTING:
                return s.bool() ? "comparando " + Math.min(toggles, KitCompare.MIN_TOGGLES) + " de " + KitCompare.MIN_TOGGLES + " trocas"
                        : "comparando " + Math.min(pairs, KitCompare.MIN_PAIRS) + " de " + KitCompare.MIN_PAIRS;
            case MATCH:
                return s.bool() || p90 < 0 ? "confere" : "confere, erro até " + String.format(PT, "%.1f", p90) + " " + s.unit;
            case DIVERGES: return "não bate";
            default: return "sem com o que comparar";
        }
    }
}
