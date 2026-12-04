package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.DiagResult;
import br.os308.shell.vehicle.DtcHistory;
import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.ExtendedDiag;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;
import br.os308.shell.vehicle.PsaDiagnosticProvider;

/**
 * Diagnóstico OBD ampliado (EXPERIMENTAL) e leitor PSA ME749_EC5. TODAS as respostas abaixo são SINTÉTICAS (fixtures
 * escritas à mão a partir do formato SAE J1979 / do catálogo PSA-RE); não são capturas do carro. Nada aqui escreve na ECU.
 */
public class ObdExtendedDiagTest {
    // ------------------------------------------------------------------ apoio
    static final class MapStore implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { Object o = m.get(k); return o instanceof String ? (String) o : d; }
        @Override public int getInt(String k, int d) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : d; }
        @Override public boolean getBool(String k, boolean d) { Object o = m.get(k); return o instanceof Boolean ? (Boolean) o : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    /** ELM falso (não simulado): responde por comando; desconhecido = NO DATA; TIMEOUT = nada chega. */
    static final class Elm extends ElmTransport {
        static final String TIMEOUT = "__TIMEOUT__";
        final Map<String, String> answers = new HashMap<>();
        final List<String> sent = new ArrayList<>();
        private final Deque<byte[]> out = new ArrayDeque<>();
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "fake"; }
        @Override public void open() { }
        @Override public void close() { }
        @Override protected void writeRaw(byte[] data) {
            String cmd = new String(data, StandardCharsets.US_ASCII).trim();
            sent.add(cmd);
            String a = cmd.equals("ATZ") ? "ELM327 v1.5" : cmd.equals("ATDPN") ? answers.getOrDefault(cmd, "A6")
                    : cmd.startsWith("AT") ? "OK" : answers.getOrDefault(cmd, "NO DATA");
            if (!TIMEOUT.equals(a)) out.add((a + "\r\r>").getBytes(StandardCharsets.US_ASCII));
        }
        @Override protected byte[] readRaw(long timeoutMs) { return out.isEmpty() ? new byte[0] : out.poll(); }
    }

    private static Elm car() {
        Elm f = new Elm();
        f.answers.put("010C", "41 0C 0C 80");
        f.answers.put("010D", "41 0D 00");
        f.answers.put("0105", "41 05 82");
        f.answers.put("0100", "41 00 98 3B 80 03");
        f.answers.put("0120", "41 20 80 00 00 01");
        f.answers.put("0140", "41 40 00 00 40 00");
        f.answers.put("0101", "41 01 82 07 65 04");   // MIL, 2 códigos
        f.answers.put("010B", "41 0B 23");
        f.answers.put("0152", "41 52 FF");
        f.answers.put("011F", "41 1F 00 3C");
        f.answers.put("0121", "41 21 00 0A");
        f.answers.put("03", "43 02 01 33 03 00");
        // ampliado (SINTÉTICO)
        f.answers.put("0900", "49 00 50 40 00 00");   // PIDs 02, 04, 0A
        f.answers.put("0904", "49 04 01 43 41 4C 31 32 33 34 35 00 00 00 00 00 00 00 00");   // "CAL12345"
        f.answers.put("090A", "49 0A 01 45 43 55 2D 54 45 53 54 00 00 00 00 00 00 00 00 00 00 00");   // "ECU-TEST"
        f.answers.put("07", "47 02 03 00 01 71");     // P0300, P0171
        f.answers.put("0A", "4A 01 04 20");           // P0420
        return f;
    }

    private static final ExtendedDiag.Pause NOPAUSE = new ExtendedDiag.Pause() { @Override public void pause(long ms) { } };

    private static ElmSession session(Elm f) { return new ElmSession(f, 50, 0, 50); }

    private static void blocked(String c, boolean ext) {
        try { ObdGuard.check(c, ext); fail("deveria bloquear " + c + " ext=" + ext); } catch (ObdException.Blocked ok) { /* ok */ }
    }

    // ------------------------------------------------------------------ guarda
    @Test public void guardaDesligadaRecusaOsComandosAmpliados() {
        for (String c : ObdGuard.EXTENDED_LIST) { if (c.equals("ATDPN")) continue; /* ATDPN: comando do adaptador, permitido p/ reinit */ blocked(c, false); assertFalse(ObdGuard.ALLOWED.contains(c)); }
        try { ObdGuard.check("0900"); fail(); } catch (ObdException.Blocked ok) { /* ok */ }
        assertEquals(6, ObdGuard.EXTENDED_LIST.length);
    }

    @Test public void guardaLigadaLiberaSoLeituraAmpliada() {
        assertEquals("ATDPN", ObdGuard.check("AT DPN", true));
        for (String c : new String[] {"0900", "0904", "090A", "07", "0A", "09 0a"}) ObdGuard.check(c, true);
        for (String c : new String[] {"04", "0902", "0901", "08", "2F", "3B", "22F190", "10", "ATSP6", "ATSH6A8", "ATZ\rATE1", "27", "14"})
            blocked(c, true);
    }

    @Test public void transporteSoEnviaAmpliadoComAChaveLigada() {
        Elm f = new Elm();
        try { f.sendLine("0900"); fail(); } catch (ObdException.Blocked ok) { /* ok */ }
        assertTrue(f.sent.isEmpty());
        f.setExtendedDiag(true);
        f.sendLine("0900");
        f.sendLine("0A");
        assertEquals(Arrays.asList("0900", "0A"), f.sent);
        try { f.sendLine("04"); fail(); } catch (ObdException.Blocked ok) { /* ok */ }
        f.setExtendedDiag(false);
        try { f.sendLine("07"); fail(); } catch (ObdException.Blocked ok) { /* ok */ }
    }

    // ------------------------------------------------------------------ provider: desligado = idêntico
    private static List<String> run(MapStore store, boolean attach, int cycles) {
        Elm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        if (attach) p.attachExtendedDiag(new ExtendedDiag(store, store, NOPAUSE));
        for (int i = 0; i < cycles; i++) p.snapshot(1_000_000L + i * 70_000L);
        return f.sent;
    }

    @Test public void chaveDesligadaComportamentoIdentico() {
        MapStore st = new MapStore();
        ExtendedDiag.clearLatest();
        List<String> sem = run(new MapStore(), false, 8);
        List<String> off = run(st, true, 8);
        assertEquals(sem, off);
        for (String c : off) assertFalse(c, Arrays.asList(ObdGuard.EXTENDED_LIST).contains(c));
        assertTrue(DtcHistory.load(st).isEmpty());
        assertEquals("", ExtendedDiag.latestSummary());
        assertFalse(st.m.containsKey(DtcHistory.KEY));
        assertFalse(ExtendedDiag.enabled(st));
    }

    @Test public void chaveLigadaLeAmpliadoERegistraHistorico() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        List<String> sent = run(st, true, 8);
        for (String c : ObdGuard.EXTENDED_LIST) assertTrue(c, sent.contains(c));
        for (String c : sent) assertFalse(c, c.equals("04") || c.equals("0902") || c.equals("08"));
        // ATDPN/09 só uma vez por conexão
        assertEquals(1, Collections_count(sent, "ATDPN"));
        assertEquals(1, Collections_count(sent, "0900"));
        assertTrue(Collections_count(sent, "07") >= 2);   // ciclos de 70 s > 60 s
        List<DtcHistory.Entry> h = DtcHistory.load(st);
        boolean pend = false, perm = false, stored = false;
        for (DtcHistory.Entry e : h) {
            assertEquals(DtcHistory.ORIGIN_ELM, e.origin);
            if (e.kind == DtcHistory.Kind.PENDING && e.code.equals("P0300")) pend = true;
            if (e.kind == DtcHistory.Kind.PERMANENT && e.code.equals("P0420")) perm = true;
            if (e.kind == DtcHistory.Kind.STORED && e.code.equals("P0133")) stored = true;   // 01 33
        }
        assertTrue(pend && perm && stored);
        String sum = ExtendedDiag.latestSummary();
        assertTrue(sum, sum.contains("experimental") && sum.contains("P0300") && sum.contains("CAL12345") && sum.contains("ECU-TEST"));
        assertTrue(sum, sum.contains("CAN 11 bits"));
    }

    private static int Collections_count(List<String> l, String x) { int n = 0; for (String s : l) if (s.equals(x)) n++; return n; }

    // ------------------------------------------------------------------ frequência, NRC, timeout, NO DATA
    @Test public void limiteDeFrequenciaNaoRepeteAntesDoCiclo() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.setExtendedDiag(true);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        ElmSession s = session(f);
        d.poll(s, 1_000_000L, false);
        int first = d.sentLastRun();
        assertEquals(1 + 1 + 2 + 2, first);               // ATDPN, 0900, 0904, 090A, 07, 0A
        d.poll(s, 1_000_000L + 59_999L, false);
        assertEquals(0, d.sentLastRun());
        d.poll(s, 1_000_000L + ExtendedDiag.CYCLE_MS, false);
        assertEquals(2, d.sentLastRun());                 // só 07 e 0A; protocolo/modo 09 não se repetem
        d.poll(s, 1_000_000L + ExtendedDiag.CYCLE_MS + 5, false);
        assertEquals(0, d.sentLastRun());
    }

    @Test public void pausaEntreComandosEhAplicada() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        final List<Long> pauses = new ArrayList<>();
        Elm f = car();
        f.setExtendedDiag(true);
        new ExtendedDiag(st, st, new ExtendedDiag.Pause() { @Override public void pause(long ms) { pauses.add(ms); } }).poll(session(f), 5_000_000L, false);
        assertEquals(5, pauses.size());   // 6 comandos, pausa antes de cada um exceto o primeiro
        for (long p : pauses) assertEquals(ExtendedDiag.GAP_MS, p);
    }

    @Test public void nrcNaoSuportadoNaoInsiste() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.answers.put("07", "7F 07 11");
        f.answers.put("0A", "7F 0A 78");
        f.setExtendedDiag(true);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        ElmSession s = session(f);
        d.poll(s, 1_000_000L, false);
        DiagResult r07 = d.results().get("07"), r0a = d.results().get("0A");
        assertEquals(DiagResult.Status.NRC, r07.status);
        assertEquals(0x11, r07.nrc);
        assertTrue(r07.isNotSupported());
        assertTrue(r07.text, r07.text.contains("serviço não suportado"));
        assertTrue(r0a.isPending());
        d.poll(s, 1_000_000L + ExtendedDiag.CYCLE_MS, false);
        assertEquals(2, d.sentLastRun());                 // só o 0A (pendente tenta de novo no ciclo; 0x78 é relido 1x; o 07 não)
        assertTrue(DtcHistory.load(st).isEmpty());        // NRC nunca vira "DTC"
    }

    @Test public void noDataTimeoutEMalformada() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.answers.put("07", "NO DATA");
        f.answers.put("0A", "ZZ 12 QQ");
        f.answers.put("0904", Elm.TIMEOUT);
        f.answers.put("090A", Elm.TIMEOUT);
        f.setExtendedDiag(true);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        d.poll(session(f), 1_000_000L, false);
        Map<String, DiagResult> r = d.results();
        assertEquals(DiagResult.Status.TIMEOUT, r.get("0904").status);
        assertEquals(DiagResult.Status.TIMEOUT, r.get("090A").status);
        assertEquals(DiagResult.Status.TIMEOUT, r.get("07").status);   // 2 timeouts seguidos abortam o ciclo, sem enviar mais
        assertEquals(DiagResult.Status.TIMEOUT, r.get("0A").status);
        assertEquals(Collections_count(f.sent, "07"), 0);
        assertEquals(Collections_count(f.sent, "0A"), 0);
        assertEquals(Collections_count(f.sent, "0904"), 1);   // sem reenvio
        // fora do abortado: NO DATA e malformada
        Elm g = car();
        g.answers.put("07", "NO DATA");
        g.answers.put("0A", "ZZ 12 QQ");
        g.setExtendedDiag(true);
        ExtendedDiag d2 = new ExtendedDiag(st, st, NOPAUSE);
        d2.poll(session(g), 1_000_000L, false);
        assertEquals(DiagResult.Status.NO_DATA, d2.results().get("07").status);
        assertEquals(DiagResult.Status.MALFORMED, d2.results().get("0A").status);
    }

    @Test public void modo09IndisponivelNaoPerguntaPidsEAtdpnInesperado() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.answers.put("0900", "NO DATA");
        f.answers.put("ATDPN", "???");
        f.setExtendedDiag(true);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        d.poll(session(f), 1_000_000L, false);
        assertFalse(f.sent.contains("0904"));
        assertFalse(f.sent.contains("090A"));
        assertEquals(DiagResult.Status.UNSUPPORTED, d.results().get("0904").status);
        assertEquals(DiagResult.Status.MALFORMED, d.results().get("ATDPN").status);
    }

    @Test public void chaveDesligadaNoPollNaoEnviaNada() {
        MapStore st = new MapStore();
        Elm f = car();
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        d.poll(session(f), 1_000_000L, false);
        assertTrue(f.sent.isEmpty());
        assertEquals(0, d.sentLastRun());
    }

    // ------------------------------------------------------------------ parse
    private static DiagResult cls(String cmd, String raw) { return ExtendedDiag.classify(cmd, ElmSession.parseReply(raw, cmd)); }

    @Test public void parseDtcFormatos() {
        DiagResult can = cls("07", "47 02 03 00 01 71\r\r>");
        assertEquals(Arrays.asList("P0300", "P0171"), can.codes);
        assertEquals(Arrays.asList("P0300"), cls("07", "47 03 00 00 00>").codes.subList(0, 1));   // não-CAN: pares, 0000 = vazio
        assertTrue(cls("0A", "4A 00\r>").codes.isEmpty());
        assertEquals(DiagResult.Status.OK, cls("0A", "4A 00\r>").status);
        // multi-ECU: duas mensagens somam, sem duplicar
        assertEquals(Arrays.asList("P0300", "P0420"), cls("07", "47 01 03 00\r47 02 03 00 04 20\r>").codes);
        // quadros CAN com cabeçalho de tamanho
        assertEquals(Arrays.asList("U2118"), cls("0A", "00A\r0: 4A 02 E1 18\r1: 00 00 00 00\r>").codes.subList(0, 1));
    }

    @Test public void parseMalformadaEContagemMaiorQueOsDados() {
        assertEquals(DiagResult.Status.MALFORMED, cls("07", "47 05 03 00\r>").status);
        assertEquals(DiagResult.Status.MALFORMED, cls("07", "47 0Z 03 00\r>").status);
        assertEquals(DiagResult.Status.MALFORMED, cls("07", "47 0\r>").status);
        assertEquals(DiagResult.Status.MALFORMED, cls("07", "41 0C 0C 80\r>").status);       // outro serviço
        assertEquals(DiagResult.Status.MALFORMED, cls("07", "7F 07\r>").status);             // 7F truncado
        assertEquals(DiagResult.Status.MALFORMED, cls("09 04".replace(" ", ""), "49 04 01 43 07 41\r>").status);   // byte não ASCII
        assertEquals(DiagResult.Status.MALFORMED, cls("0900", "49 00 50\r>").status);        // mapa curto
        assertEquals(DiagResult.Status.MALFORMED, cls("0904", "49 0A 01 41\r>").status);     // PID de resposta trocado
        assertEquals(DiagResult.Status.MALFORMED, cls("07", ">").status);                    // vazia
    }

    @Test public void parseNrcENoData() {
        DiagResult n = cls("0A", "7F 0A 22\r>");
        assertEquals(DiagResult.Status.NRC, n.status);
        assertEquals(0x22, n.nrc);
        assertTrue(n.text.contains("condições incorretas"));
        assertTrue(DiagResult.nrc(0x99).text.contains("não documentado"));
        assertEquals(DiagResult.Status.NO_DATA, cls("07", "NO DATA\r>").status);
        assertEquals(DiagResult.Status.ERROR, cls("07", "UNABLE TO CONNECT\r>").status);
        assertEquals(DiagResult.Status.ERROR, cls("07", "?\r>").status);
        // um ECU responde 7F e outro dados: os dados valem
        assertEquals(Arrays.asList("P0300"), cls("07", "7F 07 11\r47 01 03 00\r>").codes);
    }

    @Test public void parseModo09TextoMultiquadro() {
        DiagResult c = cls("0904", "014\r0: 49 04 01 43 41 4C\r1: 31 32 33 34 35 00 00\r>");
        assertEquals(DiagResult.Status.OK, c.status);
        assertEquals("CAL12345", c.text);
        assertEquals("ECU-TEST", cls("090A", "49 0A 01 45 43 55 2D 54 45 53 54 00 00 00\r>").text);
        assertEquals("CAL1, CAL2", cls("0904", "49 04 02 43 41 4C 31 00 43 41 4C 32 00\r>").text);
        assertEquals("50 40 00 00", cls("0900", "49 00 50 40 00 00\r>").hex);
    }

    // ------------------------------------------------------------------ histórico persistido
    @Test public void historicoPersisteDeduplicaELimita() {
        MapStore st = new MapStore();
        DtcHistory.record(st, DtcHistory.Kind.STORED, Arrays.asList("P0300", "P0300", "ZZZZZ", null), 1000, DtcHistory.ORIGIN_ELM, false);
        DtcHistory.record(st, DtcHistory.Kind.STORED, Arrays.asList("P0300"), 5000, DtcHistory.ORIGIN_ELM, false);
        DtcHistory.record(st, DtcHistory.Kind.PENDING, Arrays.asList("P0300"), 6000, DtcHistory.ORIGIN_ELM, false);
        DtcHistory.record(st, DtcHistory.Kind.STORED, Arrays.asList("P0300"), 7000, "ORIGEM RUIM!", true);
        List<DtcHistory.Entry> h = DtcHistory.load(st);
        assertEquals(3, h.size());
        assertEquals("desconhecida", h.get(0).origin);
        assertTrue(h.get(0).simulated);
        assertTrue(DtcHistory.describe(h.get(0)).contains("SIMULADO"));
        DtcHistory.Entry stored = h.get(2);
        assertEquals(1000, stored.firstMs);
        assertEquals(5000, stored.lastMs);
        DtcHistory.record(st, DtcHistory.Kind.STORED, new ArrayList<String>(), 9000, DtcHistory.ORIGIN_ELM, false);
        assertEquals(3, DtcHistory.load(st).size());
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 150; i++) many.add(String.format("P%04X", i));
        DtcHistory.record(st, DtcHistory.Kind.PERMANENT, many, 20_000, DtcHistory.ORIGIN_ELM, false);
        assertEquals(DtcHistory.MAX, DtcHistory.load(st).size());
        DtcHistory.clear(st);
        assertTrue(DtcHistory.load(st).isEmpty());
    }

    @Test public void persistenciaInvalidaEDescartadaSemExcecao() {
        MapStore st = new MapStore();
        String lixo = "isto nao e historico\n|||||\n1|2|03|P0300|obd-elm|0\n"                   // válida
                + "x|2|03|P0300|obd-elm|0\n5|2|03|P0300|obd-elm|0\n1|2|99|P0300|obd-elm|0\n"   // número, ordem, tipo
                + "1|2|03|XYZ|obd-elm|0\n1|2|03|P0300|MAIUSC|0\n1|2|03|P0300|obd-elm|2\n"     // código, origem, simulado
                + "1|2|03|P0300|obd-elm\n-1|2|03|P0300|obd-elm|0\n\n";
        st.putString(DtcHistory.KEY, lixo);
        List<DtcHistory.Entry> h = DtcHistory.load(st);
        assertEquals(1, h.size());
        assertEquals("P0300", h.get(0).code);
        st.putString(DtcHistory.KEY, "\u0000￿|\n|");
        assertTrue(DtcHistory.load(st).isEmpty());
        DtcHistory.record(st, DtcHistory.Kind.STORED, Arrays.asList("P0171"), 100, DtcHistory.ORIGIN_ELM, false);   // sobrescreve lixo
        assertEquals(1, DtcHistory.load(st).size());
    }

    // ------------------------------------------------------------------ PSA ME749_EC5 (SINTÉTICO)
    private static File asset() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "src/main/assets/vehicle/psa/me749_ec5_read.txt");
            if (c.isFile()) return c;
            c = new File(d, "android/app/src/main/assets/vehicle/psa/me749_ec5_read.txt");
            if (c.isFile()) return c;
        }
        throw new AssertionError("asset PSA nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    private static PsaDiagnosticProvider.Catalog catalog() throws IOException {
        try (InputStream in = new FileInputStream(asset())) { return PsaDiagnosticProvider.Catalog.parse(in); }
    }

    /** Enlace falso SINTÉTICO (marcado simulado): resposta por pedido em hex; registra o que foi pedido. */
    static final class FakeLink implements PsaDiagnosticProvider.Link {
        final Map<String, int[]> answers = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        boolean timeout;
        @Override public int[] request(int[] req, long t) {
            asked.add(DiagResult.hex(req, 0, req.length));
            if (timeout) throw new ObdException.Timeout("sem resposta (sintético)");
            return answers.get(DiagResult.hex(req, 0, req.length));
        }
        @Override public boolean isSimulated() { return true; }
    }

    @Test public void catalogoVemDoSubconjuntoDeLeituraComAtribuicao() throws IOException {
        PsaDiagnosticProvider.Catalog c = catalog();
        assertEquals(17, c.lidCount());
        assertTrue(c.hasService(0x17) && c.hasService(0x21));
        assertEquals("Remote controlled triggering fault", c.dtcName("U2118"));
        assertEquals(PsaDiagnosticProvider.NOT_DOCUMENTED, c.dtcName("P9999"));
        String txt = new String(java.nio.file.Files.readAllBytes(asset().toPath()), StandardCharsets.UTF_8);
        assertTrue(txt.contains("PSA-RE") && txt.contains("Apache-2.0"));
        for (String proibido : new String[] {"ECU_RESET", "CLEAR_DIAGNOSTIC", "SECURITY_ACCESS", "ROUTINE", "INPUT_OUTPUT", "REQUEST_DOWNLOAD"})
            assertFalse(proibido, txt.contains("SVC|") && txt.contains("|" + proibido));
    }

    @Test public void psaGuardaRecusaTudoForaDaLeitura() throws IOException {
        FakeLink l = new FakeLink();
        PsaDiagnosticProvider p = new PsaDiagnosticProvider(catalog(), l, null);
        int[][] ruins = {{0x11, 0x01}, {0x14, 0xFF, 0xFF}, {0x27, 0x01}, {0x30, 0xC0, 0x01}, {0x31, 0x01}, {0x34, 0x00}, {0x2E, 0xC0, 0x00},
                {0x3B, 0x80}, {0x10, 0x02}, {0x22, 0xF1, 0x90}, {0x21}, {0x21, 0x99}, {0x21, 0xC0, 0x01}, {0x17}, {0x17, 0xFF}, {0x17, 0xFF, 0xFF, 0x00},
                {}, {0x21, 0x1C0}, {0x3E}, {0x81}};
        for (int[] r : ruins) assertTrue(Arrays.toString(r), p.blockReason(r) != null);
        assertNull(p.blockReason(new int[] {0x21, 0xC0}));
        assertNull(p.blockReason(new int[] {0x17, 0xFF, 0xFF}));
        try { p.readLid(0x99, 1_000_000L); fail(); } catch (ObdException.Blocked ok) { /* ok */ }
        assertTrue(l.asked.isEmpty());
    }

    @Test public void psaLeLidEClassificaRespostas() throws IOException {
        FakeLink l = new FakeLink();
        PsaDiagnosticProvider p = new PsaDiagnosticProvider(catalog(), l, null);
        long t = 1_000_000L;
        l.answers.put("21 B0", new int[] {0x61, 0xB0, 0x00, 0x04, 0x00});
        DiagResult ok = p.readLid(0xB0, t);
        assertEquals(DiagResult.Status.OK, ok.status);
        assertEquals("00 04 00", ok.hex);
        assertTrue(ok.text, ok.text.contains("LID_B0"));
        // limite de frequência: mesmo LID e qualquer pedido colado
        assertEquals(DiagResult.Status.RATE_LIMITED, p.readLid(0xB0, t + 10).status);
        assertEquals(DiagResult.Status.RATE_LIMITED, p.readLid(0x82, t + PsaDiagnosticProvider.GAP_MS - 1).status);
        assertEquals(1, l.asked.size());
        // NRC / pendente / NO DATA / curta / LID trocado / timeout / negativa truncada
        l.answers.put("21 82", new int[] {0x7F, 0x21, 0x31});
        DiagResult nrc = p.readLid(0x82, t + 2000);
        assertEquals(DiagResult.Status.NRC, nrc.status);
        assertEquals(0x31, nrc.nrc);
        l.answers.put("21 C0", new int[] {0x7F, 0x21, 0x78});
        assertTrue(p.readLid(0xC0, t + 4000).isPending());
        assertEquals(DiagResult.Status.NO_DATA, p.readLid(0xC1, t + 6000).status);
        l.answers.put("21 C2", new int[] {0x61, 0xC2, 0x01});
        assertEquals(DiagResult.Status.MALFORMED, p.readLid(0xC2, t + 8000).status);
        l.answers.put("21 C3", new int[] {0x61, 0xC4, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19});
        assertEquals(DiagResult.Status.MALFORMED, p.readLid(0xC3, t + 10_000).status);
        l.answers.put("21 C4", new int[] {0x7F, 0x21});
        assertEquals(DiagResult.Status.MALFORMED, p.readLid(0xC4, t + 12_000).status);
        l.timeout = true;
        assertEquals(DiagResult.Status.TIMEOUT, p.safeReadLid(0xC5, t + 14_000).status);
        try { p.readLid(0xC6, t + 16_000); fail(); } catch (ObdException.Timeout expected) { /* ok */ }
    }

    @Test public void psaLeDtcComNomesEHistoricoSimulado() throws IOException {
        FakeLink l = new FakeLink();
        MapStore st = new MapStore();
        PsaDiagnosticProvider p = new PsaDiagnosticProvider(catalog(), l, st);
        l.answers.put("17 FF FF", new int[] {0x57, 0x02, 0xE1, 0x18, 0x20, 0x09, 0x99, 0x01});   // U2118 + P0999 (inexistente no catálogo)
        DiagResult r = p.readDtcs(0xFF, 0xFF, 1_000_000L);
        assertEquals(Arrays.asList("U2118", "P0999"), r.codes);
        assertTrue(r.text, r.text.contains("Remote controlled triggering fault") && r.text.contains("não documentado"));
        List<DtcHistory.Entry> h = DtcHistory.load(st);
        assertEquals(2, h.size());
        for (DtcHistory.Entry e : h) { assertEquals(DtcHistory.ORIGIN_PSA, e.origin); assertTrue(e.simulated); }
        // limite de frequência do 17
        assertEquals(DiagResult.Status.RATE_LIMITED, p.readDtcs(0xFF, 0xFF, 1_001_000L).status);
        // vazio, contagem maior que os dados, NRC, 7E
        l.answers.put("17 FF FF", new int[] {0x57, 0x00});
        assertTrue(p.readDtcs(0xFF, 0xFF, 1_010_000L).codes.isEmpty());
        l.answers.put("17 FF FF", new int[] {0x57, 0x03, 0xE1, 0x18, 0x20});
        assertEquals(DiagResult.Status.MALFORMED, p.readDtcs(0xFF, 0xFF, 1_020_000L).status);
        l.answers.put("17 FF FF", new int[] {0x7F, 0x17, 0x22});
        assertEquals(0x22, p.readDtcs(0xFF, 0xFF, 1_030_000L).nrc);
        l.timeout = true;
        assertEquals(DiagResult.Status.TIMEOUT, p.safeReadDtcs(0xFF, 0xFF, 1_040_000L).status);
    }

    // ------------------------------------------------------------------ onda 2c: corrida da chave, orçamento, NRC 0x78
    /** Chave que alterna a cada leitura: a leitura do provedor e a do ExtendedDiag nunca concordam. */
    static final class FlipStore implements KeyValueStore {
        int calls;
        @Override public String getString(String k, String d) { return d; }
        @Override public int getInt(String k, int d) { return d; }
        @Override public boolean getBool(String k, boolean d) { return k.equals(ExtendedDiag.KEY) ? (calls++ % 2 == 1) : d; }
    }

    @Test public void alternarAChaveDuranteOPollNaoLancaBlocked() {
        Elm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        p.attachExtendedDiag(new ExtendedDiag(new FlipStore(), null, NOPAUSE));
        for (int i = 0; i < 30; i++) {
            p.snapshot(1_000_000L + i * 1_000L);                  // não pode lançar ObdException.Blocked nem derrubar o polling
            assertFalse(String.valueOf(p.lastInfo().status), "transport_error".equals(p.lastInfo().status));
        }
    }

    @Test public void pollComChaveLidaDesligadaNaoEnviaMesmoSeAChaveLigou() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);                       // enabled() = true, mas o chamador leu "desligada"
        Elm f = car();                                            // transporte com a guarda de 09/07/0A FECHADA
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        d.poll(session(f), 1_000_000L, false, false, 1);
        assertEquals(0, d.sentLastRun());
        assertTrue(f.sent.isEmpty());
    }

    @Test public void orcamentoLimitaOCicloAmpliadoPorPassoDoNucleo() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        p.attachExtendedDiag(d);
        java.util.Set<String> sentExt = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 12; i++) {
            int before = f.sent.size();
            p.snapshot(1_000_000L + i * 1_000L);
            int ext = 0;
            for (String c : f.sent.subList(before, f.sent.size())) if (Arrays.asList(ObdGuard.EXTENDED_LIST).contains(c)) { ext++; sentExt.add(c); }
            assertTrue("passo " + i + ": " + ext + " comandos ampliados", ext <= ExtendedDiag.MAX_CMDS_PER_STEP);
        }
        assertEquals(6, sentExt.size());                          // o ciclo completo foi retomado ao longo dos passos
        assertEquals(1, Collections_count(f.sent, "ATDPN"));
        assertTrue(ExtendedDiag.latestSummary().contains("P0300"));
    }

    @Test public void pollPorPassoEnviaUmComandoERetomaOCiclo() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.setExtendedDiag(true);
        ExtendedDiag.clearLatest();
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        ElmSession s = session(f);
        for (int i = 0; i < 6; i++) {
            assertEquals("", ExtendedDiag.latestSummary());       // resumo só no fim do ciclo
            d.poll(s, 1_000_000L + i * 1_000L, false, true, 1);
            assertEquals(1, d.sentLastRun());
        }
        assertEquals(Arrays.asList("ATDPN", "0900", "0904", "090A", "07", "0A"), f.sent);
        assertTrue(d.results().get("0A").isOk());
        assertFalse(ExtendedDiag.latestSummary().isEmpty());
        d.poll(s, 1_000_000L + 7_000L, false, true, 1);           // ciclo seguinte só após CYCLE_MS
        assertEquals(0, d.sentLastRun());
    }

    @Test public void nrc78EhRelidoUmaVezRespeitandoOOrcamento() {
        MapStore st = new MapStore();
        st.putBool(ExtendedDiag.KEY, true);
        Elm f = car();
        f.answers.put("0A", "7F 0A 78");
        f.setExtendedDiag(true);
        ExtendedDiag d = new ExtendedDiag(st, st, NOPAUSE);
        ElmSession s = session(f);
        for (int i = 0; i < 6; i++) d.poll(s, 1_000_000L + i * 1_000L, false, true, 1);   // ... 07, 0A (pendente)
        assertTrue(d.results().get("0A").isPending());
        assertEquals(1, Collections_count(f.sent, "0A"));
        f.answers.put("0A", "4A 01 04 20");                       // a ECU respondeu depois
        d.poll(s, 1_007_000L, false, true, 1);
        assertEquals(1, d.sentLastRun());                         // 1 comando por passo, mesmo na releitura
        assertTrue(d.results().get("0A").isOk());
        assertEquals(2, Collections_count(f.sent, "0A"));
        d.poll(s, 1_008_000L, false, true, 1);
        assertEquals(0, d.sentLastRun());                         // nenhum 3o envio
        // pendente de novo na releitura: vale como final (sem laço)
        Elm g = car();
        g.answers.put("0A", "7F 0A 78");
        g.setExtendedDiag(true);
        ExtendedDiag e = new ExtendedDiag(st, st, NOPAUSE);
        e.poll(session(g), 2_000_000L, false, true, Integer.MAX_VALUE);
        assertEquals(2, Collections_count(g.sent, "0A"));
        assertTrue(e.results().get("0A").isPending());
    }
}
