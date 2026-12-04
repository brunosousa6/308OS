package br.os308.shell.vehicle;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;

/**
 * Leitor EXPERIMENTAL e SOMENTE LEITURA da ECU de motor ME749_EC5 (PSA), restrito ao que
 * {@code vehicle/psa/me749_ec5_diag.json} descreve como leitura (subconjunto em
 * {@code assets/vehicle/psa/me749_ec5_read.txt}; PSA-RE por prototux e colaboradores, Apache-2.0): serviço 0x17
 * (ler DTC) e 0x21 (ler dado por LID, só os LIDs listados). Qualquer outro serviço (reset 0x11, apagar 0x14, segurança
 * 0x27, I/O 0x30, rotinas 0x31, download 0x34, escrita...) é recusado ANTES de qualquer E/S ({@link ObdException.Blocked}).
 *
 * <p>Estado (não verificado): o PSA-RE descreve a ECU em CAN-TP 0x6A8/0x688, mas o 308 OS NÃO tem enlace validado para
 * ela (o ELM327 da guarda atual não faz endereçamento de cabeçalho; a central NWD não repassa estes quadros). Por isso
 * o {@link Link} é uma interface sem implementação de campo: só testes (fixtures SINTÉTICAS) a usam. O que não está no
 * catálogo aparece como "não documentado"; nada é inventado (ex.: o grupo do 0x17 é parâmetro do chamador).
 */
public final class PsaDiagnosticProvider {
    public static final long GAP_MS = 200;          // entre quaisquer dois pedidos
    public static final long LID_PERIOD_MS = 1000;   // mesmo LID
    public static final long DTC_PERIOD_MS = 5000;   // leitura de DTC
    public static final long TIMEOUT_MS = 1500;
    public static final String NOT_DOCUMENTED = "não documentado";

    /** Enlace com a ECU: devolve a resposta já remontada (bytes do serviço) ou null/vazio = NO DATA; timeout lança. */
    public interface Link {
        int[] request(int[] req, long timeoutMs) throws ObdException.Timeout;
        boolean isSimulated();
    }

    /** Catálogo de leitura (LIDs e nomes de DTC) extraído do JSON. */
    public static final class Catalog {
        public static final class Lid {
            public final int id, length;
            public final String name, kind;
            Lid(int id, String name, String kind, int length) { this.id = id; this.name = name; this.kind = kind; this.length = length; }
        }

        final Map<Integer, Lid> lids = new LinkedHashMap<>();
        final Map<String, String> dtcNames = new HashMap<>();
        final List<Integer> services = new ArrayList<>();

        public static Catalog parse(InputStream in) throws IOException {
            Catalog c = new Catalog();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String ln;
            while ((ln = r.readLine()) != null) {
                if (ln.isEmpty() || ln.startsWith("#")) continue;
                String[] f = ln.split("\\|", -1);
                try {
                    if (f[0].equals("SVC") && f.length == 3) {
                        int sid = Integer.decode(f[1]);
                        if (sid == 0x17 || sid == 0x21) c.services.add(sid);      // só os de leitura que este leitor implementa
                    } else if (f[0].equals("LID") && f.length == 5) {
                        int id = Integer.decode(f[1]);
                        int len = Integer.parseInt(f[4]);
                        if (id >= 0 && id <= 0xFF && len > 0) c.lids.put(id, new Lid(id, f[2], f[3], len));
                    } else if (f[0].equals("DTC") && f.length == 3 && f[1].matches("[PCBU][0-3][0-9A-F]{3}")) {
                        c.dtcNames.put(f[1], f[2]);
                    }
                } catch (NumberFormatException ex) {
                    // linha inválida: ignorada (não inventa valores)
                }
            }
            return c;
        }

        public boolean hasService(int sid) { return services.contains(sid); }
        public Lid lid(int id) { return lids.get(id); }
        public int lidCount() { return lids.size(); }
        public String dtcName(String code) { String n = dtcNames.get(code); return n != null ? n : NOT_DOCUMENTED; }
    }

    private final Catalog catalog;
    private final Link link;
    private final KeyValueStore.Writable store;
    private final Map<String, Long> lastAt = new HashMap<>();
    private long lastAnyMs = Long.MIN_VALUE / 2;

    public PsaDiagnosticProvider(Catalog catalog, Link link, KeyValueStore.Writable store) {
        this.catalog = catalog;
        this.link = link;
        this.store = store;
    }

    public Catalog catalog() { return catalog; }

    /** Guarda: só 0x17 (3 bytes) e 0x21 (2 bytes) de LID do catálogo, e só se o catálogo os declara de leitura. */
    public ObdException.Blocked blockReason(int[] req) {
        if (req == null || req.length == 0) return new ObdException.Blocked("pedido vazio");
        for (int b : req) if (b < 0 || b > 0xFF) return new ObdException.Blocked("byte fora de faixa");
        if (req[0] == 0x17 && req.length == 3 && catalog.hasService(0x17)) return null;
        if (req[0] == 0x21 && req.length == 2 && catalog.hasService(0x21) && catalog.lid(req[1]) != null) return null;
        return new ObdException.Blocked(String.format(Locale.ROOT, "serviço/LID fora do subconjunto de leitura do PSA-RE: %s", DiagResult.hex(req, 0, req.length)));
    }

