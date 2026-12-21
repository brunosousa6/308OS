package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SettingsPriceTest {
    @Test public void semPrecoMostraIndisponivelENuncaSeisReais() {
        String s = SettingsScreen.priceStatusText(null, false);
        assertTrue(s.startsWith("Sem preço cadastrado · custos indisponíveis"));
        assertFalse(s.contains("6,00"));
        assertFalse(s.contains("padrão"));
    }

    @Test public void comPrecoMostraValorEOrigem() {
        assertTrue(SettingsScreen.priceStatusText(6.5, true).endsWith("personalizado"));
        assertTrue(SettingsScreen.priceStatusText(6.5, false).endsWith("último abastecimento"));
    }

    @Test public void ajusteSemBasePedeValorEComBaseSomaComLimites() {
        assertNull(SettingsScreen.adjustedPrice(null, 0.10));
        assertNull(SettingsScreen.adjustedPrice(null, -0.10));
        assertEquals(5.90, SettingsScreen.adjustedPrice(5.80, 0.10), 1e-9);
        assertEquals(0.5, SettingsScreen.adjustedPrice(0.5, -0.10), 1e-9);
        assertEquals(30.0, SettingsScreen.adjustedPrice(30.0, 0.10), 1e-9);
    }

    @Test
    public void botaoDoAbastecimentoSoQuandoHaPrecoDigitadoPorCima() {
        assertNull(SettingsScreen.useFuelPriceText(null, 6.65));
        assertNull(SettingsScreen.useFuelPriceText(4.7899, 0));
        assertTrue(SettingsScreen.useFuelPriceText(4.7899, 6.65).contains("4,79"));
    }

    @Test
    public void botaoDeCorrecaoMostraQuantidadeEValores() {
        assertNull(SettingsScreen.repriceText(0, 0, 0, false));
        String t = SettingsScreen.repriceText(9, 43.20, 31.11, false);
        assertTrue(t, t.contains("9 viagens") && t.contains("43,20") && t.contains("31,11"));
        assertTrue(SettingsScreen.repriceText(9, 43.20, 31.11, true).startsWith("Toque de novo"));
    }
}
