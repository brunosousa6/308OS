package br.os308.shell.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NativeAudioBootCoordinator.Result;
import br.os308.shell.media.NativeAudioStateRepository.BootGate;
import br.os308.shell.media.NativeAudioStateRepository.BootResult;
import br.os308.shell.media.NativeAudioStateRepository.BootStop;
import br.os308.shell.media.NativeAudioStateRepository.SendResult;
import br.os308.shell.vehicle.CallState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

/**
 * Restauração opt-in do som nativo ao ligar (vc48, matriz A01-A23 de 10_TESTES_AVD_CI_RELEASE.md §10.4).
 *
 * SIMULADO: {@link Central} e {@link Env} NÃO são a central. Provam a lógica de software (portas injetadas); o efeito no hardware,
 * o BOOT_COUNT da ROM e a ordem real de inicialização da NWD continuam NÃO VERIFICADOS (A24: pendente de campo, sem teste JVM).
 */
public class NativeAudioBootRestoreTest {
    private static final int[] PROFILE = {0, 10, 6, 12, 14, 7, 7, 1};    // eq, treble, tenor, bass, heavy, fader, balance, loudness
    private static final int[] DEFAULTS = {1, 7, 7, 7, 0, 7, 7, 0};       // reset da NWD: preset 1 e loudness 0

    // ---- fakes

    private static final class MemStore implements NwdEqBaselineStore {
        String rec;
        int saves;
        boolean failSave;
        @Override public String load() { return rec; }
        @Override public boolean save(String r) { saves++; if (failSave) return false; rec = r; return true; }
        @Override public void clear() { rec = null; }
    }

    private static final class MemPrefs implements NativeAudioBootPrefs {
        boolean enabled, failAttempt, failEnabled;
        String attempted, manual, result, detail;
        long seen = -1, wall;
        int seq, writes;
        @Override public boolean enabled() { return enabled; }
        @Override public boolean setEnabled(boolean on) { writes++; if (failEnabled) return false; enabled = on; return true; }
        @Override public String attemptedToken() { return attempted; }
        @Override public boolean saveAttemptedToken(String t) { writes++; if (failAttempt) return false; attempted = t; return true; }
        @Override public String manualToken() { return manual; }
        @Override public boolean saveManualToken(String t) { writes++; manual = t; return true; }
        @Override public long seenElapsedMs() { return seen; }
        @Override public int bootSeq() { return seq; }
        @Override public boolean saveBootSeen(long e, int s) { writes++; seen = e; seq = s; return true; }
        @Override public String lastResult() { return result; }
        @Override public String lastDetail() { return detail == null ? "" : detail; }
        @Override public long lastWallMs() { return wall; }
        @Override public boolean saveLast(String r, String d, long w) { writes++; result = r; detail = d; wall = w; return true; }
    }

    private static final class Clk implements NativeAudioStateRepository.Clock {
        long t = 1_800_000_000_000L;
        @Override public long now() { return t; }
        @Override public void sleep(long ms) { t += ms; }
    }

    /** SIMULADO: Settings.System + serviço de ajustes; todo comando passa pelo guarda REAL. */
    private static final class Central implements NativeAudioStateRepository.Reader, NativeAudioStateRepository.Sender {
        final Map<String, Integer> settings = new HashMap<>();
        final NwdMediaGuard guard = new NwdMediaGuard();
        final Clk clk;
        final List<NwdMediaGuard.Command> sent = new ArrayList<>();
        int busyAt = -1;                                  // tentativa (0-based) que volta "ocupado"
        int hookAt = -1;
        Runnable hook;                                    // roda DEPOIS da tentativa hookAt-1, ou seja, antes da conferência da hookAt
        Runnable onFirstSend;                             // roda dentro da 1ª tentativa, antes de processá-la

        Central(Clk clk) {
            this.clk = clk;
            settings.put("arm_ctrl_ic", 1);
            settings.put("mcu_max_treble_tenor_bass_volume", 14);
            settings.put("mcu_max_balance_fader", 14);
            settings.put("mcu_current_source", 0);
            settings.put("mcu_state", 1);
            settings.put("mcu_backcar_state", 0);
            settings.put("key_bt_state", 0);
            set(PROFILE);
        }

        void set(int[] v) {
            settings.put("mcu_eq", v[0]); settings.put("mcu_treble", v[1]); settings.put("mcu_tenor", v[2]);
            settings.put("mcu_bass", v[3]); settings.put("mcu_heavy_bass", v[4]); settings.put("mcu_fader", v[5]);
            settings.put("mcu_balance", v[6]); settings.put("mcu_state_equal", v[7]);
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
            int idx = sent.size();
            if (idx == 0 && onFirstSend != null) onFirstSend.run();
            sent.add(c);
            SendResult res;
            if (idx == busyAt) {
                res = new SendResult(false, false, true, "ocupado (aguarde o comando anterior)");
            } else {
                NwdMediaGuard.Verdict v = guard.check(c, snapshot(), clk.now());
                if (!v.allowed) {
                    res = new SendResult(false, false, v.reason);
                } else {
                    int type = c.arg(0), val = c.arg(1);
                    settings.put(NwdEqBaseline.keyOfType(type), val);
                    if (type == 0 || type == 1 || type == 2) settings.put("mcu_eq", 0);
                    res = new SendResult(true, false, v.reason);
                }
            }
            if (hook != null && idx + 1 == hookAt) hook.run();
            return res;
        }
    }

    /** Remetente do caminho de boot (em produção: eqSendAndWaitBoot): conta os envios automáticos. */
    private static final class BootSender implements NativeAudioStateRepository.Sender {
        final Central c;
        int count;
        BootSender(Central c) { this.c = c; }
        @Override public SendResult send(NwdMediaGuard.Command cmd) { count++; return c.send(cmd); }
    }

