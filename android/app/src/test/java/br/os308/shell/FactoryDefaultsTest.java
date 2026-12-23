package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import br.os308.shell.core.Prefs;
import br.os308.shell.link.PhoneScreenModel;
import br.os308.shell.link.PhoneStatusModel;

/**
 * Interruptor de BUILD (-Pteste308=true): lista TODAS as chaves novas da esteira 1.1 "desligadas de fábrica". No build normal
 * (TESTE_308=false) todas nascem false; no TESTE nascem true, mas o valor já gravado pelo usuário continua valendo. Uma chave nova
 * só passa neste teste se estiver na lista abaixo e seguir BuildConfig.TESTE_308 (nenhuma nasce true por conta própria).
 */
public class FactoryDefaultsTest {
    private static final boolean TESTE = BuildConfig.TESTE_308;

    private static boolean[] defaults(Onda4aTestStore s) {
        return new boolean[] {
            Prefs.tankEnabled(s), Prefs.canBoxEnabled(s), Prefs.diaryHomeEnabled(s), Prefs.tripQueryEnabled(s),
            Prefs.radarEnabled(s), Prefs.phoneLinkEnabled(s), Prefs.bsiEnabled(s),
            Prefs.drivingEnabled(s), br.os308.shell.kit.KitHub.enabled(s),
            PhoneScreenModel.voice(s), PhoneScreenModel.forgottenAlert(s)
        };
    }

    @Test public void chavesNovasNascemSegundoOInterruptorDeBuild() {
        for (boolean d : defaults(new Onda4aTestStore())) assertEquals("padrão = BuildConfig.TESTE_308", TESTE, d);
        assertEquals(TESTE, Prefs.FACTORY_ON);
    }

    @Test public void noBuildNormalTodasNascemDesligadas() {
        if (TESTE) return;   // este teste vale para o APK normal
        for (boolean d : defaults(new Onda4aTestStore())) assertFalse(d);
        assertFalse(PhoneStatusModel.ACC_OFF_PROVEN);
    }

    @Test public void valorGravadoPeloUsuarioVenceOPadrao() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setTankEnabled(s, false);
        Prefs.setRadarEnabled(s, false);
        Prefs.setBsiEnabled(s, false);
        Prefs.setPhoneLinkEnabled(s, false);
        assertFalse(Prefs.tankEnabled(s));
        assertFalse(Prefs.radarEnabled(s));
        assertFalse(Prefs.bsiEnabled(s));
        assertFalse(Prefs.phoneLinkEnabled(s));
        Prefs.setTankEnabled(s, true);
        assertTrue(Prefs.tankEnabled(s));
    }

    @Test public void accOffSegueOInterruptor() {
        assertEquals(TESTE, PhoneStatusModel.ACC_OFF_PROVEN);
    }

    /** Toda constante Prefs.KEY_*_ENABLED nova precisa entrar em defaults() acima (e no interruptor). */
    @Test public void nenhumaChaveEnabledForaDaLista() throws Exception {
        Set<String> conhecidas = new HashSet<>(Arrays.asList("tank_enabled", "canbox_enabled", "diary_home_enabled",
                "trip_query_enabled", "radar_enabled", "phonelink_enabled", "bsi_enabled", "driving_enabled"));
        for (Field f : Prefs.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || !f.getName().startsWith("KEY_") || !f.getName().endsWith("_ENABLED")) continue;
            f.setAccessible(true);
            String v = String.valueOf(f.get(null));
            assertTrue("chave nova sem passar pelo interruptor de build: " + f.getName() + "=" + v, conhecidas.contains(v));
        }
    }
}
