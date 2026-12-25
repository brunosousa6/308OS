package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.screens.CalibrationPanel;
import br.os308.shell.vehicle.NwdTripStore;

/**
 * C07: modelo puro do painel de calibração ao vivo — cada motivo explica o seu "—" e dado restaurado/simulado nunca
 * vira medição. Só números sintéticos aqui (nenhum quadro de carro).
 */
public class CalibrationPanelModelTest {

    private static CalibrationPanel.Model.Quadro quadro(boolean restaurado, boolean simulado, long idadeMs, double km, double l100) {
        return new CalibrationPanel.Model.Quadro(restaurado, simulado, idadeMs, km, l100);
    }

    private static CalibrationPanel.Model.Quadro quadro(boolean restaurado, boolean simulado, long idadeMs, Double km, Double l100) {
        return new CalibrationPanel.Model.Quadro(restaurado, simulado, idadeMs, km, l100);
    }

    @Test public void semQuadroDaTripAExplicaOTraco() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(null, true, 0, null);
        assertNull(m.km);
        assertNull(m.l100);
        assertNull(m.litrosOem);
        assertEquals(CalibrationPanel.Model.Motivo.SEM_QUADRO, m.motivo);
        assertTrue(m.linhaKm().contains("sem leitura da Trip A"));
        assertTrue(m.linhaJanela().contains("—"));
    }

    @Test public void quadroVencidoExplicaOTraco() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, NwdTripStore.TTL_MS + 1, 10, 5), true, 0, null);
        assertEquals(CalibrationPanel.Model.Motivo.VENCIDO, m.motivo);
        assertTrue(m.linhaKm().contains("leitura antiga"));
        assertEquals(CalibrationPanel.Model.Motivo.VENCIDO,
                CalibrationPanel.Model.of(quadro(false, false, -1, 10, 5), true, 0, null).motivo);   // idade negativa também vence
    }

    @Test public void janelaCurtaMostraKmQueFalta() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, 1000, 3.2, 5.0), true, 0, null);
        assertTrue(m.janelaCurta);
        assertEquals(1.8, m.kmFaltam, 1e-9);
        assertTrue(m.linhaJanela().contains("janela curta"));
        assertTrue(m.linhaJanela().contains("1,8 km"));
    }

    @Test public void obdDesligadoExplicaOTracoDaBase() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, 1000, 10, 5), false, 0, null);
        assertEquals(CalibrationPanel.Model.Motivo.OBD_DESLIGADO, m.motivoBase);
        assertTrue(m.linhaBase().contains("OBD desligado"));
    }

    @Test public void dadoRestauradoNuncaViraMedicao() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(true, false, 0, 10, 5), true, 0, null);
        assertNull(m.km);
        assertEquals(CalibrationPanel.Model.Motivo.SEM_QUADRO, m.motivo);
    }

    @Test public void dadoSimuladoNuncaViraMedicao() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, true, 0, 10, 5), true, 0, null);
        assertNull(m.km);
        assertEquals(CalibrationPanel.Model.Motivo.SEM_QUADRO, m.motivo);
    }

    @Test public void janelaComMinimoAtingidoNaoECurta() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, 1000, 5.0, 5), true, 0, null);
        assertFalse(m.janelaCurta);
        assertEquals(0.0, m.kmFaltam, 1e-9);
        assertTrue(m.linhaJanela().contains("mínimo de 5 km atingido"));
    }

    @Test public void barraContajanelasValidasDeTres() {
        assertEquals("Janelas válidas: 2 de 3", CalibrationPanel.Model.of(null, true, 2, null).linhaBarra());
        assertEquals("Janelas válidas: 0 de 3", CalibrationPanel.Model.of(null, true, 0, null).linhaBarra());
    }

    @Test public void litrosOemSaiDoKmPeloConsumo() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, 1000, 125, 5.2), true, 3, 0.98);
        assertEquals(6.5, m.litrosOem, 1e-9);
        assertTrue(m.linhaFator().contains("0,980"));
        assertTrue(CalibrationPanel.Model.of(null, true, 3, null).linhaFator().contains("aguardando 3 janelas válidas"));
    }

    @Test public void quadroSemConsumoValidoExplicaOLinha() {
        CalibrationPanel.Model m = CalibrationPanel.Model.of(quadro(false, false, 1000, 10.0, null), true, 0, null);
        assertNull(m.l100);
        assertTrue(m.linhaL100().contains("leitura sem consumo válido"));
        assertNull(m.litrosOem);
    }
}
