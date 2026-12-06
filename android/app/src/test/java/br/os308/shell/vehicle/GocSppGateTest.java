package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Porta do SPP da GOC (campo 2026-12-05): transições de mcu_state, graça de 20 s, boot recente, desconhecido. */
public class GocSppGateTest {
    private static final long LONG_UPTIME = 3_600_000L;   // app vivo há 1 h
    private static final long T0 = 1_000_000L;

    @Test public void semLeituraNaoBloqueia() {
        GocSppGate g = new GocSppGate();
        assertTrue(g.canConnect(T0));
        assertFalse(g.mustClose());
    }

    @Test public void mcuStateZeroBloqueiaEPedeFechar() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(0, T0, LONG_UPTIME);
        assertFalse(g.canConnect(T0));
        assertTrue(g.mustClose());
        assertTrue(g.reason(), g.reason().contains("central em espera"));
    }

    /** 2026-12-06: o OBD não conectou numa viagem; valor não observado (só 0/1 vistos) não pode bloquear para sempre. */
    @Test public void valorNuncaObservadoNaoBloqueiaParaSempre() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(0, T0, LONG_UPTIME);
        g.onMcuState(2, T0 + 5000, LONG_UPTIME);    // saiu da espera para um valor desconhecido: trata como acordar
        assertFalse(g.mustClose());
        assertFalse("graça como num acordar", g.canConnect(T0 + 5000));
        assertTrue(g.canConnect(T0 + 5000 + GocSppGate.WAKE_GRACE_MS));
        assertTrue(g.reason(), g.reason().contains("nunca observado"));

        GocSppGate h = new GocSppGate();            // 1ª leitura já desconhecida, longe do boot: conecta já
        h.onMcuState(7, T0, LONG_UPTIME);
        assertTrue(h.canConnect(T0));
        assertFalse(h.mustClose());
    }

    @Test public void transicaoParaUmAbreGracaDeVinteSegundos() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(0, T0, LONG_UPTIME);
        g.onMcuState(1, T0 + 10_000, LONG_UPTIME);   // acordou
        assertFalse(g.mustClose());
        assertFalse(g.canConnect(T0 + 10_000));
        assertTrue(g.reason(), g.reason().contains("aguardando a pilha Bluetooth da central iniciar (20s)"));
        assertFalse(g.canConnect(T0 + 10_000 + 19_999));
        assertTrue(g.reason(), g.reason().contains("(1s)"));
        assertTrue(g.canConnect(T0 + 10_000 + GocSppGate.WAKE_GRACE_MS));
        // leituras seguintes com 1 não reabrem a graça
        g.onMcuState(1, T0 + 40_000, LONG_UPTIME);
        assertTrue(g.canConnect(T0 + 40_000));
    }

    @Test public void primeiraLeituraSemTransicaoELongeDoBootNaoBloqueia() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(1, T0, LONG_UPTIME);
        assertTrue(g.canConnect(T0));
    }

    @Test public void appRecemIniciadoAposBootTemGraca() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(1, T0, 59_999L);
        assertFalse(g.canConnect(T0));
        assertFalse(g.canConnect(T0 + 19_999));
        assertTrue(g.canConnect(T0 + 20_000));
        GocSppGate h = new GocSppGate();
        h.onMcuState(1, T0, 60_000L);   // já passou a janela de boot
        assertTrue(h.canConnect(T0));
    }

    @Test public void desconhecidoPermiteEMantemOEstadoAnterior() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(null, T0, LONG_UPTIME);
        assertTrue(g.canConnect(T0));
        assertFalse(g.mustClose());
        assertTrue(g.reason(), g.reason().contains("desconhecido"));
        g.onMcuState(0, T0 + 1000, LONG_UPTIME);
        assertFalse(g.canConnect(T0 + 1000));
        g.onMcuState(null, T0 + 2000, LONG_UPTIME);        // leitura falhou: não inventa bloqueio nem fecha
        assertTrue(g.canConnect(T0 + 2000));
        assertFalse(g.mustClose());
        g.onMcuState(1, T0 + 3000, LONG_UPTIME);            // 0 -> (?) -> 1 ainda é acordar
        assertFalse(g.canConnect(T0 + 3000));
    }

    @Test public void geracaoMudaSoQuandoOEstadoConhecidoMuda() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(1, T0, LONG_UPTIME);
        long a = g.generation();
        g.onMcuState(1, T0 + 1, LONG_UPTIME);
        g.onMcuState(null, T0 + 2, LONG_UPTIME);
        assertEquals(a, g.generation());
        g.onMcuState(0, T0 + 3, LONG_UPTIME);
        assertTrue(g.generation() != a);
    }

    @Test public void voltarAZeroDuranteAGracaCancelaEReabreNaProximaTransicao() {
        GocSppGate g = new GocSppGate();
        g.onMcuState(0, T0, LONG_UPTIME);
        g.onMcuState(1, T0 + 1000, LONG_UPTIME);
        g.onMcuState(0, T0 + 5000, LONG_UPTIME);
        assertTrue(g.mustClose());
        g.onMcuState(1, T0 + 8000, LONG_UPTIME);
        assertFalse(g.canConnect(T0 + 8000 + 19_999));    // graça recontada a partir da 2ª transição
        assertTrue(g.canConnect(T0 + 8000 + 20_000));
    }
}
