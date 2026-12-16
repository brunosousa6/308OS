package br.os308.shell.screens.diag;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.vehicle.TripSegment;

public class DiagFormatTest {
    @Test public void ago() {
        assertEquals("agora", DiagFormat.ago(-5));
        assertEquals("há 12 s", DiagFormat.ago(12000));
        assertEquals("há 3 min", DiagFormat.ago(190000));
        assertEquals("há 2 h", DiagFormat.ago(7300000));
    }

    @Test public void wheelRowAndRoute() {
        assertEquals("não encaminhado", DiagFormat.route(null));
        assertEquals("#4 · tecla 7 · tipo — · FIRST · rota: não encaminhado · agora",
                DiagFormat.wheelRow(4, "7", null, "FIRST", "", 0));
        assertTrue(DiagFormat.bridgeState(false).contains("DESLIGADA"));
        assertTrue(DiagFormat.bridgeState(true).contains("LIGADA"));
        assertTrue(DiagFormat.WHEEL_TWO_TAPS_NOTE.contains("pendente de captura de campo"));
    }

    @Test public void incidentRow() {
        assertEquals("SPP_STALE · há 5 s · 1 evento · x", DiagFormat.incidentRow("SPP_STALE", 5000, 1, "x"));
        assertEquals("CAN_AGE · agora · 0 eventos", DiagFormat.incidentRow("CAN_AGE", 0, 0, null));
    }

    @Test public void mergeSortsAndDedupes() {
        BlackBoxEvent a = new BlackBoxEvent(1, 30, "s", "t", "p");
        BlackBoxEvent b = new BlackBoxEvent(1, 10, "s", "t", "p");
        List<List<BlackBoxEvent>> g = new ArrayList<List<BlackBoxEvent>>();
        g.add(Arrays.asList(a, b));
        g.add(Arrays.asList(b, null));
        g.add(null);
        List<BlackBoxEvent> m = DiagFormat.mergeEvents(g);
        assertEquals(2, m.size());
        assertEquals(10, m.get(0).monoMs);
        assertEquals(0, DiagFormat.mergeEvents(null).size());
    }

    @Test public void exportGate() {
        assertEquals("bloqueado em ré", DiagFormat.exportBlockReason(true, 5));
        assertEquals("nada a exportar", DiagFormat.exportBlockReason(false, 0));
        assertNull(DiagFormat.exportBlockReason(false, 1));
    }

    @Test public void segments() {
        assertEquals("#0 · 1.0 km · sem dado de combustível", DiagFormat.segmentRow(new TripSegment(0, 0, 1.0, 0, 0)));
        assertEquals("#1 · 1.0 km · 10.0 km/L · cobertura 100%", DiagFormat.segmentRow(new TripSegment(1, 0, 1.0, 0.1, 1.0)));
        assertTrue(DiagFormat.calibration(null, 0, Double.NaN, Double.NaN).contains("sem amostrador"));
        assertTrue(DiagFormat.calibration("AMOSTRA_INSUFICIENTE", 1, Double.NaN, Double.NaN).contains("fator —"));
    }

    @Test public void voltage() {
        assertEquals("SEM FONTE", DiagFormat.voltageState(null, false, false));
        assertEquals(DiagFormat.NO_VOLTAGE, DiagFormat.voltageText(null, false, false));
        assertEquals("LIVE", DiagFormat.voltageState(12.6f, false, false));
        assertEquals("SIMULADO", DiagFormat.voltageState(12.6f, true, false));
        assertEquals("STALE", DiagFormat.voltageState(12.6f, false, true));
        assertEquals("12.6 V · LIVE", DiagFormat.voltageText(12.6f, false, false));
        assertTrue(DiagFormat.voltageText(null, false, true).contains("STALE"));
    }
}
