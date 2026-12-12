package br.os308.shell.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.Assume;
import org.junit.Test;

import br.os308.shell.core.DemoScenarios;
import br.os308.shell.core.DemoState;
import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationUiPolicy.Visibility;

/** Cenários SIMULADOS de navegação do menu de demonstração: sempre via NavigationUiPolicy.render, nunca Model montado à mão. */
public class NavigationDemoScenariosTest {
    private static final long NOW = 1_800_000_000_000L;

    @After public void limpa() { DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.CLEAR, null, NOW)); }

    private static NavigationUiPolicy.Model model(String id) {
        DemoScenarios.Plan p = DemoScenarios.plan(id, null, NOW);
        assertNotNull(id, p);
        assertTrue(id, p.setNav);
        assertNotNull(id, p.nav);
        return p.nav;
    }

    @Test public void esquerda320() {
        NavigationUiPolicy.Model m = model(DemoScenarios.NAV_LEFT);
        assertEquals(Visibility.GUIDANCE, m.visibility);
        assertEquals(Maneuver.LEFT, m.maneuver);
        assertEquals("Em 320 m", m.distanceText);
        assertEquals("Vire à esquerda", m.title);
        assertTrue(m.simulated);
        assertTrue(m.contentDescription().startsWith("Simulado. "));
    }

    @Test public void direita150RetoSuaveRotatoriaELonga() {
        assertEquals(Maneuver.RIGHT, model(DemoScenarios.NAV_RIGHT).maneuver);
        assertEquals("Em 150 m", model(DemoScenarios.NAV_RIGHT).distanceText);
        assertEquals(Maneuver.STRAIGHT, model(DemoScenarios.NAV_STRAIGHT).maneuver);
        assertEquals(Maneuver.SLIGHT_RIGHT, model(DemoScenarios.NAV_SLIGHT).maneuver);
        NavigationUiPolicy.Model r = model(DemoScenarios.NAV_ROUNDABOUT);
        assertEquals(Maneuver.ROUNDABOUT, r.maneuver);
        assertEquals(2, r.roundaboutExit);
        assertEquals("Rotatória · 2ª saída", r.title);
        assertEquals("Em 12 km", model(DemoScenarios.NAV_FAR).distanceText);
        assertTrue(model(DemoScenarios.NAV_LONGROAD).road.length() > 50);
    }

    @Test public void desconhecidaNuncaTemSeta() {
        NavigationUiPolicy.Model m = model(DemoScenarios.NAV_UNKNOWN);
        assertEquals(Visibility.ACTIVE_NO_TURN, m.visibility);
        assertEquals(Maneuver.UNKNOWN, m.maneuver);
        assertFalse(m.showArrow());
        assertTrue(m.visible());
    }

    @Test public void fechaNoFalhaSemRotaEncerradaVencidaReChamadaECaida() {
        String[] hidden = {DemoScenarios.NAV_NONE, DemoScenarios.NAV_ENDED, DemoScenarios.NAV_EXPIRED, DemoScenarios.NAV_REVERSE,
                DemoScenarios.NAV_CALL, DemoScenarios.NAV_AADOWN};
        for (String id : hidden) assertFalse(id, model(id).visible());
    }

    @Test public void tudoVisivelESimuladoEDemoStateGuardaOModelo() {
        for (String id : DemoScenarios.ALL) {
            DemoScenarios.Plan p = DemoScenarios.plan(id, null, NOW);
            if (!p.setNav) continue;
            assertTrue(id, !p.nav.visible() || p.nav.simulated);
            DemoScenarios.applyMemory(p);
            assertEquals(id, p.nav, DemoState.nav());
            assertTrue(DemoState.active());
        }
        DemoScenarios.applyMemory(DemoScenarios.plan(DemoScenarios.CLEAR, null, NOW));
        assertNull(DemoState.nav());
    }

    @Test public void modeloNaoSimuladoVisivelEIgnorado() {
        NavigationSnapshot real = new NavigationSnapshot(NavigationSnapshot.Source.ANDROID_AUTO, NavigationSnapshot.Status.ACTIVE, Maneuver.LEFT,
                100, "", "R", 0, NOW, 1L, false);
        DemoState.setNav(NavigationUiPolicy.render(real, NOW, 1L, true, false));
        assertNull(DemoState.nav());
    }

    /** Os ids do JSON do pacote concordam com o estado esperado (pula se o arquivo não estiver no checkout). */
    @Test public void cenariosDoPacoteConcordamComOJson() throws Exception {
        File f = new File("../../docs/esteira/308OS_PACOTE_CLAUDE_VC48_AUDIO_NAVEGACAO_HOME_COMPLETO/308OS_VC48_EXECUCAO_OPUS_AUDIO_NAV_HOME_20261212/MODELOS/cenarios_navegacao.json");
        Assume.assumeTrue("JSON do pacote ausente: " + f.getAbsolutePath(), f.isFile());
        String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        Matcher mt = Pattern.compile("\"id\":\\s*\"([^\"]+)\"[^}]*?\"expected_state\":\\s*\"([A-Z_]+)\"", Pattern.DOTALL).matcher(json);
        Map<String, String> ours = new HashMap<>();
        ours.put("aa_off", DemoScenarios.NAV_AADOWN);
        ours.put("aa_no_route", DemoScenarios.NAV_NONE);
        ours.put("aa_left_320", DemoScenarios.NAV_LEFT);
        ours.put("aa_right_150", DemoScenarios.NAV_RIGHT);
        ours.put("aa_straight", DemoScenarios.NAV_STRAIGHT);
        ours.put("aa_roundabout", DemoScenarios.NAV_ROUNDABOUT);
        ours.put("aa_unknown", DemoScenarios.NAV_UNKNOWN);
        ours.put("aa_expired", DemoScenarios.NAV_EXPIRED);
        ours.put("aa_ended", DemoScenarios.NAV_ENDED);
        ours.put("aa_reverse", DemoScenarios.NAV_REVERSE);
        ours.put("aa_call", DemoScenarios.NAV_CALL);
        int checked = 0;
        while (mt.find()) {
            String demo = ours.get(mt.group(1));
            if (demo == null) continue;   // radar/geração antiga: sem cenário de UI (radar nunca é mostrado)
            String expected = "ACTIVE_WITHOUT_TURN".equals(mt.group(2)) ? "ACTIVE_NO_TURN" : mt.group(2);
            assertEquals(mt.group(1), expected,
                    model(demo).visibility.name());
            checked++;
        }
        assertEquals(11, checked);
    }
}
