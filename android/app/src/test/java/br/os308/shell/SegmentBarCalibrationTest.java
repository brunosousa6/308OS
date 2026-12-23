package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

import br.os308.shell.core.Shortcuts;
import br.os308.shell.widget.SegmentBar;

/**
 * C06: "Calibração" e "Caixa-preta" fazem parte do grupo Carro &gt; Mais (mesma aba acesa, mesma pílula) e podem virar
 * atalho da Início; os membros antigos do Mais continuam no mesmo lugar e o grupo Mídia segue intocado.
 */
public class SegmentBarCalibrationTest {
    private static final String[][] CAR = SegmentBar.groupOf("trip");

    @Test public void calibEBlackboxFicamNaAbaMaisDoCarro() {
        assertEquals(CAR, SegmentBar.groupOf("calib"));
        assertEquals(CAR, SegmentBar.groupOf("blackbox"));
        assertEquals(4, SegmentBar.indexIn(CAR, "calib"));      // mesma posição da aba "Mais" (4 desde o C39: Caixa CAN entra antes)
        assertEquals(4, SegmentBar.indexIn(CAR, "blackbox"));
    }

    @Test public void membrosAntigosDoMaisContinuamNoMesmoLugar() {
        for (String key : new String[] {"obd", "charts", "maint", "diag", "bordoraw", "rom", "parking", "perf", "kit"}) {
            assertEquals(key, CAR, SegmentBar.groupOf(key));
            assertEquals(key, 4, SegmentBar.indexIn(CAR, key));
        }
        assertNull(SegmentBar.groupOf("home"));
        assertEquals(3, SegmentBar.indexIn(SegmentBar.groupOf("eq"), "eq"));   // Mídia segue com as 5 abas
    }

    @Test public void atalhosDaInicioAceitamAsDuasTelas() {
        assertTrue(Shortcuts.valid(Shortcuts.screenId("calib")));
        assertTrue(Shortcuts.valid(Shortcuts.screenId("blackbox")));
        assertEquals("Calibração", Shortcuts.screenLabel("calib"));
        assertEquals("Caixa-preta", Shortcuts.screenLabel("blackbox"));
        assertTrue(Shortcuts.screenKeys().contains("calib"));
        assertTrue(Shortcuts.screenKeys().contains("blackbox"));
        assertEquals(Arrays.asList("s:calib", "s:blackbox"), Shortcuts.parse("s:calib,s:blackbox"));
    }
}
