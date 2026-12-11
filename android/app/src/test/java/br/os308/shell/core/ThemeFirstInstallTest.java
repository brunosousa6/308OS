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

    /** Central de campo: tema "Âmbar" com layout V2 (sem v2_rev) migra uma vez para as cores do cockpit escuro; abas/textos ficam. */
    @Test public void v2AntigoMigraParaCockpitEscuroUmaVez() {
        ThemeSpec old = ThemeSpec.preset("Âmbar");
        old.layout = ThemeSpec.LAYOUT_V2;
        old.v2Rev = 0;
        old.texts.put("home_title", "Meu 308");
        String json = old.toJson().replace("\"v2_rev\":0,\n", "");
        ThemeSpec t = ThemeSpec.forStored(json);
        assertTrue(t.isCockpitV2());
        assertEquals(ThemeSpec.V2_REV, t.v2Rev);
        assertEquals(ThemeSpec.cockpitV2().night, t.night);
        assertEquals(0f, t.borderDp, 0f);
        assertEquals("Meu 308", t.texts.get("home_title"));
        // depois de migrado e salvo, a edição do usuário é respeitada
        t.night.put(ThemeSpec.COLOR_KEYS[0], 0xFF112233);
        assertEquals(Integer.valueOf(0xFF112233), ThemeSpec.forStored(t.toJson()).night.get(ThemeSpec.COLOR_KEYS[0]));
        // Clássico nunca migra
        assertEquals(ThemeSpec.preset("Âmbar").night, ThemeSpec.forStored(ThemeSpec.preset("Âmbar").toJson()).night);
    }
}
