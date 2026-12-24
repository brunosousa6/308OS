package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.diagnostics.BlackBoxRedactor;
import br.os308.shell.diagnostics.IncidentTrigger;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/** K11: gatilhos do kit na borda, com rearme, e texto sem endereço. Dados sintéticos. */
public class KitIncidentTest {
    private static final String IP = "192.0.2.17";
    private final ObdRouteWiringTest.Mem prefs = new ObdRouteWiringTest.Mem();
    private final List<String> fired = new ArrayList<>();
    private KitLink.Sink sink;
    private KitHub hub;
    private long now = 1_000, seq;

    @Before public void setUp() {
        prefs.putBool(KitHub.KEY_ENABLED, true);
        prefs.putString(KitHub.KEY_ID_PREFIX + "can", "a1b2c3");
        hub = new KitHub(prefs, new KitHub.LinkFactory() {
            @Override public KitHub.Link create(String host, KitLink.Sink s, KitLink.Clock c) {
                sink = s;
                return new KitHub.Link() {
                    @Override public void run() { }
                    @Override public void close() { }
                    @Override public String lastError() { return ""; }
                };
            }
        }, new MonoClock() { @Override public long nowMs() { return now; } }, false);
        hub.incidents = (t, p) -> fired.add(t.name() + " " + p);
        hub.refresh();
    }

    /** n segundos: snapshot do CAN com o ACC dado e, se o módulo fala, um pacote. */
    private void run(int seconds, boolean talking, Boolean acc) {
        for (int i = 0; i < seconds; i++) {
            now += 1_000;
            if (talking) sink.onPacket(KitStoreTest.can(1, ++seq, "\"kmh\":10"), IP, now);
            VehicleSnapshot can = new VehicleSnapshot();
            can.accHeld = acc;
            hub.merge(can, null, now, now);
            hub.tick();
        }
    }

    @Test public void caladoComCarroLigadoUmaVezERearma() {
        run(3, true, true);
        run(4, false, true);
        assertTrue(fired.isEmpty());
        run(30, false, true);
        assertEquals(1, fired.size());
        assertEquals("KIT_STALE modulo=can; sinal=-; kit=-; ref=-", fired.get(0));
        run(3, true, true);
        run(10, false, true);
        assertEquals(2, fired.size());
    }

    @Test public void semCarroLigadoConhecidoNaoDispara() {
        run(3, true, true);
        run(30, false, false);
        run(30, false, true);   // ligou depois de o módulo já estar calado
        run(3, true, null);
        run(30, false, null);
        assertTrue(fired.isEmpty());
    }

    @Test public void desautorizarOuDesligarNaoEModuloCalado() {
        run(3, true, true);
        hub.authorize("can", null);
        run(20, false, true);
        hub.authorize("can", "a1b2c3");
        run(3, true, true);
        prefs.putBool(KitHub.KEY_ENABLED, false);
        hub.refresh();
        prefs.putBool(KitHub.KEY_ENABLED, true);
        hub.refresh();
        run(20, false, true);
        assertTrue(fired.isEmpty());
    }

    @Test public void sinalQueCaiSozinhoViraUmIncidenteSemEndereco() {
        prefs.putString(KitHub.KEY_ON_PREFIX + KitSignal.KMH.key, "ON");
        hub.gate().restore(KitSignal.KMH, "ON");
        for (int i = 0; i < 120; i++) {
            now += 1_000;
            sink.onPacket(KitStoreTest.can(1, ++seq, "\"kmh\":90"), IP, now);
            VehicleSnapshot can = new VehicleSnapshot();
            can.speedKmh = 42.6f;
            can.carSignals.put("speed_kmh", new VehicleSnapshot.Signal("speed_kmh", 42.6f, now, now, 0, 3000, "NWD", "ok",
                    SignalBank.State.LIVE));
            hub.merge(can, null, now, now);
        }
        assertEquals(1, fired.size());
        String text = fired.get(0);
        assertEquals("KIT_DIVERGED modulo=can; sinal=kmh; kit=90.0; ref=42.6", text);
        assertEquals(text, BlackBoxRedactor.redact(text));
        assertFalse(text.contains(IP));
    }

    @Test public void redatorTiraIpENomeDaRede() {
        String safe = BlackBoxRedactor.redact("KIT_STALE " + IP + " nome da rede: REDE-FICTICIA");
        assertFalse(safe.contains(IP));
        assertFalse(safe.contains("REDE-FICTICIA"));
    }

    @Test public void gatilhosExistem() {
        assertNotNull(IncidentTrigger.valueOf("KIT_STALE"));
        assertNotNull(IncidentTrigger.valueOf("KIT_DIVERGED"));
    }
}
