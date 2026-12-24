package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;
import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ReplayTransport;
import br.os308.shell.vehicle.TcpTransport;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Paridade com tests/test_obd.py (guarda, parse, transcrições SIMULADAS, TCP em loopback). Sem hardware nem rede externa. */
public class ObdProviderTest {

    // ------------------------------------------------------------------ utilitários
    /** simulation/obd/ a partir do diretório de trabalho (app/ no Gradle), subindo até achar. */
    private static File obdDir() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "simulation/obd");
            if (c.isDirectory()) return c;
        }
        throw new AssertionError("simulation/obd nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    private static Obd2VehicleProvider replay(String name) {
        return new Obd2VehicleProvider(ReplayTransport.fromFile(new File(obdDir(), name + ".txt")), 500, 2);
    }

    private static ReplayTransport rt(Obd2VehicleProvider p) { return (ReplayTransport) p.transport(); }

    private static void blocked(String c) {
        try {
            ObdGuard.check(c);
            fail("deveria bloquear: " + c.replace("\r", "\\r").replace("\n", "\\n").replace("\0", "\\0"));
        } catch (ObdException.Blocked expected) { /* ok */ }
    }

    private static final String[] FULL_KEYS = {"speed_kmh", "rpm", "coolant_temp_c", "intake_temp_c", "outside_temp_c",
            "engine_load_pct", "throttle_pct", "fuel_level_pct", "battery_v", "maf_gs"};

    private static Float get(VehicleSnapshot s, String k) {
        switch (k) {
            case "speed_kmh": return s.speedKmh;
            case "rpm": return s.rpm;
            case "coolant_temp_c": return s.coolantTempC;
            case "intake_temp_c": return s.intakeTempC;
            case "outside_temp_c": return s.outsideTempC;
            case "engine_load_pct": return s.engineLoadPct;
            case "throttle_pct": return s.throttlePct;
            case "fuel_level_pct": return s.fuelLevelPct;
            case "battery_v": return s.batteryV;
            case "maf_gs": return s.mafGs;
            default: throw new IllegalArgumentException(k);
        }
    }

    /** Mesmos valores de FULL em tests/test_obd.py (saída do Python para happy_path/fragmented). */
    private static final double[] FULL_VALUES = {60, 1726.0, 83, 19, 25, 36.08, 15.69, 61.96, 14.5, 5.0};

    private static void assertFull(VehicleSnapshot s) {
        for (int i = 0; i < FULL_KEYS.length; i++) {
            Float v = get(s, FULL_KEYS[i]);
            assertNotNull(FULL_KEYS[i], v);
            assertEquals(FULL_KEYS[i], FULL_VALUES[i], v, 0.006);
        }
    }

    private static void assertReplayFlags(VehicleSnapshot s) {
        assertTrue(s.simulated);
        assertEquals("obd2_elm327_replay", s.source);
    }

    // ------------------------------------------------------------------ guarda
    @Test
    public void guardAllowed() {
        for (String c : new String[] {"ATZ", "ate0", "AT L0", "ATS0", "ATH0", "ATSP0", "010D", "01 0C", "01 2f"})
            ObdGuard.check(c);
        for (int pid : ObdGuard.POLL_PIDS) ObdGuard.check(ObdGuard.cmdFor(pid));
        assertEquals("010D", ObdGuard.check("01 0d"));
        assertEquals("ATL0", ObdGuard.check("AT L0"));
    }

    @Test
    public void guardBlocked() {
        // tabela de TestGuard.test_blocked menos o que o app passou a LER (2026-12-01): "03" (ler DTC), "0100"
        // (PIDs suportados) e "0101" (status/MIL). "04" (APAGAR DTC) continua bloqueado.
        for (String c : new String[] {"04", "0400", "04 00", "07", "08", "0800", "09 02", "2F", "2F 00 00", "3B", "3B 00",
                "10 03", "22 F1 90", "0160", "01FF", "ATSP6", "ATRV", "ATPC", "ATD", "ATWS", "ATE1", "AT", "", "   ",
                "010D\r04", "010D\n0400", "010D\u0000", "atz;04", "AT\tZ", "ATZ\r", null})
            blocked(c);
        ObdGuard.check("0104");
        ObdGuard.check("01 04");
    }

    @Test
    public void guardPidListEqualsDecoderAndPython() {
        assertTrue(Arrays.equals(new int[] {0x01, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x1F, 0x21,
                0x2F, 0x31, 0x33, 0x42, 0x46, 0x52, 0x5C}, ObdGuard.POLL_PIDS));
        // AT + PIDs de sinal + 3 mapas de suportados + modo 03 (ler DTC)
        assertEquals(ObdGuard.INIT_SEQUENCE.length + 1 + ObdGuard.POLL_PIDS.length + 3 + 1, ObdGuard.ALLOWED.size());
        for (String c : ObdGuard.ALLOWED) assertTrue(c, c.startsWith("AT") || c.startsWith("01") || c.equals("03"));
        for (int p = 0; p < 256; p++) {
            boolean inList = p == 0x00 || p == 0x20 || p == 0x40;
            for (int q : ObdGuard.POLL_PIDS) inList |= q == p;
            assertEquals(inList, ObdGuard.ALLOWED.contains(ObdGuard.cmdFor(p)));
        }
    }

    @Test
    public void mode04NeverReachesWire() {
        ReplayTransport t = new ReplayTransport("# SIMULADO\n@ ATZ\nOK\n");
        for (String c : new String[] {"04", "0400", "2F", "3B"}) {
            try { t.sendLine(c); fail(c); } catch (ObdException.Blocked expected) { /* ok */ }
            try { new ElmSession(t).send(c); fail(c); } catch (ObdException.Blocked expected) { /* ok */ }
        }
        assertTrue(t.sent().isEmpty());
    }

    /** Transporte que só registra o que chega a writeRaw: prova a guarda no único método de escrita. */
    private static final class Spy extends ElmTransport {
        final List<String> wrote = new ArrayList<>();
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "spy"; }
        @Override public void open() {}
        @Override public void close() {}
        @Override protected void writeRaw(byte[] data) { wrote.add(new String(data, StandardCharsets.US_ASCII)); }
        @Override protected byte[] readRaw(long timeoutMs) { return new byte[0]; }
    }

    @Test
    public void transportLevelGuard() {
        Spy s = new Spy();
        try { s.sendLine("04"); fail(); } catch (ObdException.Blocked expected) { /* ok */ }
        assertTrue(s.wrote.isEmpty());
        s.sendLine("01 0d");
        assertEquals(Collections.singletonList("010D\r"), s.wrote);
    }

    @Test
    public void replayWithForbiddenCommandRejected() {
        for (String c : new String[] {"04", "2F", "3B", "08"}) {
            try { new ReplayTransport("# SIMULADO\n@ " + c + "\nOK\n"); fail(c); } catch (ObdException.Replay expected) { /* ok */ }
        }
    }

    // ------------------------------------------------------------------ parse
    @Test
    public void parseVariants() {
        for (String raw : new String[] {"41 0D 3C\r\r>", "410D3C\r\r>", "010D\r41 0D 3C\r\r>", "SEARCHING...\r410D3C\r\r>",
                "410D3C\r410D3C\r\r>"}) {
            ElmSession.Reply r = ElmSession.parseReply(raw, "010D");
            assertEquals(raw, "DATA", r.status);
            Obd2Decoder.Value v = ElmSession.decodeReply(r);
            assertEquals("speed_kmh", v.signal);
            assertEquals(60f, v.value, 0.001f);
        }
    }

    @Test
    public void parseErrors() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("NO DATA\r\r>", "NO DATA");
        cases.put("?\r\r>", "?");
        cases.put("STOPPED\r\r>", "STOPPED");
        cases.put("SEARCHING...\rUNABLE TO CONNECT\r\r>", "UNABLE TO CONNECT");
        cases.put("BUS INIT: ...ERROR\r\r>", "ERROR");
        cases.put("\r\r>", "EMPTY");
        cases.put("41 0D\r\r>", "ERROR");
        cases.put("41 0C 3C\r\r>", "OTHER");
        for (Map.Entry<String, String> e : cases.entrySet())
            assertEquals(e.getKey(), e.getValue(), ElmSession.parseReply(e.getKey(), "010D").status);
    }

    @Test
    public void parseRpmTwoBytesAndShort() {
        Obd2Decoder.Value v = ElmSession.decodeReply(ElmSession.parseReply("410C1AF8>", "010C"));
        assertEquals("rpm", v.signal);
        assertEquals(1726f, v.value, 0.001f);
        assertEquals("ERROR", ElmSession.parseReply("410C1A>", "010C").status); // curta: não decodifica
        assertNull(ElmSession.decodeReply(ElmSession.parseReply("410C1A>", "010C")));
    }

    @Test
    public void sameFormulasAsDecoder() {
        Obd2Decoder.Value a = ElmSession.decodeReply(ElmSession.parseReply("41 05 7B>", "0105"));
        Obd2Decoder.Value b = Obd2Decoder.decode("41 05 7B");
        assertEquals(b.signal, a.signal);
        assertEquals(b.value, a.value, 0.001f);
    }

    // ------------------------------------------------------------------ transcrições
    @Test
    public void allTranscriptsMarkedSimulated() {
        File[] files = obdDir().listFiles();
        int n = 0;
        for (File f : files) {
            if (!f.getName().endsWith(".txt")) continue;
            n++;
            ReplayTransport.fromFile(f); // valida cabeçalho + guarda
        }
        assertTrue(n >= 5);
        try { new ReplayTransport("@ ATZ\nOK\n"); fail(); } catch (ObdException.Replay expected) { /* ok */ }
    }

    @Test
    public void happyPathParityWithPython() {
        Obd2VehicleProvider p = replay("happy_path");
        VehicleSnapshot s = p.snapshot(1_000_000L);
        assertReplayFlags(s);
        assertFull(s);
        Obd2VehicleProvider.ObdInfo i = p.lastInfo();
        assertEquals("ok", i.status);
        assertEquals("ELM327 v1.5", i.adapter);
        assertTrue(i.initWarnings.isEmpty());
        assertEquals(1_000_000L, s.timestampMs);
        assertEquals("replay:happy_path.txt", i.transport);
        assertTrue(rt(p).unmatched().isEmpty());
        assertEquals(Arrays.asList(ObdGuard.INIT_SEQUENCE), rt(p).sent().subList(0, ObdGuard.INIT_SEQUENCE.length));
        for (String c : rt(p).sent()) assertTrue(c, ObdGuard.ALLOWED.contains(c));
        assertEquals(br.os308.shell.vehicle.ObdScheduler.REPLAY_CORE.length, i.pidsOk.size());
        assertTrue(i.pidsFailed.isEmpty());
        // não lidos: null / "?" (não verificado)
        assertNull(s.dtcCount);
        assertNull(s.instantConsumptionL100);
        assertNull(s.odometerKm);
        assertEquals("?", s.gear);
        assertNull(s.doors.frontLeft);
        assertNull(s.lights.headlights);
        assertTrue(s.alerts.isEmpty());
    }

    @Test
    public void ignitionOff() {
        Obd2VehicleProvider p = replay("ignition_off");
        VehicleSnapshot s = p.snapshot(0);
        assertReplayFlags(s);
        assertEquals("no_ecu", p.lastInfo().status);
        assertNull(s.speedKmh);
        assertTrue(p.lastInfo().pidsOk.isEmpty());
        assertTrue(rt(p).sent().size() < 12); // parou no primeiro UNABLE TO CONNECT
    }

    @Test
    public void noResponse() {
        Obd2VehicleProvider p = replay("no_response");
        VehicleSnapshot s = p.snapshot(0);
        assertReplayFlags(s);
        assertEquals("no_response", p.lastInfo().status);
        assertEquals(Arrays.asList("ATZ", "ATZ", "ATZ"), rt(p).sent()); // 1 + 2 retries
        assertNull(s.rpm);
        try {
            new ElmSession(ReplayTransport.fromFile(new File(obdDir(), "no_response.txt")), 200, 2, 200).send("ATZ");
            fail();
        } catch (ObdException.Timeout expected) { /* ok */ }
    }

    @Test
    public void fragmented() {
        Obd2VehicleProvider p = replay("fragmented");
        VehicleSnapshot s = p.snapshot(0);
        assertReplayFlags(s);
        assertFull(s);
        assertEquals("ok", p.lastInfo().status);
        assertTrue(rt(p).unmatched().isEmpty());
    }

    @Test
    public void mixedErrors() {
        Obd2VehicleProvider p = replay("mixed_errors");
        VehicleSnapshot s = p.snapshot(0);
        assertReplayFlags(s);
        assertEquals("partial", p.lastInfo().status);
        assertEquals(60f, s.speedKmh, 0.001f);
        assertEquals(1726f, s.rpm, 0.001f);     // após STOPPED + retry
        assertEquals(83f, s.coolantTempC, 0.001f); // após timeout + retry
        assertEquals(5.0f, s.mafGs, 0.001f);    // após resposta sem prompt + retry
        assertEquals(14.5f, s.batteryV, 0.001f);
        Map<String, String> exp = new LinkedHashMap<>();
        exp.put("0104", "NO DATA"); exp.put("010F", "?"); exp.put("0111", "NO DATA"); exp.put("012F", "NO DATA");
        exp.put("0146", "NO DATA");
        assertEquals(exp, p.lastInfo().pidsFailed);
        assertNull(s.engineLoadPct);
    }

    @Test
    public void secondSnapshotDoesNotReinit() {
        Obd2VehicleProvider p = replay("happy_path");
        p.snapshot(0);
        int n = rt(p).sent().size();
        p.snapshot(0);
        assertEquals(n + br.os308.shell.vehicle.ObdScheduler.REPLAY_CORE.length, rt(p).sent().size());
    }

    // ------------------------------------------------------------------ provider / configuração
    @Test
    public void defaultProviderIsUnavailableAndDoesNothing() {
        Obd2VehicleProvider p = new Obd2VehicleProvider();
        assertEquals(VehicleProvider.Status.UNAVAILABLE, p.status());
        assertFalse(p.isSimulated());
        assertNull(p.read(0));
        assertNull(p.snapshot(0));
        assertNull(p.transport());
    }

    @Test
    public void tcpOnlyWithExplicitPreference() {
        assertNull(Obd2VehicleProvider.fromConfig(false, "192.168.0.10", 35000).transport());
        assertNull(Obd2VehicleProvider.fromConfig(true, "", 35000).transport());
        assertNull(Obd2VehicleProvider.fromConfig(true, null, 35000).transport());
        Obd2VehicleProvider p = Obd2VehicleProvider.fromConfig(true, "203.0.113.1", 0);
        assertTrue(p.transport() instanceof TcpTransport);
        assertEquals("porta inválida -> padrão; endereço nunca aparece", "tcp:35000", p.transport().describe());
        assertFalse(((TcpTransport) p.transport()).isSimulated());
        assertFalse(p.isSimulated());
    }

    @Test
    public void readIsNonBlockingAndEventuallyDeliversSnapshot() throws Exception {
        Obd2VehicleProvider p = replay("happy_path");
        p.read(1L); // dispara coleta em segundo plano
        VehicleSnapshot s = null;
        for (int i = 0; i < 100 && s == null; i++) {
            Thread.sleep(20);
            s = p.read(2L);
        }
        p.close();
        assertNotNull(s);
        assertTrue(s.simulated);
        assertEquals(60f, s.speedKmh, 0.001f);
        assertTrue(p.description().contains("[SIMULADO]"));
    }

    // ------------------------------------------------------------------ TCP em loopback (servidor falso, não é hardware)
    private static final class FakeElm extends Thread {
        final ServerSocket srv;
        final List<String> received = Collections.synchronizedList(new ArrayList<String>());
        /** Comandos que o falso ELM recebe e nunca responde (provoca timeout). */
        final java.util.Set<String> silent = Collections.synchronizedSet(new java.util.HashSet<String>());
        /** Comandos que respondem SEARCHING... e só entregam o dado 1,5 s depois. */
        final java.util.Set<String> slowSearch = Collections.synchronizedSet(new java.util.HashSet<String>());
        /** Comandos que passam a responder NO DATA (ECU intermitente). */
        final java.util.Set<String> noData = Collections.synchronizedSet(new java.util.HashSet<String>());

        FakeElm() throws IOException {
            srv = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            setDaemon(true);
        }

        int port() { return srv.getLocalPort(); }

        static String reply(String cmd) {
            switch (cmd) {
                case "ATZ": return "ELM327 v1.5";
                case "ATE0": case "ATL0": case "ATS0": case "ATH0": case "ATAT0": case "ATSTC8": case "ATSP0": return "OK";
                case "010D": return "SEARCHING...\r410D3C";
                case "010C": return "410C1AF8";
                default: return "NO DATA";
            }
        }

        @Override public void run() {
            // aceita reconexões: o provedor fecha e reabre o socket ao reabrir por timeouts seguidos (2026-12-05)
            while (!srv.isClosed()) {
                try (Socket c = srv.accept()) {
                    serve(c);
                } catch (IOException ignored) { /* encerrado */ }
            }
        }

        private void serve(Socket c) {
            try {
                InputStream in = c.getInputStream();
                OutputStream out = c.getOutputStream();
                StringBuilder buf = new StringBuilder();
                int b;
                while ((b = in.read()) >= 0) {
                    if (b != '\r') { buf.append((char) b); continue; }
                    String cmd = buf.toString();
                    buf.setLength(0);
                    received.add(cmd);
                    if (silent.contains(cmd)) {           // ELM lento: o '>' chega depois do prazo do cliente (que não reenvia antes dele)
                        try { Thread.sleep(250); } catch (InterruptedException e) { return; }
                        out.write("\r>".getBytes(StandardCharsets.US_ASCII)); out.flush();
                        continue;
                    }
                    if (noData.contains(cmd)) {
                        out.write("NO DATA\r\r>".getBytes(StandardCharsets.US_ASCII)); out.flush();
                        continue;
                    }
                    if (slowSearch.contains(cmd)) {          // busca de protocolo lenta, como em campo
                        out.write("SEARCHING...\r".getBytes(StandardCharsets.US_ASCII)); out.flush();
                        try { Thread.sleep(1500); } catch (InterruptedException e) { return; }
                    }
                    byte[] o = (reply(cmd) + "\r\r>").getBytes(StandardCharsets.US_ASCII);
                    out.write(o, 0, 3); out.flush();   // fragmenta de propósito
                    out.write(o, 3, o.length - 3); out.flush();
                }
            } catch (IOException ignored) { /* encerrado */ }
        }
    }

    /** Campo 2026-12-01: um PID sem resposta não pode reinicializar o ELM (ATZ) a cada ciclo; só após N seguidos. */
    @Test
    public void pidTimeoutReinitOnlyAfterConsecutiveCycles() throws Exception {
        // um PID mudo isolado: o ciclo segue (partial) e o ELM nunca é reinicializado por ele
        FakeElm one = new FakeElm();
        one.silent.add("010C");
        one.start();
        Obd2VehicleProvider p1 = new Obd2VehicleProvider(new TcpTransport("127.0.0.1", one.port(), 1000), 150, 0);
        try {
            for (int i = 1; i <= Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT + 2; i++) {
                p1.snapshot(i);
                assertEquals("partial", p1.lastInfo().status);
            }
            assertEquals(1, Collections.frequency(one.received, "ATZ"));
        } finally {
            p1.close();
            one.srv.close();
        }
        // dois seguidos sem resposta = ECU/link mudo: no_response e reinicialização só depois de N ciclos
        FakeElm srv = new FakeElm();
        srv.silent.add("010C");
        srv.silent.add("010D");   // dois PIDs rápidos seguidos mudos = link/ECU sem resposta
        srv.start();
        Obd2VehicleProvider p = new Obd2VehicleProvider(new TcpTransport("127.0.0.1", srv.port(), 1000), 150, 0);
        try {
            for (int i = 1; i < Obd2VehicleProvider.TIMEOUT_PASSES_BEFORE_REINIT; i++) {
                p.snapshot(i);
                assertEquals("no_response", p.lastInfo().status);
            }
            assertEquals(1, Collections.frequency(srv.received, "ATZ"));
            p.snapshot(10L);                       // N-ésimo ciclo com timeout: pede reinicialização
            assertEquals(1, Collections.frequency(srv.received, "ATZ"));
            p.snapshot(11L);                       // reinicializa agora
            assertEquals(2, Collections.frequency(srv.received, "ATZ"));
        } finally {
            p.close();
            srv.srv.close();
        }
    }

    /**
     * Campo 2026-12-01/12-04: NO DATA intermitente não apaga o valor de imediato; o valor vale até o limite do nível do
     * sinal (rápido 5 s), depois fica VENCIDO (fora do campo legado, só em stale/heldView) e some depois do período de
     * retenção. Relógio monotônico falso: o carimbo nunca é renovado por tentativa sem resposta válida.
     */
    @Test
    public void intermittentNoDataKeepsValueUntilSignalLimitThenStaleThenGone() throws Exception {
        FakeElm srv = new FakeElm();
        srv.start();
        FakeMono clk = new FakeMono();
        Obd2VehicleProvider p = new Obd2VehicleProvider(new TcpTransport("127.0.0.1", srv.port(), 1000), 1000, 0, clk);
        try {
            assertNotNull(p.snapshot(1_000L).rpm);
            srv.noData.add("010C");
            clk.advance(SignalBank_FAST_LIMIT - 100);
            VehicleSnapshot held = p.snapshot(2_000L);
            assertNotNull("valor recente mantido", held.rpm);
            clk.advance(200);                                     // passou do limite do nível rápido
            VehicleSnapshot stale = p.snapshot(3_000L);
            assertNull("vencido não vai ao campo legado", stale.rpm);
            assertTrue(stale.stale.contains("rpm"));
            assertNotNull(stale.heldView.rpm);
            assertEquals(br.os308.shell.vehicle.SignalBank.State.STALE, stale.signals.get("rpm").state);
            clk.advance(br.os308.shell.vehicle.SignalBank.STALE_HOLD_MS + 1);
            VehicleSnapshot gone = p.snapshot(4_000L);
            assertNull("valor velho não congela", gone.rpm);
            assertFalse(gone.stale.contains("rpm"));
            assertEquals(br.os308.shell.vehicle.SignalBank.State.UNAVAILABLE, gone.signals.get("rpm").state);
        } finally {
            p.close();
            srv.srv.close();
        }
    }

    private static final long SignalBank_FAST_LIMIT = br.os308.shell.vehicle.SignalBank.Level.FAST.limitMs;

    /** Campo 2026-12-01: SEARCHING... estende o prazo; o comando não é reenviado no meio da busca. */
    @Test
    public void searchingExtendsDeadlineWithoutResend() throws Exception {
        FakeElm srv = new FakeElm();
        srv.slowSearch.add("010D");
        srv.start();
        TcpTransport t = new TcpTransport("127.0.0.1", srv.port(), 1000);
        try {
            t.open();
            ElmSession s = new ElmSession(t, 500, 2, 1000);
            s.setSearchTimeoutMs(5000);
            ElmSession.Reply r = s.send("010D");
            assertEquals("DATA", r.status);
            assertEquals(1, Collections.frequency(srv.received, "010D"));
        } finally {
            t.close();
            srv.srv.close();
        }
    }

    @Test
    public void tcpLoopbackFlagsAndPolling() throws Exception {
        FakeElm srv = new FakeElm();
        srv.start();
        Obd2VehicleProvider p = new Obd2VehicleProvider(new TcpTransport("127.0.0.1", srv.port(), 1000), 1000, 0);
        VehicleSnapshot s;
        try {
            s = p.snapshot(5L);
        } finally {
            p.close();
            srv.srv.close();
        }
        assertFalse(s.simulated); // transporte real => simulated false
        assertEquals("obd2_elm327", s.source);
        assertEquals(60f, s.speedKmh, 0.001f);
        assertEquals(1726f, s.rpm, 0.001f);
        assertEquals("partial", p.lastInfo().status);
        List<String> got = new ArrayList<>(srv.received);
        assertEquals(Arrays.asList(ObdGuard.INIT_SEQUENCE), got.subList(0, ObdGuard.INIT_SEQUENCE.length));
        for (String c : got) assertTrue(c, ObdGuard.ALLOWED.contains(c));
    }

    @Test
    public void tcpConnectionRefusedIsReportedNotThrown() throws Exception {
        ServerSocket tmp = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        int port = tmp.getLocalPort();
        tmp.close(); // porta livre => recusada
        Obd2VehicleProvider p = new Obd2VehicleProvider(new TcpTransport("127.0.0.1", port, 1000));
        VehicleSnapshot s = p.snapshot(0);
        assertEquals("transport_error", p.lastInfo().status);
        assertFalse(s.simulated);
        assertNull(s.speedKmh);
    }

    @Test
    public void tcpConstructorDoesNotConnect() {
        TcpTransport t = new TcpTransport("203.0.113.1", 1); // TEST-NET-3: jamais alcançado, nada conecta
        assertFalse(t.isConnected());
        new Obd2VehicleProvider(t);
        assertFalse(t.isConnected());
    }

    /** Transporte cujo write recusa 010C como a guarda faria (Blocked) e responde o resto como um ELM simples. */
    private static final class BlockingElm extends ElmTransport {
        String last = "";
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "blk"; }
        @Override public void open() {}
        @Override public void close() {}
        @Override protected void writeRaw(byte[] data) {
            last = new String(data, StandardCharsets.US_ASCII).trim();
            if (last.equals("010C")) throw new ObdException.Blocked("recusado no teste");
        }
        @Override protected byte[] readRaw(long timeoutMs) {
            String r = last.equals("010D") ? "410D3C\r\r>" : last.startsWith("AT") ? "OK\r\r>" : "NO DATA\r\r>";
            return r.getBytes(StandardCharsets.US_ASCII);
        }
    }

    @Test
    public void comandoRecusadoPelaGuardaNaoViraFalhaDeTransporteESeguePeloProximoPid() {
        Obd2VehicleProvider p = new Obd2VehicleProvider(new BlockingElm(), 200, 0);
        VehicleSnapshot s = p.snapshot(1000);
        assertNotNull(s);
        assertFalse("transport_error".equals(p.lastInfo().status));
        assertFalse("no_response".equals(p.lastInfo().status));
        assertEquals("unsupported", p.signals().get("rpm").quality);
        assertEquals(Float.valueOf(60f), p.signals().get("speed_kmh").value);   // o PID seguinte foi lido
        assertEquals(0, p.reinitCount());
    }

    /** ELM falso que conta open/close; opcionalmente falha a 1ª escrita como a GOC com vaga SPP presa. */
    private static final class GateElm extends ElmTransport {
        int opens, closes;
        String failWrite;     // mensagem do Transport lançado em toda escrita (null = ok)
        String last = "";
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "gate"; }
        @Override public void open() { opens++; }
        @Override public void close() { closes++; }
        @Override protected void writeRaw(byte[] data) {
            if (failWrite != null) throw new ObdException.Transport(failWrite);
            last = new String(data, StandardCharsets.US_ASCII).trim();
        }
        @Override protected byte[] readRaw(long timeoutMs) {
            String r = last.equals("010D") ? "410D3C\r\r>" : last.startsWith("AT") ? "OK\r\r>" : "NO DATA\r\r>";
            return r.getBytes(StandardCharsets.US_ASCII);
        }
    }

    private static final class FakeMcu implements br.os308.shell.vehicle.McuStateSource {
        Integer state;
        long uptime = 3_600_000L;
        @Override public Integer mcuState() { return state; }
        @Override public long uptimeMs() { return uptime; }
    }

    /** Campo 2026-12-05: nenhum connect durante a graça de 20 s após acordar; mcu_state=0 fecha o transporte. */
    @Test
    public void nenhumConnectDuranteAGracaEMcuStateZeroFechaOTransporte() {
        GateElm t = new GateElm();
        FakeMono clk = new FakeMono();
        FakeMcu mcu = new FakeMcu();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 200, 0, clk);
        p.setMcuStateSource(mcu);
        mcu.state = 1;                                   // ativa e conectada
        p.snapshot(1);
        assertEquals(1, t.opens);
        assertFalse("transport_error".equals(p.lastInfo().status));
        int closes0 = t.closes;
        mcu.state = 0;                                   // central dorme
        p.snapshot(2);
        assertEquals("standby", p.lastInfo().status);
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains("central em espera"));
        assertTrue("fecha o transporte para a GOC reiniciar limpa", t.closes > closes0);
        clk.advance(5000);
        p.snapshot(3);
        assertEquals(1, t.opens);                        // nada de connect em espera
        mcu.state = 1;                                   // acordou
        clk.advance(1000);
        p.snapshot(4);
        assertEquals("waiting_goc", p.lastInfo().status);
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains("aguardando a pilha Bluetooth da central iniciar"));
        clk.advance(18_000);
        p.snapshot(5);
        assertEquals("ainda na graça", 1, t.opens);
        assertEquals("waiting_goc", p.lastInfo().status);
        assertEquals(1000, p.nextWaitMs(p.lastInfo().status));
        clk.advance(2_001);                              // 20 s desde a transição
        p.snapshot(6);
        assertEquals("graça acabou: conecta", 2, t.opens);
        p.close();
    }

    /** Campo 2026-12-05: 1ª escrita sem prazo 2x seguidas = vaga SPP presa: mensagem própria e backoff >= 30 s. */
    @Test
    public void vagaSppPresaAposDuasPrimeirasEscritasSemPrazo() {
        GateElm t = new GateElm();
        t.failWrite = "falha de escrita: java.io.IOException: tempo esgotado ao escrever (3000 ms)";
        FakeMono clk = new FakeMono();
        Obd2VehicleProvider p = new Obd2VehicleProvider(t, 200, 0, clk);
        p.snapshot(1);
        assertEquals("transport_error", p.lastInfo().status);
        assertFalse(p.sppSlotStuck());
        assertFalse(p.lastInfo().detail.contains("vaga SPP"));
        assertTrue(p.nextWaitMs("transport_error") < 30_000);
        p.snapshot(2);
        assertTrue(p.sppSlotStuck());
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains(
                "vaga SPP da central presa — desligue e ligue o Bluetooth da central ou faça um ciclo de ignição"));
        assertTrue(p.nextWaitMs("transport_error") >= 30_000);
        // um ciclo de ACC (mcu_state muda) devolve a vaga: diagnóstico zerado
        FakeMcu mcu = new FakeMcu();
        p.setMcuStateSource(mcu);
        mcu.state = 1;
        p.snapshot(3);                                   // 1ª leitura (estado novo): zera e tenta de novo (1 falha)
        mcu.state = 0;
        p.snapshot(4);
        assertEquals("standby", p.lastInfo().status);
        assertFalse(p.sppSlotStuck());
        // escrita OK depois de falhas: sem vaga presa
        t.failWrite = null;
        mcu.state = 1;
        clk.advance(25_000);
        p.snapshot(5);
        clk.advance(25_000);
        p.snapshot(6);
        assertFalse(p.sppSlotStuck());
        assertFalse("transport_error".equals(p.lastInfo().status));
        p.close();
    }

    @Test
    public void provedorRecriadoHerdaALiberacaoParaNaoReocuparAVagaSpp() {
        Obd2VehicleProvider old = new Obd2VehicleProvider();
        Obd2VehicleProvider fresh = new Obd2VehicleProvider();
        fresh.inheritReleased(old);
        assertFalse(fresh.isReleased());
        old.release();
        fresh.inheritReleased(old);
        assertTrue(fresh.isReleased());
        fresh.resume();
        assertFalse(fresh.isReleased());
    }
}
