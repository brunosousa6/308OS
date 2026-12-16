package br.os308.shell.connections;

import static org.junit.Assert.*;

import br.os308.shell.diagnostics.*;
import org.junit.Test;

public class SppStaleReporterTest {
    @Test public void publishesOnEdgeOnlyWithMaskedMac() {
        final long[] t = {5000};
        BlackBoxRing.Clock ck = new BlackBoxRing.Clock() { @Override public long monoMs() { return t[0]; } };
        BlackBoxBus.WallClock wc = new BlackBoxBus.WallClock() { @Override public long wallMs() { return t[0]; } };
        BlackBoxRing ring = new BlackBoxRing(1 << 20, 600_000L, ck);
        IncidentRecorder r = new IncidentRecorder(ring, 1000, 0, null);
        BlackBoxBus bus = new BlackBoxBus(ring, r, ck, wc, 16, false);
        SppStaleReporter rep = new SppStaleReporter(bus);
        ConnectionDevice ok = new ConnectionDevice("AA:BB:CC:DD:8D:C5", ConnectionRole.OBD, ConnectionState.ACTIVE, null, 1, null);
        ConnectionDevice st = new ConnectionDevice("AA:BB:CC:DD:8D:C5", ConnectionRole.OBD, ConnectionState.SPP_STUCK, "x", 2, null);
        rep.observe(ok); rep.observe(st); rep.observe(st);
        t[0] += 10; bus.drain();
        assertEquals(1, r.incidents().size());
        assertEquals(IncidentTrigger.SPP_STALE, r.incidents().get(0).trigger);
        assertFalse(r.incidents().get(0).detail.contains("AA:BB"));
    }
}
