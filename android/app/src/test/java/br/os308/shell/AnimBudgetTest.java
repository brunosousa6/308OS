package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
import br.os308.shell.widget.AnimBudget;
import br.os308.shell.widget.TripPresenter;

/**
 * C33: orçamento de animação — no máximo UMA contínua por vez, ZERO com o Android Auto em tela cheia ou dividido,
 * curta com teto (barra de som: 10 qps, 10 s) e o plano puro do deslize do número da viagem. Sem android.*: roda na JVM.
 */
public class AnimBudgetTest {
    private final Object stage = new Object();    // a pista do StageView (contínua)
    private final Object another = new Object();  // qualquer outra view que peça a vaga

    @After
    public void limpa() {   // não vaza estado para os demais testes da JVM
        AaModeController.get().setMode(AaMode.MINIMIZED);
        AnimBudget.get().release(stage);
        AnimBudget.get().release(another);
    }

    // ---------------------------------------------------------------- vaga contínua (pura)

    @Test
    public void umaContinuaPorVez() {
        assertTrue(AnimBudget.grantContinuous(false, null, stage));    // vaga livre: concede
        assertTrue(AnimBudget.grantContinuous(false, stage, stage));   // mesma view: renova
        assertFalse(AnimBudget.grantContinuous(false, stage, another));   // segunda contínua: negada
    }

    @Test
    public void vagaLivreDeNovoAposDevolver() {
        assertTrue(AnimBudget.grantContinuous(false, null, stage));
        assertTrue(AnimBudget.grantContinuous(false, null, another));  // sem dono, qualquer view é atendida
    }

    @Test
    public void zeroComAaEmTelaCheiaOuDividido() {
        assertFalse(AnimBudget.grantContinuous(true, null, stage));    // sem projeção não há vaga para ninguém
        assertFalse(AnimBudget.grantContinuous(true, stage, stage));   // nem para quem já era o dono
    }

    // ---------------------------------------------------------------- vaga contínua (instância: puxa o modo do AA)

    @Test
    public void instanciaConcedeUmaEnegandoASegunda() {
        AaModeController.get().setMode(AaMode.MINIMIZED);
        AnimBudget b = AnimBudget.get();
        assertTrue(b.continuous(stage));
        assertFalse(b.continuous(another));
        assertEquals(stage, b.holder());
        b.release(stage);
        assertTrue(b.continuous(another));   // devolveu: outro pode
        b.release(another);
        assertEquals(null, b.holder());
    }

    @Test
    public void aaSubindoDerrubaQuemEstavaEBloqueia() {
        AaModeController.get().setMode(AaMode.MINIMIZED);
        AnimBudget b = AnimBudget.get();
        assertTrue(b.continuous(stage));
        AaModeController.get().setMode(AaMode.FULL);       // tela cheia
        assertFalse(b.continuous(stage));                  // até o dono perde (para no próximo quadro)
        assertFalse(b.continuous(another));                // e ninguém entra
        assertEquals(null, b.holder());
        AaModeController.get().setMode(AaMode.SPLIT);      // dividido: também zero
        assertFalse(b.continuous(stage));
        AaModeController.get().setMode(AaMode.MINIMIZED);  // sem projeção: a vaga volta
        assertTrue(b.continuous(stage));
    }

    @Test
    public void projecaoAtivaSoEmTelaCheiaEDividido() {
        AaModeController.get().setMode(AaMode.MINIMIZED);
        assertFalse(AnimBudget.projectionActive());
        AaModeController.get().setMode(AaMode.SPLIT);
        assertTrue(AnimBudget.projectionActive());
        AaModeController.get().setMode(AaMode.FULL);
        assertTrue(AnimBudget.projectionActive());
    }

    // ---------------------------------------------------------------- barra de som (curta com teto, relógio injetado)

    @Test
    public void barraDeSomA10QuadrosPorSegundoComTetoDe10s() {
        assertEquals(100L, AnimBudget.SOUND_FRAME_MS);     // 10 qps, nunca a taxa da tela
        assertEquals(10_000L, AnimBudget.SOUND_MAX_MS);
    }

    @Test
    public void barraDeSomViveSoDentroDaJanelaDe10s() {
        long t0 = 5_000L;
        assertTrue(AnimBudget.soundLive(false, t0, t0));                 // primeiro quadro
        assertTrue(AnimBudget.soundLive(false, t0, t0 + 9_999L));        // ainda dentro
        assertFalse(AnimBudget.soundLive(false, t0, t0 + 10_000L));      // teto: o quadro que acha isso limpa e para
        assertFalse(AnimBudget.soundLive(false, 0L, t0));                // janela nunca aberta
        assertFalse(AnimBudget.soundLive(false, t0, t0 - 1L));           // relógio não voltou
    }

    @Test
    public void barraDeSomZeroComAaNaTela() {
        assertFalse(AnimBudget.soundLive(true, 1_000L, 1_500L));   // projeção ativa: nem começa
    }

    // ---------------------------------------------------------------- curtas que informam (item 3 do cartão)

    @Test
    public void numeroDaViagemDeslizaAoMudar() {
        TripPresenter.Slide up = TripPresenter.slide("12,3 km", "13,0 km");
        assertTrue(up.animate);
        assertEquals(1, up.dir);                                    // subiu: o novo entra por baixo
        assertEquals(AnimBudget.TRIP_SLIDE_MS, up.ms);
        TripPresenter.Slide down = TripPresenter.slide("13,0 km", "12,9 km");
        assertTrue(down.animate);
        assertEquals(-1, down.dir);                                 // desceu: entra por cima
    }

    @Test
    public void deslizeSoQuandoONumeroMudaDeFato() {
        assertFalse(TripPresenter.slide(null, "12,3 km").animate);        // primeiro valor: troca direta
        assertFalse(TripPresenter.slide("", "12,3 km").animate);
        assertFalse(TripPresenter.slide("—", "12,3 km").animate);         // sem dado de qualquer lado: direta
        assertFalse(TripPresenter.slide("12,3 km", "—").animate);
        assertFalse(TripPresenter.slide("12,3 km", "12,3 km").animate);   // igual: direta
        assertFalse(TripPresenter.slide("9,8~*", "9,8").animate);         // só a marca mudou: direta
        assertFalse(TripPresenter.slide("sem dado", "12,3 km").animate);  // texto sem número: direta
    }

    @Test
    public void tempoDoDeslizeEODoCartao() {
        assertEquals(220L, AnimBudget.TRIP_SLIDE_MS);   // o tempo de cartão da 1.1 (Motion.Time.CARD, C31)
    }

    @Test
    public void barraDoGraficoCresceAoAbrirComTetoCurto() {
        assertEquals(260L, AnimBudget.CHART_GROW_MS);   // a mesma curta da porta que destaca no carro
        assertEquals(0f, AnimBudget.growProgress(0L), 0f);
        assertEquals(0f, AnimBudget.growProgress(-5L), 0f);
        assertEquals(1f, AnimBudget.growProgress(AnimBudget.CHART_GROW_MS), 0f);
        assertEquals(1f, AnimBudget.growProgress(10L * AnimBudget.CHART_GROW_MS), 0f);   // converge, sem cauda
        float meio = AnimBudget.growProgress(AnimBudget.CHART_GROW_MS / 2L);
        assertTrue(meio > 0.5f && meio < 1f);            // ease-out: passa da metade na metade do tempo
        assertTrue(AnimBudget.growProgress(1L) < AnimBudget.growProgress(2L));   // cresce sempre
    }
}
