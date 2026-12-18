package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.fuel.TankEstimator;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.FuelMeter;

/**
 * C36: cola do tanque calculado no BoardFeed. Reinício não perde o nível nem desconta duas vezes; viagem simulada não
 * gasta o tanque (o contador só acumula dado real); autonomia que sobe >= 50 km parado pergunta "abasteceu?"; a autonomia
 * do painel só confere (nunca corrige). SINTÉTICO: só números sintéticos, nenhum quadro de carro.
 */
public class TankFeedTest {
    private static final double EPS = 1e-9;

    /** Aceite C36: reiniciar a central não perde nem desconta duas vezes. */
    @Test public void reiniciarNaoPerdeNemDescontaDuasVezes() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        assertNull(t.level());
        t.filled();
        t.onConsumption(0, 1.0);      // ponto de partida do contador
        t.onConsumption(10, 1.0);      // 10 L gastos
        assertEquals(50, t.level().liters, EPS);
        String state = t.save();
        // "central religada": objetos novos, contador restaurado no mesmo ponto
        BoardFeed.TankFeed t2 = new BoardFeed.TankFeed(60);
        assertTrue(t2.restore(state));
        t2.onConsumption(12, 1.0);    // só os 2 L desde o último save
        assertEquals(48, t2.level().liters, EPS);
        // save do contador perdido (recomeça do zero): nada é descontado, a base passa a ser o valor novo
        BoardFeed.TankFeed t3 = new BoardFeed.TankFeed(60);
        assertTrue(t3.restore(state));
        t3.onConsumption(0.5, 1.0);
        t3.onConsumption(2.0, 1.0);
        assertEquals(48.5, t3.level().liters, EPS);
    }

    /** Aceite C36: viagem simulada não gasta tanque (o FuelMeter nunca acumula dado simulado). */
    @Test public void viagemSimuladaNaoGastaTanque() {
        FuelMeter m = new FuelMeter();
        m.feed(1000, 80.0, 2.0, false, true);   // simulado: o contador não anda
        m.feed(2000, 80.0, 2.0, false, true);
        assertEquals(0, m.fuelBaseL(), EPS);
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        t.filled();
        t.onConsumption(m.fuelBaseL(), 1.0);
        t.onConsumption(m.fuelBaseL(), 1.0);     // contador parado: tanque continua cheio
        assertEquals(60, t.level().liters, EPS);
        m.feed(3000, 60.0, 2.0, false, false);   // dado real: o contador anda e o tanque desconta
        t.onConsumption(m.fuelBaseL(), 1.0);
        assertEquals(60 - m.fuelBaseL(), t.level().liters, EPS);
    }

    /** Autonomia que sobe 50 km ou mais com o carro parado pergunta "Você abasteceu?" — e só uma vez. */
    @Test public void autonomiaSubindoParadoPerguntaAbasteceu() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        t.onRange(90.0, true);        // andando
        assertFalse(t.takeRefuelQuestion());
        t.onRange(90.0, false);       // parado, mesma leitura: sem pergunta
        assertFalse(t.takeRefuelQuestion());
        t.onRange(400.0, false);      // subiu >= 50 km parado
        assertTrue(t.takeRefuelQuestion());
        assertFalse("pergunta consumida", t.takeRefuelQuestion());
        t.answerRefuel(true);         // "enchi": nível cheio
        assertEquals(60, t.level().liters, EPS);
        t.onRange(400.0, false);      // a leitura que provocou a pergunta não pergunta de novo
        assertFalse(t.takeRefuelQuestion());
        t.onRange(100.0, true);
        t.onRange(180.0, true);       // subiu andando (média melhorou): sem pergunta
        assertFalse(t.takeRefuelQuestion());
    }

    /** A autonomia do painel só confere o cálculo; divergência não corrige o nível em silêncio. */
    @Test public void painelSoConfereENuncaCorrige() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        t.filled();
        t.onConsumption(0, 1.0);
        t.onConsumption(30, 1.0);     // sobrou 30 L
        t.onCheck(300.0, 10.0);       // 300 km x 10 L/100 = 30 L: coerente
        assertEquals(TankEstimator.Check.COERENTE, t.check());
        t.onCheck(50.0, 10.0);        // o painel diz 5 L: divergiu
        assertEquals(TankEstimator.Check.DIVERGE, t.check());
        assertEquals("o painel nunca corrige o nível", 30, t.level().liters, EPS);
        t.onCheck(null, 10.0);
        assertEquals(TankEstimator.Check.SEM_DADO, t.check());
        t.onCheck(300.0, 2.0);       // consumo fora da faixa: sem dado
        assertEquals(TankEstimator.Check.SEM_DADO, t.check());
    }

    /** Um toque lança o registro E o nível: "Enchi" (cheio) e "Coloquei X litros" (parcial). */
    @Test public void umToqueLancaRegistroENivel() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        assertFalse("sem base, litros avulsos não criam nível", t.added(20));
        assertNull(t.level());
        t.filled();
        assertEquals(60, t.level().liters, EPS);
        t.onConsumption(0, 1.0);
        t.onConsumption(40, 1.0);     // -40 L
        assertTrue(t.added(20));      // +20 L parciais
        assertEquals(40, t.level().liters, EPS);
        assertTrue(t.level().label().endsWith("calculado"));   // faixa + "calculado" sempre
    }

    /** Sem calibração o erro é 20 %; com fator calibrado (C09) desconta o fator e o erro cai para 8 %. */
    @Test public void fatorCalibradoDescontaEApertaAErro() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        t.filled();
        t.onConsumption(0, 1.0);
        t.onConsumption(10, 1.0);     // delta 10 sem fator
        assertEquals(50, t.level().liters, EPS);
        assertEquals(2 + 10 * 0.20, t.level().high - t.level().liters, EPS);
        t.filled();                   // recomeça cheio (o ponto do contador segue em 10)
        t.onConsumption(20, 1.1);      // delta 10 com fator calibrado 1,1 => 10 * 1,1 = 11 L descontados
        assertEquals(60 - 11, t.level().liters, EPS);
        assertEquals(2 + 11 * 0.08, t.level().high - t.level().liters, EPS);
    }

    /** Lixo, texto vazio e capacidade diferente: sem exceção, tanque desconhecido, ponto do contador mantido. */
    @Test public void restaurarLixoOuCapacidadeDiferenteNaoExplode() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        t.filled();
        assertFalse(t.restore(null));
        assertNull(t.level());
        for (String s : new String[] {"x", "1;;-3", "2;;5", "1;1;60.000;50;4", "1;;"})
            assertFalse(s, t.restore(s));
        assertNull(t.level());
        BoardFeed.TankFeed a = new BoardFeed.TankFeed(60);
        a.filled();
        a.onConsumption(0, 1.0);
        a.onConsumption(5, 1.0);
        BoardFeed.TankFeed b = new BoardFeed.TankFeed(55);   // perfil mudou a capacidade
        assertFalse(b.restore(a.save()));
        assertNull(b.level());
        b.onConsumption(6, 1.0);      // sem nível não há o que descontar; nada explode
        assertNull(b.level());
    }
}
