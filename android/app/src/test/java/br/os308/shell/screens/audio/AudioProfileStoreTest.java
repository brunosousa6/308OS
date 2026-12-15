package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.media.NwdEqBaseline;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** Perfis nativo e DSP separados, versionados, com hash e reversão; recusa a assinatura do reset. */
public class AudioProfileStoreTest {
    private static final class Mem implements AudioProfileStore.Storage {
        final Map<String, String> m = new HashMap<>();
        @Override public String get(String k) { return m.get(k); }
        @Override public boolean put(String k, String v) { m.put(k, v); return true; }
        @Override public void remove(String k) { m.remove(k); }
    }

    private static NwdEqBaseline nat(int eq, int bass, int treble, int loud) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = eq; b.bass = bass; b.treble = treble; b.loudness = loud; b.fader = 7; b.balance = 7;
        b.heavy = 14; b.tenor = 6;     // o 308 Audio não gerencia estes dois
        return b;
    }

    @Test public void nativeRoundTripVersionsAndDropsUnmanagedFields() {
        Mem mem = new Mem();
        AudioProfileStore s = new AudioProfileStore(mem, "build-1");
        assertNull(s.loadNative());
        AudioProfileStore.Result r1 = s.saveNative(nat(0, 9, 6, 0), 1000);
        assertTrue(r1.message, r1.ok);
        assertEquals(1, r1.version);
        AudioProfileStore.Record<NwdEqBaseline> rec = s.loadNative();
        assertEquals(Integer.valueOf(9), rec.value.bass);
        assertEquals(Integer.valueOf(6), rec.value.treble);
        assertNull(rec.value.heavy);
        assertNull(rec.value.tenor);
        assertEquals(1, rec.version);
        assertEquals(1000, rec.savedAtMs);
        assertEquals(12, rec.hash.length());
        assertEquals(2, s.saveNative(nat(0, 8, 7, 0), 2000).version);
        assertEquals(Integer.valueOf(8), s.loadNative().value.bass);
        assertEquals(Integer.valueOf(9), s.loadPreviousNative().value.bass);
    }

    @Test public void nativeRevertSwapsAndNeedsAPreviousOne() {
        AudioProfileStore s = new AudioProfileStore(new Mem(), "b");
        assertFalse(s.revertNative());
        s.saveNative(nat(0, 9, 6, 0), 1);
        assertFalse(s.revertNative());
        s.saveNative(nat(0, 5, 5, 0), 2);
        assertTrue(s.revertNative());
        assertEquals(Integer.valueOf(9), s.loadNative().value.bass);
        assertEquals(Integer.valueOf(5), s.loadPreviousNative().value.bass);
    }

    @Test public void revertValidatesThePreviousBeforeSwapping() {
        Mem mem = new Mem();
        AudioProfileStore s = new AudioProfileStore(mem, "b");
        assertTrue(s.saveNative(nat(0, 9, 6, 0), 1).ok);
        assertTrue(s.saveNative(nat(0, 5, 5, 0), 2).ok);
        String cur = mem.m.get(AudioProfileStore.K_NATIVE);
        // anterior adulterado (hash não confere): nada muda
        mem.m.put(AudioProfileStore.K_NATIVE_PREV, "f=1;ver=1;h=000000000000|lixo");
        assertFalse(s.revertNative());
        assertEquals(cur, mem.m.get(AudioProfileStore.K_NATIVE));
        // anterior com hash válido, mas com a assinatura do reset (preset 1 + loudness 0): recusado, atual intacto
        String payload = nat(1, 7, 7, 0).serialize("b", 1);
        String prev = "f=" + AudioProfileStore.FORMAT + ";ver=9;h=" + AudioProfileStore.hash(payload) + "|" + payload;
        mem.m.put(AudioProfileStore.K_NATIVE_PREV, prev);
        assertFalse(s.revertNative());
        assertEquals(cur, mem.m.get(AudioProfileStore.K_NATIVE));
        assertEquals(prev, mem.m.get(AudioProfileStore.K_NATIVE_PREV));
        assertEquals(Integer.valueOf(5), s.loadNative().value.bass);
    }

    @Test public void refusesTheBootResetSignatureAndStoresNothing() {
        Mem mem = new Mem();
        AudioProfileStore s = new AudioProfileStore(mem, "b");
        AudioProfileStore.Result r = s.saveNative(nat(1, 7, 7, 0), 5);
        assertFalse(r.ok);
        assertEquals(BootSignatureGuard.MESSAGE, r.message);
        assertTrue(mem.m.isEmpty());
        assertTrue(s.saveNative(nat(1, 7, 7, 1), 6).ok);         // preset 1 com loudness ligado não é o reset
        assertTrue(s.saveNative(nat(0, 7, 7, 0), 7).ok);         // personalizado com loudness 0 também não
    }

    @Test public void tamperedOrForeignRecordsAreIgnored() {
        Mem mem = new Mem();
        AudioProfileStore s = new AudioProfileStore(mem, "b");
        s.saveNative(nat(0, 9, 6, 0), 1);
        String good = mem.m.get(AudioProfileStore.K_NATIVE);
        mem.m.put(AudioProfileStore.K_NATIVE, good.replace("mcu_bass=9", "mcu_bass=2"));
        assertNull(s.loadNative());
        mem.m.put(AudioProfileStore.K_NATIVE, good.replace("f=1;", "f=2;"));
        assertNull(s.loadNative());
        // um registro com assinatura do reset (gravado por fora da UI, com hash correto) também é recusado na leitura
        NwdEqBaseline bad = new NwdEqBaseline();
        bad.eq = 1; bad.loudness = 0; bad.bass = 7;
        String payload = bad.serialize("b", 1);
        mem.m.put(AudioProfileStore.K_NATIVE, "f=1;ver=9;h=" + AudioProfileStore.hash(payload) + "|" + payload);
        assertNull(s.loadNative());
    }

    @Test public void dspProfileIsSeparateVersionedAndRevertible() {
        Mem mem = new Mem();
        AudioProfileStore s = new AudioProfileStore(mem, "b");
        assertNull(s.loadDsp());
        DspConfig a = DspConfig.defaults().toBuilder().setBassBoost(110, 2).build();
        DspConfig b = DspConfig.defaults().toBuilder().setHighPass(90, 2).build();
        assertTrue(s.saveDsp(a, 10).ok);
        assertTrue(s.saveDsp(b, 20).ok);
        assertEquals(2, s.loadDsp().version);
        // o conteúdo JSON do DspConfig não é conferido aqui: no teste JVM do app org.json é o stub do android.jar (sem dependência real);
        // o round-trip do DspConfig tem teste próprio no módulo audiodsp. Aqui valem versão, data, hash e a geração anterior.
        assertEquals(20, s.loadDsp().savedAtMs);
        assertEquals(1, s.loadPreviousDsp().version);
        assertEquals(10, s.loadPreviousDsp().savedAtMs);
        assertEquals(12, s.loadDsp().hash.length());
        assertTrue(s.revertDsp());
        assertEquals(1, s.loadDsp().version);
        assertEquals(10, s.loadDsp().savedAtMs);
        assertEquals(2, s.loadPreviousDsp().version);
        // nativo e DSP não se misturam
        assertNull(s.loadNative());
        s.saveNative(nat(0, 7, 7, 0), 30);
        assertEquals(1, s.loadNative().version);
        assertNotNull(s.loadDsp());
    }
}
