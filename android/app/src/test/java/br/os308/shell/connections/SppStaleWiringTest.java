package br.os308.shell.connections;

import static org.junit.Assert.assertEquals;

import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.PhoneLink;
import br.os308.shell.diagnostics.BlackBoxBus;
import br.os308.shell.diagnostics.BlackBoxRing;
import br.os308.shell.diagnostics.IncidentRecorder;
import br.os308.shell.diagnostics.IncidentTrigger;
import org.junit.Test;

/** Ligação presenter -> SppStaleReporter: sem repórter nada acontece (padrão); com repórter, uma vez por borda e sem MAC. */
public class SppStaleWiringTest {
    private static ConnectionDashboardPresenter stuck() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink("AA:BB:CC:DD:33:20", PhoneLink.CONNECTED, 1_000);
        p.onObdSignal(ObdSignal.CONNECTING, 2_000);
        p.onObdSignal(ObdSignal.CONNECTED, 3_000);
        p.onObdPid(4_000);
        p.onPhoneLink("AA:BB:CC:DD:33:20", PhoneLink.PAIRED, 99_000);
        p.onPhoneLink("AA:BB:CC:DD:33:20", PhoneLink.CONNECTED, 100_000);
        p.onObdSignal(ObdSignal.DISCONNECTED, 102_000);
        p.onObdSignal(ObdSignal.CONNECTING, 110_000);
        p.onObdConnectTimeout(120_000);
        p.onObdSignal(ObdSignal.CONNECTING, 130_000);
        p.onObdConnectTimeout(140_000);
        return p;
    }

    private static final long[] T = {5000};
    private final BlackBoxRing.Clock ck = new BlackBoxRing.Clock() { @Override public long monoMs() { return T[0]; } };
    private final BlackBoxRing ring = new BlackBoxRing(1 << 20, 600_000L, ck);
    private final IncidentRecorder rec = new IncidentRecorder(ring, 1000, 0, null);
    private final BlackBoxBus bus = new BlackBoxBus(ring, rec, ck, new BlackBoxBus.WallClock() {
        @Override public long wallMs() { return T[0]; }
    }, 16, false);

    @Test public void defaultNoReporter_noEffect() {
        ConnectionDashboardPresenter p = stuck();
        p.snapshot(141_000, false, false);
        T[0] += 10;
        bus.drain();
        assertEquals(0, rec.incidents().size());
        assertEquals(0, rec.pendingCount());
    }

    @Test public void withReporter_triggersOncePerEdge() {
        ConnectionDashboardPresenter p = stuck();
        p.setStaleReporter(new SppStaleReporter(bus));
        p.snapshot(141_000, false, false);
        p.snapshot(142_000, false, false);
        T[0] += 10;
        bus.drain();
        assertEquals(1, rec.incidents().size());
        assertEquals(IncidentTrigger.SPP_STALE, rec.incidents().get(0).trigger);
    }
}
