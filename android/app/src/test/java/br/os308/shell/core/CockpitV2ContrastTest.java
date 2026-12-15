package br.os308.shell.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * UI03/UI01: cores do preset Cockpit V2 (dia e noite) com contraste WCAG >= 4,5:1 nos pares realmente usados na Home V2 e no dock:
 * texto/atenuado/acento/aviso/ok sobre as superfícies (pior caso do C10), texto do botão sobre o acento, texto do dock sobre a barra
 * composta no fundo, e a unidade do bloco DESDE A PARTIDA (acento sobre o cartão). Também fixa o contrato do layout (padrão Clássico,
 * JSON antigo intacto, round-trip).
 */
public class CockpitV2ContrastTest {
    private static final double MIN = 4.5;

    private static void pair(List<String> fails, String name, int fg, int bg) {
        double c = ThemeSpec.contrast(fg, bg);
        if (c < MIN) fails.add(name + " = " + String.format(java.util.Locale.ROOT, "%.2f", c) + ":1");
    }

    private static List<String> check(Palette p) {
        List<String> f = new ArrayList<>();
        String m = p.night ? "noite " : "dia ";
        for (int bg : NoteContrastC10Test.surfaces(p)) {
            pair(f, m + "text", p.text, bg);
            pair(f, m + "textDim", p.textDim, bg);
            pair(f, m + "accent (unidade/tag)", p.accent, bg);
            pair(f, m + "warn (Estimado)", p.warn, bg);
            pair(f, m + "ok (OEM)", p.ok, bg);
        }
        pair(f, m + "botão: accentText/accent", p.accentText, p.accent);
        int rail = NoteContrastC10Test.over(p.rail, NoteContrastC10Test.over(Palette.withAlpha(p.glow, p.dark ? (int) (70 * p.glowK) : 0), p.bgBottom));
        pair(f, m + "dock: text/rail", p.text, rail);
        pair(f, m + "dock: textDim (aba inativa)/rail", p.textDim, rail);
        return f;
    }

    @Test public void v2NoiteEDiaPassam() {
        for (String color : ThemeSpec.COCKPIT_COLORS) {
            ThemeSpec t = ThemeSpec.cockpitV2();
            t.tintCockpit(color);
            List<String> f = check(Palette.of(t, true));
            f.addAll(check(Palette.of(t, false)));
            assertTrue(color + " " + f, f.isEmpty());
        }
    }

    /** R2: painel ECO. Texto de estado (ok/accent/warn/textDim) >= 4,5:1 e glifo da folha (gráfico, não texto) >= 3:1 sobre as superfícies do pior caso. */
    @Test public void tonsDoEcoLegiveisDiaENoite() {
        List<String> f = new ArrayList<>();
        for (String color : ThemeSpec.COCKPIT_COLORS) {
            ThemeSpec t = ThemeSpec.cockpitV2();
            t.tintCockpit(color);
            boolean night = true;   // dia = noite no cockpit (conferido em corDoCockpit...)
            Palette p = Palette.of(t, night);
            for (int bg : NoteContrastC10Test.surfaces(p)) {
                int[] tones = {p.ok, p.accent, p.warn, p.textDim};
                for (int fg : tones) {
                    double c = ThemeSpec.contrast(fg, bg);
                    if (c < MIN) f.add((night ? "noite" : "dia") + " texto ECO " + String.format(java.util.Locale.ROOT, "%.2f", c));
                    if (c < 3.0) f.add((night ? "noite" : "dia") + " folha ECO " + String.format(java.util.Locale.ROOT, "%.2f", c));
                }
            }
            for (int g : new int[] {p.bgTop, p.bgBottom}) {   // cartão translúcido: compõe sobre o fundo antes de medir
                double num = ThemeSpec.contrast(p.text, NoteContrastC10Test.over(p.surface, g));   // número do ECO e média DESDE A PARTIDA
                if (num < MIN) f.add("número ECO " + num);
            }
        }
        assertTrue(f.toString(), f.isEmpty());
    }

    /** Trocar a cor mantém o cockpit e as escolhas do usuário, sobrevive a salvar/ler e não deixa alerta igual ao destaque. */
    @Test public void corDoCockpitTrocaSoAsCores() {
        ThemeSpec azul = ThemeSpec.cockpitV2();
        azul.tintCockpit("Azul");
        assertEquals("Azul é o cockpit original", ThemeSpec.cockpitV2().toJson(), azul.toJson());
        for (String color : ThemeSpec.COCKPIT_COLORS) {
            ThemeSpec t = ThemeSpec.cockpitV2();
            t.texts.put("home_title", "Meu carro");
            t.tintCockpit(color);
            ThemeSpec back = ThemeSpec.forStored(t.toJson());
            assertTrue(color, back.isCockpitV2());
            assertEquals(color, back.cockpitColor());
            assertEquals(t.night, back.night);
            assertEquals(back.night, back.day);
            assertEquals("Meu carro", back.texts.get("home_title"));
            assertFalse(color, back.night.get("warn").equals(back.night.get("accent")));
        }
        ThemeSpec x = ThemeSpec.cockpitV2();
        x.tintCockpit("inexistente");
        assertEquals(ThemeSpec.cockpitV2().toJson(), x.toJson());
    }

