package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NativeAudioActiveRead;
import br.os308.shell.media.NativeAudioStateRepository;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaGuard;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * AU01: o Desfazer volta ao snapshot COMPLETO (preset 0..5 x loudness 0/1) na ordem que a NWD exige. SIMULADO: {@link FakeNwd} NÃO é a
 * central; replica {@code McuAudioManager.saveAudioParamArm}/{@code getAudioParamArm} (jadx, session_20261127: tons 0/1/2 forçam
 * preset 0; 5=0 recarrega os tons padrão na memória; 5=1..5 só troca o preset e carrega a tabela no hardware; 7/12/13/17 isolados) e
 * passa cada comando pelo {@link NwdMediaGuard} REAL. Prova lógica de software; o efeito no hardware segue NAO_VERIFICADO.
 */
public class AudioUndoTest {
    private static final int[][] ASP_EQ = {{7, 7, 7}, {7, 7, 7}, {5, 11, 5}, {11, 6, 11}, {10, 6, 5}, {9, 5, 8}};   // [preset][agudos, médios, graves]

    /** SIMULADO. Estado observável completo: o que o Settings mostra, a memória do serviço e o que o "hardware" está tocando. */
    static final class FakeNwd {
        int preset, heavy = 3, fader = 7, balance = 7, loud;
        int[] settingsTone = {9, 8, 4};   // chaves mcu_treble/tenor/bass (só mudam por escrita de tom)
        int[] mem = {9, 8, 4};            // mAudioParam[0..2] do serviço
        int[] hw = {9, 8, 4};             // tons que o chip recebeu
        final NwdMediaGuard guard = new NwdMediaGuard();
        long t = 1_000_000;
        final List<int[]> sent = new ArrayList<>();
        int failAt = -1;                  // índice do envio que o serviço recusa

        FakeNwd(int preset, int loud) {
            this.preset = preset;
            this.loud = loud;
            if (preset != 0) System.arraycopy(ASP_EQ[preset], 0, hw, 0, 3);
        }

        NwdMediaGuard.Snapshot snap() {
            NwdMediaGuard.Snapshot s = new NwdMediaGuard.Snapshot();
            s.mcuState = 1; s.backcarState = 0; s.keyBtState = 0; s.currentSource = 0;
            s.armCtrlIc = 1; s.maxTrebleTenorBass = 14; s.maxBalanceFader = 14;
            return s;
        }

        NwdEqBaseline settings() {
            NwdEqBaseline b = new NwdEqBaseline();
            b.eq = preset; b.treble = settingsTone[0]; b.tenor = settingsTone[1]; b.bass = settingsTone[2];
            b.heavy = heavy; b.fader = fader; b.balance = balance; b.loudness = loud;
            return b;
        }

        NativeAudioStateRepository.SendResult send(int type, int value) {
            sent.add(new int[] {type, value});
            if (failAt >= 0 && sent.size() - 1 == failAt) return new NativeAudioStateRepository.SendResult(false, false, "recusado pela central (simulado)");
            NwdMediaGuard.Verdict v = guard.check(NwdMediaGuard.Command.eqSetAudioParam(type, value), snap(), t);
            if (!v.allowed) return new NativeAudioStateRepository.SendResult(false, false, v.reason);
            apply(type, value);
            return new NativeAudioStateRepository.SendResult(true, false, v.reason);
        }

        /** O mesmo efeito de uma escrita do usuário (sem passar pelo plano do desfazer). */
        void apply(int type, int value) {
            switch (type) {
                case 0: case 1: case 2:
                    preset = 0; mem[type] = value; settingsTone[type] = value; hw[type] = value;
                    break;
                case 5:
                    if (value == 0) { for (int i = 0; i < 3; i++) { mem[i] = ASP_EQ[0][i]; hw[i] = ASP_EQ[0][i]; } }
                    else System.arraycopy(ASP_EQ[value], 0, hw, 0, 3);
                    preset = value;
                    break;
                case 7: heavy = value; break;
                case 12: fader = value; break;
                case 13: balance = value; break;
                case 17: loud = value; break;
                default: throw new IllegalArgumentException("tipo " + type);
            }
        }

