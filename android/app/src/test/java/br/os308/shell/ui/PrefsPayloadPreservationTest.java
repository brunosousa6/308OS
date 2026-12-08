package br.os308.shell.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.ThemeSpec;
import java.util.Arrays;
import org.junit.Test;

/** D1/D2: round-trip parse(toJson()) preserva abas, cards, métricas, pontos e logos. */
public class PrefsPayloadPreservationTest {
    private static void same(String label, ThemeSpec a) {
        String json = a.toJson();
        ThemeSpec b = ThemeSpec.parse(json);
        assertTrue(label + " " + b.problems, b.problems.isEmpty());
        assertEquals(label, json, b.toJson());
        assertEquals(label, a.tabs, b.tabs);
        assertEquals(label, a.homeCards, b.homeCards);
        assertEquals(label, a.splitCards, b.splitCards);
        assertEquals(label, a.heroMetrics, b.heroMetrics);
        assertEquals(label, a.night, b.night);
        assertEquals(label, a.day, b.day);
        assertEquals(label, a.texts, b.texts);
        assertEquals(label, a.points.keySet(), b.points.keySet());
        for (String k : a.points.keySet()) assertTrue(label + k, Arrays.equals(a.points.get(k), b.points.get(k)));
        assertEquals(label, a.sill.keySet(), b.sill.keySet());
        assertEquals(label, a.logoTopbar, b.logoTopbar);
        assertEquals(label, a.logoHome, b.logoHome);
    }

    @Test
    public void defaultsEPresetsFazemRoundTrip() {
        same("defaults", ThemeSpec.defaults());
        for (String n : ThemeSpec.PRESETS) same(n, ThemeSpec.preset(n));
    }

    @Test
    public void configuracaoCustomizadaSobrevive() {
        ThemeSpec t = ThemeSpec.preset("Verde");
        t.tabs.clear();
        t.tabs.addAll(Arrays.asList("trip", "music", "home", "apps", "eq"));
        t.homeCards.clear();
        t.homeCards.addAll(Arrays.asList("media", "nav"));
        t.heroMetrics.clear();
        t.heroMetrics.addAll(Arrays.asList("rpm", "battery", "odometer", "outside_temp"));
        t.logoHome = true;
        ThemeSpec b = ThemeSpec.parse(t.toJson());
        assertEquals(Arrays.asList("trip", "music", "home", "apps", "eq"), b.tabs);
        assertEquals(Arrays.asList("media", "nav"), b.homeCards);
        assertEquals(Arrays.asList("rpm", "battery", "odometer", "outside_temp"), b.heroMetrics);
        same("custom", t);
        same("custom2x", b);
    }
}