    private static final class UserSender implements NativeAudioStateRepository.Sender {
        final Central c;
        int count;
        UserSender(Central c) { this.c = c; }
        @Override public SendResult send(NwdMediaGuard.Command cmd) { count++; return c.send(cmd); }
    }

    private static final class FakeCall implements NativeAudioBootCoordinator.CallGate {
        final Env env;
        boolean started, stopped;
        FakeCall(Env env) { this.env = env; }
        @Override public void start() { started = true; }
        @Override public void stop() { stopped = true; }
        @Override public Boolean idle() { return env.callIdle; }
    }

    private static final class Env implements NativeAudioBootCoordinator.Env {
        final Central central;
        final Clk clk;
        NativeAudioStateRepository repo;
        long elapsed = 3_000;
        int bootCount = 5;
        boolean lockOk = true, lockTried;
        Boolean callIdle = Boolean.TRUE;
        final Map<Integer, String> refBlock = new HashMap<>();
        final List<String> logs = new ArrayList<>();
        final List<Long> sleeps = new ArrayList<>();
        SleepHook onSleep;
        Runnable onReferenceCheck;
        boolean repoTouched;

        interface SleepHook { void on(long ms); }

        Env(Central central, Clk clk) { this.central = central; this.clk = clk; }

        @Override public NativeAudioStateRepository repo() { repoTouched = true; return repo; }
        @Override public NativeAudioStateRepository.Reader reader() { return central; }
        @Override public String referenceBlock(int type) {
            if (onReferenceCheck != null) { Runnable r = onReferenceCheck; onReferenceCheck = null; r.run(); }
            if (realRef != null) { NwdEqReference.Gate g = realRef.gateOf(type); return g.allowed ? null : g.reason; }
            return refBlock.get(type);
        }
        NwdEqReference realRef;                           // != null: usa a referência de produção em vez do mapa
        int secured;
        long serviceUpAtMs;                               // uptime em que o serviço da NWD fica de pé
        Runnable onServiceUp;
        @Override public boolean serviceRunning() {
            if (elapsed < serviceUpAtMs) return false;
            if (onServiceUp != null) { Runnable r = onServiceUp; onServiceUp = null; r.run(); }
            return true;
        }
        @Override public boolean secureReference() {
            secured++;
            return realRef == null || realRef.secureBeforeAdjust(central.baseline(), clk.now());
        }
        @Override public long elapsedMs() { return elapsed; }
        @Override public long wallMs() { return clk.now(); }
        @Override public void sleep(long ms) {
            sleeps.add(ms);
            elapsed += ms;
            clk.t += ms;
            if (onSleep != null) onSleep.on(ms);
        }
        @Override public int bootCount() { return bootCount; }
        @Override public boolean tryLock() { lockTried = true; return lockOk; }
        @Override public NativeAudioBootCoordinator.CallGate newCallGate() { return new FakeCall(this); }
        @Override public void log(String msg) { logs.add(msg); }
    }

    private static final class RecExec implements java.util.concurrent.Executor {
        final List<Runnable> tasks = new ArrayList<>();
        @Override public void execute(Runnable r) { tasks.add(r); }
        void runAll() { List<Runnable> t = new ArrayList<>(tasks); tasks.clear(); for (Runnable r : t) r.run(); }
    }

    // ---- fixture

    private final Clk clk = new Clk();
    private final Central nwd = new Central(clk);
    private final BootSender boot = new BootSender(nwd);
    private final UserSender user = new UserSender(nwd);
    private final MemStore mine = new MemStore(), prev = new MemStore(), effect = new MemStore(), attest = new MemStore(),
            before = new MemStore();
    private final MemPrefs prefs = new MemPrefs();
    private final Env env = new Env(nwd, clk);
    private final RecExec exec = new RecExec();
    private NativeAudioStateRepository repo = newRepo("FW1");

    private NativeAudioStateRepository newRepo(String build) {
        NativeAudioStateRepository r = new NativeAudioStateRepository(nwd, user, boot, mine, prev, effect, attest, before, build, clk);
        env.repo = r;
        return r;
    }

    private NativeAudioBootCoordinator coord() { return new NativeAudioBootCoordinator(env, prefs, exec); }

