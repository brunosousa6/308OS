package br.os308.shell.media;

import android.content.Context;

import br.os308.shell.vehicle.MonoClock;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Restaura o som nativo do usuário ao ligar, SÓ com opt-in explícito e atestado do usuário (vc48; receita A5-A8). Nunca age sozinho
 * sem as três condições: toggle ligado, perfil atestado ("Ouvi e confirmei este perfil") e inicialização ainda não tentada.
 *
 * <p>Fluxo: {@link #onLauncherReady()} (main) só lê a opção; ligada, agenda UMA janela (máx. 90 s) no executor serial próprio.
 * A janela pega a trava de processo, observa a NWD (3 leituras iguais espaçadas, ré e chamada CONFIRMADAS, mcu_state e arm_ctrl_ic
 * == 1, reset do som pela NWD já visto) e decide pela {@link NativeAudioBootPolicy}. Pronto: grava a marca durável "tentado" (commit) ANTES do 1º tx 6 e chama
 * {@link NativeAudioStateRepository#applyAfterBoot}, que reconfere tudo antes de CADA envio. Depois espera {@link #SETTLE_MS} e relê:
 * se a central desfez os valores, o status é "revertido pela central" (sem reenvio). Uma tentativa por inicialização, sem retry.
 *
 * <p>O resultado nunca afirma efeito sonoro: no máximo "publicado pela NWD". Bloqueante: roda só no executor próprio, NUNCA na main nem
 * dentro do executor do {@link NwdMediaControl} (o envio espera aquela fila: deadlock).
 */
public final class NativeAudioBootCoordinator {
    public static final String TAG = "308os.audio.boot";
    /** Espera depois do envio para reler o que a NWD publica (a central pode reverter os ajustes). */
    public static final long SETTLE_MS = 10_000;
    /** Idade máxima da leitura de chamada para valer como confirmada (o monitor lê a cada 2-5 s). */
    public static final long CALL_MAX_AGE_MS = 12_000;

    public enum Result {
        DISABLED, SKIPPED, WAIT_NWD, BLOCKED_REVERSE, BLOCKED_CALL, BLOCKED_UNSUPPORTED, ALREADY_APPLIED,
        APPLIED_PUBLISHED, REVERTED, PARTIAL, FAILED
    }

    /** Resultado honesto da última janela (ou avaliação). {@code reason} é um código curto ou frase sem dado pessoal. */
    public static final class Status {
        public final Result result;
        public final String reason;
        public final long wallMs;
        public final int sent, published;

        Status(Result result, String reason, long wallMs, int sent, int published) {
            this.result = result;
            this.reason = reason == null ? "" : reason;
            this.wallMs = wallMs;
            this.sent = sent;
            this.published = published;
        }
    }

    /** Estado de chamada com frescor. */
    public interface CallGate {
        void start();

        void stop();

        /** TRUE = IDLE confirmado e recente; FALSE = há chamada; null = desconhecido/velho (nunca vale como IDLE). */
        Boolean idle();
    }

    /** Tudo o que toca o mundo (Android, relógio, trava): injetável para a JVM. */
    public interface Env {
        /** Repositório do áudio nativo (o MESMO de {@code NwdMediaControl#nativeAudio()}); null = indisponível. */
        NativeAudioStateRepository repo();

        NativeAudioStateRepository.Reader reader();

        /** Serviço de ajustes da NWD de pé agora (não o inicia, não transaciona). Bloqueante curto. */
        boolean serviceRunning();

        /** null = a referência "como estava" já gravada cobre o tipo (consulta que NÃO captura); senão o motivo. */
        String referenceBlock(int type);

        /** Grava a referência "como estava" se ainda não há uma. SÓ por ato do usuário ({@link #confirmHeard}), nunca na janela de boot. */
        boolean secureReference();

        /** Relógio monotônico desde o boot (elapsedRealtime). */
        long elapsedMs();

        long wallMs();

        void sleep(long ms) throws InterruptedException;

        /** {@code Settings.Global.BOOT_COUNT}; <= 0 = indisponível. */
        int bootCount();

        /** Exclusividade entre processos (O-08). false por QUALQUER motivo = zero envios. A trava vive até o fim do processo. */
        boolean tryLock();

        CallGate newCallGate();

        void log(String msg);
    }

    private final Env env;
    private final NativeAudioBootPrefs prefs;
    private final Executor exec;
    private final BootIdentity identity;
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicInteger manualSeq = new AtomicInteger();
    private volatile boolean forcedOff, manualPersisted;
    private volatile Status last;

    public NativeAudioBootCoordinator(Env env, NativeAudioBootPrefs prefs, Executor exec) {
        this.env = env;
        this.prefs = prefs;
        this.exec = exec;
        this.identity = new BootIdentity(prefs, env);
    }

    // ---- API (UI / MainActivity / NwdMediaControl)

    /** Chamado a cada {@code MainActivity.onCreate} (repetido na troca de tema): idempotente; desligado não faz NADA (sem trava, sem fila). */
    public void onLauncherReady() {
        if (!enabled()) return;
        if (!started.compareAndSet(false, true)) return;
        try {
            exec.execute(new Runnable() {
                @Override public void run() { runWindow(); }
            });
        } catch (RuntimeException e) {
            env.log("agenda falhou: " + e.getClass().getSimpleName());
        }
    }

    public boolean enabled() { return !forcedOff && prefs.enabled(); }

    /**
     * "Ouvi e confirmei este perfil": atesta o perfil e garante a referência de recuperação. Sem isto, quem só ajusta o som no app da
     * NWD nunca teria referência e toda restauração pararia em NO_REFERENCE. Não envia nada. @return null se feito; senão o motivo.
     */
    public String confirmHeard() {
        NativeAudioStateRepository repo = env.repo();
        if (repo == null) return "áudio nativo indisponível neste aparelho";
        String why = repo.confirmCapturedProfile();
        if (why != null) return why;
        return env.secureReference() ? null : "perfil confirmado, mas não foi possível guardar o som de referência; toque de novo";
    }

    /**
     * Liga/desliga. Ligar exige perfil capturado desta compilação e atestado válido e grava a inicialização ATUAL como já vista (o
     * ato de ligar nunca reaplica no mesmo boot). Desligar SEMPRE funciona: só grava a preferência, sem tocar na central; se nem o
     * commit gravar, este processo para na memória. @return null se feito; senão o motivo (pt-BR).
     */
    public String setEnabled(boolean on) {
        if (!on) {
            forcedOff = true;
            return prefs.setEnabled(false) ? null : "não foi possível gravar; a restauração fica desligada só até reiniciar o app";
        }
        NativeAudioStateRepository repo = env.repo();
        if (repo == null) return "áudio nativo indisponível neste aparelho";
        if (repo.profileStatus() != NativeAudioStateRepository.ProfileStatus.OK) return "capture o som atual (desta versão da central) antes";
        if (!repo.attestValid()) return "toque em \"Ouvi e confirmei este perfil\" antes de ligar";
        String ref = env.referenceBlock(5);
        if (ref != null) return "falta o som de referência (" + ref + "); toque em \"Ouvi e confirmei este perfil\" de novo";
        String token = identity.establish();
        if (token == null) return "não foi possível identificar esta inicialização; restauração não ligada";
        if (!prefs.saveAttemptedToken(token)) return "não foi possível gravar a marca da inicialização";
        if (!prefs.setEnabled(true)) return "não foi possível gravar a opção";
        forcedOff = false;
        return null;
    }

    /** O usuário mexeu no EQ pelo 308OS (qualquer envio dele): interrompe/impede a restauração nesta inicialização. */
    public void noteManualEq() {
        manualSeq.incrementAndGet();                 // vale já para a janela em curso (confere antes de CADA tx 6)
        if (manualPersisted || !enabled()) return;
        String t = identity.resolve();
        if (t != null && prefs.saveManualToken(t)) manualPersisted = true;
    }

    /** Último resultado (esta execução ou o gravado na inicialização anterior); null = nenhum. */
    public Status lastStatus() {
        Status s = last;
        if (s != null) return s;
        String r = prefs.lastResult();
        if (r == null) return null;
        try {
            return new Status(Result.valueOf(r), prefs.lastDetail(), prefs.lastWallMs(), 0, 0);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * "Revalidar agora": SOMENTE leitura. Diz o que bloquearia (ou liberaria) uma restauração se a central fosse reiniciada agora.
     * Bloqueante (~1,5 s para a leitura de chamada): chamar fora da main.
     */
    public String revalidate() {
        NativeAudioStateRepository repo = env.repo();
        if (repo == null) return "Áudio nativo indisponível neste aparelho; nada a validar.";
        NativeAudioStateRepository.Reader rd = env.reader();
        NativeAudioStateRepository.ProfileStatus ps = repo.profileStatus();
        NwdMediaGuard.Snapshot s = rd.snapshot();
        NwdEqBaseline cur = rd.baseline();
        boolean valid = cur != null && !cur.isEmpty() && s.mcuState != null && s.armCtrlIc != null;
        boolean up = env.serviceRunning();
        CallGate call = env.newCallGate();
        Boolean idle;
        try {
            call.start();
            try { env.sleep(1_500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            idle = call.idle();
        } finally {
            call.stop();
        }
        NativeAudioBootPolicy.Input in = new NativeAudioBootPolicy.Input(true, ps != NativeAudioStateRepository.ProfileStatus.NONE,
                ps == NativeAudioStateRepository.ProfileStatus.OK, repo.attestValid(), true, false, false, true,
                Math.max(env.elapsedMs(), NativeAudioBootPolicy.MIN_UPTIME_MS), s.mcuState, s.armCtrlIc, reverse(s),
                idle == null ? null : Boolean.valueOf(!idle.booleanValue()), up, valid, NativeAudioBootPolicy.STABLE_SAMPLES, true);
        NativeAudioBootPolicy.Decision d = NativeAudioBootPolicy.evaluate(in);
        if (!d.maySend()) return "Agora não reaplicaria: " + reasonText(d.reason) + ".";
        String why = repo.bootDryRun(new NativeAudioStateRepository.BootGate() {
            @Override public String referenceBlock(int type) { return env.referenceBlock(type); }

            @Override public NativeAudioStateRepository.BootStop beforeSend() { return NativeAudioStateRepository.BootStop.NONE; }
        });
        if (why != null) return "Nada seria enviado agora: " + why + ".";
        return "Pronto: se a central reiniciar e redefinir o som, o perfil confirmado seria reaplicado (só leitura agora).";
    }

    // ---- janela de boot (síncrona; em produção roda no executor serial próprio, os testes chamam direto)

    private static Boolean reverse(NwdMediaGuard.Snapshot s) { return s.backcarState == null ? null : Boolean.valueOf(s.backcarState.intValue() != 0); }

    private static String valuesSig(NwdEqBaseline b) {
        return b.eq + "," + b.treble + "," + b.tenor + "," + b.bass + "," + b.heavy + "," + b.fader + "," + b.balance + "," + b.loudness;
    }

    /** Assinatura do que precisa ficar parado: valores do EQ, mcu_state, arm_ctrl_ic e a fonte (troca de fonte reinicia a contagem). */
    private static String signature(NwdMediaGuard.Snapshot s, NwdEqBaseline b) {
        return valuesSig(b) + "|" + s.mcuState + "|" + s.armCtrlIc + "|" + s.currentSource;
    }

    void runWindow() {
        if (!enabled()) { finish(Result.DISABLED, "OPTED_OUT", 0, 0, false); return; }
        final long start = env.elapsedMs();
        if (!env.tryLock()) {      // sem a trava este processo NÃO é dono: não envia e não grava nada (o dono é quem registra o resultado)
            finish(Result.SKIPPED, "NOT_PROCESS_OWNER", 0, 0, false);
            return;
        }
        CallGate call = env.newCallGate();
        call.start();
        try {
            window(start, call);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finish(Result.FAILED, "INTERRUPTED", 0, 0, true);
        } catch (RuntimeException e) {
            finish(Result.FAILED, "ERROR_" + e.getClass().getSimpleName(), 0, 0, true);
        } finally {
            call.stop();
            identity.touch();
        }
    }

    private void window(long start, CallGate call) throws InterruptedException {
        NativeAudioStateRepository repo = env.repo();
        NativeAudioStateRepository.Reader rd = env.reader();
        if (repo == null) { finish(Result.BLOCKED_UNSUPPORTED, "AUDIO_UNAVAILABLE", 0, 0, true); return; }
        env.log("janela aberta");
        int stable = 0;
        String prevSig = null;
        long lastSampleAt = 0;
        NativeAudioBootPolicy.Reason lastReason = NativeAudioBootPolicy.Reason.NOT_STABLE;
        String lastToken = null;
        while (true) {
            if (!enabled()) { finish(Result.DISABLED, "OPTED_OUT", 0, 0, false); return; }
            long now = env.elapsedMs();
            if (now - start > NativeAudioBootPolicy.WINDOW_MS) { finishWait(lastReason, lastToken); return; }
            boolean up = env.serviceRunning();       // antes da leitura: as amostras só contam com o serviço já de pé (ele zera o som ao partir)
            NwdMediaGuard.Snapshot s = rd.snapshot();
            NwdEqBaseline cur = rd.baseline();
            boolean valid = cur != null && !cur.isEmpty() && s.mcuState != null && s.armCtrlIc != null;
            String sig = up && valid ? signature(s, cur) : null;
            if (sig == null) { stable = 0; prevSig = null; }
            else if (!sig.equals(prevSig)) { stable = 1; prevSig = sig; lastSampleAt = now; }
            else if (now - lastSampleAt >= NativeAudioBootPolicy.SAMPLE_GAP_MS) { stable++; lastSampleAt = now; }
            String token = identity.resolve();
            if (token != null) lastToken = token;
            NativeAudioStateRepository.ProfileStatus ps = repo.profileStatus();
            Boolean idle = call.idle();
            NativeAudioBootPolicy.Input in = new NativeAudioBootPolicy.Input(true, ps != NativeAudioStateRepository.ProfileStatus.NONE,
                    ps == NativeAudioStateRepository.ProfileStatus.OK, repo.attestValid(), token != null,
                    token != null && token.equals(prefs.attemptedToken()), manualSeq.get() > 0 || (token != null && token.equals(prefs.manualToken())),
                    true, now, s.mcuState, s.armCtrlIc, reverse(s), idle == null ? null : Boolean.valueOf(!idle.booleanValue()), up, valid, stable,
                    valid && NativeAudioBootPolicy.resetSeen(cur));
            NativeAudioBootPolicy.Decision d = NativeAudioBootPolicy.evaluate(in);
            if (d.verdict == NativeAudioBootPolicy.Verdict.SKIP) { finish(Result.SKIPPED, d.reason.name(), 0, 0, true); return; }
            if (d.verdict == NativeAudioBootPolicy.Verdict.READY) { apply(repo, rd, call, token, valuesSig(cur), s.currentSource); return; }
            lastReason = d.reason;
            env.sleep(NativeAudioBootPolicy.SAMPLE_GAP_MS);
        }
    }

    /** Janela esgotada: uma janela por INICIALIZAÇÃO (não por processo). A marca impede que um reinício do app no mesmo boot aplique no meio da viagem. */
    private void finishWait(NativeAudioBootPolicy.Reason r, String token) {
        if (token != null) prefs.saveAttemptedToken(token);
        Result res;
        switch (r) {
            case ARM_UNSUPPORTED: res = Result.BLOCKED_UNSUPPORTED; break;
            case REVERSE_STATE_UNKNOWN: case REVERSE_ACTIVE: res = Result.BLOCKED_REVERSE; break;
            case CALL_STATE_UNKNOWN: case CALL_ACTIVE: res = Result.BLOCKED_CALL; break;
            default: res = Result.WAIT_NWD; break;
        }
        finish(res, r.name(), 0, 0, true);
    }

    /** Travas conferidas imediatamente antes de CADA tx 6 do boot. */
    private final class Gate implements NativeAudioStateRepository.BootGate {
        final NativeAudioStateRepository.Reader rd;
        final CallGate call;
        final String stableValues, stableSource;
        boolean checkedValues;
        String reason = "";

        Gate(NativeAudioStateRepository.Reader rd, CallGate call, String stableValues, Integer stableSource) {
            this.rd = rd;
            this.call = call;
            this.stableValues = stableValues;
            this.stableSource = String.valueOf(stableSource);
        }

        @Override public String referenceBlock(int type) { return env.referenceBlock(type); }

        @Override public NativeAudioStateRepository.BootStop beforeSend() {
            if (manualSeq.get() > 0) { reason = "MANUAL_OVERRIDE"; return NativeAudioStateRepository.BootStop.MANUAL; }
            if (!enabled()) { reason = "OPTED_OUT"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
            NwdMediaGuard.Snapshot s = rd.snapshot();
            if (s.mcuState == null || s.mcuState.intValue() != 1) { reason = "NWD_NOT_READY"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
            if (s.armCtrlIc == null || s.armCtrlIc.intValue() != 1) { reason = "ARM_UNSUPPORTED"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
            if (s.backcarState == null || s.backcarState.intValue() != 0) { reason = "BLOCKED_REVERSE"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
            if (!Boolean.TRUE.equals(call.idle())) { reason = "BLOCKED_CALL"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
            if (!checkedValues) {      // só antes do 1º envio: depois, os valores mudam por causa dos nossos próprios envios
                checkedValues = true;
                if (!String.valueOf(s.currentSource).equals(stableSource)) { reason = "SOURCE_CHANGED"; return NativeAudioStateRepository.BootStop.INTERRUPTED; }
                NwdEqBaseline b = rd.baseline();
                if (b == null || b.isEmpty() || !valuesSig(b).equals(stableValues)) { reason = "MANUAL_OVERRIDE"; return NativeAudioStateRepository.BootStop.MANUAL; }
            }
            return NativeAudioStateRepository.BootStop.NONE;
        }
    }

    private void apply(NativeAudioStateRepository repo, NativeAudioStateRepository.Reader rd, CallGate call, String token,
                       String stableValues, Integer stableSource) throws InterruptedException {
        // marca durável ANTES do 1º tx 6: commit falhou = não envia; uma tentativa por inicialização
        if (!prefs.saveAttemptedToken(token)) { finish(Result.FAILED, "ATTEMPT_MARK_FAILED", 0, 0, true); return; }
        env.log("pronto; aplicando");
        Gate gate = new Gate(rd, call, stableValues, stableSource);
        NativeAudioStateRepository.BootResult r = repo.applyAfterBoot(gate);
        int planned = r.planned, sent = r.sent, pub = r.published;
        switch (r.stop) {
            case NONE:
                if (sent > 0 && pub >= planned) { settle(repo, rd, planned, sent, pub); return; }
                finish(Result.PARTIAL, pub + " de " + planned + " publicados pela NWD", sent, pub, true);
                return;
            case NO_CHANGE: finish(Result.ALREADY_APPLIED, r.detail, 0, 0, true); return;
            case UNSUPPORTED: finish(Result.BLOCKED_UNSUPPORTED, r.detail, 0, 0, true); return;
            case NO_REFERENCE: finish(Result.SKIPPED, "NO_REFERENCE: " + r.detail, 0, 0, true); return;
            case NO_PROFILE: finish(Result.SKIPPED, "NO_PROFILE", 0, 0, true); return;
            case NO_GATE: finish(Result.FAILED, "NO_GATE", 0, 0, true); return;
            case BACKUP_FAILED: finish(Result.FAILED, "BOOT_BEFORE_FAILED", 0, 0, true); return;
            case MANUAL:
                if (sent == 0) finish(Result.SKIPPED, "MANUAL_OVERRIDE", 0, 0, true);
                else finish(Result.PARTIAL, "MANUAL_OVERRIDE", sent, pub, true);
                return;
            case INTERRUPTED: {
                String why = gate.reason.isEmpty() ? "INTERRUPTED" : gate.reason;
                if (sent > 0) { finish(Result.PARTIAL, why, sent, pub, true); return; }
                Result res = "BLOCKED_REVERSE".equals(why) ? Result.BLOCKED_REVERSE : "BLOCKED_CALL".equals(why) ? Result.BLOCKED_CALL
                        : "MANUAL_OVERRIDE".equals(why) ? Result.SKIPPED : "OPTED_OUT".equals(why) ? Result.DISABLED : Result.WAIT_NWD;
                finish(res, why, 0, 0, res != Result.DISABLED);
                return;
            }
            default:   // REFUSED / FAILED num envio
                finish(sent > 1 || pub > 0 ? Result.PARTIAL : Result.FAILED,   // só a tentativa recusada: nada chegou à NWD
                        r.stop.name() + ": " + r.detail, sent, pub, true);
        }
    }

    /** Depois de publicar tudo: espera e relê. Valores que a central desfez = "revertido", sem reenvio e sem afirmar persistência. */
    private void settle(NativeAudioStateRepository repo, NativeAudioStateRepository.Reader rd, int planned, int sent, int pub) throws InterruptedException {
        env.sleep(SETTLE_MS);
        NwdEqBaseline after = rd.baseline();
        NwdEqBaseline target = repo.profileBaseline();
        if (manualSeq.get() > 0) { finish(Result.APPLIED_PUBLISHED, "publicado pela NWD; ajuste manual depois, não conferido", sent, pub, true); return; }
        if (target == null || after == null || after.isEmpty() || !NwdEqBaseline.mismatches(target, after).isEmpty()) {
            finish(Result.REVERTED, "a central desfez os valores depois de publicar; não foi reenviado", sent, pub, true);
            return;
        }
        finish(Result.APPLIED_PUBLISHED, "publicado pela NWD; efeito sonoro não verificado", sent, pub, true);
    }

    private void finish(Result res, String reason, int sent, int pub, boolean persist) {
        Status s = new Status(res, reason, env.wallMs(), sent, pub);
        last = s;
        env.log(res + " " + reason);
        if (res == Result.FAILED) br.os308.shell.diagnostics.DiagnosticsHub.trigger(
                br.os308.shell.diagnostics.IncidentTrigger.AUDIO_BOOT_FAIL, "audio", "reason=" + reason + " sent=" + sent + " published=" + pub);
        if (persist) prefs.saveLast(res.name(), reason, s.wallMs);
    }

    // ---- textos para a UI (pt-BR)

    static String reasonText(NativeAudioBootPolicy.Reason r) {
        switch (r) {
            case OPTED_OUT: return "a restauração está desligada";
            case NO_PROFILE: return "não há perfil capturado";
            case NO_USER_CONFIRMATION: return "falta confirmar o perfil";
            case PROFILE_FINGERPRINT_CHANGED: return "a versão da central mudou; capture e confirme de novo";
            case BOOT_ID_UNKNOWN: return "não dá para identificar esta inicialização";
            case ALREADY_ATTEMPTED: return "esta inicialização já foi tratada";
            case MANUAL_OVERRIDE: return "você ajustou o som manualmente";
            case NOT_PROCESS_OWNER: return "outro processo do app é o responsável";
            case TOO_EARLY: return "a central acabou de ligar";
            case NWD_SERVICE_DOWN: return "o serviço de som da NWD ainda não partiu";
            case NWD_STATE_UNKNOWN: return "estado da central desconhecido";
            case NWD_NOT_READY: return "a central ainda não está pronta (ACC/standby)";
            case ARM_CONTROL_UNKNOWN: return "controle do EQ (arm_ctrl_ic) desconhecido";
            case ARM_UNSUPPORTED: return "o EQ desta central não é controlável (arm_ctrl_ic)";
            case REVERSE_STATE_UNKNOWN: return "estado da ré desconhecido";
            case REVERSE_ACTIVE: return "ré ativa";
            case CALL_STATE_UNKNOWN: return "estado da chamada desconhecido";
            case CALL_ACTIVE: return "chamada em andamento";
            case SNAPSHOT_INVALID: return "leitura da central incompleta";
            case NWD_RESET_NOT_SEEN: return "a central não redefiniu o som nesta inicialização";
            case NOT_STABLE: return "a central ainda está mudando os valores";
            default: return r.name();
        }
    }

    private static String codeText(String code) {
        try {
            return reasonText(NativeAudioBootPolicy.Reason.valueOf(code));
        } catch (IllegalArgumentException e) {
            return code;
        }
    }

    /** Linha da tela: "Última inicialização: ..." (sem afirmar efeito sonoro). */
    public static String describe(Status s) {
        if (s == null) return "nenhuma tentativa ainda";
        switch (s.result) {
            case DISABLED: return "restauração desligada";
            case SKIPPED: return "não aplicado (" + codeText(s.reason.contains(":") ? s.reason.substring(0, s.reason.indexOf(':')) : s.reason) + ")";
            case WAIT_NWD: return "aguardando a central estabilizar; nada enviado (" + codeText(s.reason) + ")";
            case BLOCKED_REVERSE: return "bloqueado pela ré; nada enviado";
            case BLOCKED_CALL: return "bloqueado por chamada (ou estado de chamada desconhecido); nada enviado";
            case BLOCKED_UNSUPPORTED: return "bloqueado: " + s.reason;
            case ALREADY_APPLIED: return "sem necessidade: a central já estava com o seu som";
            case APPLIED_PUBLISHED: return "aplicado: " + s.published + " ajuste(s) publicado(s) pela NWD; efeito sonoro não verificado";
            case REVERTED: return "revertido pela central depois de publicar; não foi reenviado";
            case PARTIAL: return "parcial: " + s.sent + " enviado(s), " + s.published + " publicado(s) (" + codeText(s.reason) + ")";
            default: return "falhou (" + s.reason + "); nada mais foi enviado";
        }
    }

    // ---- identificação da inicialização

    /**
     * Identificador da inicialização atual. {@code Settings.Global.BOOT_COUNT} (> 0) quando existe. Sem ele: persiste o último
     * elapsedRealtime visto e só aceita NOVA inicialização quando o atual é MENOR que o gravado (contador {@code seq} sobe); sem valor
     * gravado = ambíguo (null). Nunca um token aleatório por onCreate.
     */
    static final class BootIdentity {
        private final NativeAudioBootPrefs prefs;
        private final Env env;

        BootIdentity(NativeAudioBootPrefs prefs, Env env) {
            this.prefs = prefs;
            this.env = env;
        }

        synchronized String resolve() { return resolve(false); }

        /** Ao LIGAR a opção: sem valor gravado, grava o boot atual como visto. */
        synchronized String establish() { return resolve(true); }

        private String resolve(boolean create) {
            int bc = env.bootCount();
            if (bc > 0) return "bc:" + bc;
            long cur = env.elapsedMs(), seen = prefs.seenElapsedMs();
            int seq = prefs.bootSeq();
            if (seen < 0) return create && prefs.saveBootSeen(cur, seq) ? "seq:" + seq : null;
            if (cur < seen) return prefs.saveBootSeen(cur, seq + 1) ? "seq:" + (seq + 1) : null;
            if (cur - seen >= 5_000) prefs.saveBootSeen(cur, seq);    // mantém o gravado perto do uptime atual
            return "seq:" + seq;
        }

        /** Fim da janela: atualiza o elapsedRealtime gravado (melhora a detecção do próximo reinício). */
        synchronized void touch() {
            if (env.bootCount() > 0) return;
            long cur = env.elapsedMs(), seen = prefs.seenElapsedMs();
            if (seen >= 0 && cur >= seen) prefs.saveBootSeen(cur, prefs.bootSeq());
        }
    }

    // ---- chamada com frescor

    /**
     * Gate de chamada sobre o {@link CallStateHub}. Registrar o ouvinte dispara o refresher do monitor (leitura nova). IDLE só vale
     * com leitura recente: {@code Snapshot.fresh()} só olha a reentrega, e o snapshot do hub (replayed=false) parece "fresco" mesmo
     * com horas, então a idade vem do carimbo monotônico da leitura ({@link #CALL_MAX_AGE_MS}). Chamada em curso vale mesmo velha.
     */
    static final class HubCallGate implements CallGate, CallStateHub.Listener {
        private final CallStateHub hub;
        private final MonoClock clock;
        private final Runnable ensureMonitor;
        private volatile CallStateHub.Snapshot got;

        HubCallGate(CallStateHub hub, MonoClock clock, Runnable ensureMonitor) {
            this.hub = hub;
            this.clock = clock == null ? MonoClock.SYSTEM : clock;
            this.ensureMonitor = ensureMonitor;
        }

        @Override public void start() {
            if (ensureMonitor != null) {
                try { ensureMonitor.run(); } catch (RuntimeException ignored) { /* sem monitor: a leitura fica desconhecida e bloqueia */ }
            }
            hub.addListener(this);
        }

        @Override public void stop() { hub.removeListener(this); }

        @Override public void onCallState(CallStateHub.Snapshot s) { got = s; }

        @Override public Boolean idle() {
            CallStateHub.Snapshot s = hub.snapshot();
            if (!s.known) return null;
            if (s.state.isCall()) return Boolean.FALSE;
            CallStateHub.Snapshot g = got;
            if (g == null || !g.known || !g.fresh()) return null;
            if (clock.nowMs() - s.observedAtMs > CALL_MAX_AGE_MS) return null;
            return s.state == br.os308.shell.vehicle.CallState.IDLE ? Boolean.TRUE : null;
        }
    }

    // ---- produção

    private static NativeAudioBootCoordinator instance;

    /** Singleton por processo (Application Context). Sem receiver de BOOT_COMPLETED: o gatilho é o launcher. */
    public static synchronized NativeAudioBootCoordinator get(Context ctx) {
        if (instance == null) {
            Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
            instance = new NativeAudioBootCoordinator(new AndroidEnv(app), new NativeAudioBootPrefs.Impl(app),
                    Executors.newSingleThreadExecutor(new ThreadFactory() {
                        @Override public Thread newThread(Runnable r) {
                            Thread t = new Thread(r, "audio-boot");
                            t.setDaemon(true);
                            return t;
                        }
                    }));
        }
        return instance;
    }

    /** Atalho para {@code NwdMediaControl} (qualquer thread): o usuário enviou um ajuste de EQ. */
    public static void noteManualEq(Context ctx) { get(ctx).noteManualEq(); }

    private static final class AndroidEnv implements Env {
        static final String LOCK_NAME = "br.os308.audio.boot";
        /** Segura a trava pela vida do processo (nunca fechada). */
        private static android.net.LocalServerSocket lock;
        private final Context app;

        AndroidEnv(Context app) { this.app = app; }

        private NwdMediaControl control() { return MediaHub.get(app).control(); }

        @Override public NativeAudioStateRepository repo() { return control().nativeAudio(); }

        @Override public NativeAudioStateRepository.Reader reader() {
            final NwdMediaControl c = control();
            return new NativeAudioStateRepository.Reader() {
                @Override public NwdEqBaseline baseline() { return c.readBaseline(); }

                @Override public NwdMediaGuard.Snapshot snapshot() { return c.readSnapshot(); }

                @Override public Integer setting(String key) { return c.readSetting(key); }
            };
        }

        @Override public String referenceBlock(int type) {
            NwdEqReference.Gate g = control().eqGate(type);   // consulta: não captura a referência com os padrões pós-reset
            return g.allowed ? null : g.reason;
        }

        @Override public boolean serviceRunning() { return control().settingServiceRunning(); }

        @Override public boolean secureReference() { return control().secureEqReference(); }

        @Override public long elapsedMs() { return android.os.SystemClock.elapsedRealtime(); }

        @Override public long wallMs() { return System.currentTimeMillis(); }

        @Override public void sleep(long ms) throws InterruptedException { Thread.sleep(ms); }

        @Override public int bootCount() {
            try {
                return android.provider.Settings.Global.getInt(app.getContentResolver(), "boot_count", -1);
            } catch (RuntimeException e) {
                return -1;
            }
        }

        @Override public boolean tryLock() {
            synchronized (AndroidEnv.class) {
                if (lock != null) return true;
                try {
                    lock = new android.net.LocalServerSocket(LOCK_NAME);   // EADDRINUSE ou qualquer outra falha = sem dono = zero envios
                    return true;
                } catch (Throwable t) {
                    return false;
                }
            }
        }

        @Override public CallGate newCallGate() {
            return new HubCallGate(CallStateHub.shared(), MonoClock.SYSTEM, new Runnable() {
                @Override public void run() { br.os308.shell.vehicle.CallMonitor.start(app); }   // idempotente (o AA já o usa); sobe com a janela de boot e no "Revalidar"
            });
        }

        @Override public void log(String msg) { android.util.Log.i(TAG, msg); }
    }
}
