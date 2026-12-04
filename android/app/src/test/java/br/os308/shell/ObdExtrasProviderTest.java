package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdPollPlan;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Extras do OBD com adaptador "real" (transporte não simulado, falso): descoberta, rodízio, MIL e modo 03. */
public class ObdExtrasProviderTest {
    /** ELM falso: responde por comando; desconhecido = NO DATA. Registra o que foi enviado. */
    static final class FakeElm extends ElmTransport {
        /** Resposta especial: nada chega (sem prompt) = TIMEOUT na sessão. */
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
            String a = cmd.startsWith("AT") ? (cmd.equals("ATZ") ? "ELM327 v1.5" : "OK") : answers.getOrDefault(cmd, "NO DATA");
            if (!TIMEOUT.equals(a)) out.add((a + "\r\r>").getBytes(StandardCharsets.US_ASCII));
        }
        @Override protected byte[] readRaw(long timeoutMs) { return out.isEmpty() ? new byte[0] : out.poll(); }
    }

    private static FakeElm car() {
        FakeElm f = new FakeElm();
        f.answers.put("010C", "41 0C 0C 80");      // 800 rpm
        f.answers.put("010D", "41 0D 00");
        f.answers.put("0105", "41 05 82");         // 90 °C
        f.answers.put("0100", "41 00 98 3B 80 03"); // 01,04,05,0B,0C,0D,0F,10,11,1F,20
        f.answers.put("0120", "41 20 80 00 00 01"); // 21, 40
        f.answers.put("0140", "41 40 00 00 40 00"); // 52
        f.answers.put("0101", "41 01 82 07 65 04"); // MIL acesa, 2 códigos
        f.answers.put("010B", "41 0B 23");
        f.answers.put("0152", "41 52 FF");         // 100 % etanol
        f.answers.put("011F", "41 1F 00 3C");
        f.answers.put("0121", "41 21 00 0A");
        f.answers.put("03", "43 02 01 33 03 00");
        return f;
    }

    @Test public void descobreLeExtrasEMilComCodigos() {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        VehicleSnapshot s = null;
        for (int i = 0; i < 8; i++) s = p.snapshot(i * 1_000L);   // ciclos de 1 s (realista; extras vencem em EXTRA_HOLD_MS), suficientes para o rodízio lento
        assertEquals(800f, s.rpm, 0.01f);
        assertEquals(35f, s.mapKpa, 0f);
        assertEquals(100f, s.ethanolPct, 0.5f);
        assertEquals(Boolean.TRUE, s.milOn);
        assertEquals(Integer.valueOf(2), s.dtcCount);
        assertEquals(Arrays.asList("P0133", "P0300"), s.dtcCodes);
        assertTrue(f.sent.contains("0100"));
        assertEquals(1, java.util.Collections.frequency(f.sent, "0100"));   // descoberta uma vez por conexão
        for (String c : f.sent) assertFalse("nunca apagar DTC: " + c, c.equals("04"));
        assertEquals("partial", p.lastInfo().status);   // o falso não responde a todo o conjunto básico; extras não mudam o status
    }

    @Test public void timeoutIsoladoNaoAbortaOCiclo() {
        FakeElm f = car();
        f.answers.put("0104", FakeElm.TIMEOUT);              // campo: 0104 (1º do ciclo) dava TIMEOUT e abortava tudo
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        VehicleSnapshot s = p.snapshot(0);
        assertEquals(800f, s.rpm, 0.01f);
        assertEquals(90f, s.coolantTempC, 0.01f);
        assertEquals("partial", p.lastInfo().status);
        assertEquals("TIMEOUT", p.lastInfo().pidsFailed.get("0104"));
    }

    @Test public void doisTimeoutsSeguidosEncerramOCiclo() {
        FakeElm f = car();
        f.answers.put("0104", FakeElm.TIMEOUT);
        f.answers.put("0105", FakeElm.TIMEOUT);
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        p.snapshot(0);
        assertFalse(f.sent.contains("010C"));
        assertEquals("no_response", p.lastInfo().status);
    }

    @Test public void liberadoNaoReconectaAteRetomar() throws Exception {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        p.release();
        assertTrue(p.isReleased());
        assertNull(p.read(0));
        Thread.sleep(100);
        assertTrue("liberado não pode falar com o adaptador", f.sent.isEmpty());
        p.resume();
        p.read(1000);
        for (int i = 0; i < 50 && f.sent.isEmpty(); i++) Thread.sleep(20);
        assertFalse(f.sent.isEmpty());
        p.close();
    }

    @Test public void basicosNaoDeclaradosOuMudosSaemDaConsulta() {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        for (int i = 0; i < ObdPollPlan.NEVER_MISSES + 2; i++) p.snapshot(i * 1000L);
        f.sent.clear();
        p.snapshot(100_000);
        for (String c : new String[]{"012F", "0142", "0146"}) assertFalse("não declarado: " + c, f.sent.contains(c));
        for (String c : new String[]{"0104", "0110"}) assertFalse("nunca respondeu: " + c, f.sent.contains(c));
        for (String c : new String[]{"010C", "010D", "0105"}) assertTrue(c, f.sent.contains(c));
    }

    @Test public void semSuporteDeclaradoNaoPedeExtras() {
        FakeElm f = car();
        f.answers.remove("0100");
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        VehicleSnapshot s = p.snapshot(0);
        s = p.snapshot(1000);
        assertNull(s.mapKpa);
        assertNull(s.dtcCodes);
        assertFalse(f.sent.contains("010B"));
        assertFalse(f.sent.contains("03"));
    }

    @Test public void planoRodaUmLentoPorCiclo() {
        java.util.Set<Integer> sup = new java.util.HashSet<>(Arrays.asList(0x0B, 0x0E, 0x01, 0x52, 0x5C));
        ObdPollPlan plan = new ObdPollPlan(sup);
        assertEquals(Arrays.asList(0x0E, 0x0B, 0x01).size(), plan.extrasForCycle().size());
        List<Integer> second = plan.extrasForCycle();
        assertTrue(second.contains(0x52));
        assertTrue(plan.extrasForCycle().contains(0x5C));
        assertTrue(plan.extrasForCycle().contains(0x01));
        assertFalse(new ObdPollPlan(null).hasExtras());
    }

    // ------------------------------------------------------------------ onda 2c: extras/holdRecent expiram e marcam stale
    private static VehicleSnapshot warm(FakeElm f, Obd2VehicleProvider p, int cycles) {
        VehicleSnapshot s = null;
        for (int i = 0; i < cycles; i++) s = p.snapshot(i * 1_000L);
        return s;
    }

    @Test public void extraQuePararDeResponderExpiraEFicaStaleAntes() {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        VehicleSnapshot s = warm(f, p, 12);
        assertEquals(35f, s.mapKpa, 0f);
        assertFalse(s.stale.contains("map_kpa"));                 // lido neste ciclo (fast): atual
        f.answers.remove("010B");
        f.answers.remove("0152");
        VehicleSnapshot a = p.snapshot(15_000L);                  // 4+ s depois da última leitura: segurado, NÃO atual
        assertEquals(35f, a.mapKpa, 0f);
        assertTrue(a.stale.contains("map_kpa"));
        assertTrue(a.readAtMs.get("map_kpa") <= 11_000L);
        VehicleSnapshot b = p.snapshot(11_000L + Obd2VehicleProvider.EXTRA_HOLD_MS + 1);
        assertNull(b.mapKpa);                                     // expirou: não volta com timestamp novo
        assertFalse(b.stale.contains("map_kpa"));
        assertNull(b.ethanolPct);
    }

    @Test public void holdRecentDoNucleoMarcaStaleEExpiraEmHoldMs() {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        VehicleSnapshot s = warm(f, p, 6);                        // última leitura em t = 5000
        assertEquals(800f, s.rpm, 0.01f);
        assertFalse(s.stale.contains("rpm"));
        f.answers.remove("010C");
        VehicleSnapshot a = p.snapshot(9_000L);                   // 4 s: segurado
        assertEquals(800f, a.rpm, 0.01f);
        assertTrue(a.stale.contains("rpm"));
        assertEquals(5_000L, (long) a.readAtMs.get("rpm"));
        // EngineInfo e BoardModel respeitam: "vencido", nunca "ao vivo"
        java.util.List<VehicleSnapshot> src = new java.util.ArrayList<>();
        src.add(a);
        br.os308.shell.vehicle.EngineInfo.Row row = br.os308.shell.vehicle.EngineInfo.rows(src, 9_000L, null).get(0);
        assertEquals(br.os308.shell.vehicle.EngineInfo.State.STALE, row.state);
        assertTrue(row.status, row.status.contains("vencido") && !row.status.contains("ao vivo"));
        br.os308.shell.vehicle.BoardModel m = new br.os308.shell.vehicle.BoardModel();
        m.update(9_000L, a);
        br.os308.shell.vehicle.SensorCharts c = new br.os308.shell.vehicle.SensorCharts();
        c.feed(9_000L, m, a);
        assertTrue(Float.isNaN(c.series(br.os308.shell.vehicle.SensorCharts.Kind.RPM).latest(9_000L, 3)));   // não vira amostra atual
        assertTrue(Float.isNaN(c.series(br.os308.shell.vehicle.SensorCharts.Kind.MAP).latest(9_000L, 3)) == !f.answers.containsKey("010B"));
        VehicleSnapshot b = p.snapshot(5_000L + Obd2VehicleProvider.HOLD_MS + 1);
        assertNull(b.rpm);
        assertFalse(b.stale.contains("rpm"));
    }

    @Test public void extrasSaoLimposNaReconexao() {
        FakeElm f = car();
        Obd2VehicleProvider p = new Obd2VehicleProvider(f, 50, 0);
        warm(f, p, 12);
        f.answers.remove("010B");
        p.close();                                                // força nova conexão (ready=false)
        VehicleSnapshot s = p.snapshot(13_000L);
        assertNull(s.mapKpa);                                     // extra da conexão anterior não sobrevive
    }
}