    @Test public void paletaCockpitEscuroSegueASpec() {
        ThemeSpec t = ThemeSpec.cockpitV2();
        for (java.util.Map<String, Integer> m : java.util.Arrays.asList(t.night, t.day)) {   // dia = noite: cockpit sempre escuro
            assertEquals(0xFF080F1D, (int) m.get("bg_bottom"));
            assertEquals(0xFF0E1A2E, (int) m.get("bg_top"));
            assertEquals("cartão = branco a 8%, sem borda", 0x14FFFFFF, (int) m.get("card"));
            assertEquals(0xFFEAF0FA, (int) m.get("text"));
            assertEquals(0xFF9FB2CE, (int) m.get("text_dim"));
            assertEquals("desvio medido: #3D8BFF puro dá 4,1:1 como texto; fica como brilho", 0xFF5CA2FF, (int) m.get("accent"));
            assertEquals(0xFF3D8BFF, (int) m.get("glow"));
            assertEquals(0xFF07101E, (int) m.get("accent_text"));
            assertEquals(0xFF3DDC97, (int) m.get("ok"));
            assertEquals(0xFFFFB020, (int) m.get("warn"));
        }
        assertEquals("sem contorno", 0f, t.borderDp, 0f);
        assertEquals(18, t.radiusDp);
        assertEquals(0.35f, t.glow, 0f);
        assertTrue("dia e noite escuros (Palette.dark)", Palette.of(t, false).dark && Palette.of(t, true).dark);
        assertFalse("tema clássico de dia segue claro", Palette.of(ThemeSpec.defaults(), false).dark);
        assertTrue(Palette.of(ThemeSpec.defaults(), true).dark);
    }

    @Test public void padraoEClassicoEJsonAntigoNaoMuda() {
        ThemeSpec d = ThemeSpec.defaults();
        assertEquals(ThemeSpec.LAYOUT_CLASSIC, d.layout);
        assertFalse(d.isCockpitV2());
        assertFalse("Clássico não grava o campo (JSON antigo idêntico)", d.toJson().contains("\"layout\""));
        assertEquals(d.tabs, d.dockTabs());
        assertEquals(ThemeSpec.LAYOUT_CLASSIC, ThemeSpec.parse(d.toJson()).layout);
    }

    @Test public void v2RoundTripEDockDeCincoDestinos() {
        ThemeSpec t = ThemeSpec.cockpitV2();
        String json = t.toJson();
        assertTrue(json.contains("\"layout\":\"cockpit_v2\""));
        ThemeSpec back = ThemeSpec.parse(json);
        assertTrue(back.problems.toString(), back.problems.isEmpty());
        assertTrue(back.isCockpitV2());
        assertEquals(json, back.toJson());
        assertEquals(java.util.Arrays.asList("home", "trip", "nav", "music", "apps"), back.dockTabs());
        assertEquals("abas do tema preservadas (o dock V2 não as sobrescreve)", ThemeSpec.defaults().tabs, back.tabs);
    }

    @Test public void trocaV2ClassicoV2NaoPerdePreferencias() {
        ThemeSpec t = ThemeSpec.preset("Verde");   // tema personalizado qualquer
        t.tabs.clear();
        t.tabs.addAll(java.util.Arrays.asList("home", "music", "apps"));
        t.layout = ThemeSpec.LAYOUT_V2;
        ThemeSpec classic = t.copy();
        classic.layout = ThemeSpec.LAYOUT_CLASSIC;
        ThemeSpec again = ThemeSpec.parse(classic.toJson());
        assertFalse(again.isCockpitV2());
        assertEquals(t.tabs, again.tabs);
        again.layout = ThemeSpec.LAYOUT_V2;
        assertEquals(t.toJson(), ThemeSpec.parse(again.toJson()).toJson());
    }

    @Test public void layoutInvalidoViraClassicoComAviso() {
        ThemeSpec t = ThemeSpec.parse("{\"schema\":\"308os.theme/1\",\"layout\":\"xyz\"}");
        assertEquals(ThemeSpec.LAYOUT_CLASSIC, t.layout);
        assertTrue(t.problems.contains("layout"));
    }
}
