package br.os308.shell.connections;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.PhoneLink;
import br.os308.shell.diagnostics.BlackBoxBus;
import br.os308.shell.diagnostics.BlackBoxRing;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.diagnostics.IncidentRecorder;
import br.os308.shell.diagnostics.IncidentTrigger;

/** T10 gap 2: ciclo de vida do hub x repórter SPP_STALE no presenter (zerado apos shutdown; injetado preservado). */
public class ConnectionDashboardStaleHubTest {

    @After public void tearDown() { DiagnosticsHub.shutdown(); }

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

    /** Hub encerrado: nenhum publicador do presenter escreve no bus antigo (fila nao cresce, worker morto). */
    @Test public void aposShutdownDoHub_presenterNaoPublicaNoBusAntigo() {
        DiagnosticsHub.shutdown();
        DiagnosticsHub h = DiagnosticsHub.create();
        ConnectionDashboardPresenter p = stuck();
        p.snapshot(141_000, false, false);       // com hub vivo: repórter criado a partir do hub
        DiagnosticsHub.shutdown();               // hub morre: staleBus/staleReporter devem zerar
        int depois = h.bus().queued();
        p.snapshot(142_000, false, false);
        p.snapshot(143_000, false, false);
        assertEquals(depois, h.bus().queued());
    }

    /** Hub recriado depois do shutdown: o presenter adota o novo bus (uma borda nova). */
    @Test public void hubRecriado_presenterAdotaNovoBus() {
        DiagnosticsHub.shutdown();
        ConnectionDashboardPresenter p = stuck();
        DiagnosticsHub h1 = DiagnosticsHub.create();
        p.snapshot(141_000, false, false);
        DiagnosticsHub.shutdown();
        p.snapshot(142_000, false, false);       // sem hub: nada
        DiagnosticsHub h2 = DiagnosticsHub.create();
        p.snapshot(143_000, false, false);       // novo hub: uma borda nova no bus novo
        assertEquals(0, h1.bus().queued());
        DiagnosticsHub.shutdown();               // flush do worker do h2 antes de ler a ring
        int n = 0;
        for (br.os308.shell.diagnostics.BlackBoxEvent e
                : h2.ring().snapshot(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2)) if ("SPP_STALE".equals(e.type)) n++;
        assertEquals(1, n);
    }

    /** Repórter injetado por setStaleReporter continua valendo com hub nulo (nao e zerado). */
    @Test public void reporterInjetado_sobreviveAoHubNulo() {
        ConnectionDashboardPresenter p = stuck();
        p.setStaleReporter(new SppStaleReporter(bus));
        DiagnosticsHub.shutdown();               // hub nulo
        p.snapshot(141_000, false, false);
        p.snapshot(142_000, false, false);
        T[0] += 10;
        bus.drain();
        assertEquals(1, rec.incidents().size());
        assertEquals(IncidentTrigger.SPP_STALE, rec.incidents().get(0).trigger);
    }
}
