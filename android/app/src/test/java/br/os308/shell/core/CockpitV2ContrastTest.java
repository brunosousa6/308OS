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
        int rail = NoteContrastC10Test.over(p.rail, NoteContrastC10Test.over(Palette.withAlpha(p.glow, p.night ? (int) (70 * p.glowK) : 0), p.bgBottom));
        pair(f, m + "dock: text/rail", p.text, rail);
        return f;
    }

    @Test public void v2NoiteEDiaPassam() {
        ThemeSpec t = ThemeSpec.cockpitV2();
        List<String> f = check(Palette.of(t, true));
        f.addAll(check(Palette.of(t, false)));
        assertTrue(f.toString(), f.isEmpty());
    }

    /** R2: painel ECO. Texto de estado (ok/accent/warn/textDim) >= 4,5:1 e glifo da folha (gráfico, não texto) >= 3:1 sobre as superfícies do pior caso. */
    @Test public void tonsDoEcoLegiveisDiaENoite() {
        List<String> f = new ArrayList<>();
        for (boolean night : new boolean[] {true, false}) {
            Palette p = Palette.of(ThemeSpec.cockpitV2(), night);
            for (int bg : NoteContrastC10Test.surfaces(p)) {
                int[] tones = {p.ok, p.accent, p.warn, p.textDim};
                for (int fg : tones) {
                    double c = ThemeSpec.contrast(fg, bg);
                    if (c < MIN) f.add((night ? "noite" : "dia") + " texto ECO " + String.format(java.util.Locale.ROOT, "%.2f", c));
                    if (c < 3.0) f.add((night ? "noite" : "dia") + " folha ECO " + String.format(java.util.Locale.ROOT, "%.2f", c));
                }
            }
            double num = ThemeSpec.contrast(p.text, p.surface);   // número do ECO e média DESDE A PARTIDA
            if (num < MIN) f.add("número ECO " + num);
        }
        assertTrue(f.toString(), f.isEmpty());
    }

    @Test public void paletaNoturnaSegueASpec() {
        ThemeSpec t = ThemeSpec.cockpitV2();
        assertEquals(0xFF08111B, (int) t.night.get("bg_bottom"));
        assertEquals(0xFF0A1522, (int) t.night.get("bg_top"));
        assertEquals(0xFF152639, (int) t.night.get("card"));
        assertEquals(0xFF2B4055, (int) t.night.get("border"));
        assertEquals(0xFFE9F1F8, (int) t.night.get("text"));
        assertEquals("desvio medido: #90A8BA dá 4,29:1", 0xFFA3B9CA, (int) t.night.get("text_dim"));
        assertEquals("desvio medido: #2B9EE8 dá 3,61:1", 0xFF47B8FF, (int) t.night.get("accent"));
        assertEquals(0xFF2ED6A1, (int) t.night.get("ok"));
        assertEquals(0xFFFFA21A, (int) t.night.get("warn"));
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
