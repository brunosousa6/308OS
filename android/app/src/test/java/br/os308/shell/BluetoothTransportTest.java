package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.VehicleProvider;

/** Transporte Bluetooth do ELM327 sem hardware: conector/link falsos (BluetoothSocket não existe na JVM). */
public class BluetoothTransportTest {
    private static final String MAC = "AA:BB:CC:DD:EE:0F";

    /** Link falso: entrada controlável (available() = 0 quando vazia) e saída capturada. */
    private static final class FakeLink implements BluetoothTransport.Link {
        final ByteArrayOutputStream wrote = new ByteArrayOutputStream();
        final StringBuilder pending = new StringBuilder();
        String autoReply; // resposta devolvida a cada escrita (simula o ELM327)
        volatile boolean closed;
        /** Simula o write() preso da GOC (campo 2026-12-01): trava até o socket ser fechado. */
        volatile boolean hangWrite;

        @Override public InputStream in() {
            return new InputStream() {
                @Override public int available() { synchronized (pending) { return pending.length(); } }
                @Override public int read() throws IOException {
                    synchronized (pending) {
                        if (pending.length() == 0) throw new IOException("sem dados");
                        char c = pending.charAt(0);
                        pending.deleteCharAt(0);
                        return c;
                    }
                }
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    int n = 0;
                    while (n < len && available() > 0) b[off + n++] = (byte) read();
                    return n;
                }
            };
        }

