package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import br.os308.shell.FakeMono;

/** Aviso antecipado de chamada pelo log do daemon da NWD: linhas com o formato visto em campo, sem dado pessoal. */
public class CallLogWatchTest {
    private static final String DIAL = "E/nwdbt   ( 4256): CIEV----callsetup = 2 ,connect(1) CurCall(0) OtherCall(0)----";
    private static final String RING = "E/nwdbt   ( 4256): CIEV----callsetup = 1 ,connect(1) CurCall(0) OtherCall(0)----";
    private static final String DONE = "E/nwdbt   ( 4256): CIEV----callsetup = 0 ,connect(1) CurCall(1) OtherCall(0)----";
    private static final String TALK = "E/nwdbt   ( 4256): hfp_query_clcc_delay time[10] talking[2]";

    private final CallGuard guard = new CallGuard(new FakeMono());
    private final FakeMono clock = new FakeMono(50_000);
    private boolean needed = true;

    private CallLogWatch watch(NwdTripLog.Source s) {
        return new CallLogWatch(s, guard, clock, new CallMonitor.Needed() {
            @Override public boolean needed() { return needed; }
        });
    }

    private static InputStream lines(String... l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(s).append('\n');
        return new ByteArrayInputStream(b.toString().getBytes());
    }

    @Test public void soAsLinhasDeInicioDeChamadaCasam() {
        assertEquals(CallState.DIALING, CallLogWatch.parse(DIAL));
        assertEquals(CallState.RINGING, CallLogWatch.parse(RING));
        assertEquals(CallState.ACTIVE, CallLogWatch.parse(TALK));
        assertNull("fim de discagem não é início", CallLogWatch.parse(DONE));
        assertNull("tocando já vem do callsetup = 1", CallLogWatch.parse("E/nwdbt: hfp_query_clcc_delay time[10] talking[3]"));
        assertNull(CallLogWatch.parse("E/nwdbt: +CIND: (\"call\",(0,1)),(\"callsetup\",(0-3)),(\"service\",(0-1))"));
        assertNull(CallLogWatch.parse("E/nwdbt: send_talking 0"));
        assertNull(CallLogWatch.parse("E/nwdbt: #####ALREADY ACK(1)#####"));
        assertNull(CallLogWatch.parse(null));
    }

    @Test public void discagemPausaNaHoraESegueSeguraAteAChaveMudar() throws Exception {
        assertEquals(2, watch(null).read(lines("E/nwdbt: #####ALREADY ACK(1)#####", DIAL)));
        assertTrue(guard.paused(clock.nowMs()));
        clock.advance(100);
        guard.onState(CallState.IDLE, clock.nowMs());      // key_bt_state ainda atrasada
        assertFalse(guard.paused(clock.nowMs()));
        clock.advance(215);                                 // pior atraso visto em campo: 315 ms
        assertTrue("assentamento segura a reabertura", guard.settleRemainingMs(clock.nowMs()) > 9_000);
        guard.onState(CallState.DIALING, clock.nowMs());
        assertTrue(guard.paused(clock.nowMs()));
    }

    @Test public void semObdBluetoothNaoMexeNoGuarda() throws Exception {
        needed = false;
        watch(null).read(lines(DIAL, TALK));
        assertEquals(0, guard.episodes());
    }

    @Test public void repeticaoNaMesmaChamadaEUmEpisodioSo() throws Exception {
        watch(null).read(lines(DIAL, TALK, TALK));
        assertEquals(1, guard.episodes());
    }

    @Test public void fechaAFonteEParaQuandoInterrompido() throws Exception {
        final CountDownLatch closed = new CountDownLatch(1);
        Thread t = new Thread(watch(new NwdTripLog.Source() {
            @Override public InputStream open() throws IOException { return lines(TALK); }
            @Override public void close() { closed.countDown(); }
        }));
        t.start();
        assertTrue(closed.await(3, TimeUnit.SECONDS));
        t.interrupt();
        t.join(3000);
        assertFalse(t.isAlive());
        assertEquals(1, guard.episodes());
    }

    /** Fluxo que cai logo espera cada vez mais, mesmo tendo entregado linhas; sessão longa volta ao mínimo. */
    @Test public void esperaCresceQuandoOFluxoCaiLogo() {
        long b = CallLogWatch.MIN_BACKOFF_MS;
        for (int i = 0; i < 10; i++) b = CallLogWatch.nextBackoff(b, 200);
        assertEquals(CallLogWatch.MAX_BACKOFF_MS, b);
        assertEquals(CallLogWatch.MIN_BACKOFF_MS, CallLogWatch.nextBackoff(b, CallLogWatch.MAX_BACKOFF_MS));
    }
}
