package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.vehicle.ConsumptionDisplay;
import br.os308.shell.vehicle.ConsumptionDisplay.Result;
import org.junit.Test;

/** km/L sempre como leitura principal (campo 2026-12-06). */
public class ConsumptionDisplayTest {
    @Test public void emMovimentoUsaInstantaneoKmL() {
        Result r = ConsumptionDisplay.choose(true, 12.34, 10.0, null);
        assertEquals("12,3 km/L", r.primary);
        assertEquals("", r.tag);
    }

    @Test public void paradoPadraoMostraMediaKmLComLhPequeno() {
        Result r = ConsumptionDisplay.choose(true, null, 9.87, 0.8);
        assertEquals("9,9 km/L", r.primary);
        assertEquals("média", r.tag);
        assertEquals("0,8 L/h", r.secondary);
    }

    @Test public void paradoPreferenciaLhMantemLhPrincipalEMediaSecundaria() {
        Result r = ConsumptionDisplay.choose(false, null, 9.87, 0.8);
        assertEquals("0,8 L/h", r.primary);
        assertEquals("média 9,9 km/L", r.secondary);
    }

    @Test public void paradoSemMediaCaiParaLhEsemDadoMostraTraco() {
        assertEquals("0,8 L/h", ConsumptionDisplay.choose(true, null, null, 0.8).primary);
        assertEquals("—", ConsumptionDisplay.choose(true, null, null, null).primary);
        assertEquals("0,0 L/h", ConsumptionDisplay.choose(false, null, 5.0, 0.0).primary);   // cut-off legítimo
    }
}
