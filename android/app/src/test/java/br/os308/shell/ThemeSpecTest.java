package br.os308.shell;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.os308.shell.core.ThemeSpec;

/** Tema editável: parse/validação (nunca quebra), padrões, round-trip e regras de ordem/visibilidade. */
public class ThemeSpecTest {

    private static String wrap(String body) { return "{\"schema\":\"308os.theme/1\"" + (body.isEmpty() ? "" : "," + body) + "}"; }

    @Test
    public void coresHexValidasEInvalidas() {
        assertEquals(Integer.valueOf(0xFF112233), ThemeSpec.parseColor("#112233"));
        assertEquals(Integer.valueOf(0x80112233), ThemeSpec.parseColor("#80112233"));
        for (String bad : new String[] {"112233", "#12345", "#GG1122", "#1122334455", "", "red", "#11 233"}) assertNull(bad, ThemeSpec.parseColor(bad));
        assertNull(ThemeSpec.parseColor(null));
        assertNull(ThemeSpec.parseColor(Long.valueOf(5)));
        assertEquals("#112233", ThemeSpec.colorString(0xFF112233));
        assertEquals("#80112233", ThemeSpec.colorString(0x80112233));
    }

    @Test
    public void corInvalidaViraPadraoSoNaquelaChave() {
        ThemeSpec d = ThemeSpec.defaults();
        ThemeSpec t = ThemeSpec.parse(wrap("\"colors\":{\"accent\":\"#00FF00\",\"warn\":\"laranja\",\"text\":123}"));
        assertEquals(Integer.valueOf(0xFF00FF00), t.night.get("accent"));          // válida: aplicada
        assertEquals(d.night.get("warn"), t.night.get("warn"));                    // inválida: padrão
        assertEquals(d.night.get("text"), t.night.get("text"));
        assertTrue(t.problems.contains("colors.warn"));
        assertEquals(d.day.get("accent"), t.day.get("accent"));                    // dia intacto
    }

    @Test
    public void camposAusentesViramPadrao() {
        ThemeSpec d = ThemeSpec.defaults();
        ThemeSpec t = ThemeSpec.parse(wrap(""));
        assertEquals(d.toJson(), t.toJson());
        assertTrue(t.problems.isEmpty());
        assertEquals(Arrays.asList("home", "history", "nav", "music", "trip"), d.tabs);
        assertEquals(Integer.valueOf(0xFF0B1220), d.night.get("accent_text"));
    }

    @Test
    public void temaSalvoPreservaAbasAntigasEOrdemSemMigracaoImplicita() {
        ThemeSpec t = ThemeSpec.parse(wrap("\"tabs\":[\"home\",\"trip\",\"nav\",\"music\",\"apps\"]"));
        assertEquals(Arrays.asList("home", "trip", "nav", "music", "apps"), t.tabs);
        t = ThemeSpec.parse(wrap("\"tabs\":[\"history\",\"home\",\"trip\"]"));
        assertEquals(Arrays.asList("history", "home", "trip"), t.tabs);
    }

    @Test public void historicoPassaAbaPermitidaSemRemapearJsonAntigo() {
        assertTrue(Arrays.asList(ThemeSpec.TAB_IDS).contains("history"));
        ThemeSpec old = ThemeSpec.parse(wrap("\"tabs\":[\"home\",\"trip\",\"nav\",\"music\",\"apps\"]"));
        assertEquals(Arrays.asList("home", "trip", "nav", "music", "apps"), old.tabs);
    }

    @Test
    public void jsonQuebradoSchemaErradoERaizNaoObjetoViramPadraoSemLancar() {
        String want = ThemeSpec.defaults().toJson();
        for (String bad : new String[] {"", "{", "[]", "null", "\"x\"", "{\"schema\":\"308os.theme/2\"}", "{\"colors\":{}}",
                "{\"schema\":\"308os.theme/1\",\"colors\":NaN}", "{\"schema\":\"308os.theme/1\",\"a\":01}"}) {
            ThemeSpec t = ThemeSpec.parse(bad);
            assertEquals(bad, want, t.toJson());
            assertFalse(bad, t.problems.isEmpty() && !bad.isEmpty() && !bad.equals("{\"schema\":\"308os.theme/1\"}"));
        }
        assertEquals(want, ThemeSpec.parse(null == null ? "" : "").toJson());
    }

    @Test
    public void numerosSaoLimitados() {
        ThemeSpec t = ThemeSpec.parse(wrap("\"shape\":{\"radius_dp\":500,\"border_dp\":-4,\"glow\":9,\"font_scale\":3}"));
        assertEquals(32, t.radiusDp);
        assertEquals(0f, t.borderDp, 0f);
        assertEquals(1f, t.glow, 0f);
        assertEquals(1.2f, t.fontScale, 0.0001f);
        t = ThemeSpec.parse(wrap("\"shape\":{\"font_scale\":0.1,\"radius_dp\":1}"));
        assertEquals(0.85f, t.fontScale, 0.0001f);
        assertEquals(6, t.radiusDp);
        t = ThemeSpec.parse(wrap("\"shape\":{\"font_scale\":\"grande\",\"glow\":true}"));
        assertEquals(1f, t.fontScale, 0f);                                          // tipo errado: padrão
        assertEquals(0.6f, t.glow, 0.0001f);
    }