    /** O usuário ajustou no app NWD, capturou e confirmou que ouviu (nada enviado). */
    private void prepareProfile() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        assertNull(repo.confirmCapturedProfile());
    }

    private NativeAudioBootCoordinator optIn() {
        prepareProfile();
        NativeAudioBootCoordinator c = coord();
        assertNull(c.setEnabled(true));
        return c;
    }

    /** Reinício da central: a NWD volta aos padrões; novo processo (coordenador novo), uptime baixo. */
    private void reboot(int bootCount) {
        nwd.set(DEFAULTS);
        nwd.sent.clear();
        boot.count = 0;
        env.bootCount = bootCount;
        env.elapsed = 3_000;
    }

    @Test public void semAjusteAnteriorNo308os_confirmarGravaAReferencia_eOBootRestaura() {
        MemStore refStore = new MemStore();
        env.realRef = new NwdEqReference(refStore, "FW1");
        nwd.set(PROFILE);
        assertNull(repo.capture());
        assertNull(repo.confirmCapturedProfile());             // só o atestado, sem a referência
        assertNotNull("ligar sem referência é recusado", coord().setEnabled(true));
        assertFalse(prefs.enabled);
        assertNull(coord().confirmHeard());
        String saved = refStore.rec;
        assertNotNull(saved);
        assertNull(coord().setEnabled(true));
        assertEquals("nada enviado até aqui", 0, nwd.sent.size());
        // reset REAL da NWD (McuAudioManager.initVolume): preset 1 e loudness 0; os tons continuam gravados
        reboot(6);
        nwd.set(new int[]{1, 10, 6, 12, 14, 7, 7, 0});
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(NativeAudioBootCoordinator.Result.APPLIED_PUBLISHED, c.lastStatus().result);
        int[][] want = {{0, 10}, {1, 6}, {2, 12}, {17, 1}, {7, 14}};   // tons e grave pesado gravados mas inativos: reenviados mesmo com Settings igual
        assertEquals(want.length, nwd.sent.size());
        for (int i = 0; i < want.length; i++) {
            assertEquals(want[i][0], nwd.sent.get(i).arg(0));
            assertEquals(want[i][1], nwd.sent.get(i).arg(1));
        }
        assertEquals(Integer.valueOf(0), nwd.settings.get("mcu_eq"));
        assertEquals("o boot não regrava a referência", saved, refStore.rec);
        assertEquals(1, env.secured);
    }

    /** Achado no emulador: mcu_state=1 do boot anterior fazia a janela "aplicar" com o serviço parado e gastar a tentativa. */
    @Test public void servicoDaNwdParteDepois_esperaEAplicaDepoisDoReset() {
        optIn();
        reboot(6);
        nwd.set(PROFILE);                                     // Settings antigos: parecem prontos e já iguais ao perfil
        env.serviceUpAtMs = 40_000;
        env.onServiceUp = () -> nwd.set(new int[]{1, 10, 6, 12, 14, 7, 7, 0});
        long[] firstSend = {0};
        nwd.onFirstSend = () -> firstSend[0] = env.elapsed;
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(NativeAudioBootCoordinator.Result.APPLIED_PUBLISHED, c.lastStatus().result);
        assertTrue("só depois de três leituras com o serviço de pé: " + firstSend[0], firstSend[0] >= 44_000);
        assertEquals(5, nwd.sent.size());
    }

    /** Campo 2026-12-13: serviço de pé, Settings do boot anterior estáveis, e o init audio só depois. A vc48 enviou antes dele. */
    @Test public void valoresDoBootAnteriorEstaveis_esperaOInitAudioDaNwd() {
        optIn();
        reboot(6);
        nwd.set(new int[]{0, 7, 6, 12, 14, 7, 7, 1});         // estável, diferente do perfil, mas ainda sem reset
        env.onSleep = ms -> { if (env.elapsed >= 40_000 && env.elapsed < 42_000) nwd.set(new int[]{1, 10, 6, 12, 14, 7, 7, 0}); };
        long[] firstSend = {0};
        nwd.onFirstSend = () -> firstSend[0] = env.elapsed;
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.APPLIED_PUBLISHED, result(c));
        assertTrue("primeiro envio em " + firstSend[0], firstSend[0] >= 44_000);
        assertTrue(matches(nwd.baseline(), PROFILE));
    }

    @Test public void resetNuncaVisto_nadaEnviado() {
        optIn();
        reboot(6);
        nwd.set(new int[]{0, 7, 6, 12, 14, 7, 7, 1});
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.WAIT_NWD, result(c));
        assertEquals("NWD_RESET_NOT_SEEN", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void servicoDaNwdNuncaParte_nadaEnviado() {
        optIn();
        reboot(6);
        env.serviceUpAtMs = Long.MAX_VALUE;
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(NativeAudioBootCoordinator.Result.WAIT_NWD, c.lastStatus().result);
        assertEquals("NWD_SERVICE_DOWN", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void confirmarSemGravarReferencia_avisa() {
        MemStore refStore = new MemStore();
        refStore.failSave = true;
        env.realRef = new NwdEqReference(refStore, "FW1");
        nwd.set(PROFILE);
        assertNull(repo.capture());
        assertNotNull(coord().confirmHeard());
        assertNotNull(coord().setEnabled(true));
        assertEquals(0, nwd.sent.size());
    }

    private NativeAudioBootCoordinator runBoot() {
        NativeAudioBootCoordinator c = coord();
        exec.tasks.clear();
        c.onLauncherReady();
        exec.runAll();
        return c;
    }

    private static boolean matches(NwdEqBaseline b, int[] v) {
        return b.eq == v[0] && b.treble == v[1] && b.tenor == v[2] && b.bass == v[3] && b.heavy == v[4] && b.fader == v[5]
                && b.balance == v[6] && b.loudness == v[7];
    }

    private Result result(NativeAudioBootCoordinator c) { return c.lastStatus().result; }

    // ================= A1 (RED): o app atual não repõe o perfil depois do reboot da NWD

    @Test public void a1_current_behaviour_rebootResetsEq_andNothingRestoresWithoutApply() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        nwd.set(DEFAULTS);                                    // reboot da NWD
        assertFalse(repo.state().mineMatchesCurrent);         // o perfil NÃO está mais na central
        assertEquals(0, nwd.sent.size());                     // e o repositório sozinho nunca envia sem apply() explícito
    }

    @Test public void a1_bootRestore_afterNwdReboot_restoresConfirmedProfile_exactlyOnce() {
        optIn();
        reboot(6);
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.APPLIED_PUBLISHED, result(c));
        assertTrue(matches(nwd.baseline(), PROFILE));
        assertEquals(5, nwd.sent.size());
        assertEquals(0, user.count);                          // caminho de usuário intocado
        runBoot();                                            // mesmo boot (app reiniciado): sem 2ª tentativa
        assertEquals(5, nwd.sent.size());
    }

    @Test public void a1_onLauncherReadyTwice_sameInitialization_singleWindow_singleGroup() {
        optIn();
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        exec.tasks.clear();
        c.onLauncherReady();
        c.onLauncherReady();                                  // onCreate repetido (troca de tema)
        assertEquals(1, exec.tasks.size());
        exec.runAll();
        assertEquals(5, nwd.sent.size());
    }

    @Test public void a1_toggleCannotBeEnabled_withoutExplicitAttestation() {
        nwd.set(PROFILE);
        assertNull(repo.capture());                           // capturado, mas o usuário não confirmou que ouviu
        NativeAudioBootCoordinator c = coord();
        assertNotNull(c.setEnabled(true));
        assertFalse(prefs.enabled);
    }

    // ================= A01-A04

    @Test public void A01_disabled_noScheduling_noLock_noSend() {
        prepareProfile();
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.onLauncherReady();
        assertEquals(0, exec.tasks.size());
        assertFalse(env.lockTried);
        assertFalse(env.repoTouched);
        assertEquals(0, nwd.sent.size());
        prefs.enabled = false;
        c.runWindow();                                        // defesa: mesmo chamado direto, nada sai
        assertEquals(0, nwd.sent.size());
        assertFalse(env.lockTried);
    }

    @Test public void A02_noProfile_zeroSends() {
        prefs.enabled = true;                                 // opt-in forçado (a UI não deixaria)
        prefs.attempted = "bc:5";
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.SKIPPED, result(c));
        assertEquals("NO_PROFILE", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A03_capturedWithoutHearingConfirmation_toggleRefused_andBootSendsNothing() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        NativeAudioBootCoordinator c = coord();
        assertNotNull(c.setEnabled(true));
        prefs.enabled = true; prefs.attempted = "bc:5";       // mesmo forçado
        reboot(6);
        NativeAudioBootCoordinator c2 = coord();
        c2.runWindow();
        assertEquals("NO_USER_CONFIRMATION", c2.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A04_buildFingerprintDiffers_zeroSends() {
        optIn();
        repo = newRepo("FW2");                                // firmware novo: perfil e atestado são do FW1
        reboot(6);
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.SKIPPED, result(c));
        assertEquals("PROFILE_FINGERPRINT_CHANGED", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    // ================= A05-A09: esperas

    @Test public void A05_unstableNwd_neverThreeEqualSamples_waits_zeroSends_windowCapped() {
        optIn();
        reboot(6);
        final boolean[] flip = {false};
        env.onSleep = new Env.SleepHook() {
            @Override public void on(long ms) { flip[0] = !flip[0]; nwd.settings.put("mcu_treble", flip[0] ? 8 : 7); }
        };
        long start = env.elapsed;
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.WAIT_NWD, result(c));
        assertEquals(0, nwd.sent.size());
        assertTrue(env.elapsed - start <= NativeAudioBootPolicy.WINDOW_MS + 2 * NativeAudioBootPolicy.SAMPLE_GAP_MS);
        assertTrue(env.elapsed - start >= NativeAudioBootPolicy.WINDOW_MS);
    }

    @Test public void A05_policy_zeroOneTwoStableSamples_wait_threeReady() {
        for (int n = 0; n < 3; n++) {
            assertEquals(NativeAudioBootPolicy.Verdict.WAIT, NativeAudioBootPolicy.evaluate(ready(n)).verdict);
        }
        assertTrue(NativeAudioBootPolicy.evaluate(ready(3)).maySend());
    }

    private static NativeAudioBootPolicy.Input ready(int stable) {
        return new NativeAudioBootPolicy.Input(true, true, true, true, true, false, false, true, 20_000, 1, 1, Boolean.FALSE,
                Boolean.FALSE, true, true, stable, true);
    }

    @Test public void policy_uptimeUnder15s_isTooEarly() {
        NativeAudioBootPolicy.Input x = new NativeAudioBootPolicy.Input(true, true, true, true, true, false, false, true, 14_999, 1, 1,
                Boolean.FALSE, Boolean.FALSE, true, true, 9, true);
        assertEquals(NativeAudioBootPolicy.Reason.TOO_EARLY, NativeAudioBootPolicy.evaluate(x).reason);
    }

    @Test public void A07_nwdNotReady_accOffOrStandby_waits_zeroSends() {
        optIn();
        reboot(6);
        nwd.settings.put("mcu_state", 0);
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.WAIT_NWD, result(c));
        assertEquals(0, nwd.sent.size());
        reboot(7);                                            // a janela esgotada consumiu o boot 6: novo boot
        nwd.settings.remove("mcu_state");                     // desconhecido também espera
        NativeAudioBootCoordinator c2 = coord();
        c2.runWindow();
        assertEquals(Result.WAIT_NWD, result(c2));
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A08_callActiveOrUnknown_blocks_zeroSends() {
        optIn();
        reboot(6);
        env.callIdle = Boolean.FALSE;
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.BLOCKED_CALL, result(c));
        assertEquals(0, nwd.sent.size());
        reboot(7);
        env.callIdle = null;                                  // UNKNOWN nunca é IDLE
        NativeAudioBootCoordinator c2 = coord();
        c2.runWindow();
        assertEquals(Result.BLOCKED_CALL, result(c2));
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A09_reverseActiveOrUnavailable_blocks_zeroSends() {
        optIn();
        reboot(6);
        nwd.settings.put("mcu_backcar_state", 1);
        NativeAudioBootCoordinator c = runBoot();
        assertEquals(Result.BLOCKED_REVERSE, result(c));
        assertEquals(0, nwd.sent.size());
        reboot(7);
        nwd.settings.remove("mcu_backcar_state");             // indisponível: não vale como "sem ré"
        NativeAudioBootCoordinator c2 = coord();
        c2.runWindow();
        assertEquals(Result.BLOCKED_REVERSE, result(c2));
        assertEquals(0, nwd.sent.size());
    }

    // ================= A06, A10-A14

    @Test public void A06_stableOptedIn_atMostOneExecution_andMarkIsDurableBeforeFirstTx6() {
        optIn();
        reboot(6);
        final String[] markAtFirstSend = {"?"};
        nwd.onFirstSend = new Runnable() { @Override public void run() { markAtFirstSend[0] = prefs.attempted; } };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals("bc:6", markAtFirstSend[0]);             // commit ANTES do 1º tx6
        assertEquals(Result.APPLIED_PUBLISHED, result(c));
        assertEquals(5, nwd.sent.size());
        c.runWindow();
        coord().runWindow();
        assertEquals(5, nwd.sent.size());
    }

    @Test public void A06_attemptMarkCommitFails_zeroSends() {
        optIn();
        reboot(6);
        prefs.failAttempt = true;
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.FAILED, result(c));
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A10_alreadyMatches_noChange_zeroSends_noBackup() {
        optIn();
        reboot(6);
        nwd.set(PROFILE);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals("sem o reset visto, 'igual' pode ser só o valor do boot anterior", Result.WAIT_NWD, result(c));
        assertEquals(0, nwd.sent.size());
        assertEquals(0, before.saves);
    }

    @Test public void A11_twoOnCreateSameInitialization_oneGlobalExecution() {
        optIn();
        reboot(6);
        NativeAudioBootCoordinator a = coord(), b = coord();  // dois coordenadores (2 instâncias) no mesmo boot
        exec.tasks.clear();
        a.onLauncherReady();
        b.onLauncherReady();
        exec.runAll();
        assertEquals(5, nwd.sent.size());
    }

    @Test public void A12_secondProcessCannotTakeTheLock_noWriter_reportsBlock() {
        optIn();
        reboot(6);
        env.lockOk = false;
        NativeAudioBootCoordinator c = runBoot();
        assertTrue(env.lockTried);
        assertEquals(Result.SKIPPED, result(c));
        assertEquals("NOT_PROCESS_OWNER", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A12_nonOwnerProcess_writesNothingToPrefs_keepsOwnersLastStatus() {
        optIn();
        reboot(6);
        runBoot();                                            // o dono já tratou este boot
        String lastBefore = prefs.result;
        int writes = prefs.writes;
        env.lockOk = false;                                   // 2º processo (install -r): sem a trava
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(writes, prefs.writes);                   // nem resultado nem marcas nem elapsedRealtime
        assertEquals(lastBefore, prefs.result);
        assertEquals("NOT_PROCESS_OWNER", c.lastStatus().reason);
    }

    @Test public void window_exhausted_consumesTheBoot_appRestartSameBootDoesNotApplyMidTrip() {
        optIn();
        reboot(6);
        env.callIdle = Boolean.FALSE;                         // em chamada durante os 90 s
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.BLOCKED_CALL, result(c));
        assertEquals("bc:6", prefs.attempted);
        env.callIdle = Boolean.TRUE;                          // a chamada acabou; o app reinicia no mesmo boot
        NativeAudioBootCoordinator again = coord();
        again.runWindow();
        assertEquals("ALREADY_ATTEMPTED", again.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void toggle_disableWorksFromTheScreenEvenWithoutAnyReading() {
        NativeAudioBootCoordinator c = optIn();
        assertTrue(c.enabled());                              // a tela lê enabled() direto, sem estado de fundo
        env.repo = null;
        assertNull(c.setEnabled(false));
        assertFalse(c.enabled());
    }

    @Test public void A13_appRestartsSameBootToken_doesNotReapply() {
        optIn();
        reboot(6);
        runBoot();
        assertEquals(5, nwd.sent.size());
        nwd.set(DEFAULTS);                                    // a central reverteu; o app reinicia no MESMO boot
        nwd.sent.clear();
        NativeAudioBootCoordinator again = runBoot();
        assertEquals(0, nwd.sent.size());
        assertEquals("ALREADY_ATTEMPTED", again.lastStatus().reason);
    }

    @Test public void A14_newBootToken_allowsOneNewAttempt() {
        optIn();
        reboot(6);
        runBoot();
        assertEquals(5, nwd.sent.size());
        reboot(7);                                            // reboot verdadeiro
        runBoot();
        assertEquals(5, nwd.sent.size());
        assertEquals("bc:7", prefs.attempted);
    }

    @Test public void bootId_enablingToggle_marksCurrentBootSeen_noApplyInThatBoot() {
        prepareProfile();
        NativeAudioBootCoordinator c = coord();
        assertNull(c.setEnabled(true));                       // ligado no boot 5, central diferente do perfil
        nwd.set(DEFAULTS);
        NativeAudioBootCoordinator c2 = runBoot();            // onCreate seguinte, ainda o boot 5
        assertEquals(0, nwd.sent.size());
        assertEquals("ALREADY_ATTEMPTED", c2.lastStatus().reason);
    }

    // ================= identificador de boot sem BOOT_COUNT

    @Test public void bootId_noBootCount_toggleEstablishesBaseline_thenOnlyLowerUptimeIsNewBoot() {
        env.bootCount = 0;
        env.elapsed = 100_000;
        prepareProfile();
        assertNull(coord().setEnabled(true));
        assertEquals(100_000L, prefs.seen);
        nwd.set(DEFAULTS);
        env.elapsed = 130_000;                                // mesmo boot (uptime maior que o gravado)
        NativeAudioBootCoordinator same = coord();
        same.runWindow();
        assertEquals(0, nwd.sent.size());
        assertEquals("ALREADY_ATTEMPTED", same.lastStatus().reason);
        env.elapsed = 3_000;                                  // reinício: uptime MENOR que o gravado
        NativeAudioBootCoordinator fresh = coord();
        fresh.runWindow();
        assertEquals(5, nwd.sent.size());
        assertEquals(Result.APPLIED_PUBLISHED, result(fresh));
    }

    @Test public void bootId_noBootCountAndNothingStored_isUnknown_zeroSends() {
        env.bootCount = 0;
        prepareProfile();
        prefs.enabled = true;                                 // ligado sem passar pelo toggle (nada gravado)
        nwd.set(DEFAULTS);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals("BOOT_ID_UNKNOWN", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    // ================= A15: intervenção manual

    @Test public void A15_manualEqBeforeWindow_skips_zeroSends() {
        NativeAudioBootCoordinator c0 = optIn();
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.noteManualEq();
        c.runWindow();
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
        assertNotNull(c0);
    }

    @Test public void A15_manualEqDuringWait_interrupts_zeroSends() {
        optIn();
        reboot(6);
        final NativeAudioBootCoordinator c = coord();
        env.onSleep = new Env.SleepHook() {
            int n;
            @Override public void on(long ms) { if (++n == 2) c.noteManualEq(); }
        };
        c.runWindow();
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A15_manualMarkIsDurable_appRestartSameBoot_stillSkips() {
        optIn();
        reboot(6);
        coord().noteManualEq();
        assertEquals("bc:6", prefs.manual);
        NativeAudioBootCoordinator c = coord();               // novo processo no mesmo boot
        c.runWindow();
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A15_userChangesValuesAfterStabilization_noSend_manualOverride() {
        optIn();
        reboot(6);
        env.onReferenceCheck = new Runnable() {               // roda entre a estabilização e o 1º envio
            @Override public void run() { nwd.settings.put("mcu_fader", 9); }
        };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.SKIPPED, result(c));
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A15_manualEqBetweenSends_abortsRemaining_partial() {
        optIn();
        reboot(6);
        final NativeAudioBootCoordinator c = coord();
        nwd.hookAt = 2;
        nwd.hook = new Runnable() { @Override public void run() { c.noteManualEq(); } };
        c.runWindow();
        assertEquals(Result.PARTIAL, result(c));
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(2, nwd.sent.size());
    }

    @Test public void busyRefusal_meansUserIsActing_abortsWithoutRetry() {
        optIn();
        reboot(6);
        nwd.busyAt = 1;
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.PARTIAL, result(c));
        assertEquals("MANUAL_OVERRIDE", c.lastStatus().reason);
        assertEquals(2, nwd.sent.size());                     // 1 aceito + 1 "ocupado"; nenhum depois, nenhuma retentativa
        coord().runWindow();
        assertEquals(2, nwd.sent.size());
    }

    // ================= A16: ré/chamada entre dois tx6

    @Test public void A16_reverseStartsBetweenSends_abortsRemaining_keepsPartialReport() {
        optIn();
        reboot(6);
        nwd.hookAt = 2;
        nwd.hook = new Runnable() { @Override public void run() { nwd.settings.put("mcu_backcar_state", 1); } };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.PARTIAL, result(c));
        assertEquals("BLOCKED_REVERSE", c.lastStatus().reason);
        assertEquals(2, nwd.sent.size());
        assertEquals(2, c.lastStatus().sent);
        BootResult r = repo.lastBoot();
        assertNotNull(r.report);
        assertEquals(NativeAudioStateRepository.Result.NOT_SENT, r.report.op(NativeAudioStateRepository.Control.BASS).result());
    }

    @Test public void A16_callStartsBetweenSends_abortsRemaining() {
        optIn();
        reboot(6);
        nwd.hookAt = 3;
        nwd.hook = new Runnable() { @Override public void run() { env.callIdle = Boolean.FALSE; } };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.PARTIAL, result(c));
        assertEquals("BLOCKED_CALL", c.lastStatus().reason);
        assertEquals(3, nwd.sent.size());
    }

    @Test public void A16_reverseBeforeFirstSend_isBlockedNotPartial() {
        optIn();
        reboot(6);
        env.onReferenceCheck = new Runnable() { @Override public void run() { nwd.settings.put("mcu_backcar_state", 1); } };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.BLOCKED_REVERSE, result(c));
        assertEquals(0, nwd.sent.size());
    }

    // ================= A17: a central reverte depois do readback

    @Test public void A17_centralRevertsAfterReadback_isReported_notPersistent_noResend() {
        optIn();
        reboot(6);
        env.onSleep = new Env.SleepHook() {
            @Override public void on(long ms) { if (ms == NativeAudioBootCoordinator.SETTLE_MS) nwd.set(DEFAULTS); }
        };
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.REVERTED, result(c));
        assertEquals(5, nwd.sent.size());                     // sem reenvio
        assertEquals("REVERTED", prefs.result);
    }

    @Test public void A17_valuesHold_afterSettle_reportsPublishedNeverSoundEffect() {
        optIn();
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.APPLIED_PUBLISHED, result(c));
        assertTrue(c.lastStatus().reason.toLowerCase().contains("publicado"));
        assertFalse(NativeAudioBootCoordinator.describe(c.lastStatus()).toLowerCase().contains("efeito confirmado"));
    }

    // ================= A18, A19: cópias

    @Test public void A18_bootBeforeCopyFails_failClosed_zeroSends() {
        optIn();
        reboot(6);
        before.failSave = true;
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.FAILED, result(c));
        assertEquals(0, nwd.sent.size());
        assertEquals(BootStop.BACKUP_FAILED, repo.lastBoot().stop);
    }

    @Test public void A19_autoRestore_keepsUserStoresByteIdentical_andSavesBootBefore() {
        optIn();
        prev.rec = "perfil_previo_manual";
        effect.rec = "v=1;build=FW1;at=1;mcu_bass=12";
        String mineBefore = mine.rec, attestBefore = attest.rec;
        int prevSaves = prev.saves, effectSaves = effect.saves, mineSaves = mine.saves, attestSaves = attest.saves;
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.APPLIED_PUBLISHED, result(c));
        assertEquals("perfil_previo_manual", prev.rec);
        assertEquals(prevSaves, prev.saves);
        assertEquals("v=1;build=FW1;at=1;mcu_bass=12", effect.rec);   // nem limpa nem regrava o efeito
        assertEquals(effectSaves, effect.saves);
        assertEquals(mineBefore, mine.rec);
        assertEquals(mineSaves, mine.saves);
        assertEquals(attestBefore, attest.rec);
        assertEquals(attestSaves, attest.saves);
        NwdEqBaseline.Saved b = NwdEqBaseline.parse(before.rec, "FW1");
        assertNotNull(b);                                     // cópia anterior ao boot: os padrões pós-reset
        assertEquals(Integer.valueOf(7), b.baseline.treble);
        assertNull(repo.state().last);                        // não vira "última aplicação" do usuário
        assertFalse(repo.confirmEffect());                    // e "Confirmei no som" não confirma um envio automático
    }

    @Test public void A19_partialBootRun_alsoLeavesPrevUntouched() {
        optIn();
        prev.rec = "perfil_previo_manual";
        reboot(6);
        nwd.hookAt = 2;
        nwd.hook = new Runnable() { @Override public void run() { nwd.settings.put("mcu_backcar_state", 1); } };
        coord().runWindow();
        assertEquals("perfil_previo_manual", prev.rec);
        assertEquals(0, prev.saves);
    }

    // ================= A20: perfil atualizado invalida a confirmação

    @Test public void A20_recaptureWithDifferentValues_invalidatesAttestation_noAutoApply() {
        optIn();
        nwd.set(new int[] {0, 9, 6, 12, 14, 7, 7, 1});
        assertNull(repo.capture());                           // outro perfil
        assertFalse(repo.attestValid());
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals("NO_USER_CONFIRMATION", c.lastStatus().reason);
        assertEquals(0, nwd.sent.size());
        assertNotNull(coord().setEnabled(true));              // e não dá para religar sem nova confirmação
    }

    @Test public void A20_recaptureWithSameValues_keepsAttestation_hashIgnoresTime() {
        optIn();
        String h1 = repo.attestation().hash;
        clk.t += 86_400_000L;
        assertNull(repo.capture());                           // mesmos valores, outro horário
        assertTrue(repo.attestValid());
        assertEquals(h1, NativeAudioStateRepository.profileHash(repo.profileBaseline(), "FW1"));
    }

    @Test public void attestation_revoke_invalidatesAndDisablingStillWorks() {
        NativeAudioBootCoordinator c = optIn();
        repo.revokeAttestation();
        assertFalse(repo.attestValid());
        assertNull(c.setEnabled(false));
        assertFalse(prefs.enabled);
    }

    // ================= A21, A22: limites e escopo

    @Test public void A21_icLimitsUnavailable_noWriteNoExtrapolation() {
        optIn();
        reboot(6);
        nwd.settings.remove("mcu_max_treble_tenor_bass_volume");
        nwd.settings.remove("mcu_max_balance_fader");
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(Result.BLOCKED_UNSUPPORTED, result(c));
        assertEquals(0, nwd.sent.size());
    }

    @Test public void A22_onlyProfileControls_onlyTx6Types_neverVolumeMuteSourceOrTx31() {
        nwd.set(PROFILE);
        nwd.settings.remove("mcu_heavy_bass");                // o perfil NÃO tem grave pesado (loudness lido é obrigatório: guarda fail-closed do boot)
        assertNull(repo.capture());
        assertNull(repo.confirmCapturedProfile());
        assertNull(coord().setEnabled(true));
        reboot(6);
        nwd.settings.put("mcu_heavy_bass", 0);                // a central volta a publicar, mas o perfil não o inclui
        nwd.settings.put("mcu_state_equal", 0);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        Set<Integer> allowed = new HashSet<>(java.util.Arrays.asList(0, 1, 2, 5, 7, 12, 13, 17));
        assertFalse(nwd.sent.isEmpty());
        for (NwdMediaGuard.Command cmd : nwd.sent) {
            assertEquals(6, cmd.tx);
            assertTrue(allowed.contains(cmd.arg(0)));
            assertTrue(cmd.arg(0) != 7);                      // grave pesado fora do perfil: nunca enviado
        }
        assertEquals(Integer.valueOf(0), nwd.settings.get("mcu_heavy_bass"));
        assertEquals(Integer.valueOf(1), nwd.settings.get("mcu_state_equal"));   // o loudness do perfil (1) volta; o reset (0) é desfeito
    }

    // ================= A23: perfil configurado no app NWD

    @Test public void A23_profileCapturedFromNwdApp_thenConfirmed_enablesOptIn_withoutPriorSend() {
        nwd.set(PROFILE);                                     // o usuário ajustou no app da NWD
        assertNull(repo.capture());
        assertFalse(repo.attestValid());
        assertNull(repo.confirmCapturedProfile());
        assertTrue(repo.attestValid());
        assertEquals("USER_HEARD_NATIVE", repo.attestation().origin);
        assertNull(coord().setEnabled(true));
        assertEquals(0, nwd.sent.size());                     // nada enviado para habilitar
        assertEquals(0, user.count);
    }

    @Test public void A23_confirmCapturedProfile_refusesWhenCentralChangedSinceCapture_sendsNothing() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        nwd.settings.put("mcu_bass", 3);                      // o usuário mexeu depois de capturar
        assertNotNull(repo.confirmCapturedProfile());
        assertFalse(repo.attestValid());
        assertEquals(0, nwd.sent.size());
        assertNull(attest.rec);
    }

    @Test public void attestation_confirmEffectAfterFullUserApply_alsoAttests() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        nwd.set(DEFAULTS);
        repo.apply();                                         // aplicação do usuário (caminho manual)
        assertTrue(user.count > 0);
        assertFalse(repo.attestValid());                      // aplicar não atesta; só o usuário ouvindo
        assertTrue(repo.confirmEffect());
        assertTrue(repo.attestValid());
        assertEquals("USER_APPLIED_308OS", repo.attestation().origin);
    }

    @Test public void attestation_confirmEffectOnPartialApply_doesNotAttest() {
        nwd.set(PROFILE);
        assertNull(repo.capture());
        nwd.set(DEFAULTS);
        nwd.settings.put("mcu_bass", 7);
        repo.apply();
        nwd.settings.put("mcu_bass", 7);                      // a central engoliu o ajuste de graves
        assertTrue(repo.confirmEffect());                     // confirmou o que foi publicado...
        assertFalse(repo.attestValid());                      // ...mas o perfil inteiro NÃO está publicado
    }

    // ================= referência "como estava" (dec. 5)

    @Test public void noPersistedReference_bootSendsNothing_andExplainsWhy() {
        optIn();
        reboot(6);
        env.refBlock.put(0, "não foi possível guardar o ajuste atual (sem referência do EQ)");
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals(0, nwd.sent.size());
        assertEquals(0, before.saves);
        assertEquals(Result.SKIPPED, result(c));
        assertTrue(c.lastStatus().reason.startsWith("NO_REFERENCE"));
        assertEquals(BootStop.NO_REFERENCE, repo.lastBoot().stop);
    }

    @Test public void repository_noGate_failsClosed() {
        optIn();
        reboot(6);
        BootResult r = repo.applyAfterBoot();
        assertEquals(BootStop.NO_GATE, r.stop);
        assertEquals(0, nwd.sent.size());
    }

    // ================= toggle

    @Test public void toggle_disableAlwaysWorks_evenWhenHardwareOrRepoUnavailable() {
        NativeAudioBootCoordinator c = optIn();
        env.repo = null;
        assertNull(c.setEnabled(false));
        assertFalse(prefs.enabled);
        prefs.enabled = true;
        prefs.failEnabled = true;                             // nem o commit grava: o processo para na memória
        assertNotNull(c.setEnabled(false));
        assertFalse(c.enabled());
        c.runWindow();
        assertEquals(0, nwd.sent.size());
    }

    @Test public void toggle_enableRefusedWhenBootCannotBeIdentified() {
        env.bootCount = 0;
        prepareProfile();
        prefs.failAttempt = true;
        assertNotNull(coord().setEnabled(true));
        assertFalse(prefs.enabled);
    }

    // ================= revalidar (só leitura)

    @Test public void revalidate_isReadOnly_andNamesTheBlocker() {
        optIn();
        reboot(6);
        env.elapsed = 60_000;
        env.callIdle = Boolean.TRUE;
        nwd.settings.put("mcu_backcar_state", 1);
        NativeAudioBootCoordinator c = coord();
        String t = c.revalidate();
        assertEquals(0, nwd.sent.size());
        assertEquals(0, before.saves);
        assertTrue(t.toLowerCase().contains("ré"));
        nwd.settings.put("mcu_backcar_state", 0);
        assertTrue(coord().revalidate().toLowerCase().contains("pronto"));
        assertEquals(0, nwd.sent.size());
    }

    // ================= estado de chamada com frescor (HubCallGate)

    private static final class Mono implements br.os308.shell.vehicle.MonoClock {
        long t = 100_000;
        @Override public long nowMs() { return t; }
    }

    @Test public void callGate_freshIdle_true_staleIdle_unknown_activeFalse_unknownNull() {
        Mono m = new Mono();
        CallStateHub hub = new CallStateHub(m);
        final int[] refreshes = {0};
        NativeAudioBootCoordinator.HubCallGate g = new NativeAudioBootCoordinator.HubCallGate(hub, m, new Runnable() {
            @Override public void run() { refreshes[0]++; }
        });
        g.start();
        assertNull(g.idle());                                 // nenhuma leitura ainda: não é IDLE
        hub.update(CallState.IDLE, m.t);
        assertEquals(Boolean.TRUE, g.idle());
        m.t += NativeAudioBootCoordinator.CALL_MAX_AGE_MS + 1;
        assertNull(g.idle());                                 // leitura NÃO reentregue que ficou velha
        hub.update(CallState.IDLE, m.t);
        assertEquals(Boolean.TRUE, g.idle());
        hub.update(CallState.ACTIVE, m.t);
        assertEquals(Boolean.FALSE, g.idle());
        hub.update(CallState.UNKNOWN, m.t);
        assertNull(g.idle());
        g.stop();
        assertFalse(hub.hasListeners());
        assertTrue(refreshes[0] >= 1);
    }

    @Test public void callGate_staleReplayAtStart_needsRenewalBeforeCountingAsIdle() {
        Mono m = new Mono();
        CallStateHub hub = new CallStateHub(m);
        hub.update(CallState.IDLE, m.t);
        m.t += 6_000;                                         // reentrega com 6 s: velha (> REPLAY_FRESH_MS)
        NativeAudioBootCoordinator.HubCallGate g = new NativeAudioBootCoordinator.HubCallGate(hub, m, null);
        g.start();
        assertNull(g.idle());
        hub.update(CallState.IDLE, m.t);                      // o monitor renova a leitura (mesmo estado)
        assertEquals(Boolean.TRUE, g.idle());
        g.stop();
    }

    // ================= registro/estado

    @Test public void status_isPersistedForTheUi_andLogsAreCompact() {
        optIn();
        reboot(6);
        NativeAudioBootCoordinator c = coord();
        c.runWindow();
        assertEquals("APPLIED_PUBLISHED", prefs.result);
        assertTrue(prefs.wall > 0);
        assertTrue(env.logs.size() <= 8);                     // só transições
        NativeAudioBootCoordinator c2 = coord();              // processo novo lê o último resultado
        assertEquals(Result.APPLIED_PUBLISHED, c2.lastStatus().result);
    }
}
