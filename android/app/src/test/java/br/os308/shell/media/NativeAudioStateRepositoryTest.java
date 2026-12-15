package br.os308.shell.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NativeAudioStateRepository.Control;
import br.os308.shell.media.NativeAudioStateRepository.Op;
import br.os308.shell.media.NativeAudioStateRepository.Report;
import br.os308.shell.media.NativeAudioStateRepository.Result;
import br.os308.shell.media.NativeAudioStateRepository.SendResult;
import br.os308.shell.media.NativeAudioStateRepository.State;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

/**
 * Áudio nativo (Cockpit V3 §5): níveis solicitado/aceito/publicado/efeito, recusa sem cópia, só controles suportados, nunca grava
 * Settings, só comandos que o {@link NwdMediaGuard} autoriza (tx 6; nunca tx 31).
 *
 * SIMULADO: {@link FakeCentral} NÃO é a central. Espelha o contrato do SettingSimService (nwdsim: tx 6 reflete o valor na chave de
 * Settings.System, lida de volta) e do McuAudioManager.saveAudioParamArm (tons 0/1/2 forçam mcu_eq=0; o preset 5 não reescreve
 * as chaves de tonalidade). Prova lógica de software; o efeito no hardware e o emulador ficam pendentes (AUDIO_NATIVE_PATH.md).
 */
public class NativeAudioStateRepositoryTest {
    private static final class MemStore implements NwdEqBaselineStore {
        String rec;
        int saves;
        boolean failSave;
        @Override public String load() { return rec; }
        @Override public boolean save(String r) { saves++; if (failSave) return false; rec = r; return true; }
        @Override public void clear() { rec = null; }
    }

    private static final class FakeClock implements NativeAudioStateRepository.Clock {
        long t = 1_000_000;
        boolean sleeps = true;
        @Override public long now() { return t; }
        @Override public void sleep(long ms) { if (sleeps) t += ms; }
    }

    /** SIMULADO: Settings.System + serviço de ajustes. Todo comando passa pelo guarda REAL, como em produção. */
    private static final class FakeCentral implements NativeAudioStateRepository.Reader, NativeAudioStateRepository.Sender {
        final Map<String, Integer> settings = new HashMap<>();
        final NwdMediaGuard guard = new NwdMediaGuard();
        final FakeClock clock;
        final List<NwdMediaGuard.Command> sent = new ArrayList<>();      // tentativas (aprovadas ou não)
        final List<Long> sentAt = new ArrayList<>();
        final Set<String> swallow = new HashSet<>();                      // chaves que o "hardware" engole (Settings não muda)
        int writes;                                                       // escritas feitas no Settings (só o serviço simulado)

        FakeCentral(FakeClock clock) {
            this.clock = clock;
            settings.put("arm_ctrl_ic", 1);
            settings.put("mcu_max_treble_tenor_bass_volume", 14);
            settings.put("mcu_max_balance_fader", 14);
            settings.put("mcu_current_source", 0);
            settings.put("mcu_state", 1);
            settings.put("mcu_backcar_state", 0);
            settings.put("key_bt_state", 0);
            set(0, 10, 6, 12, 14, 7, 7, 1);
        }

        void set(int eq, int treble, int tenor, int bass, int heavy, int fader, int balance, int loud) {
            settings.put("mcu_eq", eq); settings.put("mcu_treble", treble); settings.put("mcu_tenor", tenor);
            settings.put("mcu_bass", bass); settings.put("mcu_heavy_bass", heavy); settings.put("mcu_fader", fader);
            settings.put("mcu_balance", balance); settings.put("mcu_state_equal", loud);
        }

        @Override public NwdEqBaseline baseline() {
            NwdEqBaseline b = new NwdEqBaseline();
            b.eq = settings.get("mcu_eq"); b.treble = settings.get("mcu_treble"); b.tenor = settings.get("mcu_tenor");
            b.bass = settings.get("mcu_bass"); b.heavy = settings.get("mcu_heavy_bass"); b.fader = settings.get("mcu_fader");
            b.balance = settings.get("mcu_balance"); b.loudness = settings.get("mcu_state_equal");
            return b;
        }

        @Override public NwdMediaGuard.Snapshot snapshot() {
            NwdMediaGuard.Snapshot s = new NwdMediaGuard.Snapshot();
            s.currentSource = settings.get("mcu_current_source"); s.mcuState = settings.get("mcu_state");
            s.backcarState = settings.get("mcu_backcar_state"); s.keyBtState = settings.get("key_bt_state");
            s.armCtrlIc = settings.get("arm_ctrl_ic"); s.maxTrebleTenorBass = settings.get("mcu_max_treble_tenor_bass_volume");
            s.maxBalanceFader = settings.get("mcu_max_balance_fader"); s.dspMaxEq = settings.get("dsp_max_eq");
            return s;
        }