    /** Lê um LID listado (resposta 61 LID dados...). Dados em hex BRUTO (decodificação por bits não implementada). */
    public DiagResult readLid(int lid, long nowMs) {
        int[] req = {0x21, lid};
        ObdException.Blocked b = blockReason(req);
        if (b != null) throw b;
        Catalog.Lid l = catalog.lid(lid);
        DiagResult rl = rate("21" + lid, LID_PERIOD_MS, nowMs);
        if (rl != null) return rl;
        int[] r = exchange(req);
        if (r == null) return DiagResult.of(DiagResult.Status.NO_DATA, "NO DATA");
        DiagResult neg = negative(r, 0x21);
        if (neg != null) return neg;
        if (r.length < 2 || r[0] != 0x61 || r[1] != lid) return DiagResult.of(DiagResult.Status.MALFORMED, "resposta não é 61 " + String.format(Locale.ROOT, "%02X", lid));
        if (r.length - 2 < l.length) return DiagResult.of(DiagResult.Status.MALFORMED, "dados curtos: " + (r.length - 2) + " de " + l.length + " bytes");
        return DiagResult.ok(String.format(Locale.ROOT, "LID 0x%02X %s (%s)", lid, l.name, l.kind), null, DiagResult.hex(r, 2, r.length));
    }

    /**
     * Lê DTC (serviço 0x17, resposta 57 COUNT [HI LO STATUS]...). O grupo (GROUP_HI/LO) NÃO está especificado no JSON:
     * vem do chamador. O byte de status fica em hex (significado: não documentado). Registra no histórico (origem psa-ecu).
     */
    public DiagResult readDtcs(int groupHi, int groupLo, long nowMs) {
        int[] req = {0x17, groupHi, groupLo};
        ObdException.Blocked b = blockReason(req);
        if (b != null) throw b;
        DiagResult rl = rate("17", DTC_PERIOD_MS, nowMs);
        if (rl != null) return rl;
        int[] r = exchange(req);
        if (r == null) return DiagResult.of(DiagResult.Status.NO_DATA, "NO DATA");
        DiagResult neg = negative(r, 0x17);
        if (neg != null) return neg;
        if (r.length < 2 || r[0] != 0x57) return DiagResult.of(DiagResult.Status.MALFORMED, "resposta não é 57");
        int count = r[1];
        if (r.length < 2 + 3 * count) return DiagResult.of(DiagResult.Status.MALFORMED, "contagem " + count + " maior que os dados (" + r.length + " bytes)");
        List<String> codes = new ArrayList<>();
        StringBuilder txt = new StringBuilder();
        for (int i = 0; i < count; i++) {
            int p = 2 + 3 * i;
            String c = Obd2Decoder.dtc(r[p], r[p + 1]);
            if (!codes.contains(c)) codes.add(c);
            txt.append(txt.length() == 0 ? "" : "; ").append(c).append(" ").append(catalog.dtcName(c))
               .append(String.format(Locale.ROOT, " [status %02X: %s]", r[p + 2], NOT_DOCUMENTED));
        }
        if (store != null) DtcHistory.record(store, DtcHistory.Kind.STORED, codes, nowMs, DtcHistory.ORIGIN_PSA, link.isSimulated());
        return DiagResult.ok(count == 0 ? "nenhum" : txt.toString(), codes, null);
    }

    private DiagResult rate(String key, long periodMs, long nowMs) {
        Long at = lastAt.get(key);
        if ((at != null && nowMs - at < periodMs && nowMs >= at) || (nowMs - lastAnyMs < GAP_MS && nowMs >= lastAnyMs))
            return DiagResult.of(DiagResult.Status.RATE_LIMITED, "limite de frequência (não inundar o barramento)");
        lastAt.put(key, nowMs);
        lastAnyMs = nowMs;
        return null;
    }

    /** Envia; null = NO DATA; timeout vira exceção tratada por quem chama via {@link #safe}. */
    private int[] exchange(int[] req) {
        int[] r = link.request(req, TIMEOUT_MS);
        return r == null || r.length == 0 ? null : r;
    }

    private static DiagResult negative(int[] r, int sid) {
        if (r[0] != 0x7F) return null;
        if (r.length < 3 || r[1] != sid) return DiagResult.of(DiagResult.Status.MALFORMED, "resposta negativa truncada ou de outro serviço");
        return DiagResult.nrc(r[2]);
    }

    /** Variante que converte timeout em resultado (a leitura pública pode lançar Timeout; a UI usa esta). */
    public DiagResult safeReadLid(int lid, long nowMs) {
        try { return readLid(lid, nowMs); } catch (ObdException.Timeout ex) { return DiagResult.of(DiagResult.Status.TIMEOUT, ex.getMessage()); }
    }

    public DiagResult safeReadDtcs(int groupHi, int groupLo, long nowMs) {
        try { return readDtcs(groupHi, groupLo, nowMs); } catch (ObdException.Timeout ex) { return DiagResult.of(DiagResult.Status.TIMEOUT, ex.getMessage()); }
    }
}
