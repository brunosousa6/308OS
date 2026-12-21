package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import br.os308.shell.core.Motion;

/**
 * C31: plano de movimento puro — qual animação, em que modo (normal, dirigindo, leve) — e o padrão único de tempos
 * (toque 110, entrada 160, cartão 220, saída 90, condução 100, deslize 24 dp). Sem android.*: roda na JVM.
 */
public class MotionPlanTest {
    @Test
    public void padraoUnicoDeTempos() {
        assertEquals(110, Motion.Time.TOUCH);
        assertEquals(160, Motion.Time.ENTER);
        assertEquals(220, Motion.Time.CARD);
        assertEquals(90, Motion.Time.EXIT);
        assertEquals(100, Motion.Time.DRIVE);
        assertEquals(24, Motion.Time.SLIDE_DP);
    }

    @Test
    public void pilulaSaltaQuandoATrocaEDiretaOuDirigindo() {
        assertFalse(Motion.Plan.touch(false, true).animated);
        assertFalse(Motion.Plan.touch(true, false).animated);
        assertTrue(Motion.Plan.touch(false, false).animated);
        assertEquals(Motion.Time.TOUCH, Motion.Plan.touch(false, false).duration);
    }

    @Test
    public void entradaNormalDeslizaEm160() {
        Motion.Plan p = Motion.Plan.enter(false, false);
        assertTrue(p.animated);
        assertTrue(p.slide);
        assertEquals(Motion.Time.ENTER, p.duration);
    }

    @Test
    public void dirigindoSoTransparenciaEm100() {
        Motion.Plan p = Motion.Plan.enter(true, false);
        assertTrue(p.animated);
        assertFalse(p.slide);
        assertEquals(Motion.Time.DRIVE, p.duration);
    }

    @Test
    public void modoLeveNadaAnima() {
        assertFalse(Motion.Plan.enter(false, true).animated);
        assertFalse(Motion.Plan.enter(true, true).animated);   // leve ganha de dirigindo
        assertFalse(Motion.Plan.exit(true).animated);
        assertFalse(Motion.Plan.touch(true).animated);
        assertFalse(Motion.Plan.card(true).animated);
    }

    @Test
    public void saidaSempreSoTransparenciaEm90() {
        Motion.Plan p = Motion.Plan.exit(false);
        assertTrue(p.animated);
        assertFalse(p.slide);
        assertEquals(Motion.Time.EXIT, p.duration);
    }

    @Test
    public void toqueEm110ECartaoEm220() {
        Motion.Plan t = Motion.Plan.touch(false);
        assertTrue(t.animated);
        assertTrue(t.slide);
        assertEquals(Motion.Time.TOUCH, t.duration);
        Motion.Plan c = Motion.Plan.card(false);
        assertTrue(c.animated);
        assertTrue(c.slide);
        assertEquals(Motion.Time.CARD, c.duration);
    }

    @Test
    public void nadaDuraMaisQueUmCartao() {   // troca rápida: tudo termina logo, opaco e na posição zero
        long max = Math.max(Math.max(Motion.Time.ENTER, Motion.Time.CARD),
                Math.max(Motion.Time.TOUCH, Math.max(Motion.Time.EXIT, Motion.Time.DRIVE)));
        assertEquals(220, max);
        assertTrue("a antiga sai antes de a nova terminar de entrar", Motion.Time.EXIT < Motion.Time.ENTER);
    }

    // ---- C31 (reprovado no carro, 2026-12-18): sequência PREPARAR -> ANIMAR -> FINALIZAR, zero layout na animação ----

    /** Host falso: registra a fase em cada chamada, conta layout/inflação (só prepare()) e o estado da camada. */
    private static final class FakeHost implements Motion.Switcher.Host {
        final Motion.Switcher sw;
        final List<String> calls = new ArrayList<>();
        final List<Motion.Switcher.Phase> phases = new ArrayList<>();
        int layoutsInPrepare, layoutsInAnimate;
        boolean layer, finished;
        int layerOn, layerOff;

        FakeHost(Motion.Switcher sw) { this.sw = sw; }

        private void rec(String c) { calls.add(c); phases.add(sw.phase()); }

