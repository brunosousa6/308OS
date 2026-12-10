package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** R8 passo 7: textos de tanque e mistura (nunca 0 inventado, nunca "medida" para premissa). */
public class SignalPresentationTest {
    @Test public void tanqueSemLeituraValidaNuncaMostraZero() {
        assertEquals("Tanque: sem leitura válida", SignalPresentation.tankText(null));
        assertEquals("Tanque: sem leitura válida", SignalPresentation.tankText(Float.NaN));
        assertEquals("0 % costuma ser sensor sem leitura", "Tanque: sem leitura válida", SignalPresentation.tankText(0f));
        assertEquals("Tanque: sem leitura válida", SignalPresentation.tankText(101f));
        assertEquals("Tanque: sem leitura válida", SignalPresentation.tankText(-3f));
        assertNull(SignalPresentation.validTankPct(null));
        assertNull(SignalPresentation.validTankPct(0f));
    }

    @Test public void tanqueComLeituraValida() {
        assertEquals("Tanque: 62%", SignalPresentation.tankText(62.4f));
        assertEquals("Tanque: 100%", SignalPresentation.tankText(100f));
        assertEquals(Float.valueOf(8f), SignalPresentation.validTankPct(8f));
    }

    @Test public void misturaEstimadaPorPremissaNaoEMedida() {
        String t = SignalPresentation.mixtureText(null, 30.0, false);
        assertEquals("Mistura: estimada (premissa E30)", t);
        assertFalse(t.toLowerCase(java.util.Locale.ROOT).contains("medid"));
    }

    @Test public void misturaLidaSoQuandoOCarroInformou() {
        assertEquals("Mistura: lida (E27)", SignalPresentation.mixtureText(27.0, 30.0, false));
        assertEquals("leitura fora de faixa cai para a premissa", "Mistura: estimada (premissa E30)",
                SignalPresentation.mixtureText(140.0, 30.0, false));
        assertEquals("Mistura: estimada (premissa E30)", SignalPresentation.mixtureText(Double.NaN, 30.0, false));
    }

    @Test public void misturaSemNadaESimuladoRecebemTexto() {
        assertEquals("Mistura: sem leitura válida", SignalPresentation.mixtureText(null, null, false));
        assertEquals("SIMULADO · Mistura: estimada (premissa E30)", SignalPresentation.mixtureText(null, 30.0, true));
    }
}
