package br.os308.shell.media;

import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Comandos de mídia/áudio da NWD (ADR-008) para a UI. Toda chamada: (1) é enfileirada numa thread de fundo única (nunca
 * transact na main); (2) lê um snapshot FRESCO de Settings.System nessa thread; (3) passa por {@link NwdMediaGuard};
 * (4) só então vai ao {@link NwdMediaBinderLink} (Binder) ou ao {@link NwdRadioCommands} (os dois broadcasts de rádio).
 * O resultado vira um {@link NwdMediaOutcome} honesto ("enviado, aguardando NWD" / recusado com motivo / falhou).
 * Não troca fonte, não mexe em volume/mudo, nunca registCallback. O Shell só escreve em hardware por serviço da NWD.
 */
public final class NwdMediaControl {
    public interface Listener { void onOutcome(NwdMediaOutcome o); }

    private static final long STUCK_MS = 6000;
    private static final long RESTORE_GAP_MS = 150;

    private final Context app;
    private final Handler main;
    private final NwdMediaMonitor monitor;
    private final NwdMediaGuard guard = new NwdMediaGuard();
    private final NwdMediaBinderLink link;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicInteger pending = new AtomicInteger();
    private volatile long busySince;
    private volatile NwdMediaOutcome last;
    private volatile char lastFamily = ' ';
    /** Referência do EQ ("como estava"), PERSISTIDA antes do primeiro ajuste (AUDIO-01); a restauração é sempre explícita. */
    private final NwdEqReference reference;
    /** Assinatura do que a NWD publica (BT/rádio) no instante do último envio, e o rótulo esperado (sintonia direta). */
    private volatile String lastSig, lastExpect;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "nwdmedia-cmd");
            t.setDaemon(true);
            return t;
        }
    });

    NwdMediaControl(Context app, Handler main, NwdMediaMonitor monitor) {
        this.app = app;
        this.main = main;
        this.monitor = monitor;
        this.link = new NwdMediaBinderLink(app);
        this.reference = new NwdEqReference(new NwdEqBaselineStore.Prefs(app), android.os.Build.FINGERPRINT);
    }

    public void addListener(Listener l) { listeners.addIfAbsent(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    /** Último resultado (null = nenhum). */
    public NwdMediaOutcome last() { return last; }

    public boolean hasEqBaseline() { return reference.has(); }

    /** Instante (relógio de parede) em que a referência foi capturada; 0 = nenhuma. */
    public long eqReferenceSavedAt() { return reference.savedAtMs(); }

    /** A referência sobrevive ao processo (gravada no armazenamento). */
    public boolean eqReferencePersisted() { return reference.persisted(); }

    // ---- API da UI (qualquer thread; o trabalho roda em fundo)

    public void btPlayPause(boolean playingNow) { submit(NwdMediaGuard.Command.btPlayControl(playingNow ? 1 : 0)); }

    public void btNext() { submit(NwdMediaGuard.Command.btPlayControl(2)); }

    public void btPrevious() { submit(NwdMediaGuard.Command.btPlayControl(3)); }

    public void radioSeek(boolean up) { submit(NwdMediaGuard.Command.radioSeek(up)); }

    public void radioSearch(boolean up) { submit(NwdMediaGuard.Command.radioSearch(up)); }

    public void radioPrefab(boolean next) { submit(NwdMediaGuard.Command.radioPrefab(next)); }

    public void radioChangeBand() { submit(NwdMediaGuard.Command.radioChangeBand()); }

    public void radioTune(int freq10khz) { submit(NwdMediaGuard.Command.radioSetFrequency(freq10khz)); }

    /** ADR-009: pede ao kernel NWD a fonte 0 (Android/BT) ou 4 (rádio), sem abrir o app NWD. */
    public void selectSource(int sourceId) { submit(NwdMediaGuard.Command.changeSource(sourceId)); }

    /** Música Bluetooth como o app da NWD: fonte 0 + tirar o mudo do A2DP + tocar (a fonte 0 sozinha fica muda). */
    public void btMusicPlay() { submit(NwdMediaGuard.Command.btMusicPlay()); }

    /** Pedido de leitura da frequência (a NWD reemite o broadcast). Silencioso: não mostra recusa. */
    public void radioRequestFrequency() { submit(NwdMediaGuard.Command.radioRequestFrequency(), true); }

    private volatile NwdEqReference.Gate lastEqGate;

    /** Último portão avaliado num ajuste de EQ (null = nenhum ainda): estado/motivo para a UI. Não bloqueia áudio/DSP. */
    public NwdEqReference.Gate lastEqGate() { return lastEqGate; }

    /** Consulta (sem capturar, gravar nem enviar) se o ajuste {@code type} tem referência gravada suficiente agora. */
    public NwdEqReference.Gate eqGate(int type) { return reference.gateOf(type); }

    /**
     * Garante a referência "como estava" a partir de um ato do USUÁRIO ("Ouvi e confirmei este perfil"). Só captura se ainda não há uma:
     * sem referência o 308OS nunca enviou ajuste, logo o som lido agora ainda é o original. Nunca chamada pelo boot automático.
     */
    public boolean secureEqReference() { return reference.secureBeforeAdjust(readBaseline(), System.currentTimeMillis()); }

    public void eqSet(int type, int value) {
        markManualEq();
        submit(NwdMediaGuard.Command.eqSetAudioParam(type, value));
    }

    /** vc48: qualquer envio de EQ do USUÁRIO interrompe/impede a restauração automática desta inicialização (os do boot não passam aqui). */
    private void markManualEq() {
        try {
            NativeAudioBootCoordinator.noteManualEq(app);
        } catch (RuntimeException e) {
            android.util.Log.w("308os.audio.boot", "marca manual falhou: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Reaplica a referência salva antes do primeiro ajuste (ordem em {@link NwdEqBaseline#restorePlan}). SÓ por ação explícita do
     * usuário: nada a chama no boot, na troca de tela ou de perfil. Cada comando passa pelo guarda; falha para no primeiro e informa
     * "N de M aplicados" mantendo a referência. A referência só é apagada se TODOS foram aceitos; depois confere a leitura de volta
     * (Settings) e marca refletido / não confirmado, sem afirmar efeito sonoro.
     */
    public void eqRestore() {
        markManualEq();
        final NwdEqBaseline b = reference.get();
        if (b == null) {
            deliver(NwdMediaOutcome.refused("nada a restaurar (nenhum ajuste feito com referência salva)", SystemClock.elapsedRealtime()), 'E');
            return;
        }
        if (!claim()) return;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    java.util.List<NwdMediaGuard.Command> plan = b.restorePlan();
                    int applied = 0;
                    NwdMediaOutcome first = null;
                    for (NwdMediaGuard.Command c : plan) {
                        NwdMediaOutcome o = runOne(c, false, null, null);
                        if (o.state != NwdMediaOutcome.State.SENT) { first = o; break; }
                        applied++;
                        try { Thread.sleep(RESTORE_GAP_MS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                    }
                    String msg = reference.onRestore(plan.size(), applied, first == null ? null : first.detail);
                    if (applied >= plan.size()) {
                        NwdMediaOutcome ok = NwdMediaOutcome.sent(msg, SystemClock.elapsedRealtime());
                        deliver(ok, 'E');
                        verifyRestore(b, ok);
                    } else if (applied == 0 && first != null) {
                        deliver(first, 'E');                       // nada foi aplicado: o motivo da recusa/falha como está
                    } else {
                        deliver(NwdMediaOutcome.failed(msg, SystemClock.elapsedRealtime()), 'E');
                    }
                } finally {
                    pending.decrementAndGet();
                }
            }
        });
    }

    /** Leitura de volta depois da restauração: coincide com a referência (refletido) ou não (não confirmado). */
    private void verifyRestore(final NwdEqBaseline want, final NwdMediaOutcome ok) {
        main.postDelayed(new Runnable() {
            @Override public void run() {
                NwdEqBaseline got = readBaseline();
                java.util.List<String> bad = NwdEqBaseline.mismatches(want, got);
                if (got == null || got.isEmpty()) ok.markNotConfirmed("leitura de volta indisponível; referência mantida");
                else if (bad.isEmpty()) { ok.markReflected(true); reference.onRestoreVerified(want, got); }
                else ok.markNotConfirmed(bad.toString() + "; referência mantida");
                fire(ok);
            }
        }, 1500);
    }

    /**
     * A NWD publicou algo (ID3, frequência, estado BT/fonte; main thread). Só marca o último envio BT/rádio como refletido se
     * o que a NWD publica MUDOU em relação ao instante do envio (na sintonia direta: se chegou à frequência pedida). O
     * reemitir da frequência que nós mesmos pedimos não conta.
     */
    public void onNwdEvent() {
        NwdMediaOutcome o = last;
        String sg = lastSig;
        if (o == null || sg == null || o.state != NwdMediaOutcome.State.SENT || o.isReflected()
                || (lastFamily != 'B' && lastFamily != 'R') || SystemClock.elapsedRealtime() - o.at >= NwdMediaOutcome.SHOW_MS) {
            return;
        }
        String ex = lastExpect;
        boolean reflected = ex != null ? ex.equals(monitor.freqLabel()) : !sg.equals(sig());
        if (reflected) o.markReflected(false);
    }

    private String sig() {
        return monitor.a2dp() + "|" + monitor.title() + "|" + monitor.artist() + "|" + monitor.freqLabel() + "|" + monitor.radioBand();
    }

    // ---- Bluetooth próprio (ADR-013)

    /** Estado do Bluetooth da NWD. mac/nome null = nenhum aparelho; error != null = leitura falhou. */
    public interface BtStatusListener { void onBtStatus(String mac, String name, boolean hfp, int callState, String error); }

    /** Aceita "1C:A1:..." (Android) ou "1CA1..." e envia na forma da NWD (12 hex, sem separador). */
    public void btConnect(String mac) { submit(NwdMediaGuard.Command.btConnect(br.os308.shell.core.BtAddr.canonical(mac))); }

    public void btDisconnect() { submit(NwdMediaGuard.Command.btDisconnect()); }

    public void btDial(String number) { submit(NwdMediaGuard.Command.btDial(number == null ? null : number.replaceAll("[ ().-]", ""))); }

    public void btAnswer() { submit(NwdMediaGuard.Command.btAnswer()); }

    public void btHangup() { submit(NwdMediaGuard.Command.btHangup()); }

    /** Lê aparelho conectado, HFP e estado da chamada em fundo; responde na main. */
    public void btStatus(final BtStatusListener l) {
        exec.execute(new Runnable() {
            @Override public void run() {
                String mac = null, name = null, err = null;
                boolean hfp = false;
                int call = 0;
                try {
                    NwdMediaGuard.Snapshot snap = readSnapshot();
                    long now = SystemClock.elapsedRealtime();
                    NwdMediaBinderLink.Result d = link.call(guard.check(NwdMediaGuard.Command.btConnectedDevice(), snap, now));
                    if (!d.ok) err = d.error;
                    else if (d.device != null) { mac = d.device[0]; name = d.device[1]; }
                    if (err == null) {
                        NwdMediaBinderLink.Result h = link.call(guard.check(NwdMediaGuard.Command.btIsHfpConnected(), snap, now));
                        hfp = h.ok && h.value;
                        NwdMediaBinderLink.Result c = link.call(guard.check(NwdMediaGuard.Command.btCallState(), snap, now));
                        if (c.ok) call = c.number;
                    }
                } catch (RuntimeException e) {
                    err = e.getClass().getSimpleName();
                }
                final String fm = mac, fn = name, fe = err;
                final boolean fh = hfp;
                final int fc = call;
                main.post(new Runnable() {
                    @Override public void run() { l.onBtStatus(fm, fn, fh, fc, fe); }
                });
            }
        });
    }

    /** Estado da chamada pelas chaves da NWD (key_bt_state 3/4/5 = em chamada/tocando). */
    public boolean btInCall() {
        Integer k = readSnapshot().keyBtState;
        return k != null && (k == 3 || k == 4 || k == 5);
    }

    /** Libera os binds (o Shell não mantém ligação com serviços da NWD além do uso). */
    public void release() { link.release(); }

    // ---- núcleo

    private boolean claim() {
        long now = SystemClock.elapsedRealtime();
        int p = pending.get();
        if (p >= 1 && now - busySince > STUCK_MS) {
            deliver(NwdMediaOutcome.failed("a NWD não respondeu ao comando anterior", now), ' ');
            return false;
        }
        if (p >= 3) {
            deliver(NwdMediaOutcome.refused("ocupado (aguarde o comando anterior)", now), ' ');
            return false;
        }
        pending.incrementAndGet();
        return true;
    }

    private void submit(NwdMediaGuard.Command c) { submit(c, false); }

    private void submit(final NwdMediaGuard.Command c, final boolean quiet) {
        android.util.Log.i("308os.nwdmedia", "submit " + c.kind + " " + c.target + " pending=" + pending.get());
        if (!claim()) return;
        final String sig = quiet ? null : sig();    // main thread: o que a NWD publica ANTES do envio
        final String expect = c.kind == NwdMediaGuard.Kind.BROADCAST && NwdMediaGuard.ACTION_RADIO_SET_FREQ.equals(c.target) && c.argCount() == 1
                ? NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) 0), Integer.valueOf(c.arg(0))) : null;
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    NwdMediaOutcome o = runOne(c, true, sig, expect);
                    if (!(quiet && o.state != NwdMediaOutcome.State.FAILED)) deliver(o, familyOf(c));
                } finally {
                    pending.decrementAndGet();
                }
            }
        });
    }

    private static char familyOf(NwdMediaGuard.Command c) {
        if (c.kind == NwdMediaGuard.Kind.BROADCAST) {
            return NwdMediaGuard.ACTION_SOURCE.equals(c.target) || NwdMediaGuard.ACTION_A2DP_CONTROL.equals(c.target) ? 'S' : 'R';
        }
        if (NwdMediaGuard.DESC_BT.equals(c.target)) return 'B';
        if (NwdMediaGuard.DESC_RADIO.equals(c.target)) return 'R';
        if (NwdMediaGuard.DESC_SETTING.equals(c.target)) return 'E';
        return ' ';
    }

    /** Thread de fundo. Snapshot fresco -> guarda -> envio. Nunca lança. */
    private NwdMediaOutcome runOne(NwdMediaGuard.Command c, boolean captureBaseline, String sig, String expect) {
        return runOne(c, captureBaseline, false, sig, expect);
    }

    /**
     * {@code noCapture} (só o boot automático): o portão consulta a referência JÁ gravada ({@code gateOf}) e NUNCA captura nem grava
     * uma nova, senão o 1º envio automático gravaria os padrões pós-reset da central como "como estava".
     */
    private NwdMediaOutcome runOne(NwdMediaGuard.Command c, boolean captureBaseline, boolean noCapture, String sig, String expect) {
        busySince = SystemClock.elapsedRealtime();
        long now = busySince;
        try {
            NwdMediaGuard.Verdict v = guard.check(c, readSnapshot(), now);
            if (!v.allowed) return NwdMediaOutcome.refused(v.reason, now);
            if (v.family == 'E' && captureBaseline) {
                // antes do 1º ajuste e antes de sair qualquer comando: o "como estava" é gravado (síncrono) e NUNCA sobrescrito
                // garantia de recuperação: referência existente mas NÃO gravada (store.save falhou, mesmo repetindo) => nenhum ajuste sai
                // V3-05: referência gravada que cubra o efeito DESTE comando; vazio/parcial/falha de gravação => zero envio
                NwdEqReference.Gate g = noCapture ? reference.gateOf(c.tx == 6 ? c.arg(0) : -1)
                        : reference.gateBeforeAdjust(c.tx == 6 ? c.arg(0) : -1, readBaseline(), System.currentTimeMillis());
                lastEqGate = g;
                if (!g.allowed) {
                    return NwdMediaOutcome.refused("ajuste não enviado: " + g.reason, now);
                }
            }
            if (c.kind == NwdMediaGuard.Kind.BROADCAST) {
                NwdRadioCommands.send(app, v);
                if (sig != null) { lastSig = sig; lastExpect = expect; }
                return NwdMediaOutcome.sent(v.reason, now);
            }
            NwdMediaBinderLink.Result r = link.call(v);
            if (!r.ok) return NwdMediaOutcome.failed(r.error, now);
            if (NwdMediaGuard.DESC_BT.equals(c.target) && c.tx == 23 && !r.value) {
                return NwdMediaOutcome.failed("a NWD devolveu false para " + v.reason + " (esperado true: BTManager.java:1495-1498)", now);
            }
            NwdMediaOutcome ok = NwdMediaOutcome.sent(v.reason, now);
            if (sig != null) { lastSig = sig; lastExpect = expect; }
            afterSent(c, ok);
            return ok;
        } catch (RuntimeException e) {
            return NwdMediaOutcome.failed(e.getClass().getSimpleName(), now);
        }
    }

    private void afterSent(final NwdMediaGuard.Command c, final NwdMediaOutcome ok) {
        if (NwdMediaGuard.DESC_RADIO.equals(c.target)) {
            main.postDelayed(new Runnable() {
                @Override public void run() { radioRequestFrequency(); }
            }, 700);
        } else if (NwdMediaGuard.DESC_SETTING.equals(c.target) && c.tx == 6) {
            final int type = c.arg(0);
            final String key = NwdEqBaseline.keyOfType(type);
            final Integer want = Integer.valueOf(c.arg(1));
            ok.withEqType(type);
            if (key == null) return;
            main.postDelayed(new Runnable() {
                @Override public void run() { checkReadback(ok, key, want, false); }
            }, 800);
            main.postDelayed(new Runnable() {   // fim da espera: conclui como indisponível / não confirmado (e o preset relê a tabela)
                @Override public void run() { checkReadback(ok, key, want, true); }
            }, NwdMediaOutcome.WAIT_MS + 200);
        }
    }

    /**
     * Leitura de volta do Settings (main). Igual ao pedido: refletido (só Settings). No fim da espera: chave ausente =
     * indisponível; outro valor = não confirmado. O preset (tx 6 tipo 5) dispara aviso também no fim, para a UI reler a tabela
     * que a NWD recarregou (agudos/médios/graves). Não prova efeito sonoro.
     */
    private void checkReadback(NwdMediaOutcome ok, String key, Integer want, boolean last) {
        if (ok.isReflected() && !last) return;
        Integer cur = num(key);
        if (cur != null && cur.equals(want)) {
            if (!ok.isReflected()) ok.markReflected(true);
            fire(ok);
        } else if (last) {
            // um ajuste mais novo já substituiu este: o valor publicado é o do novo, não conclui "não confirmado" para o velho
            if (NwdMediaControl.this.last != ok && NwdMediaControl.this.last != null && NwdMediaControl.this.last.eqType() == ok.eqType()) return;
            if (cur == null) ok.markUnavailable(); else ok.markNotConfirmed(String.valueOf(cur));
            fire(ok);
        }
    }

    private void deliver(NwdMediaOutcome o, char family) {
        // Campo 2026-12-01: "Ligar rádio" não fazia nada e a tela não mostrava o motivo; todo resultado vai ao logcat.
        android.util.Log.i("308os.nwdmedia", "cmd[" + family + "] " + o.state + " " + o.label + " " + o.detail);
        last = o;
        lastFamily = family;
        fire(o);
    }

    private void fire(final NwdMediaOutcome o) {
        main.post(new Runnable() {
            @Override public void run() {
                for (Listener l : listeners) l.onOutcome(o);
            }
        });
    }

    // ---- leitura de Settings.System (somente leitura)

    private String setting(String key) {
        try {
            return Settings.System.getString(app.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Integer num(String key) { return NwdMediaDecode.parseInt(setting(key)); }

    /** Estado fresco das precondições e faixas (pode ser chamado na main: são leituras rápidas). */
    public NwdMediaGuard.Snapshot readSnapshot() {
        NwdMediaGuard.Snapshot s = new NwdMediaGuard.Snapshot();
        s.currentSource = num("mcu_current_source");
        s.mcuState = num("mcu_state");
        s.backcarState = num("mcu_backcar_state");
        s.keyBtState = num(NwdMediaDecode.KEY_BT_STATE);
        s.keyBtA2dpState = num(NwdMediaDecode.KEY_BT_A2DP_STATE);
        s.armCtrlIc = num(NwdEqBaseline.K_ARM_IC);
        s.maxTrebleTenorBass = num(NwdEqBaseline.K_MAX_TTB);
        s.maxBalanceFader = num(NwdEqBaseline.K_MAX_BF);
        s.dspMaxEq = num(NwdEqBaseline.K_DSP_MAX_EQ);
        s.radioBand = monitor.radioBand();
        return s;
    }

    /** Chave numérica de Settings.System (somente leitura; null = ausente ou não numérica). */
    public Integer readSetting(String key) { return num(key); }

    /**
     * Envia UM ajuste de EQ (tx 6, e só ele) pela MESMA fila, guarda e link de {@link #eqSet}, e ESPERA o resultado. Para o
     * {@link NativeAudioStateRepository} (aplicação em sequência com intervalo e leitura de volta). NUNCA chamar na main.
     * Não entrega o resultado aos ouvintes da tela (o repositório monta o relatório por controle).
     */
    public NwdMediaOutcome eqSendAndWait(final NwdMediaGuard.Command c) {
        if (c != null && c.kind == NwdMediaGuard.Kind.BINDER && NwdMediaGuard.DESC_SETTING.equals(c.target) && c.tx == 6) markManualEq();
        return eqSend(c, false);
    }

    /**
     * Caminho do boot AUTOMÁTICO: mesma fila, guarda e link, mas SEM marcar intervenção manual e SEM capturar a referência "como
     * estava" (só vale a já gravada). NUNCA chamar na main nem dentro do executor deste controle (o envio espera aquela fila).
     */
    public NwdMediaOutcome eqSendAndWaitBoot(final NwdMediaGuard.Command c) { return eqSend(c, true); }

    /** Serviço de ajustes da NWD conectado agora (nenhuma transação; não o inicia). NUNCA chamar na main. */
    public boolean settingServiceRunning() { return link.settingServiceRunning(); }

    // ---- leitura do ajuste ATIVO (SettingFeature.getAudioParam, tx 7; SOMENTE leitura)

    /**
     * Enquanto {@code false}, a leitura tx 7 NUNCA chega ao Binder, mesmo que o guarda a libere: {@link NwdMediaBinderLink#call} ainda
     * não lê o int de resposta do SettingFeature (devolveria 0 como se fosse valor). Virar para {@code true} só junto do patch de
     * guarda + link do ADR da leitura tx 7 (ver relatório AU03). Falha fechada.
     */
    private static final boolean LINK_READS_SETTING_INT = false;

    public interface ActiveReadListener { void onActive(NativeAudioActiveRead.Result r); }

    /** Lê o ajuste ativo (tx 7) em fundo e responde na main. Sem canal liberado: resultado "ativo não confirmado" (nunca escreve Settings). */
    public void readActiveAudio(final ActiveReadListener l) {
        exec.execute(new Runnable() {
            @Override public void run() {
                NativeAudioActiveRead.Result r;
                try {
                    r = readActiveAudioBlocking();
                } catch (RuntimeException e) {
                    r = NativeAudioActiveRead.Result.unconfirmed(e.getClass().getSimpleName());
                }
                final NativeAudioActiveRead.Result fr = r;
                main.post(new Runnable() {
                    @Override public void run() { l.onActive(fr); }
                });
            }
        });
    }

    /** Uma rodada tx 7 pela allowlist {@link NativeAudioActiveRead#ALLOWED}. NUNCA chamar na main. */
    public NativeAudioActiveRead.Result readActiveAudioBlocking() {
        return NativeAudioActiveRead.readAll(new NativeAudioActiveRead.Port() {
            @Override public NativeAudioActiveRead.Reading read(int type) { return getAudioParam(type); }

            @Override public long now() { return SystemClock.elapsedRealtime(); }
        });
    }

    /** Uma leitura tipada (allowlist 0/1/2/5/12/13/17), pelo MESMO guarda e link. NUNCA chamar na main. */
    public NativeAudioActiveRead.Reading getAudioParam(int type) {
        if (!NativeAudioActiveRead.allowed(type)) {
            return NativeAudioActiveRead.Reading.fail(type, NativeAudioActiveRead.Status.NOT_ALLOWED, "tipo " + type + " fora da lista de leitura");
        }
        try {
            NwdMediaGuard.Verdict v = guard.check(NwdMediaGuard.Command.binder(NwdMediaGuard.DESC_SETTING, 7, type), readSnapshot(), SystemClock.elapsedRealtime());
            if (!v.allowed) {
                return NativeAudioActiveRead.Reading.fail(type, NativeAudioActiveRead.Status.GUARD_REFUSED, v.code == NwdMediaGuard.Code.NOT_ALLOWED ? "tx 7 fechada (ADR)" : v.reason);
            }
            if (!LINK_READS_SETTING_INT) {
                return NativeAudioActiveRead.Reading.fail(type, NativeAudioActiveRead.Status.UNAVAILABLE, "tx 7 sem leitura (ADR)");
            }
            NwdMediaBinderLink.Result r = link.call(v);
            if (!r.ok) return NativeAudioActiveRead.Reading.fail(type, NativeAudioActiveRead.Status.UNAVAILABLE, r.error);
            return NativeAudioActiveRead.Reading.ok(type, r.number);
        } catch (RuntimeException e) {
            return NativeAudioActiveRead.Reading.fail(type, NativeAudioActiveRead.Status.ERROR, e.getClass().getSimpleName());
        }
    }

    private NwdMediaOutcome eqSend(final NwdMediaGuard.Command c, final boolean boot) {
        long now = SystemClock.elapsedRealtime();
        if (c == null || c.kind != NwdMediaGuard.Kind.BINDER || !NwdMediaGuard.DESC_SETTING.equals(c.target) || c.tx != 6) {
            return NwdMediaOutcome.refused("só ajuste de áudio tx 6 por este caminho", now);
        }
        if (!claim()) return NwdMediaOutcome.refused("ocupado (aguarde o comando anterior)", now);
        java.util.concurrent.Future<NwdMediaOutcome> f = exec.submit(new java.util.concurrent.Callable<NwdMediaOutcome>() {
            @Override public NwdMediaOutcome call() {
                try {
                    return runOne(c, true, boot, null, null);
                } finally {
                    pending.decrementAndGet();
                }
            }
        });
        try {
            return f.get(NwdMediaOutcome.WAIT_MS * 2, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return NwdMediaOutcome.failed("interrompido", now);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return NwdMediaOutcome.failed("a NWD não respondeu", now);
        }
    }

    private NativeAudioStateRepository nativeAudio;

    /** Estado/perfil do áudio nativo (§5 do Cockpit V3), embrulhando a leitura e o envio já existentes. */
    public synchronized NativeAudioStateRepository nativeAudio() {
        if (nativeAudio == null) {
            NativeAudioStateRepository.Reader rd = new NativeAudioStateRepository.Reader() {
                @Override public NwdEqBaseline baseline() { return readBaseline(); }

                @Override public NwdMediaGuard.Snapshot snapshot() { return readSnapshot(); }

                @Override public Integer setting(String key) { return num(key); }
            };
            nativeAudio = new NativeAudioStateRepository(rd, new NativeAudioStateRepository.Sender() {
                @Override public NativeAudioStateRepository.SendResult send(NwdMediaGuard.Command c) {
                    return toSendResult(eqSendAndWait(c));
                }
            }, new NativeAudioStateRepository.Sender() {      // boot automático: outro caminho (não marca manual, não captura referência)
                @Override public NativeAudioStateRepository.SendResult send(NwdMediaGuard.Command c) {
                    return toSendResult(eqSendAndWaitBoot(c));
                }
            }, new NwdEqBaselineStore.Prefs(app, "nwd_native_mine"), new NwdEqBaselineStore.Prefs(app, "nwd_native_prev"),
                    new NwdEqBaselineStore.Prefs(app, "nwd_native_effect"), new NwdEqBaselineStore.Prefs(app, "nwd_native_attest"),
                    new NwdEqBaselineStore.Prefs(app, "nwd_native_boot_before"), android.os.Build.FINGERPRINT,
                    new NativeAudioStateRepository.Clock() {
                        @Override public long now() { return System.currentTimeMillis(); }

                        @Override public void sleep(long ms) {
                            try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        }
                    });
        }
        return nativeAudio;
    }

    private static NativeAudioStateRepository.SendResult toSendResult(NwdMediaOutcome o) {
        boolean ok = o.state == NwdMediaOutcome.State.SENT;
        boolean busy = !ok && o.detail != null && o.detail.startsWith("ocupado");   // claim(): outro comando em curso
        return new NativeAudioStateRepository.SendResult(ok, o.state == NwdMediaOutcome.State.FAILED, busy, ok ? o.label : o.detail);
    }

    /** Valores atuais do EQ em Settings.System (para a UI mostrar e para o estado "como estava"). */
    public NwdEqBaseline readBaseline() {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = num(NwdEqBaseline.K_EQ);
        b.treble = num(NwdEqBaseline.K_TREBLE);
        b.tenor = num(NwdEqBaseline.K_TENOR);
        b.bass = num(NwdEqBaseline.K_BASS);
        b.heavy = num(NwdEqBaseline.K_HEAVY);
        b.fader = num(NwdEqBaseline.K_FADER);
        b.balance = num(NwdEqBaseline.K_BALANCE);
        b.loudness = num(NwdEqBaseline.K_LOUDNESS);
        return b;
    }
}
