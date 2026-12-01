package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import br.os308.shell.vehicle.ObdPollPlan;

/** Plano de consulta: suporte declarado e silêncio dos PIDs básicos que nunca respondem (campo 2026-12-01). */
public class ObdPollPlanTest {
    private static Set<Integer> set(Integer... p) { return new HashSet<>(Arrays.asList(p)); }

    /** Roda um ciclo: tudo que foi pedido e não está em dead responde. Devolve o que foi pedido. */
    private static List<Integer> cycle(ObdPollPlan plan, Set<Integer> dead) {
        List<Integer> asked = plan.coreForCycle();
        Set<Integer> ok = new HashSet<>(), miss = new HashSet<>();
        for (int p : asked) (dead.contains(p) ? miss : ok).add(p);
        plan.recordCore(ok, miss);
        return asked;
    }

    @Test public void semSuporteConhecidoPedeOConjuntoBasicoInteiro() {
        ObdPollPlan plan = new ObdPollPlan(null);
        assertEquals(ObdPollPlan.CORE.length, plan.coreForCycle().size());
    }

    @Test public void suporteDeclaradoTiraOsNaoSuportados() {
        ObdPollPlan plan = new ObdPollPlan(set(0x04, 0x05, 0x0C, 0x0D));
        assertEquals(Arrays.asList(0x04, 0x05, 0x0C, 0x0D), plan.coreForCycle());
    }

    @Test public void nuncaRespondeuSaiDepoisDeTresCiclosEVoltaNoReteste() {
        ObdPollPlan plan = new ObdPollPlan(null);
        Set<Integer> dead = set(0x10, 0x2F, 0x42, 0x46);      // os que nunca responderam no 308
        for (int i = 0; i < ObdPollPlan.NEVER_MISSES; i++) assertTrue(cycle(plan, dead).contains(0x10));
        assertEquals(dead, plan.muted());
        List<Integer> asked = cycle(plan, dead);
        for (int p : dead) assertFalse(asked.contains(p));
        assertEquals(ObdPollPlan.CORE.length - dead.size(), asked.size());
        // reteste: em até REPROBE_CYCLES ciclos o PID volta a ser pedido uma vez
        boolean reprobed = false;
        for (int i = 0; i < ObdPollPlan.REPROBE_CYCLES && !reprobed; i++) reprobed = cycle(plan, dead).contains(0x10);
        assertTrue(reprobed);
        assertTrue(plan.muted().contains(0x10));              // falhou de novo: continua fora
        assertFalse(cycle(plan, dead).contains(0x10));
    }

    @Test public void pidQueJaRespondeuNuncaESilenciado() {
        ObdPollPlan plan = new ObdPollPlan(null);
        cycle(plan, Collections.<Integer>emptySet());          // todos responderam uma vez
        for (int i = 0; i < 10; i++) assertTrue(cycle(plan, set(0x0C)).contains(0x0C));   // NO DATA intermitente
        assertTrue(plan.muted().isEmpty());
    }

    @Test public void intermitenteAntesDaPrimeiraRespostaNaoESilenciado() {
        // campo 2026-12-01: 010F errou 3 vezes antes da 1ª resposta, 010C 2 vezes
        ObdPollPlan plan = new ObdPollPlan(null);
        for (int i = 0; i < ObdPollPlan.NEVER_MISSES - 1; i++) assertTrue(cycle(plan, set(0x0F)).contains(0x0F));
        assertTrue(plan.muted().isEmpty());
        cycle(plan, set());                                   // respondeu: nunca mais é silenciado
        for (int i = 0; i < 3 * ObdPollPlan.NEVER_MISSES; i++) assertTrue(cycle(plan, set(0x0F)).contains(0x0F));
        assertTrue(plan.muted().isEmpty());
    }

    @Test public void temperaturaRotacaoEVelocidadeNuncaSaoSilenciadas() {
        ObdPollPlan plan = new ObdPollPlan(null);
        Set<Integer> dead = set(0x05, 0x0C, 0x0D);
        for (int i = 0; i < 3 * ObdPollPlan.NEVER_MISSES; i++) {
            List<Integer> asked = cycle(plan, dead);
            for (int p : dead) assertTrue(asked.contains(p));
        }
        assertTrue(plan.muted().isEmpty());
    }

    @Test public void ecuDormindoNaoEnsinaNada() {
        ObdPollPlan plan = new ObdPollPlan(null);
        Set<Integer> all = new HashSet<>();
        for (int p : ObdPollPlan.CORE) all.add(p);
        for (int i = 0; i < 10; i++) cycle(plan, all);         // nada respondeu: nenhum PID é culpado
        assertTrue(plan.muted().isEmpty());
        assertEquals(ObdPollPlan.CORE.length, plan.coreForCycle().size());
    }

    @Test public void silenciadoQueVoltaAResponderSaiDoSilencio() {
        ObdPollPlan plan = new ObdPollPlan(null);
        Set<Integer> dead = set(0x46);
        for (int i = 0; i < ObdPollPlan.NEVER_MISSES; i++) cycle(plan, dead);
        assertTrue(plan.muted().contains(0x46));
        boolean back = false;
        for (int i = 0; i < ObdPollPlan.REPROBE_CYCLES + 1 && !back; i++) back = cycle(plan, set()).contains(0x46);
        assertTrue(back);
        assertTrue(plan.muted().isEmpty());
    }

    @Test public void resetDeConexaoEsqueceSilencios() {
        ObdPollPlan plan = new ObdPollPlan(set(0x04, 0x0C, 0x46));
        for (int i = 0; i < ObdPollPlan.NEVER_MISSES; i++) cycle(plan, set(0x46));
        assertFalse(plan.muted().isEmpty());
        plan.resetConnection();
        assertTrue(plan.muted().isEmpty());
        assertEquals(ObdPollPlan.CORE.length, plan.coreForCycle().size());
    }
}
