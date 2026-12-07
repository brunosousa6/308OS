package br.os308.shell.core;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

/** NATIVE-01: ordem de resolução, fallback declarado e ausência sem abrir outra tela. */
public class NativeSettingsTest {
    private static NativeSettings.Resolver only(String... ids) {
        Set<String> s = new HashSet<>(Arrays.asList(ids));
        return t -> s.contains(t.toString());
    }

    @Test public void clockPrefersExplicitDateTimeComponent() {
        NativeSettings.Target t = NativeSettings.pick(NativeSettings.CLOCK, x -> true);
        assertEquals("com.android.settings/com.android.settings.Settings$DateTimeSettingsActivity", t.toString());
        assertNull(t.note);
    }

    @Test public void clockFallsBackToDateActionThenGenericWithNotice() {
        assertEquals("android.settings.DATE_SETTINGS", NativeSettings.pick(NativeSettings.CLOCK, only("android.settings.DATE_SETTINGS")).toString());
        NativeSettings.Target g = NativeSettings.pick(NativeSettings.CLOCK, only("android.settings.SETTINGS"));
        assertNotNull("fallback genérico precisa de aviso", g.note);
    }

    @Test public void nothingResolvesMeansNothingOpens() {
        for (NativeSettings.Entry e : NativeSettings.ALL) assertNull(e.id, NativeSettings.pick(e, x -> false));
    }

    @Test public void carMenuIsCanSettingNeverHeadunitSettings() {
        for (NativeSettings.Target t : NativeSettings.CAR.targets) assertEquals(Apps.NWD_CAN, t.pkg);
        // ausente o can.setting, não cai no car.setting (ajustes da central) em silêncio
        assertNull(NativeSettings.pick(NativeSettings.CAR, only(Apps.CAR_SETTING, "com.android.car.setting/com.android.car.setting.home_horizontalActivity")));
    }

    @Test public void headunitEntryOrder() {
        assertEquals(Apps.CAR_SETTING, NativeSettings.pick(NativeSettings.HEADUNIT, only(Apps.CAR_SETTING, "android.settings.DISPLAY_SETTINGS")).toString());
        assertEquals("android.settings.DISPLAY_SETTINGS", NativeSettings.pick(NativeSettings.HEADUNIT, only("android.settings.DISPLAY_SETTINGS")).toString());
    }

    @Test public void noEntryUsesFragmentActivityDeepLink() {
        for (NativeSettings.Entry e : NativeSettings.ALL)
            for (NativeSettings.Target t : e.targets)
                assertFalse(String.valueOf(t.cls).contains("FragmentActivity"));
    }

    @Test public void clockLabelSaysAndroidClock() {
        assertEquals("Hora da central (Android)", NativeSettings.CLOCK.label);
    }

    @Test public void headunitDisplayFallbackIsDeclaredNotNwdPanel() {
        NativeSettings.Target t = NativeSettings.pick(NativeSettings.HEADUNIT, only("android.settings.DISPLAY_SETTINGS"));
        assertTrue(t.isAndroidFallback());
        assertNotNull(t.note);
        assertTrue(t.note, t.note.contains("não é o painel NWD"));
    }

    @Test public void androidFallbackNeverPresentedAsNwdPanel() {
        for (NativeSettings.Entry e : NativeSettings.ALL)
            for (NativeSettings.Target t : e.targets)
                if (t.isAndroidFallback()) {
                    boolean generic = t.toString().equals("android.settings.SETTINGS") || t.toString().equals("android.settings.DISPLAY_SETTINGS");
                    if (generic) assertNotNull(e.id + " " + t, t.note);
                    assertFalse(e.id + " " + t, String.valueOf(t.note).toLowerCase().contains("painel nwd") && !t.note.contains("não é o painel NWD"));
                }
        for (NativeSettings.Target t : NativeSettings.CAR.targets) assertFalse(t.isAndroidFallback());
    }
}