        /** getAudioParam (tx 7) como em McuAudioManager.getAudioParam (com arm_ctrl_ic = 1). */
        int active(int type) {
            switch (type) {
                case 0: case 1: case 2: return preset == 0 ? mem[type] : ASP_EQ[preset][type];
                case 5: return preset;
                case 12: return fader;
                case 13: return balance;
                case 17: return loud;
                default: return 0;
            }
        }

        /** Tudo o que a pessoa poderia perceber: preset, tons no chip e na memória, grave pesado, fader, balanço, loudness. */
        String observable() {
            return "preset=" + preset + " hw=" + java.util.Arrays.toString(hw).replace(", ", ",") + " mem=" + java.util.Arrays.toString(mem).replace(", ", ",")
                    + " set=" + java.util.Arrays.toString(settingsTone).replace(", ", ",") + " heavy=" + heavy + " f=" + fader + " b=" + balance + " l=" + loud;
        }

        AudioUndoRunner.Port port(final boolean withActive, final boolean[] dspRestored, final String dspFail) {
            return new AudioUndoRunner.Port() {
                @Override public String gate() { return null; }
                @Override public NativeAudioStateRepository.SendResult send(int type, int value) { return FakeNwd.this.send(type, value); }
                @Override public NwdEqBaseline read() { return settings(); }
                @Override public void sleep(long ms) { t += ms; }
                @Override public NativeAudioActiveRead.Result active() {
                    if (!withActive) return NativeAudioActiveRead.Result.unconfirmed("tx 7 fechado no guarda (ADR pendente)");
                    return NativeAudioActiveRead.read(new NativeAudioActiveRead.Port() {
                        @Override public NativeAudioActiveRead.Reading read(int type) { return NativeAudioActiveRead.Reading.ok(type, FakeNwd.this.active(type)); }
                        @Override public long now() { return t; }
                    }, NativeAudioActiveRead.ALLOWED, 1000);
                }
                @Override public String restoreDsp() { if (dspRestored != null) dspRestored[0] = true; return dspFail; }
            };
        }
    }

    /** Sessões que a pessoa pode fazer na tela depois do snapshot. */
    private static final int[][][] SESSIONS = {
        {{0, 3}},                                    // agudos
        {{2, 12}},                                   // graves
        {{5, 3}},                                    // preset 3 da central
        {{5, 1}, {17, 1}},                           // preset 1 + loudness
        {{0, 2}, {2, 13}, {12, 2}, {13, 12}, {7, 9}},// tons + palco + grave pesado
        {{5, 0}},                                    // preset 0 cru (recarrega tons padrão na memória)
        {{5, 4}, {0, 5}, {5, 2}},                    // preset, tom (força 0), outro preset
        {{17, 1}, {17, 0}},                          // loudness ida e volta
    };

