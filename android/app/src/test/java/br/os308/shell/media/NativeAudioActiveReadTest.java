package br.os308.shell.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * AU03: leitura ativa (SettingFeature.getAudioParam, tx 7) SOMENTE leitura. SIMULADO: o "serviço" aqui replica
 * {@code McuAudioManager.getAudioParam/getAudioParamArm} (jadx session_20261127, com arm_ctrl_ic = 1) e NÃO é a central; a resposta
 * real do stub na central segue NAO_VERIFICADA (o guarda ainda recusa a tx 7: ADR pendente).
 */
public class NativeAudioActiveReadTest {
    private static final class FakeService implements NativeAudioActiveRead.Port {
        int preset;
        final int[] mem = {9, 8, 4};
        int fader = 7, balance = 7, loud = 1;
        long t;
        final List<Integer> asked = new ArrayList<>();
        NativeAudioActiveRead.Status failWith;
        int failFrom = -1;
        long costMs;

        @Override public NativeAudioActiveRead.Reading read(int type) {
            asked.add(type);
            t += costMs;
            if (failWith != null && asked.size() > failFrom) return NativeAudioActiveRead.Reading.fail(type, failWith, "simulado: " + failWith);
            switch (type) {
                case 0: case 1: case 2: return NativeAudioActiveRead.Reading.ok(type, preset == 0 ? mem[type] : NativeAudioActiveRead.presetTone(preset, type));
                case 5: return NativeAudioActiveRead.Reading.ok(type, preset);
                case 12: return NativeAudioActiveRead.Reading.ok(type, fader);
                case 13: return NativeAudioActiveRead.Reading.ok(type, balance);
                case 17: return NativeAudioActiveRead.Reading.ok(type, loud);
                default: throw new AssertionError("tipo fora da lista chegou à porta: " + type);
            }
        }

        @Override public long now() { return t; }
    }