        @Override public Integer setting(String key) { return settings.get(key); }

        @Override public SendResult send(NwdMediaGuard.Command c) {
            sent.add(c);
            sentAt.add(clock.now());
            NwdMediaGuard.Verdict v = guard.check(c, snapshot(), clock.now());
            if (!v.allowed) return new SendResult(false, false, v.reason);
            int type = c.arg(0), val = c.arg(1);
            String key = NwdEqBaseline.keyOfType(type);
            if (!swallow.contains(key)) {
                settings.put(key, val);
                writes++;
                if (type == 0 || type == 1 || type == 2) { settings.put("mcu_eq", 0); writes++; }
            }
            return new SendResult(true, false, v.reason);
        }
    }

    private final FakeClock clock = new FakeClock();
    private final FakeCentral nwd = new FakeCentral(clock);
    private final MemStore mine = new MemStore(), prev = new MemStore(), effect = new MemStore();
    private final NativeAudioStateRepository repo = new NativeAudioStateRepository(nwd, nwd, mine, prev, effect, "FW1", clock);

    private static List<int[]> typesOf(List<NwdMediaGuard.Command> cmds) {
        List<int[]> out = new ArrayList<>();
        for (NwdMediaGuard.Command c : cmds) out.add(new int[] {c.tx, c.arg(0), c.arg(1)});
        return out;
    }

    /** Captura "Meu som" com o estado A e muda a central para o estado B. */
    private void captureThenChange(int eq, int treble, int tenor, int bass) {
        assertNull(repo.capture());
        nwd.set(eq, treble, tenor, bass, 3, 9, 4, 0);
    }

    // ---- captura / leitura

    @Test public void capture_storesTheRealReadingPersistently_andNeverTouchesTheReferenceStore() {
        assertNull(repo.capture());
        NwdEqBaseline.Saved s = NwdEqBaseline.parse(mine.rec, "FW1");
        assertNotNull(s);
        assertEquals(Integer.valueOf(10), s.baseline.treble);
        assertEquals(Integer.valueOf(14), s.baseline.heavy);
        assertTrue(repo.hasProfile());
        assertEquals(0, nwd.sent.size());
        assertEquals(0, nwd.writes);
        assertNull(prev.rec);
    }

    @Test public void capture_recordsDspBandsWhenPublished_readOnly() {
        nwd.settings.put("dsp_eq_32hz", 6);
        nwd.settings.put("dsp_eq_16Khz", 5);
        assertNull(repo.capture());
        Integer[] b = repo.profileBands();
        assertEquals(Integer.valueOf(6), b[0]);
        assertEquals(Integer.valueOf(5), b[9]);
        assertNull(b[4]);
        State st = repo.state();
        assertEquals(2, st.bandsAvailable);
        assertTrue(st.bandsNote.contains("Somente leitura"));
        assertTrue(st.bandsNote.contains("dsp_max_eq não publicado"));
        assertTrue(st.bandsNote.contains("não são os 31 pontos"));
    }

    @Test public void capture_emptyReadingOrSaveFailure_isRefused() {
        for (String k : new String[] {"mcu_eq", "mcu_treble", "mcu_tenor", "mcu_bass", "mcu_heavy_bass", "mcu_fader", "mcu_balance", "mcu_state_equal"}) {
            nwd.settings.remove(k);
        }
        assertNotNull(repo.capture());
        assertNull(mine.rec);
        nwd.set(0, 10, 6, 12, 14, 7, 7, 1);
        mine.failSave = true;
        assertNotNull(repo.capture());
        assertFalse(repo.hasProfile());
    }

