package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.vehicle.CallState;
import org.junit.Test;

/**
 * Encaixe das três colunas do 308 Audio a 1024x600 mdpi sem rolagem, com texto normal e 25% maior (modelo em
 * {@link Audio308Metrics}, mesmas constantes da tela; a captura no AVD/central é a evidência final), alvos de toque e leituras de estado.
 */
public class Audio308FitTest {
    @Test public void columnsFitWithoutScrollAtNormalAndLargeText() {
        for (float fs : new float[] {1.0f, 1.25f}) {
            int cols = Audio308Metrics.columnsHeight(fs);
            assertTrue("esquerda fs=" + fs + " " + Audio308Metrics.leftMin(fs) + ">" + cols, Audio308Metrics.leftMin(fs) <= cols);
            assertTrue("centro fs=" + fs + " " + Audio308Metrics.centerMin(fs) + ">" + cols, Audio308Metrics.centerMin(fs) <= cols);
            assertTrue("aba DSP fs=" + fs + " " + Audio308Metrics.dspTab(fs) + ">" + cols, Audio308Metrics.dspTab(fs) <= cols);
            assertTrue("direita fs=" + fs, Audio308Metrics.rightFixed(fs) + Audio308Metrics.LINE13_DP <= cols);
        }
        assertTrue(Audio308Metrics.rightStatusLines(1.0f) >= 3);
        assertTrue(Audio308Metrics.rightStatusLines(1.25f) >= 2);
    }

    @Test public void touchTargetsAreAtLeast48dp() {
        assertTrue(Audio308Metrics.BUTTON_DP >= 48);
        assertTrue(Audio308Metrics.LINE13_DP >= 13 && Audio308Metrics.LINE15_DP > Audio308Metrics.LINE13_DP);
    }

    @Test public void callAndReverseReadingsFailClosed() {
        assertEquals(Boolean.FALSE, Audio308ViewModel.callState(0, CallState.UNKNOWN));
        assertEquals(Boolean.FALSE, Audio308ViewModel.callState(null, CallState.IDLE));
        assertEquals(Boolean.TRUE, Audio308ViewModel.callState(5, CallState.IDLE));
        assertEquals(Boolean.TRUE, Audio308ViewModel.callState(0, CallState.RINGING));
        assertEquals(Boolean.TRUE, Audio308ViewModel.callState(4, CallState.UNKNOWN));
        assertNull(Audio308ViewModel.callState(null, CallState.UNKNOWN));
        assertNull(Audio308ViewModel.callState(99, null));
        assertEquals(Boolean.FALSE, Audio308ViewModel.reverseOf(0));
        assertEquals(Boolean.TRUE, Audio308ViewModel.reverseOf(1));
        assertNull(Audio308ViewModel.reverseOf(null));
    }

    @Test public void hubCallStateExpiresAfterTtl() {
        long ttl = Audio308ViewModel.CALL_TTL_MS;
        assertEquals(Boolean.FALSE, Audio308ViewModel.callState(null, CallState.IDLE, ttl));
        assertNull(Audio308ViewModel.callState(null, CallState.IDLE, ttl + 1));
        assertNull(Audio308ViewModel.callState(null, CallState.IDLE, -1));
        assertNull(Audio308ViewModel.callState(null, CallState.ACTIVE, ttl + 1));   // vencido: desconhecido, nunca "livre"
        assertEquals(Boolean.TRUE, Audio308ViewModel.callState(5, CallState.IDLE, ttl + 1));   // leitura crua do Settings continua valendo
    }

    @Test public void onlyManagedTypesMapToControls() {
        assertEquals(Audio308ViewModel.Id.BASS, Audio308ViewModel.idOfType(2));
        assertEquals(Audio308ViewModel.Id.TREBLE, Audio308ViewModel.idOfType(0));
        assertEquals(Audio308ViewModel.Id.LOUDNESS, Audio308ViewModel.idOfType(17));
        assertEquals(Audio308ViewModel.Id.HEAVY_BASS, Audio308ViewModel.idOfType(7));   // grave pesado: experimental, pelo mesmo gate/eqSet
        assertNull(Audio308ViewModel.idOfType(1));
        assertNull(Audio308ViewModel.idOfType(5));
    }
}
