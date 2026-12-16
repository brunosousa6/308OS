package br.os308.shell.diagnostics;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class DiagnosticsHubTest {
    @After public void tearDown() { DiagnosticsHub.shutdown(); }

    @Test public void withoutHub_publishersAreNoOps() {
        DiagnosticsHub.shutdown();
        assertNull(DiagnosticsHub.peek());
        DiagnosticsHub.publish("x", "y", "z");
        DiagnosticsHub.trigger(IncidentTrigger.CAN_AGE, "x", "z");
        DiagnosticsHub.setReversing(true);
        assertNull(DiagnosticsHub.peek());   // nada foi criado por efeito colateral
    }

    @Test public void createIsIdempotent_andShutdownClears() {
        DiagnosticsHub a = DiagnosticsHub.create();
        assertNotNull(a);
        assertSame(a, DiagnosticsHub.create());
        assertSame(a, DiagnosticsHub.peek());
        DiagnosticsHub.shutdown();
        assertNull(DiagnosticsHub.peek());
    }

    @Test public void publishAndTriggerReachTheBus() {
        DiagnosticsHub h = new DiagnosticsHub(false);
        assertTrue(h.bus().publish("wheel", "WHEEL_NWD", "src=NWD_BROADCAST"));
        assertTrue(h.bus().trigger(IncidentTrigger.OBD_AGE, "vehicle", "x"));
        h.bus().drain();
        assertFalse(h.ring().snapshot(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2).isEmpty());
    }

    @Test public void ageEdge_firesOnceAndRearms() {
        AgeEdge e = new AgeEdge();
        assertFalse(e.update(false));
        assertTrue(e.update(true));
        assertFalse(e.update(true));
        assertFalse(e.update(false));
        assertTrue(e.update(true));
    }

    @Test public void lastOwnerFinishingShutsDown_relaunchKeepsHub() {
        DiagnosticsHub.shutdown();
        DiagnosticsHub a = DiagnosticsHub.acquire();      // Activity velha
        DiagnosticsHub.acquire();                          // Activity nova (finish + relançamento)
        DiagnosticsHub.release(true);                      // velha morre tarde
        assertSame(a, DiagnosticsHub.peek());
        DiagnosticsHub.release(false);                     // recreate(): não encerra
        assertSame(a, DiagnosticsHub.peek());
        DiagnosticsHub.acquire();
        DiagnosticsHub.release(true);
        assertNull(DiagnosticsHub.peek());
    }

    @Test public void shutdownJoinsWorkerWithoutRacing() {
        DiagnosticsHub h = DiagnosticsHub.create();
        h.bus().publish("a", "b", "c");
        DiagnosticsHub.shutdown();
        assertNull(DiagnosticsHub.peek());
    }
}