    @Test public void capture_guardsTheBootSignatureOnTheSameReadItWrites_failClosed() {
        // assinatura do reset da NWD (preset 1 + loudness 0): não grava, devolve o motivo e nada fica no store do boot
        nwd.set(1, 7, 7, 7, 14, 7, 7, 0);
        String why = repo.capture();
        assertEquals(NativeAudioStateRepository.RESET_SIGNATURE_MESSAGE, why);
        assertNull(mine.rec);
        assertFalse(repo.hasProfile());
        // preset ou loudness ausentes: leitura nova exigida
        nwd.set(0, 7, 7, 7, 14, 7, 7, 1);
        nwd.settings.remove("mcu_state_equal");
        assertEquals(NativeAudioStateRepository.UNREAD_SIGNATURE_MESSAGE, repo.capture());
        nwd.set(0, 7, 7, 7, 14, 7, 7, 1);
        nwd.settings.remove("mcu_eq");
        assertEquals(NativeAudioStateRepository.UNREAD_SIGNATURE_MESSAGE, repo.capture());
        assertNull(mine.rec);
        // estado válido (personalizado) e preset 1 com loudness ligado gravam
        nwd.set(0, 7, 7, 7, 14, 7, 7, 0);
        assertNull(repo.capture());
        nwd.set(1, 7, 7, 7, 14, 7, 7, 1);
        assertNull(repo.capture());
        assertEquals(0, nwd.sent.size());
    }

    @Test public void profileFromAnotherBuild_isIgnored() {
        assertNull(repo.capture());
        NativeAudioStateRepository other = new NativeAudioStateRepository(nwd, nwd, mine, prev, effect, "FW2", clock);
        assertFalse(other.hasProfile());
        Report r = other.apply();
        assertFalse(r.sentAnything);
        assertEquals(0, nwd.sent.size());
    }

    // ---- recusas

    @Test public void apply_withoutProfile_refuses_andSendsNothing() {
        Report r = repo.apply();
        assertFalse(r.sentAnything);
        assertTrue(r.headline.startsWith("Recusado"));
        assertEquals(0, nwd.sent.size());
        assertNull(prev.rec);
    }

    @Test public void apply_withoutPersistedBackup_refuses_andSendsNothing() {
        captureThenChange(0, 2, 2, 2);
        prev.failSave = true;
        Report r = repo.apply();
        assertFalse(r.sentAnything);
        assertTrue(r.headline, r.headline.contains("som anterior"));
        assertEquals(0, nwd.sent.size());
        assertEquals(0, nwd.writes);
    }

    @Test public void apply_backupIsSavedBeforeTheFirstCommand_andHoldsTheOldState() {
        captureThenChange(0, 2, 3, 4);
        Report r = repo.apply();
        assertTrue(r.sentAnything);
        NwdEqBaseline.Saved p = NwdEqBaseline.parse(prev.rec, "FW1");
        assertNotNull(p);
        assertEquals(Integer.valueOf(2), p.baseline.treble);   // o estado ANTES da aplicação
        assertEquals(Integer.valueOf(4), p.baseline.bass);
        assertTrue(repo.hasPrevious());
    }

    @Test public void apply_withoutArmCtrlIc_refusesEverything_noCommands() {
        captureThenChange(0, 2, 3, 4);
        nwd.settings.put("arm_ctrl_ic", 0);
        Report r = repo.apply();
        assertFalse(r.sentAnything);
        assertTrue(r.headline, r.headline.contains("arm_ctrl_ic"));
        assertEquals(0, nwd.sent.size());
        assertNull(prev.rec);
        assertFalse(repo.state().armOk);
    }

    // ---- só controles suportados, só o que o guarda autoriza

    @Test public void apply_sendsOnlySupportedControls_unsupportedAreRefusedWithReason() {
        captureThenChange(0, 2, 3, 4);
        nwd.settings.remove("mcu_max_balance_fader");        // faixa não lida: fader/balanço sem suporte
        nwd.settings.remove("mcu_heavy_bass");               // chave não publicada: sem leitura de volta
        Report r = repo.apply();
        assertTrue(r.sentAnything);
        Set<Integer> types = new HashSet<>();
        for (NwdMediaGuard.Command c : nwd.sent) types.add(c.arg(0));
        assertFalse(types.contains(12));
        assertFalse(types.contains(13));
        assertFalse(types.contains(7));
        assertEquals(Result.REFUSED, r.op(Control.FADER).result());
        assertTrue(r.op(Control.FADER).detail.contains("faixa não lida"));
        assertTrue(r.op(Control.BALANCE).detail.startsWith("sem suporte"));
    }

    @Test public void apply_valueOutsideTheGuardRange_isRefusedWithoutSending() {
        assertNull(repo.capture());
        nwd.set(0, 10, 6, 12, 14, 7, 7, 1);
        // perfil gravado à mão fora da faixa 0..14 (registro corrompido/de outra central)
        mine.rec = mine.rec.replace("mcu_treble=10", "mcu_treble=40");
        nwd.set(0, 2, 6, 12, 14, 7, 7, 1);
        Report r = repo.apply();
        assertEquals(Result.REFUSED, r.op(Control.TREBLE).result());
        assertTrue(r.op(Control.TREBLE).detail.contains("fora de 0..14"));
        for (NwdMediaGuard.Command c : nwd.sent) assertFalse(c.arg(0) == 0);
    }

