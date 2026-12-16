package br.os308.shell;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarInfo;

/** T10 gap 1: gatilho CAN_AGE so na borda fresco -> vencido, armado so apos ver quadro fresco. */
public class NwdCanAgeEdgeTest {

    @After public void tearDown() { DiagnosticsHub.shutdown(); }

    static final class FakeLink implements NwdCanLink {
        NwdCanLink.Sink sink;
        @Override public boolean servicePresent() { return true; }
        @Override public State state() { return State.IDLE; }
        @Override public String stateDetail() { return "detalhe"; }
        @Override public void start(Sink s) { sink = s; }
        @Override public void stop() { sink = null; }
    }

    private static NwdCarInfo frame(long at) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = at;
        c.instantanSpeed = 72;
        c.engineSpeed = 2100;
        c.accStatus = 1;
        c.gear = 2;
        return c;
    }

    /** Encerra o hub (flush do bus) e conta eventos do tipo na ring. Chamar uma vez por teste. */
    private static int countCanAge(DiagnosticsHub h) {
        DiagnosticsHub.shutdown();
        List<BlackBoxEvent> all = h.ring().snapshot(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2);
        int n = 0;
        for (BlackBoxEvent e : all) if ("CAN_AGE".equals(e.type)) n++;
        return n;
    }

    @Test public void primeiroQuadroJaVencido_naoDisparaCanAge() {
        DiagnosticsHub h = DiagnosticsHub.create();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(frame(0));
        p.read(100_000, 100_000);      // ja vencido (> 30 s) desde o 1o quadro
        p.read(101_000, 101_000);
        assertEquals(0, countCanAge(h));
    }

    @Test public void freshoParaVencido_disparaUmaVez_enaoRepeteAoContinuarVencido() {
        DiagnosticsHub h = DiagnosticsHub.create();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(frame(1000));
        p.read(2000, 2000);            // fresco: arma
        p.read(40_000, 40_000);        // vencido: borda
        p.read(41_000, 41_000);        // continua vencido: nao repete
        p.read(90_000, 90_000);
        assertEquals(1, countCanAge(h));
    }

    @Test public void rearmaAoVoltarFrescoEDisparaDeNovoNaProximaBorda() {
        DiagnosticsHub h = DiagnosticsHub.create();
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(frame(1000));
        p.read(2000, 2000);
        p.read(40_000, 40_000);        // borda 1
        l.sink.onCarInfo(frame(90_000));
        p.read(91_000, 91_000);        // fresco de novo: rearma
        p.read(130_000, 130_000);      // borda 2
        assertEquals(2, countCanAge(h));
    }
}
