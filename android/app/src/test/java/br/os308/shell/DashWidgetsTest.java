package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.widget.ConsumptionBar;
import br.os308.shell.widget.DashGauge;

public class DashWidgetsTest {
    @Test public void fracLimitaENuloViraZero() {
        assertEquals(0f, DashGauge.frac(null, 220f), 0f);
        assertEquals(0.5f, DashGauge.frac(110f, 220f), 1e-6f);
        assertEquals(1f, DashGauge.frac(300f, 220f), 0f);
        assertEquals(0f, DashGauge.frac(-5f, 220f), 0f);
        assertEquals(0f, DashGauge.frac(10f, 0f), 0f);
    }

    @Test public void textosDoCentroNaoInventamValor() {
        assertEquals("—", DashGauge.speedText(null));
        assertEquals("77", DashGauge.speedText(76.6f));
        assertEquals("— rpm", DashGauge.rpmText(null));
        assertEquals("820 rpm", DashGauge.rpmText(817f));
    }

    @Test public void barraAvisaSoAbaixoDaMediaConhecida() {
        assertTrue(ConsumptionBar.belowAverage(8f, 11f));
        assertFalse(ConsumptionBar.belowAverage(12f, 11f));
        assertFalse(ConsumptionBar.belowAverage(8f, null));
        assertFalse(ConsumptionBar.belowAverage(null, 11f));
    }
}