    @Test public void apply_usesOnlyTx6WithinTheGuardAllowlist_neverTx31() {
        nwd.settings.put("dsp_max_eq", 6);                    // mesmo com dsp_max_eq publicado, nenhuma tx 31
        for (String k : NativeAudioStateRepository.BAND_KEYS) nwd.settings.put(k, 4);
        captureThenChange(0, 2, 3, 4);
        Report r = repo.apply();
        assertTrue(r.sentAnything);
        assertFalse(nwd.sent.isEmpty());
        for (NwdMediaGuard.Command c : nwd.sent) {
            assertEquals(NwdMediaGuard.DESC_SETTING, c.target);
            assertEquals(6, c.tx);
            assertTrue(NwdMediaGuard.eqTypeAllowed(c.arg(0)));
        }
        State st = repo.state();
        assertEquals(10, st.bandsAvailable);
        for (NativeAudioStateRepository.BandStatus b : st.bands) assertTrue(b.band >= 11 && b.band <= 20);
    }

    @Test public void apply_order_matchesRestorePlan_ofTheExistingBaseline() {
        for (int eq : new int[] {0, 3}) {
            FakeClock c2 = new FakeClock();
            FakeCentral n2 = new FakeCentral(c2);
            n2.set(eq, 10, 6, 12, 14, 7, 7, 1);
            MemStore m2 = new MemStore();
            NativeAudioStateRepository r2 = new NativeAudioStateRepository(n2, n2, m2, new MemStore(), new MemStore(), "FW1", c2);
            assertNull(r2.capture());
            NwdEqBaseline want = NwdEqBaseline.parse(m2.rec, "FW1").baseline;
            n2.set(eq == 0 ? 2 : 0, 1, 1, 1, 1, 1, 1, 0);        // tudo difere (e o preset muda de modo)
            r2.apply();
            List<int[]> expected = new ArrayList<>();
            for (NwdMediaGuard.Command c : want.restorePlan()) expected.add(new int[] {c.tx, c.arg(0), c.arg(1)});
            List<int[]> got = typesOf(n2.sent);
            assertEquals("preset " + eq, expected.size(), got.size());
            for (int i = 0; i < got.size(); i++) assertTrue("preset " + eq + " cmd " + i, Arrays.equals(expected.get(i), got.get(i)));
        }
    }

    @Test public void apply_withPresetNonZero_sendsPreset_andMarksTonesAsSetByPreset() {
        nwd.set(2, 10, 6, 12, 14, 7, 7, 1);
        captureThenChange(0, 1, 1, 1);
        Report r = repo.apply();
        assertEquals(Result.APPLIED, r.op(Control.PRESET).result());
        for (Control t : new Control[] {Control.TREBLE, Control.TENOR, Control.BASS}) assertEquals(Result.NOT_SENT, r.op(t).result());
        assertTrue(r.op(Control.BASS).detail.contains("preset 2"));
        for (NwdMediaGuard.Command c : nwd.sent) assertFalse(c.arg(0) == 0 || c.arg(0) == 1 || c.arg(0) == 2);
    }

    @Test public void apply_customTarget_whileAPresetIsActive_resendsAllTones_evenIfSettingsAlreadyEqual() {
        assertNull(repo.capture());                          // mine: preset 0, 10/6/12
        nwd.set(1, 10, 6, 12, 14, 7, 7, 1);                  // preset 1 ativo; Settings guarda os tons personalizados iguais
        repo.apply();
        Set<Integer> types = new HashSet<>();
        for (NwdMediaGuard.Command c : nwd.sent) types.add(c.arg(0));
        assertTrue(types.containsAll(Arrays.asList(0, 1, 2)));
        assertEquals(Integer.valueOf(0), nwd.settings.get("mcu_eq"));
    }

    @Test public void apply_nothingDifferent_sendsNothing_andKeepsTheOlderBackup() {
        assertNull(repo.capture());
        prev.rec = "marca";                                   // cópia anterior qualquer (não pode ser sobrescrita sem necessidade)
        Report r = repo.apply();
        assertFalse(r.sentAnything);
        assertTrue(r.headline.startsWith("Nada a aplicar"));
        assertEquals(0, nwd.sent.size());
        assertEquals(0, prev.saves);
        assertEquals("marca", prev.rec);
    }