        @Override public void prepare() { rec("prepare"); layoutsInPrepare++; }   // única fase com inflação/layout
        @Override public void layerOn() { rec("layerOn"); layer = true; layerOn++; }
        @Override public void animate() { rec("animate"); }   // animar NÃO mede, NÃO infla, NÃO dá layout
        @Override public void layerOff() { rec("layerOff"); layer = false; layerOff++; }
        @Override public void finish() { rec("finish"); finished = true; }
    }

    @Test
    public void sequenciaPrepararAnimarFinalizar() {
        Motion.Switcher sw = new Motion.Switcher();
        FakeHost h = new FakeHost(sw);
        assertTrue(sw.switchTo(h, true));
        assertEquals(Motion.Switcher.Phase.ANIMAR, sw.phase());
        sw.animationEnded();
        assertEquals(Motion.Switcher.Phase.IDLE, sw.phase());
        assertEquals("[prepare, layerOn, animate, layerOff, finish]", h.calls.toString());
        assertEquals(Motion.Switcher.Phase.PREPARAR, h.phases.get(0));
        assertEquals(Motion.Switcher.Phase.ANIMAR, h.phases.get(1));
        assertEquals(Motion.Switcher.Phase.ANIMAR, h.phases.get(2));
        assertEquals(Motion.Switcher.Phase.FINALIZAR, h.phases.get(3));
        assertEquals(Motion.Switcher.Phase.FINALIZAR, h.phases.get(4));
    }

    @Test
    public void zeroLayoutEInflacaoNaFaseAnimar() {
        Motion.Switcher sw = new Motion.Switcher();
        FakeHost h = new FakeHost(sw);
        sw.switchTo(h, true);
        assertEquals("layout/inflação só no PREPARAR", 1, h.layoutsInPrepare);
        assertEquals(0, h.layoutsInAnimate);
        for (int i = 0; i < h.calls.size(); i++) {
            if ("prepare".equals(h.calls.get(i))) assertEquals(Motion.Switcher.Phase.PREPARAR, h.phases.get(i));
            else assertTrue(h.phases.get(i) != Motion.Switcher.Phase.PREPARAR);
        }
        assertTrue("prepare antes do primeiro animador", h.calls.indexOf("prepare") < h.calls.indexOf("animate"));
        assertTrue("camada ligada antes de animar", h.calls.indexOf("layerOn") < h.calls.indexOf("animate"));
    }

    @Test
    public void camadaDeHardwareSoNaFaseAnimar() {
        Motion.Switcher sw = new Motion.Switcher();
        FakeHost h = new FakeHost(sw);
        sw.switchTo(h, true);
        assertTrue(h.layer);   // ligada durante ANIMAR
        assertEquals(Motion.Switcher.Phase.ANIMAR, sw.phase());
        sw.animationEnded();
        assertFalse(h.layer);  // NONE depois
        assertEquals(1, h.layerOn);
        assertEquals(1, h.layerOff);
        assertTrue(h.finished);
    }

    @Test
    public void layoutObservadoSoContaDuranteAnimarEIgnoraOPassePendenteDoPrepare() {
        Motion.Switcher sw = new Motion.Switcher();
        sw.noteLayout();   // ocioso: não conta
        assertEquals(0, sw.layoutsInAnimation());
        sw.switchTo(new FakeHost(sw), true);
        sw.noteLayout();   // passe pendente do addView (já medido): não conta
        assertEquals(0, sw.layoutsInAnimation());
        sw.noteLayout();   // layout de verdade durante a animação: conta
        assertEquals(1, sw.layoutsInAnimation());
        sw.animationEnded();
        sw.noteLayout();   // depois do fim: não conta
        assertEquals(1, sw.layoutsInAnimation());
        sw.switchTo(new FakeHost(sw), true);   // nova troca zera
        assertEquals(0, sw.layoutsInAnimation());
    }

