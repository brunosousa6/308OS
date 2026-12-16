package br.os308.shell.keys;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelProfileStore.BindingKey;

import org.junit.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WheelProfileStoreTest {

    private static final class InMemoryStore implements KeyValueStore.Writable {
        final Map<String, String> strings = new HashMap<>();
        final Map<String, Integer> ints = new HashMap<>();
        final Map<String, Boolean> bools = new HashMap<>();

        @Override public String getString(String key, String def) {
            return strings.containsKey(key) ? strings.get(key) : def;
        }
        @Override public int getInt(String key, int def) {
            return ints.containsKey(key) ? ints.get(key) : def;
        }
        @Override public boolean getBool(String key, boolean def) {
            return bools.containsKey(key) ? bools.get(key) : def;
        }
        @Override public void putString(String key, String value) { strings.put(key, value); }
        @Override public void putInt(String key, int value) { ints.put(key, value); }
        @Override public void putBool(String key, boolean value) { bools.put(key, value); }
    }

    @Test
    public void factoryDefaultsMatchVc102Behavior() {
        InMemoryStore kv = new InMemoryStore();
        WheelProfileStore store = new WheelProfileStore(kv);

        assertEquals(1, store.currentVersion());
        assertNull(store.lastLoadError());
        assertEquals("NEXT", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("PREVIOUS", store.resolve(LogicalKey.PREVIOUS, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("PLAY_PAUSE", store.resolve(LogicalKey.PLAY_PAUSE, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("NONE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_SHORT, Role.FM));
        assertEquals("NONE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_SHORT, Role.BT_NATIVE));
        assertEquals("NONE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA));
        assertEquals("MUTE_NATIVE", store.resolve(LogicalKey.MUTE, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("NONE", store.resolve(LogicalKey.VOLUME_UP, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("NONE", store.resolve(LogicalKey.CALL, WheelProfileStore.GESTURE_SHORT, Role.AA));
    }

    @Test
    public void saveIncrementsVersionPersistsJsonAndReloads() {
        InMemoryStore kv = new InMemoryStore();
        WheelProfileStore store = new WheelProfileStore(kv);

        Map<BindingKey, String> custom = new LinkedHashMap<>(WheelProfileStore.factoryBindings());
        custom.put(new BindingKey(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA), "VOICE");
        custom.put(new BindingKey(LogicalKey.PLAY_PAUSE, WheelProfileStore.GESTURE_DOUBLE, Role.LOCAL), "OPEN_HOME");

        WheelProfileStore.Profile saved = store.save(custom);
        assertEquals(2, saved.version);

        String json = kv.getString("wheel_profile.current", "");
        assertTrue(json.contains("\"schema\":\"wheel_profile/1\""));
        assertTrue(json.contains("\"version\":2"));

        WheelProfileStore reloaded = new WheelProfileStore(kv);
        assertEquals(2, reloaded.currentVersion());
        assertNull(reloaded.lastLoadError());
        assertEquals("VOICE", reloaded.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA));
        assertEquals("OPEN_HOME", reloaded.resolve(LogicalKey.PLAY_PAUSE, WheelProfileStore.GESTURE_DOUBLE, Role.LOCAL));
    }

    @Test
    public void rollbackKeepsUpToFivePreviousVersions() {
        InMemoryStore kv = new InMemoryStore();
        WheelProfileStore store = new WheelProfileStore(kv); // v1

        for (int i = 2; i <= 7; i++) {
            Map<BindingKey, String> map = new LinkedHashMap<>(WheelProfileStore.factoryBindings());
            map.put(new BindingKey(LogicalKey.NEXT, WheelProfileStore.GESTURE_DOUBLE, Role.AA), "ACTION_V" + i);
            store.save(map);
        }

        assertEquals(7, store.currentVersion());
        assertEquals("ACTION_V7", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_DOUBLE, Role.AA));
        // Histórico guarda até 5 anteriores: v6, v5, v4, v3, v2 (v1 foi descartada)
        assertEquals(5, store.availableRollbackVersions().size());
        assertFalse(store.rollback(1));

        assertTrue(store.rollback(3));
        assertEquals(3, store.currentVersion());
        assertEquals("ACTION_V3", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_DOUBLE, Role.AA));

        // Próximo save após rollback continua incrementando acima do maior já visto
        Map<BindingKey, String> afterRollback = new LinkedHashMap<>(WheelProfileStore.factoryBindings());
        afterRollback.put(new BindingKey(LogicalKey.NEXT, WheelProfileStore.GESTURE_MULTI, Role.AA), "OPEN_NAV");
        WheelProfileStore.Profile v8 = store.save(afterRollback);
        assertEquals(8, v8.version);
    }

    @Test
    public void restoreFactoryResetsToVc102AndKeepsHistory() {
        InMemoryStore kv = new InMemoryStore();
        WheelProfileStore store = new WheelProfileStore(kv);

        Map<BindingKey, String> custom = new LinkedHashMap<>(WheelProfileStore.factoryBindings());
        custom.put(new BindingKey(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA), "VOICE");
        store.save(custom);
        assertEquals(2, store.currentVersion());

        WheelProfileStore.Profile restored = store.restoreFactory();
        assertEquals(3, restored.version);
        assertEquals("NONE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA));
        assertEquals("NEXT", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertTrue(store.rollback(2));
        assertEquals("VOICE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA));
    }

    @Test
    public void saveRefusesVolumeMuteAndCallRemapping() {
        InMemoryStore kv = new InMemoryStore();
        WheelProfileStore store = new WheelProfileStore(kv);

        LogicalKey[] protectedKeys = {
                LogicalKey.VOLUME_UP, LogicalKey.VOLUME_DOWN, LogicalKey.MUTE,
                LogicalKey.CALL, LogicalKey.ENDCALL
        };
        for (LogicalKey protectedKey : protectedKeys) {
            Map<BindingKey, String> invalid = new LinkedHashMap<>(WheelProfileStore.factoryBindings());
            invalid.put(new BindingKey(protectedKey, WheelProfileStore.GESTURE_SHORT, Role.AA), "OPEN_HOME");
            try {
                store.save(invalid);
                fail("Esperava recusa ao remapear tecla protegida: " + protectedKey);
            } catch (IllegalArgumentException expected) {
                // esperado
            }
        }
        assertEquals(1, store.currentVersion());
    }

    @Test
    public void corruptedJsonFallsBackToFactoryAndRecordsReason() {
        InMemoryStore kv = new InMemoryStore();
        kv.putString("wheel_profile.current", "{corrompido");

        WheelProfileStore store = new WheelProfileStore(kv);
        assertNotNull(store.lastLoadError());
        assertEquals("NEXT", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_SHORT, Role.AA));
        assertEquals("NONE", store.resolve(LogicalKey.NEXT, WheelProfileStore.GESTURE_LONG, Role.AA));
    }

    @Test
    public void wrongSchemaFallsBackToFactoryAndRecordsReason() {
        InMemoryStore kv = new InMemoryStore();
        kv.putString("wheel_profile.current", "{\"schema\":\"outro/9\",\"version\":4,\"bindings\":{}}");

        WheelProfileStore store = new WheelProfileStore(kv);
        assertNotNull(store.lastLoadError());
        assertTrue(store.lastLoadError().contains("Schema"));
        assertEquals("PLAY_PAUSE", store.resolve(LogicalKey.PLAY_PAUSE, WheelProfileStore.GESTURE_SHORT, Role.AA));
    }
}