    // ---- quatro níveis

    @Test public void fourLevels_requested_accepted_published_effectOnlyByUser() {
        captureThenChange(0, 2, 3, 4);
        Report r = repo.apply();
        Op t = r.op(Control.TREBLE);
        assertEquals(Integer.valueOf(10), t.requested);
        assertEquals(Boolean.TRUE, t.accepted);
        assertEquals(Boolean.TRUE, t.published);
        assertEquals(Result.APPLIED, t.result());
        State st = repo.state();
        for (NativeAudioStateRepository.ControlStatus c : st.controls) assertFalse(c.control + " efeito", c.effectConfirmed);
        assertTrue(r.headline.contains("NÃO verificado"));
        assertTrue(repo.confirmEffect());                     // o usuário ouviu e confirmou
        st = repo.state();
        assertTrue(st.control(Control.TREBLE).effectConfirmed);
        assertTrue(st.control(Control.BASS).effectConfirmed);
    }

    @Test public void effectConfirmation_isLostWhenTheValueChanges_orOnNewCapture_orReapply() {
        captureThenChange(0, 2, 3, 4);
        repo.apply();
        assertTrue(repo.confirmEffect());
        nwd.settings.put("mcu_treble", 3);                    // alguém mexeu no app NWD
        assertFalse(repo.state().control(Control.TREBLE).effectConfirmed);
        nwd.settings.put("mcu_treble", 10);
        assertTrue(repo.state().control(Control.TREBLE).effectConfirmed);
        assertNull(repo.capture());                           // novo instantâneo: volta a "não confirmado"
        assertFalse(repo.state().control(Control.TREBLE).effectConfirmed);
    }

    @Test public void confirmEffect_withoutAnythingApplied_isRefused() {
        assertFalse(repo.confirmEffect());
        assertNull(repo.capture());
        assertFalse(repo.confirmEffect());
        assertNull(effect.rec);
    }

    @Test public void accepted_butNotPublishedBack_isUnconfirmed_notApplied() {
        captureThenChange(0, 2, 3, 4);
        nwd.swallow.add("mcu_treble");                        // o serviço aceita, o hardware/Settings não reflete
        Report r = repo.apply();
        Op t = r.op(Control.TREBLE);
        assertEquals(Boolean.TRUE, t.accepted);
        assertEquals(Boolean.FALSE, t.published);
        assertEquals(Integer.valueOf(2), t.publishedValue);
        assertEquals(Result.UNCONFIRMED, t.result());
        assertEquals(Result.APPLIED, r.op(Control.BASS).result());
        assertTrue(repo.confirmEffect());                     // só o que foi publicado entra na confirmação
        assertFalse(repo.state().control(Control.TREBLE).effectConfirmed);
        assertTrue(repo.state().control(Control.BASS).effectConfirmed);
    }

    @Test public void guardIntervalBetweenCommands_isRespected_withoutItTheGuardRefuses() {
        captureThenChange(0, 2, 3, 4);
        Report ok = repo.apply();
        assertTrue(ok.headline, ok.headline.contains("0 recusado"));
        for (int i = 1; i < nwd.sentAt.size(); i++) assertTrue(nwd.sentAt.get(i) - nwd.sentAt.get(i - 1) >= NwdMediaGuard.EQ_MIN_INTERVAL_MS);

        FakeClock fast = new FakeClock();
        fast.sleeps = false;
        FakeCentral n2 = new FakeCentral(fast);
        NativeAudioStateRepository r2 = new NativeAudioStateRepository(n2, n2, new MemStore(), new MemStore(), new MemStore(), "FW1", fast);
        assertNull(r2.capture());
        n2.set(0, 1, 1, 1, 1, 1, 1, 0);
        Report bad = r2.apply();
        boolean anyRefused = false;
        for (Control c : Control.values()) if (bad.op(c) != null && bad.op(c).result() == Result.REFUSED) anyRefused = true;
        assertTrue("sem intervalo o guarda recusa (TOO_FAST)", anyRefused);
    }

    // ---- restauração

