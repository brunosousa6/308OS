package br.os308.shell.vehicle;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import br.os308.shell.core.KeyValueStore;

/**
 * Histórico de códigos de falha (DTC) lidos / pendentes / permanentes, persistido em preferências (local, nada é enviado).
 * Cada entrada: primeira e última leitura, tipo, código, origem e marca SIMULADO. Uma entrada por (tipo, código, origem,
 * simulado): releituras só atualizam "última leitura". Só leitura: nada aqui apaga códigos na ECU.
 * Persistência inválida (linhas corrompidas) é descartada linha a linha, sem exceção.
 */
public final class DtcHistory {
    public static final String KEY = "obd_dtc_history";
    public static final int MAX = 100;
    public static final String ORIGIN_ELM = "obd-elm";
    public static final String ORIGIN_PSA = "psa-ecu";

    public enum Kind {
        STORED("03", "lido"), PENDING("07", "pendente"), PERMANENT("0A", "permanente");
        public final String tag, label;
        Kind(String tag, String label) { this.tag = tag; this.label = label; }
        static Kind of(String tag) {
            for (Kind k : values()) if (k.tag.equals(tag)) return k;
            return null;
        }
    }

    public static final class Entry {
        public final long firstMs, lastMs;
        public final Kind kind;
        public final String code, origin;
        public final boolean simulated;

        Entry(long firstMs, long lastMs, Kind kind, String code, String origin, boolean simulated) {
            this.firstMs = firstMs;
            this.lastMs = lastMs;
            this.kind = kind;
            this.code = code;
            this.origin = origin;
            this.simulated = simulated;
        }

        boolean same(Kind k, String c, String o, boolean sim) { return kind == k && code.equals(c) && origin.equals(o) && simulated == sim; }
    }

    private DtcHistory() {}

    private static final Object LOCK = new Object();

    /** Entradas, da leitura mais recente para a mais antiga. */
    public static List<Entry> load(KeyValueStore kv) {
        synchronized (LOCK) { return parse(kv.getString(KEY, "")); }
    }

    /** Registra os códigos lidos agora (lista vazia não grava nada). Origem inválida vira "desconhecida". */
    public static void record(KeyValueStore.Writable kv, Kind kind, List<String> codes, long nowMs, String origin, boolean simulated) {
        if (codes == null || codes.isEmpty() || kind == null || nowMs <= 0) return;
        String o = origin != null && origin.matches("[a-z0-9-]{1,16}") ? origin : "desconhecida";
        synchronized (LOCK) {
            List<Entry> list = parse(kv.getString(KEY, ""));
            for (String c : codes) {
                if (c == null || !c.matches("[PCBU][0-3][0-9A-F]{3}")) continue;
                int idx = -1;
                for (int i = 0; i < list.size(); i++) if (list.get(i).same(kind, c, o, simulated)) { idx = i; break; }
                if (idx >= 0) {
                    Entry e = list.get(idx);
                    list.set(idx, new Entry(e.firstMs, Math.max(e.lastMs, nowMs), kind, c, o, simulated));
                } else {
                    list.add(new Entry(nowMs, nowMs, kind, c, o, simulated));
                }
            }
            sort(list);
            while (list.size() > MAX) list.remove(list.size() - 1);
            kv.putString(KEY, serialize(list));
        }
    }

    public static void clear(KeyValueStore.Writable kv) {
        synchronized (LOCK) { kv.putString(KEY, ""); }   // só o histórico local do app; a ECU nunca é tocada
    }

    private static void sort(List<Entry> l) {
        Collections.sort(l, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) { return a.lastMs == b.lastMs ? 0 : a.lastMs < b.lastMs ? 1 : -1; }
        });
    }

    static String serialize(List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list)
            sb.append(e.firstMs).append('|').append(e.lastMs).append('|').append(e.kind.tag).append('|').append(e.code)
              .append('|').append(e.origin).append('|').append(e.simulated ? 1 : 0).append('\n');
        return sb.toString();
    }

    static List<Entry> parse(String s) {
        List<Entry> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String ln : s.split("\n")) {
            String[] f = ln.split("\\|", -1);
            if (f.length != 6) continue;
            try {
                long first = Long.parseLong(f[0]), last = Long.parseLong(f[1]);
                Kind k = Kind.of(f[2]);
                if (k == null || first <= 0 || last < first) continue;
                if (!f[3].matches("[PCBU][0-3][0-9A-F]{3}") || !f[4].matches("[a-z0-9-]{1,16}")) continue;
                if (!f[5].equals("0") && !f[5].equals("1")) continue;
                out.add(new Entry(first, last, k, f[3], f[4], f[5].equals("1")));
            } catch (NumberFormatException ex) {
                // linha corrompida: descartada
            }
            if (out.size() >= MAX) break;
        }
        sort(out);
        return out;
    }

    /** Linha de tela: "P0300 · lido · obd-elm · 2026-12-04 10:20 (1ª 2026-12-03 08:00)". SIMULADO sempre aparece. */
    public static String describe(Entry e) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        String when = f.format(new Date(e.lastMs));
        String first = e.firstMs == e.lastMs ? "" : " (1ª " + f.format(new Date(e.firstMs)) + ")";
        return e.code + " · " + e.kind.label + " · " + e.origin + " · " + when + first + (e.simulated ? " · SIMULADO" : "");
    }
}