    @Test
    public void textoVazioOuLongoETratado() {
        ThemeSpec t = ThemeSpec.parse(wrap("\"texts\":{\"sim_label\":\"   \",\"home_title\":\"" + new String(new char[100]).replace('\0', 'x') + "\",\"brand\":5}"));
        assertEquals("Simulação", t.text("sim_label"));        // o marcador de simulação nunca fica vazio
        assertEquals(40, t.text("home_title").length());
        assertEquals("308 OS", t.text("brand"));
    }

    @Test
    public void abasSemDesconhecidasNemDuplicadasEComMinimo() {
        ThemeSpec t = ThemeSpec.parse(wrap("\"tabs\":[\"apps\",\"zzz\",\"home\",\"apps\",5,\"trip\"]"));
        assertEquals(Arrays.asList("apps", "home", "trip"), t.tabs);
        t = ThemeSpec.parse(wrap("\"tabs\":[\"x\",\"y\"]"));
        assertEquals(Arrays.asList("home", "history", "nav", "music", "trip"), t.tabs);
        t = ThemeSpec.parse(wrap("\"tabs\":[]"));
        assertEquals(5, t.tabs.size());
        t = ThemeSpec.parse(wrap("\"tabs\":[\"home\",\"trip\",\"nav\",\"music\",\"apps\",\"auto\",\"eq\",\"diag\"]"));
        assertEquals(ThemeSpec.MAX_TABS, t.tabs.size());
        assertTrue(t.tabs.contains("auto"));
    }

    @Test
    public void cardsEMetricasDoHero() {
        ThemeSpec t = ThemeSpec.parse(wrap("\"cards\":{\"home\":[\"media\",\"nav\",\"nav\",\"foo\"],\"split\":[\"car\"]},\"hero_metrics\":[\"fuel\",\"fuel\",\"zzz\",\"odometer\"]"));
        assertEquals(Arrays.asList("media", "nav"), t.homeCards);
        assertEquals(Arrays.asList("car"), t.splitCards);
        assertEquals(4, t.heroMetrics.size());
        assertEquals("fuel", t.heroMetrics.get(0));
        assertEquals("odometer", t.heroMetrics.get(1));
        assertEquals(4, new java.util.HashSet<>(t.heroMetrics).size());                 // sem repetição
        for (String m : t.heroMetrics) assertTrue(Arrays.asList(ThemeSpec.METRICS).contains(m));
        t = ThemeSpec.parse(wrap("\"hero_metrics\":[]"));
        assertEquals(Arrays.asList("speed", "range", "mytrip_avg", "coolant"), t.heroMetrics);
    }

    @Test
    public void pontosDoCalloutSaoNormalizados() {
        ThemeSpec d = ThemeSpec.defaults();
        ThemeSpec t = ThemeSpec.parse(wrap("\"car\":{\"points\":{\"driver\":[0.5,0.25],\"trunk\":[2,0.5],\"hood\":[0.1],\"rear_left\":\"x\"},"
                + "\"closed_box\":[0.1,0.1,0.9,0.9],\"open_box\":[0.5,0.5,0.6,0.6]}"));
        assertArrayEquals(new float[] {0.5f, 0.25f}, t.points.get("driver"), 0f);
        assertArrayEquals(d.points.get("trunk"), t.points.get("trunk"), 0f);            // fora de 0..1: padrão
        assertArrayEquals(d.points.get("hood"), t.points.get("hood"), 0f);              // tamanho errado: padrão
        assertArrayEquals(new float[] {0.1f, 0.1f, 0.9f, 0.9f}, t.closedBox, 0f);
        assertArrayEquals(d.openBox, t.openBox, 0f);                                    // caixa minúscula: padrão
    }