        @Override public OutputStream out() {
            return new OutputStream() {
                @Override public void write(int b) { wrote.write(b); }
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    long until = System.currentTimeMillis() + 20_000;
                    while (hangWrite && !closed && System.currentTimeMillis() < until) {
                        try { Thread.sleep(10); } catch (InterruptedException e) { throw new IOException(e); }
                    }
                    if (hangWrite) throw new IOException("socket fechado");
                    wrote.write(b, off, len);
                    if (autoReply != null) synchronized (pending) { pending.append(autoReply); }
                }
            };
        }

        @Override public void close() { closed = true; }

        String written() { return new String(wrote.toByteArray(), StandardCharsets.US_ASCII); }
    }

    private static final class FakeConnector implements BluetoothTransport.Connector {
        final FakeLink link = new FakeLink();
        final List<Boolean> attempts = new ArrayList<>();
        int failFirst;           // quantas tentativas lançam IOException
        RuntimeException fatal;  // lançada na 1ª tentativa (ex.: Bluetooth desligado)

        @Override public BluetoothTransport.Link open(String address, boolean secure, int timeoutMs) throws IOException {
            attempts.add(secure);
            if (fatal != null) throw fatal;
            if (attempts.size() <= failFirst) throw new IOException("connect falhou para " + address);
            return link;
        }
    }

    private static KeyValueStore prefs(final Map<String, Object> m) {
        return new KeyValueStore() {
            @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
            @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
            @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        };
    }

    // ------------------------------------------------------------------ fábrica / prefs
    @Test
    public void factoryChoosesBluetoothWhenPrefsSayBt() {
        Map<String, Object> m = new HashMap<>();
        m.put("obd_transport", "bt");
        m.put("obd_bt_addr", MAC);
        Obd2VehicleProvider p = Obd2VehicleProvider.fromPrefs(prefs(m));
        assertTrue(p.transport() instanceof BluetoothTransport);
        assertEquals("bt", p.transport().kind());
        assertFalse(p.transport().isSimulated());
        assertFalse(p.isSimulated());
        assertEquals(VehicleProvider.Status.AVAILABLE, p.status());
        assertFalse(p.description(), p.description().contains(MAC));
        assertTrue(p.description(), p.description().contains("EE:0F"));
    }

    @Test
    public void factoryKeepsTcpDefaultAndIgnoresBtAddressWhenKindIsNotBt() {
        Map<String, Object> m = new HashMap<>();
        m.put("obd_bt_addr", MAC);   // sem obd_transport => tcp (padrão), desligado
        assertNull(Obd2VehicleProvider.fromPrefs(prefs(m)).transport());
        m.put("obd_transport", "tcp");
        m.put("obd_tcp_enabled", true);
        m.put("obd_tcp_host", "203.0.113.9");
        assertEquals("tcp", Obd2VehicleProvider.fromPrefs(prefs(m)).transport().kind());
    }

    @Test
    public void btWithoutAddressIsUnavailableWithReason() {
        for (String addr : new String[] {null, "", "  "}) {
            Obd2VehicleProvider p = Obd2VehicleProvider.fromConfig("bt", addr, false, "", 0);
            assertNull(p.transport());
            assertEquals(VehicleProvider.Status.UNAVAILABLE, p.status());
            assertNotNull(p.unavailableReason());
            assertTrue(p.description(), p.description().contains("nenhum adaptador escolhido"));
            assertNull(p.read(1000L));
        }
        Obd2VehicleProvider bad = Obd2VehicleProvider.fromConfig("bt", "nao-e-mac", false, "", 0);
        assertEquals(VehicleProvider.Status.UNAVAILABLE, bad.status());
        assertTrue(bad.description(), bad.description().contains("inválido"));
    }

    // ------------------------------------------------------------------ máscara de MAC
    @Test
    public void describeMasksMacKeepingLastTwoOctets() {
        BluetoothTransport t = new BluetoothTransport(MAC.toLowerCase(), new FakeConnector(), 1000);
        assertEquals("bt:**:**:**:**:EE:0F", t.describe());
        assertFalse(t.describe().toUpperCase().contains("AA:BB:CC"));
        assertEquals("**:**:**:**:EE:0F", BluetoothTransport.maskAddress(MAC));
        assertEquals("**:**:**:**:**:**", BluetoothTransport.maskAddress("lixo"));
        assertTrue(BluetoothTransport.isValidAddress("00:1D:A5:68:98:8B"));
        assertFalse(BluetoothTransport.isValidAddress("00:1D:A5:68:98"));
        assertFalse(BluetoothTransport.isValidAddress(null));
        try { new BluetoothTransport("xx", new FakeConnector(), 1000); fail(); } catch (IllegalArgumentException expected) { /* ok */ }
    }

    /** Campo 2026-12-01: write() preso na GOC (23 s) agora respeita WRITE_TIMEOUT_MS, fecha o socket e falha. */
    @Test
    public void escritaPresaTemPrazoEFechaOSocket() {
        FakeConnector c = new FakeConnector();
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        t.open();
        c.link.hangWrite = true;
        long t0 = System.currentTimeMillis();
        try {
            t.sendLine("ATZ");
            fail();
        } catch (ObdException.Transport expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("tempo esgotado ao escrever"));
        }
        long took = System.currentTimeMillis() - t0;
        assertTrue("levou " + took + " ms", took < 6000);
        assertTrue(c.link.closed);
        assertFalse(t.isConnected());
    }

    // ------------------------------------------------------------------ guarda no transporte BT
    @Test
    public void guardBlocksWritesOverBluetoothTransport() {
        FakeConnector c = new FakeConnector();
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        t.open();
        for (String cmd : new String[] {"AT MA", "ATMA", "04", "0400", "2F", "3B", "08", "22F190", "ATPP FF SV 00", "010D\r04"}) {
            try { t.sendLine(cmd); fail(cmd); } catch (ObdException.Blocked expected) { /* ok */ }
            try { new ElmSession(t).send(cmd); fail(cmd); } catch (ObdException.Blocked expected) { /* ok */ }
        }
        assertEquals("", c.link.written());
        t.sendLine("01 0d");
        assertEquals("010D\r", c.link.written());
    }

    // ------------------------------------------------------------------ conexão / fallback
    @Test
    public void secureFailureFallsBackToInsecure() {
        FakeConnector c = new FakeConnector();
        c.failFirst = 1;
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        t.open();
        assertTrue(t.isConnected());
        assertEquals(java.util.Arrays.asList(true, false), c.attempts);
        t.open();   // idempotente
        assertEquals(2, c.attempts.size());
        t.close();
        assertFalse(t.isConnected());
        assertTrue(c.link.closed);
    }

    @Test
    public void bothFailuresReportMaskedMacOnly() {
        FakeConnector c = new FakeConnector();
        c.failFirst = 2;
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        try {
            t.open();
            fail();
        } catch (ObdException.Transport ex) {
            assertFalse(ex.getMessage(), ex.getMessage().contains(MAC));
            assertTrue(ex.getMessage(), ex.getMessage().contains("EE:0F"));
        }
        assertFalse(t.isConnected());
    }

    @Test
    public void bluetoothOffDoesNotTryInsecureFallback() {
        FakeConnector c = new FakeConnector();
        c.fatal = new ObdException.Transport("Bluetooth do sistema desligado");
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        try { t.open(); fail(); } catch (ObdException.Transport expected) { assertTrue(expected.getMessage().contains("desligado")); }
        assertEquals(1, c.attempts.size());
    }

    @Test
    public void closedTransportRejectsIo() {
        BluetoothTransport t = new BluetoothTransport(MAC, new FakeConnector(), 1000);
        try { t.read(10); fail(); } catch (ObdException.Transport expected) { /* ok */ }
        try { t.sendLine("ATZ"); fail(); } catch (ObdException.Transport expected) { /* ok */ }
    }

    // ------------------------------------------------------------------ E/S com timeout
    @Test
    public void readTimesOutQuicklyWhenNothingAvailable() {
        FakeConnector c = new FakeConnector();
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        t.open();
        long t0 = System.nanoTime();
        byte[] r = t.read(50);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        assertEquals(0, r.length);
        assertTrue("demorou " + ms + " ms", ms >= 40 && ms < 1000);
    }

    @Test
    public void sessionOverBluetoothFakeDecodesSpeedAndWritesOnlyAllowedCommands() {
        FakeConnector c = new FakeConnector();
        c.link.autoReply = "41 0D 3C\r\r>";
        BluetoothTransport t = new BluetoothTransport(MAC, c, 1000);
        t.open();
        ElmSession s = new ElmSession(t, 500, 0, 500);
        ElmSession.Reply r = s.send("010D");
        assertEquals("DATA", r.status);
        assertEquals(60f, ElmSession.decodeReply(r).value, 0.001f);
        assertEquals("010D\r", c.link.written());
    }

    @Test
    public void providerOverBluetoothIsRealNotSimulated() {
        FakeConnector c = new FakeConnector();
        c.link.autoReply = "NO DATA\r\r>";
        Obd2VehicleProvider p = new Obd2VehicleProvider(new BluetoothTransport(MAC, c, 1000), 300, 0);
        try {
            br.os308.shell.vehicle.VehicleSnapshot s = p.snapshot(1000L);
            assertFalse(s.simulated);
            assertEquals(Obd2VehicleProvider.SOURCE_REAL, s.source);
            assertNotNull(p.lastInfo());
            assertEquals("bt:**:**:**:**:EE:0F", p.lastInfo().transport);
            for (String w : c.link.written().split("\r"))
                if (!w.isEmpty()) assertTrue(w, br.os308.shell.vehicle.ObdGuard.ALLOWED.contains(w));
        } finally { p.close(); }
    }
}