    @Test
    public void trocaDiretaNaoLigaCamadaNemAnima() {
        Motion.Switcher sw = new Motion.Switcher();
        FakeHost h = new FakeHost(sw);
        assertFalse(sw.switchTo(h, false));
        assertEquals(Motion.Switcher.Phase.IDLE, sw.phase());
        assertEquals("[prepare, finish]", h.calls.toString());
        assertEquals(0, h.layerOn);
        assertFalse(h.layer);
        assertTrue(h.finished);
    }

    @Test
    public void trocaDiretaQuandoQuadroPassouDe32msOuAndroidAutoAtivo() {
        assertEquals(32, Motion.JANK_MS);
        assertFalse(Motion.directSwitch(false, false, 0));
        assertFalse(Motion.directSwitch(false, false, 32));   // 32 ms exatos ainda anima
        assertTrue(Motion.directSwitch(false, false, 33));
        assertTrue(Motion.directSwitch(false, false, 61));    // p99 medido no carro
        assertTrue(Motion.directSwitch(false, true, 0));      // Android Auto ativo
        assertTrue(Motion.directSwitch(true, false, 0));      // modo leve
    }

    @Test
    public void medidorDeQuadroGuardaOPiorRecenteEExpira() {
        Motion.FrameGauge g = new Motion.FrameGauge();
        g.begin();
        assertEquals(0, g.recentMs(0));
        g.onFrame(1000000000L, 1000);   // primeiro quadro só marca a hora
        assertEquals(0, g.recentMs(1000));
        g.onFrame(1016000000L, 1016);   // 16 ms
        assertEquals(16, g.recentMs(1016));
        g.onFrame(1077000000L, 1077);   // 61 ms: quadro lento
        assertEquals(61, g.recentMs(1077));
        g.onFrame(1093000000L, 1093);   // volta a 16 ms, mas o pior segue valendo
        assertEquals(61, g.recentMs(1093));
        assertTrue(Motion.directSwitch(false, false, g.recentMs(1100)));
        assertEquals("expira: sem informação, anima de novo", 0, g.recentMs(1077 + Motion.FrameGauge.STALE_MS + 1));
        g.begin();                      // série nova: o intervalo desde a anterior não é quadro
        g.onFrame(9000000000L, 9000);
        assertEquals(0, g.recentMs(9000));
    }

    @Test
    public void vinteTrocasRapidasCanceladasTerminamNoEstadoFinalComCamadaNone() {
        Motion.Switcher sw = new Motion.Switcher();
        List<FakeHost> hosts = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            FakeHost h = new FakeHost(sw);
            hosts.add(h);
            assertTrue(sw.switchTo(h, true));   // cada toque cancela a animação do anterior antes de terminar
            assertEquals(Motion.Switcher.Phase.ANIMAR, sw.phase());
            assertTrue(h.layer);
            if (i > 0) {
                FakeHost prev = hosts.get(i - 1);   // a anterior foi encerrada AGORA: camada NONE, antiga retirada
                assertFalse(prev.layer);
                assertTrue(prev.finished);
                assertEquals(1, prev.layerOn);
                assertEquals(1, prev.layerOff);
            }
        }
        sw.animationEnded();   // só a última termina normalmente
        assertEquals(Motion.Switcher.Phase.IDLE, sw.phase());
        for (FakeHost h : hosts) {
            assertFalse(h.layer);
            assertTrue(h.finished);
            assertEquals(h.layerOn, h.layerOff);
            assertEquals("layout só no prepare", 1, h.layoutsInPrepare);
            assertEquals(0, h.layoutsInAnimate);
        }
        sw.animationEnded();   // fim repetido (callback atrasado) não faz nada
        assertEquals(1, hosts.get(19).layerOff);
    }

    @Test
    public void trocaDiretaDuranteAnimacaoEncerraAAnteriorSemCamada() {
        Motion.Switcher sw = new Motion.Switcher();
        FakeHost a = new FakeHost(sw);
        FakeHost b = new FakeHost(sw);
        sw.switchTo(a, true);
        assertFalse(sw.switchTo(b, false));   // ex.: Android Auto ligou no meio
        assertFalse(a.layer);
        assertTrue(a.finished);
        assertEquals(Motion.Switcher.Phase.IDLE, sw.phase());
        assertEquals(0, b.layerOn);
        assertTrue(b.finished);
    }
}