    @Test
    public void roundTripExportImportIdentico() {
        ThemeSpec t = ThemeSpec.defaults();
        t.name = "Meu \"tema\" \\ ação\nlinha2";
        t.texts.put("home_title", "Olá \"mundo\" \\ ção");
        t.texts.put("brand", "A\tB ção é");
        t.night.put("accent", 0x80FF8800);
        t.day.put("card", 0xFF123456);
        t.radiusDp = 22;
        t.borderDp = 1.5f;
        t.glow = 0.25f;
        t.fontScale = 1.1f;
        t.tabs.clear();
        t.tabs.addAll(Arrays.asList("music", "home", "settings"));
        t.homeCards.remove("auto");
        t.heroMetrics.set(3, "battery");
        t.points.put("driver", new float[] {0.123f, 0.456f});
        t.logoTopbar = false;
        t.logoHome = true;
        String json = t.toJson();
        ThemeSpec back = ThemeSpec.parse(json);
        assertTrue(back.problems.toString(), back.problems.isEmpty());
        assertEquals(json, back.toJson());
        assertEquals(t.name, back.name);
        assertEquals("Olá \"mundo\" \\ ção", back.text("home_title"));
        assertEquals("A\tB çãoé".length() + 1, back.text("brand").length());
        assertEquals(t.night, back.night);
        assertEquals(t.day, back.day);
        assertEquals(t.tabs, back.tabs);
        assertEquals(t.homeCards, back.homeCards);
        assertEquals(t.heroMetrics, back.heroMetrics);
        assertEquals(22, back.radiusDp);
        assertEquals(1.5f, back.borderDp, 0f);
        assertArrayEquals(new float[] {0.123f, 0.456f}, back.points.get("driver"), 0f);
        assertFalse(back.logoTopbar);
        assertTrue(back.logoHome);
        assertTrue(json.indexOf('ç') < 0);                                              // ASCII puro: sem dependência de charset
    }

    @Test
    public void copiaEhIndependente() {
        ThemeSpec a = ThemeSpec.defaults();
        ThemeSpec b = a.copy();
        b.tabs.remove("history");
        b.night.put("accent", 0xFF000000);
        assertTrue(a.tabs.contains("history"));
        assertEquals(ThemeSpec.defaults().night.get("accent"), a.night.get("accent"));
    }

    @Test
    public void regraDeOrdemEVisibilidade() {
        List<String> l = new ArrayList<>(Arrays.asList("home", "trip", "nav"));
        assertTrue(ThemeSpec.move(l, "nav", -1));
        assertEquals(Arrays.asList("home", "nav", "trip"), l);
        assertFalse(ThemeSpec.move(l, "home", -1));                                    // já é o primeiro
        assertFalse(ThemeSpec.move(l, "trip", 1));                                     // já é o último
        assertFalse(ThemeSpec.move(l, "zzz", 1));
        assertTrue(ThemeSpec.toggle(l, "nav", ThemeSpec.TAB_IDS, 6));                  // oculta
        assertFalse(l.contains("nav"));
        assertTrue(ThemeSpec.toggle(l, "music", ThemeSpec.TAB_IDS, 6));                // mostra (vai ao fim)
        assertEquals("music", l.get(l.size() - 1));
        assertFalse(ThemeSpec.toggle(l, "foo", ThemeSpec.TAB_IDS, 6));                 // id desconhecido
        assertTrue(ThemeSpec.toggle(l, "trip", ThemeSpec.TAB_IDS, 6));
        assertTrue(ThemeSpec.toggle(l, "home", ThemeSpec.TAB_IDS, 6));
        assertEquals(Arrays.asList("music"), l);
        assertFalse(ThemeSpec.toggle(l, "music", ThemeSpec.TAB_IDS, 6));               // nunca zera a lista
        l.addAll(Arrays.asList("home", "trip", "nav", "apps", "auto"));
        assertFalse(ThemeSpec.toggle(l, "eq", ThemeSpec.TAB_IDS, 6));                  // passaria do máximo
    }

    @Test
    public void presetsMudamSoDestaqueEBrilho() {
        ThemeSpec d = ThemeSpec.defaults();
        for (String p : ThemeSpec.PRESETS) {
            ThemeSpec t = ThemeSpec.preset(p);
            assertNotNull(t);
            assertEquals(d.tabs, t.tabs);
            if (ThemeSpec.PRESET_V2.equals(p)) {   // Cockpit V2 troca a paleta inteira e o layout (preset separável); abas do tema intactas
                assertTrue(t.isCockpitV2());
                assertTrue(ThemeSpec.parse(t.toJson()).problems.isEmpty());
                continue;
            }
            assertEquals(d.night.get("card"), t.night.get("card"));
            assertEquals(t.night.get("accent"), t.night.get("glow"));
            assertTrue(ThemeSpec.parse(t.toJson()).problems.isEmpty());
        }
        assertEquals(Integer.valueOf(0xFFFFB020), ThemeSpec.preset("Âmbar").night.get("accent"));
        assertEquals(d.night.get("accent"), ThemeSpec.preset("Padrão").night.get("accent"));
    }

    @Test
    public void padraoEhValidoEAutoConsistente() {
        ThemeSpec d = ThemeSpec.defaults();
        assertTrue(ThemeSpec.parse(d.toJson()).problems.isEmpty());
        assertEquals(d.toJson(), ThemeSpec.parse(d.toJson()).toJson());
        assertEquals(ThemeSpec.COLOR_KEYS.length, d.night.size());
        assertEquals(ThemeSpec.COLOR_KEYS.length, d.day.size());
        assertEquals("Simulação", d.text("sim_label"));
        assertEquals(4, d.heroMetrics.size());
        assertFalse(d.tabs.contains("settings"));                                       // Ajustes é a engrenagem fixa, não aba
    }
}
