package br.os308.shell.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.MonoClock;

public class KitPrefsTest {

    private static final class Mem implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private static final class FakeLink implements KitHub.Link {
        final String host;
        final CountDownLatch done = new CountDownLatch(1);
        final CountDownLatch ended = new CountDownLatch(1);
        volatile Thread thread;
        FakeLink(String host) { this.host = host; }
        @Override public void run() {
            thread = Thread.currentThread();
            try { done.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            ended.countDown();
        }
        @Override public void close() { done.countDown(); }
        @Override public String lastError() { return ""; }
    }

    private final Mem prefs = new Mem();
    private final List<FakeLink> links = new ArrayList<>();

    private KitHub hub() {
        return new KitHub(prefs, new KitHub.LinkFactory() {
            @Override public KitHub.Link create(String host, KitLink.Sink sink, KitLink.Clock clock) {
                FakeLink l = new FakeLink(host);
                links.add(l);
                return l;
            }
        }, MonoClock.SYSTEM, false);
    }

    private static void assertEnded(FakeLink l) throws InterruptedException {
        assertTrue(l.ended.await(2, TimeUnit.SECONDS));
        l.thread.join(2000);
        assertFalse(l.thread.isAlive());
        assertTrue(l.thread.isDaemon());
    }

    @Test public void desligadoNaoCriaLink() {
        prefs.putBool(KitHub.KEY_ENABLED, false);
        KitHub h = hub();
        h.refresh();
        h.refresh();
        assertFalse(h.running());
        assertTrue(links.isEmpty());
    }

    @Test public void ligarEDesligarVinteVezesFechaTudo() throws InterruptedException {
        KitHub h = hub();
        for (int i = 0; i < 20; i++) {
            prefs.putBool(KitHub.KEY_ENABLED, true);
            h.refresh();
            h.refresh();
            assertTrue(h.running());
            prefs.putBool(KitHub.KEY_ENABLED, false);
            h.refresh();
            assertFalse(h.running());
        }
        assertEquals(20, links.size());
        for (FakeLink l : links) assertEnded(l);
    }

    @Test public void trocaDeEnderecoReinicia() throws InterruptedException {
        prefs.putBool(KitHub.KEY_ENABLED, true);
        KitHub h = hub();
        h.refresh();
        prefs.putString(KitHub.KEY_HOST, "10.0.2.2");
        h.refresh();
        assertEquals(2, links.size());
        assertEquals("10.0.2.2", links.get(1).host);
        assertEnded(links.get(0));
        prefs.putBool(KitHub.KEY_ENABLED, false);
        h.refresh();
        assertEnded(links.get(1));
    }

    @Test public void autorizacaoGravadaERestaurada() {
        hub().authorize("can", "1a2b3c");
        assertEquals("1a2b3c", prefs.getString(KitHub.KEY_ID_PREFIX + "can", ""));
        KitHub again = hub();
        assertEquals("1a2b3c", again.store().allowedId("can"));
        assertNull(again.store().allowedId("ar"));
        again.authorize("can", null);
        assertNull(hub().store().allowedId("can"));
    }

    @Test public void sinalLigadoERestaurado() {
        KitSignal s = KitSignal.byKey("kmh");
        prefs.putString(KitHub.KEY_ON_PREFIX + s.key, "ON");
        assertEquals(KitGate.Mode.ON, hub().gate().mode(s));
    }
}
