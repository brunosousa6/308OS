package br.os308.shell.keys;

import java.util.ArrayList;
import java.util.List;

/**
 * Exportação JSON Lines (UTF-8, 1 objeto por linha) da captura do volante (P2-14 §5). PURA, sem android.*, sem rede, sem
 * escrita em disco (devolve o texto; quem chama grava em arquivo local do app). Linha 1 = cabeçalho com PROVENIÊNCIA; depois um
 * registro {@code key} por evento, em ordem de {@code seq}; efeitos nativos observados à mão vão em registros
 * {@code nativeEffect} SEPARADOS (só quando a proveniência é FIELD; replay/sintético/desconhecida nunca geram efeito).
 * {@code simulated} é false SOMENTE com proveniência FIELD declarada explicitamente; o padrão (UNKNOWN) é simulated=true.
 */
public final class KeyEventExport {
    private KeyEventExport() {}

    public enum Provenance { FIELD, SYNTHETIC, REPLAY, UNKNOWN }

    /** Efeito nativo observado manualmente pelo usuário (texto livre curto). */
    public static final class NativeEffect {
        public final long seqRef, atWallMs;
        public final String effect;

        public NativeEffect(long seqRef, String effect, long atWallMs) {
            this.seqRef = seqRef;
            this.effect = effect == null ? "" : (effect.length() > 120 ? effect.substring(0, 120) : effect);
            this.atWallMs = atWallMs;
        }
    }

    /** Sem proveniência declarada: UNKNOWN (simulated=true). */
    public static String export(KeyEventLog log, String appVersion, long wallMs, long monoMs) {
        return export(log, Provenance.UNKNOWN, appVersion, wallMs, monoMs, null);
    }

    public static String export(KeyEventLog log, Provenance prov, String appVersion, long wallMs, long monoMs,
                                List<NativeEffect> effects) {
        Provenance p = prov == null ? Provenance.UNKNOWN : prov;
        List<KeyEventLog.Record> recs = log.snapshot();
        long total = log.total(), dropped = log.rateDropped();
        long gaps = 0;
        for (int i = 1; i < recs.size(); i++) gaps += Math.max(0, recs.get(i).seq - recs.get(i - 1).seq - 1);
        List<NativeEffect> eff = new ArrayList<>();
        long effDropped = 0;
        if (effects != null) {
            for (NativeEffect e : effects) {
                if (e != null && p == Provenance.FIELD && hasSeq(recs, e.seqRef)) eff.add(e);
                else effDropped++;
            }
        }
        StringBuilder b = new StringBuilder(256 + recs.size() * 200);
        b.append("{\"kind\":\"header\",\"schema\":1,\"app\":").append(str(appVersion))
                .append(",\"exportedWallMs\":").append(wallMs).append(",\"exportedMonoMs\":").append(monoMs)
                .append(",\"provenance\":\"").append(p.name()).append("\",\"simulated\":").append(p != Provenance.FIELD)
                .append(",\"total\":").append(total).append(",\"retained\":").append(recs.size())
                .append(",\"overwritten\":").append(total - recs.size() - dropped)
                .append(",\"rateDropped\":").append(dropped).append(",\"seqGaps\":").append(gaps)
                .append(",\"nativeEffectsDropped\":").append(effDropped)
                .append(",\"capacity\":").append(KeyEventLog.CAPACITY).append(",\"maxPerSecond\":").append(KeyEventLog.MAX_PER_SECOND)
                .append(",\"params\":{\"repeatGapMs\":").append(KeyEventAdapter.REPEAT_GAP_MS)
                .append(",\"dupMs\":").append(KeyEventAdapter.DUP_MS).append(",\"longMs\":").append(KeyEventAdapter.LONG_MS)
                .append("}}\n");
        for (KeyEventLog.Record r : recs) {
            b.append("{\"kind\":\"key\",\"seq\":").append(r.seq).append(",\"monoMs\":").append(r.atMs)
                    .append(",\"action\":").append(str(r.action)).append(",\"code\":").append(str(r.codeText))
                    .append(",\"type\":").append(str(r.typeText)).append(",\"extras\":").append(extras(r.extras))
                    .append(",\"phase\":\"").append(r.phase.name()).append("\",\"sinceFirstMs\":").append(r.sinceFirstMs)
                    .append(",\"activeSource\":").append(str(r.activeSource)).append(",\"forwarded\":").append(str(r.forwarded))
                    .append(",\"provenance\":\"").append(p.name()).append("\"}\n");
        }
        for (NativeEffect e : eff) {
            b.append("{\"kind\":\"nativeEffect\",\"seqRef\":").append(e.seqRef).append(",\"observedBy\":\"MANUAL\",\"effect\":")
                    .append(str(e.effect)).append(",\"atWallMs\":").append(e.atWallMs).append("}\n");
        }
        return b.toString();
    }

    private static boolean hasSeq(List<KeyEventLog.Record> recs, long seq) {
        for (KeyEventLog.Record r : recs) if (r.seq == seq) return true;
        return false;
    }

    /**
     * Converte o resumo {@code k=Tipo:valor;k2=...} em lista tipada. Item malformado (sem '=' ou sem ':') não lança: vira tipo
     * "?" com o texto bruto como valor; "..." (truncamento) vira {"truncated":true}.
     */
    static String extras(String summary) {
        StringBuilder b = new StringBuilder("[");
        if (summary != null && !summary.isEmpty()) {
            boolean first = true;
            for (String item : summary.split(";", -1)) {
                if (item.isEmpty()) continue;
                if (!first) b.append(',');
                first = false;
                if (item.equals("...")) { b.append("{\"truncated\":true}"); continue; }
                int eq = item.indexOf('=');
                String key = eq < 0 ? "" : item.substring(0, eq), rest = eq < 0 ? item : item.substring(eq + 1);
                int colon = rest.indexOf(':');
                String type, value;
                if (rest.equals("null")) { type = "null"; value = null; }
                else if (eq < 0 || colon <= 0) { type = "?"; value = rest; }
                else { type = rest.substring(0, colon); value = rest.substring(colon + 1); }
                b.append("{\"key\":").append(str(key)).append(",\"type\":").append(str(type)).append(",\"value\":")
                        .append(value == null ? "null" : str(value)).append('}');
            }
        }
        return b.append(']').toString();
    }

    static String str(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