    @Test public void restorePrevious_returnsToTheSavedState_andRemainsAvailable() {
        captureThenChange(0, 2, 3, 4);                        // som atual = 2/3/4; perfil = 10/6/12
        repo.apply();
        assertEquals(Integer.valueOf(10), nwd.settings.get("mcu_treble"));
        Report r = repo.restorePrevious();
        assertTrue(r.sentAnything);
        assertTrue(r.restore);
        assertEquals(Integer.valueOf(2), nwd.settings.get("mcu_treble"));
        assertEquals(Integer.valueOf(4), nwd.settings.get("mcu_bass"));
        assertEquals(Integer.valueOf(9), nwd.settings.get("mcu_fader"));
        assertTrue(repo.hasPrevious());                       // "sempre disponível": não apaga a cópia
        assertTrue(repo.state().hasPrev);
        assertEquals(Result.APPLIED, r.op(Control.TREBLE).result());
    }

    @Test public void restorePrevious_withoutCopy_isRefused() {
        Report r = repo.restorePrevious();
        assertFalse(r.sentAnything);
        assertTrue(r.headline.contains("não há som anterior"));
        assertEquals(0, nwd.sent.size());
    }

    @Test public void restorePrevious_doesNotOverwriteTheBackup() {
        captureThenChange(0, 2, 3, 4);
        repo.apply();
        String saved = prev.rec;
        int saves = prev.saves;
        repo.restorePrevious();
        assertEquals(saved, prev.rec);
        assertEquals(saves, prev.saves);
    }

    // ---- nada automático, nada de escrita no Settings

    @Test public void readerHasNoWriteMethod_andRepositoryOnlyReadsUntilTheUserActs() {
        for (Method m : NativeAudioStateRepository.Reader.class.getDeclaredMethods()) {
            assertFalse(m.getName(), m.getName().startsWith("put") || m.getName().startsWith("set") && m.getParameterTypes().length > 1
                    || m.getName().startsWith("write"));
        }
        assertEquals(3, NativeAudioStateRepository.Reader.class.getDeclaredMethods().length);
        repo.state();
        repo.state();
        assertTrue(repo.hasProfile() == false && repo.hasPrevious() == false);
        assertEquals(0, nwd.sent.size());
        assertEquals(0, nwd.writes);
        assertNull(mine.rec);
        assertNull(prev.rec);
    }

    @Test public void construction_andStateReads_neverSendOrPersist() {
        NativeAudioStateRepository fresh = new NativeAudioStateRepository(nwd, nwd, mine, prev, effect, "FW1", clock);
        State st = fresh.state();
        assertFalse(st.hasMine);
        assertEquals("sem perfil capturado (capture o som atual primeiro)", st.applyBlock);
        assertEquals("Android / Bluetooth", st.sourceLabel);
        assertEquals(0, nwd.sent.size());
        assertEquals(0, mine.saves + prev.saves + effect.saves);
    }

    // ---- estado por controle

    @Test public void state_reportsSupportPerControl_andPresetNoteForTones() {
        nwd.set(1, 10, 6, 12, 14, 7, 7, 1);
        nwd.settings.remove("mcu_max_balance_fader");
        State st = repo.state();
        assertEquals(Control.values().length, st.controls.size());
        assertTrue(st.control(Control.PRESET).supported);
        assertFalse(st.control(Control.BALANCE).supported);
        assertTrue(st.control(Control.BALANCE).supportNote.contains("faixa não lida"));
        assertTrue(st.control(Control.BASS).supportNote.contains("definido pelo preset 1"));
        assertNull(st.blockReason);
        assertTrue(st.readAtMs > 0);
    }

    @Test public void state_blockedWhenArmCtrlIcIsNotOne_everyControlUnsupported() {
        nwd.settings.put("arm_ctrl_ic", 0);
        State st = repo.state();
        assertFalse(st.armOk);
        for (NativeAudioStateRepository.ControlStatus c : st.controls) assertFalse(c.control.toString(), c.supported);
    }

    @Test public void apply_doesNotMutateTheGuardFor_stateReads() {
        // state() não pode "gastar" o intervalo do guarda: um envio logo depois tem que ser aprovado
        repo.state();
        captureThenChange(0, 2, 3, 4);
        repo.state();
        Report r = repo.apply();
        assertEquals(Result.APPLIED, r.op(Control.TREBLE).result());
    }

    @Test public void unsupportedReason_usesOnlyStaticGuardHelpers() {
        NwdMediaGuard.Snapshot s = nwd.snapshot();
        NwdEqBaseline b = nwd.baseline();
        EnumMap<Control, Op> ops = new EnumMap<>(Control.class);
        for (Control c : Control.values()) assertNull(c.toString(), NativeAudioStateRepository.unsupportedReason(c, s, b));
        assertTrue(NativeAudioStateRepository.buildPlan(b, b, s, ops).isEmpty());
    }
}