    @Test public void undoRestoresCompleteSnapshotForPresets0to5AndLoudness0and1() {
        int checked = 0, exact = 0, partialMedios = 0;
        for (int preset = 0; preset <= 5; preset++) {
            for (int loud = 0; loud <= 1; loud++) {
                for (int[][] session : SESSIONS) {
                    FakeNwd n = new FakeNwd(preset, loud);
                    String before = n.observable();
                    NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
                    boolean tainted = false;
                    for (int[] op : session) {
                        n.apply(op[0], op[1]);
                        if (op[0] == 5 && op[1] == 0) tainted = true;
                    }
                    n.sent.clear();
                    AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(true, null, null), snap, false, tainted);
                    String tag = "preset=" + preset + " loud=" + loud + " sessao=" + java.util.Arrays.deepToString(session);
                    for (int[] s : n.sent) {
                        assertFalse(tag + " nunca 5=0", s[0] == 5 && s[1] == 0);
                        assertNotEquals(tag + " nunca tipo 1 (médios fora da lista do 308 Audio)", 1, s[0]);
                    }
                    boolean same = before.equals(n.observable());
                    if (same) {
                        assertTrue(tag + " -> " + r.message, r.level == AudioUndoRunner.Level.COMPLETE || r.level == AudioUndoRunner.Level.NOTHING);
                        exact++;
                    } else {
                        // o que sobra é só o chip em médios (tipo 1): NUNCA declarado como sucesso total, e o motivo é dito
                        assertEquals(tag + " -> " + r.message, AudioUndoRunner.Level.PARTIAL, r.level);
                        assertTrue(tag + " -> " + r.message, r.message.contains("médios"));
                        partialMedios++;
                        String[] a = before.split(" "), b = n.observable().split(" ");
                        for (int i = 0; i < a.length; i++) {
                            if (!a[i].equals(b[i])) assertTrue(tag + " só hw/mem de médios pode diferir: " + a[i] + " vs " + b[i], a[i].startsWith("hw=") || a[i].startsWith("mem="));
                        }
                    }
                    checked++;
                }
            }
        }
        assertEquals(6 * 2 * SESSIONS.length, checked);
        assertTrue("a maioria volta exata: " + exact, exact > partialMedios);
        assertTrue("o cenário de médios perdidos existe e é declarado: " + partialMedios, partialMedios > 0);
    }

    @Test public void presetIsTheLastWriteWhenSnapshotHadAPreset() {
        FakeNwd n = new FakeNwd(3, 1);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(0, 2);                    // mexer num tom derruba o preset 3
        n.apply(17, 0);
        List<AudioUndoPlanner.Step> plan = AudioUndoPlanner.plan(snap, n.settings());
        assertEquals("tom, loudness e preset por último: " + plan, 3, plan.size());
        assertEquals(0, plan.get(0).type);
        assertEquals(17, plan.get(1).type);
        assertEquals(5, plan.get(2).type);
        assertEquals(3, plan.get(2).value);
    }

    @Test public void customSnapshotNeverSendsPresetAndRewritesAllTonesFromAPreset() {
        FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(5, 2);                    // a pessoa escolheu o preset 2 (as chaves de tom do Settings continuam as personalizadas)
        List<AudioUndoPlanner.Step> plan = AudioUndoPlanner.plan(snap, n.settings());
        assertEquals("agudos e graves (forçam preset 0; médios não são enviados): " + plan, 2, plan.size());
        for (AudioUndoPlanner.Step s : plan) assertTrue(s.type == 0 || s.type == 2);
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, null, null), snap, false);
        assertEquals(r.message, AudioUndoRunner.Level.PARTIAL, r.level);       // médios do chip ficaram na tabela do preset 2 (11 != 8)
        assertTrue(r.message, r.message.contains("médios do chip seguem no valor do preset 2"));
    }

    @Test public void nothingToUndoWhenAlreadyEqual() {
        FakeNwd n = new FakeNwd(2, 1);
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, null, null), AudioUndoPlanner.copy(n.settings()), false);
        assertEquals(AudioUndoRunner.Level.NOTHING, r.level);
        assertTrue(n.sent.isEmpty());
    }

    @Test public void partialFailureIsNeverTotalSuccess() {
        FakeNwd n = new FakeNwd(3, 1);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(0, 2);
        n.apply(17, 0);
        n.apply(12, 1);
        n.sent.clear();
        n.failAt = 2;                       // tom e fader passam, o loudness é recusado
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, null, null), snap, false);
        assertEquals(AudioUndoRunner.Level.PARTIAL, r.level);
        assertTrue(r.message, r.message.contains("PARCIAL"));
        assertTrue(r.message, r.message.contains("loudness não enviado"));
        assertEquals("os ajustes seguintes não saem depois da falha", 3, n.sent.size());
        assertNotEquals("preset ficou sem voltar", 3, n.preset);
    }

    @Test public void failureOnFirstStepIsFailedNotComplete() {
        FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(12, 1);
        n.failAt = 0;
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, null, null), snap, false);
        assertEquals(AudioUndoRunner.Level.FAILED, r.level);
        assertTrue(r.message, r.message.contains("NÃO feito"));
    }

    @Test public void gateBlockStopsBeforeEachSendAndIsPartial() {
        final FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(12, 1);
        n.apply(13, 2);
        n.apply(17, 1);
        final int[] calls = {0};
        final AudioUndoRunner.Port base = n.port(false, null, null);
        AudioUndoRunner.Port gated = new AudioUndoRunner.Port() {
            @Override public String gate() { return ++calls[0] == 2 ? "bloqueado: marcha à ré" : null; }
            @Override public NativeAudioStateRepository.SendResult send(int t, int v) { return base.send(t, v); }
            @Override public NwdEqBaseline read() { return base.read(); }
            @Override public void sleep(long ms) { base.sleep(ms); }
            @Override public NativeAudioActiveRead.Result active() { return base.active(); }
            @Override public String restoreDsp() { return base.restoreDsp(); }
        };
        AudioUndoRunner.Result r = AudioUndoRunner.run(gated, snap, false);
        assertEquals(AudioUndoRunner.Level.PARTIAL, r.level);
        assertEquals("só o primeiro envio saiu; a ré bloqueou o resto", 1, n.sent.size());
        assertTrue(r.message, r.message.contains("marcha à ré"));
    }

    @Test public void dspNotRestoredMakesItPartial() {
        FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(12, 1);
        boolean[] called = {false};
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, called, "DSP fora do caminho agora"), snap, true);
        assertTrue(called[0]);
        assertEquals(AudioUndoRunner.Level.PARTIAL, r.level);
        assertTrue(r.message, r.message.contains("DSP não restaurado"));
        assertEquals("o nativo voltou mesmo assim", 7, n.fader);
    }

    @Test public void dspRestoredAndSettingsEqualIsCompleteWithActiveUnconfirmedNote() {
        FakeNwd n = new FakeNwd(0, 1);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(17, 0);
        boolean[] called = {false};
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(false, called, null), snap, true);
        assertEquals(AudioUndoRunner.Level.COMPLETE, r.level);
        assertTrue(r.message, r.message.contains("DSP restaurado"));
        assertTrue(r.message, r.message.contains("Ativo (tx 7) não confirmado"));
    }

    @Test public void activeReadingThatDivergesDowngradesToPartial() {
        // snapshot personalizado; a pessoa mandou 5=0 SEM o plano saber (tonesTainted=false): o Settings confere, o ativo (memória) não
        FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(5, 0);
        AudioUndoRunner.Result r = AudioUndoRunner.run(n.port(true, null, null), snap, false, false);
        assertEquals(r.message, AudioUndoRunner.Level.PARTIAL, r.level);
        assertTrue(r.message, r.message.contains("ativo (tx 7) difere"));
        // com a marca do 5=0 o plano reescreve os tons e fecha
        FakeNwd m = new FakeNwd(0, 0);
        NwdEqBaseline s2 = AudioUndoPlanner.copy(m.settings());
        m.apply(5, 0);
        AudioUndoRunner.Result r3 = AudioUndoRunner.run(m.port(true, null, null), s2, false, true);
        assertEquals(r3.message, AudioUndoRunner.Level.PARTIAL, r3.level);      // tons voltam, mas a memória dos médios (7 em vez de 8) não
        assertTrue(r3.message, r3.message.contains("médios"));
        assertEquals(s2.treble.intValue(), m.mem[0]);
    }

    @Test public void readbackMismatchIsNotConfirmed() {
        FakeNwd n = new FakeNwd(0, 0);
        NwdEqBaseline snap = AudioUndoPlanner.copy(n.settings());
        n.apply(17, 1);
        final FakeNwd f = n;
        AudioUndoRunner.Port base = n.port(false, null, null);
        AudioUndoRunner.Port deaf = new AudioUndoRunner.Port() {      // a central aceita mas o Settings não reflete (engole o valor)
            @Override public String gate() { return null; }
            @Override public NativeAudioStateRepository.SendResult send(int t, int v) { return new NativeAudioStateRepository.SendResult(true, false, "ok"); }
            @Override public NwdEqBaseline read() { return f.settings(); }
            @Override public void sleep(long ms) { }
            @Override public NativeAudioActiveRead.Result active() { return null; }
            @Override public String restoreDsp() { return null; }
        };
        AudioUndoRunner.Result r = AudioUndoRunner.run(deaf, snap, false);
        assertEquals(AudioUndoRunner.Level.PARTIAL, r.level);
        assertTrue(r.message, r.message.contains("não confirmado na leitura de volta"));
    }
}