    private static NwdEqBaseline rec(int eq, int treble, int tenor, int bass, int fader, int balance, int loud) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = eq; b.treble = treble; b.tenor = tenor; b.bass = bass; b.fader = fader; b.balance = balance; b.loudness = loud;
        return b;
    }

    @Test public void allowlistIsExactlyTheReadableTypes() {
        for (int t : new int[] {0, 1, 2, 5, 12, 13, 17}) assertTrue("" + t, NativeAudioActiveRead.allowed(t));
        for (int t : new int[] {-1, 3, 4, 6, 7, 8, 11, 14, 16, 18, 31, 99}) assertFalse("" + t, NativeAudioActiveRead.allowed(t));
        assertEquals(7, NativeAudioActiveRead.ALLOWED.length);
    }

    @Test public void readsAllSevenAndNeverAsksForOtherTypes() {
        FakeService s = new FakeService();
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
        assertTrue(r.complete());
        assertEquals(7, s.asked.size());
        assertEquals(Integer.valueOf(9), r.get(0));
        assertEquals("", r.detail);
        // tipos proibidos pedidos à mão nunca chegam à porta
        FakeService s2 = new FakeService();
        NativeAudioActiveRead.Result r2 = NativeAudioActiveRead.read(s2, new int[] {7, 14, 31, 2}, 1000);
        assertEquals(Integer.valueOf(4), r2.get(2));
        assertEquals(1, s2.asked.size());
        assertEquals(3, r2.failures.size());
    }

    @Test public void presetTonesComeFromTheTableNotTheMemory() {
        FakeService s = new FakeService();
        s.preset = 2;
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
        assertEquals(Integer.valueOf(5), r.get(0));     // agudos do preset 2
        assertEquals(Integer.valueOf(11), r.get(1));    // médios
        assertEquals(Integer.valueOf(5), r.get(2));     // graves
        assertEquals(Integer.valueOf(2), r.get(5));
        // gravado: personalizado 9/8/4; ativo: preset 2 -> difere em preset e ensina o motivo (memória x ativo)
        List<String> d = NativeAudioActiveRead.diff(r, rec(0, 9, 8, 4, 7, 7, 1));
        assertTrue(d.toString(), d.contains("preset 2≠0"));
        // gravado no mesmo preset: tons comparam com a tabela, não com a memória
        assertTrue(NativeAudioActiveRead.diff(r, rec(2, 9, 8, 4, 7, 7, 1)).isEmpty());
    }

    @Test public void presets1to3ReadBackAsSaved() {
        for (int p = 1; p <= 3; p++) {
            FakeService s = new FakeService();
            s.preset = p;
            NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
            assertEquals(Integer.valueOf(p), r.get(5));
            assertTrue("preset " + p, NativeAudioActiveRead.diff(r, rec(p, 9, 8, 4, 7, 7, 1)).isEmpty());
            assertTrue(NativeAudioActiveRead.summary(r, rec(p, 9, 8, 4, 7, 7, 1)).contains("Confere com o gravado"));
        }
    }

    @Test public void divergenceIsNamed() {
        FakeService s = new FakeService();
        s.fader = 3;
        s.loud = 0;
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
        List<String> d = NativeAudioActiveRead.diff(r, rec(0, 9, 8, 4, 7, 7, 1));
        assertTrue(d.toString(), d.contains("fader 3≠7") && d.contains("loudness 0≠1") && d.size() == 2);
        assertTrue(NativeAudioActiveRead.summary(r, rec(0, 9, 8, 4, 7, 7, 1)).contains("Difere do gravado"));
    }

    @Test public void guardRefusalStopsAndReportsUnconfirmedNeverAValue() {
        FakeService s = new FakeService();
        s.failWith = NativeAudioActiveRead.Status.GUARD_REFUSED;
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
        assertFalse(r.any());
        assertEquals("não insiste depois da recusa", 1, s.asked.size());
        String sum = NativeAudioActiveRead.summary(r, rec(0, 9, 8, 4, 7, 7, 1));
        assertTrue(sum, sum.contains("Ativo (NWD): não confirmado"));
        assertTrue("mostra os dois lados: o gravado também aparece", sum.startsWith("Gravado: preset 0 · ag 9 · gr 4 · fader 7 · bal 7 · loud 1"));
        assertFalse(sum.contains("Confere"));
        assertTrue(sum, NativeAudioActiveRead.summary(r, null).contains("nenhum Meu Som"));
    }

    @Test public void timeoutMarksTheRestAndKeepsWhatWasRead() {
        FakeService s = new FakeService();
        s.costMs = 1500;                      // cada leitura custa 1,5 s; prazo 3 s
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(s);
        assertFalse(r.complete());
        assertTrue(r.any());
        assertTrue(s.asked.size() < 7);
        boolean timeout = false;
        for (NativeAudioActiveRead.Reading f : r.failures) if (f.status == NativeAudioActiveRead.Status.TIMEOUT) timeout = true;
        assertTrue(timeout);
        assertTrue(NativeAudioActiveRead.summary(r, null).contains("parcial"));
    }

    @Test public void portExceptionBecomesExplicitError() {
        NativeAudioActiveRead.Result r = NativeAudioActiveRead.readAll(new NativeAudioActiveRead.Port() {
            @Override public NativeAudioActiveRead.Reading read(int type) { throw new IllegalStateException("x"); }
            @Override public long now() { return 0; }
        });
        assertFalse(r.any());
        assertEquals(7, r.failures.size());
        assertEquals(NativeAudioActiveRead.Status.ERROR, r.failures.get(0).status);
    }

    @Test public void noChannelIsUnconfirmed() {
        assertFalse(NativeAudioActiveRead.read(null, NativeAudioActiveRead.ALLOWED, 100).any());
        assertTrue(NativeAudioActiveRead.summary(null, null).contains("não consultado"));
        assertNull(NativeAudioActiveRead.Result.unconfirmed("x").get(5));
    }
}
