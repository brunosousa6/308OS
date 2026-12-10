package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Política de padrão de INSTALAÇÃO (spec 03): sem escolha explícita salva = Cockpit V2; qualquer tema salvo é respeitado como está
 * (JSON antigo sem o campo layout, Clássico escolhido, presets). {@code ThemeSpec.forStored} é pura e ainda não está ligada ao ThemeStore.
 */
public class ThemeFirstInstallTest {
    @Test public void semJsonSalvoEhCockpitV2() {
        assertTrue(ThemeSpec.forStored("").isCockpitV2());
        assertTrue(ThemeSpec.forStored(null).isCockpitV2());
        assertEquals(java.util.Arrays.asList(ThemeSpec.V2_TABS), ThemeSpec.forStored("").dockTabs());
    }

    @Test public void jsonAntigoSemCampoLayoutContinuaClassico() {
        String old = ThemeSpec.defaults().toJson();
        assertFalse("o Clássico não grava layout: JSON antigo idêntico", old.contains("layout"));
        ThemeSpec t = ThemeSpec.forStored(old);
        assertFalse(t.isCockpitV2());
        assertEquals(ThemeSpec.defaults().tabs, t.dockTabs());
    }

    @Test public void escolhaExplicitaDeClassicoOuPresetEhRespeitada() {
        for (String preset : new String[] {"Padrão", "Âmbar", "Verde", "Grafite"}) {
            assertFalse(preset, ThemeSpec.forStored(ThemeSpec.preset(preset).toJson()).isCockpitV2());
        }
        ThemeSpec v2 = ThemeSpec.cockpitV2();
        v2.layout = ThemeSpec.LAYOUT_CLASSIC;   // usuário voltou ao Clássico no editor
        assertFalse(ThemeSpec.forStored(v2.toJson()).isCockpitV2());
    }

    @Test public void v2SalvoVoltaComoV2EJsonCorrompidoNaoViraV2() {
        assertTrue(ThemeSpec.forStored(ThemeSpec.cockpitV2().toJson()).isCockpitV2());
        ThemeSpec bad = ThemeSpec.forStored("{isto não é json");
        assertFalse(bad.isCockpitV2());   // corrompido = padrão do parse (Clássico), nunca troca de layout por acidente
        assertFalse(bad.problems.isEmpty());
    }
}
