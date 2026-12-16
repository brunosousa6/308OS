package br.os308.shell.screens.audio;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.audio.AudioCapability;
import br.os308.shell.audio.EqQueue;
import br.os308.shell.audio.DspSettings;
import br.os308.shell.core.Ui;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NativeAudioActiveRead;
import br.os308.shell.media.NativeAudioStateRepository;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.screens.audio.Audio308ViewModel.ControlView;
import br.os308.shell.screens.audio.Audio308ViewModel.Id;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.widget.EqCurveView;
import br.os308.shell.widget.FaderView;
import br.os308.shell.widget.SoundStageView;

/**
 * Tela principal "308 Audio" (1024x600, sem rolagem nas colunas): esquerda 30% (posição do som, loudness, grave pesado), centro 42%
 * (graves/agudos nativos e aba "DSP digital"), direita 28% (presets, perfil, confirmação) e rodapé com a cadeia da fonte e os selos.
 *
 * <p>Honestidade por fonte: o ajuste nativo (tx 6) é UM só, global; o Bass Boost é o shelf do DSP digital e só está ativo com o DSP
 * provadamente no caminho (player local / mídia do Android Auto). Nada aqui é um segundo restaurador de boot: todo envio nativo vai por
 * {@link NwdMediaControl#eqSet} (que marca ajuste manual e aborta a janela de boot) e nada é reenviado por troca de fonte. Mudança
 * só com {@link br.os308.shell.connections.SafeActionGate} liberando (sem chamada nem ré; leitura desconhecida bloqueia).
 * Lógica de decisão em {@link Audio308ViewModel}; este arquivo só monta e pinta as views.
 */
public final class Audio308Pane {
    /** Navegação para as páginas secundárias do EqScreen. */
    public interface Nav {
        void openStudio();

        void openTools();
    }

    private static final long SEND_GAP_MS = 180, DISARM_MS = 6000;
    private static final int SNAP_EVERY = 4;                 // leitura do Settings a cada 4 ciclos de 250 ms
    private static final ExecutorService bg = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "audio308-bg"); t.setDaemon(true); return t; });

    private final MainActivity host;
    private final Ui ui;
    private final Nav nav;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final DspSettings dsp;
    private final AudioProfileStore store;
    private final Audio308ViewModel.Inputs inputs = new Audio308ViewModel.Inputs();
    private final EnumMap<Id, br.os308.shell.audio.AudioCapability.Status> session = new EnumMap<>(Id.class);
    private final EnumMap<Id, Integer> sentValue = new EnumMap<>(Id.class);
    private final EqQueue queue = new EqQueue();
    private NwdMediaControl control;
    private NwdMediaGuard.Snapshot snap = new NwdMediaGuard.Snapshot();
    private NwdEqBaseline cur = new NwdEqBaseline();
    private Audio308ViewModel.Model model;
    private volatile CallState hubCall = CallState.UNKNOWN;
    private volatile long hubCallAt = -1;                       // elapsedRealtime da última atualização do hub (TTL do estado de chamada)
    /** Última leitura do Settings (feita em fundo; a UI thread nunca lê Settings). */
    private NwdMediaGuard.Snapshot rSnap;
    private NwdEqBaseline rCur;
    private long rAt = -1;
    private static final long STATE_TTL_MS = 2500;
    private Integer heavyTarget;
    private long heavyTargetAt;
    private int heavyMax = -1;
    private static final long HEAVY_TARGET_MS = 3000;
    /** Tipos de tx 6 que o 308 Audio envia (sendRaw recusa o resto): tons, preset da central, grave pesado, balanço/fader, loudness. */
    private static final int[] RAW_ALLOWED = {0, 2, 5, 7, 12, 13, 17};
    private boolean shown, sending, loudArmed, saving;
    private int tick;
    private int toneMax = -1, bfMax = -1;
    private String lastModelKey = "";
    private int profileVersion;
    /** Snapshot COMPLETO (preset, tons, grave pesado, fader, balanço, loudness) tirado na PRIMEIRA mudança da sessão; só o Desfazer concluído o apaga. */
    private NwdEqBaseline undoNative;
    private DspConfig undoDsp;
    /** A sessão mandou preset 0 cru: a memória dos tons mudou sem o Settings mostrar (o Desfazer reescreve os tons). */
    private boolean tonesTainted;
    private boolean undoing;
    private final AudioProfileStore.Storage storage;
    private SaveProfileCoordinator coord;
    /** Última leitura ativa (tx 7); null = nunca consultada. */
    private NativeAudioActiveRead.Result activeRead;
    private NwdEqBaseline recordedNative;
    private NativeAudioActiveRead.Result noteActive;
    private NwdEqBaseline noteRecorded;

    // ---- views
    private LinearLayout root, nativeBox, dspBox;
    private FrameLayout centerFrame;
    private LinearLayout stageHolder, faderRow;
    private TextView sourceText, blockChip, restoreBtn, tabNative, tabDsp, statusText, footChain, footSeals;
    private TextView loudBtn, heavyText, heavyMinus, heavyPlus, centerBtn, bbValue, bbState, hpfBtn, abBtn, noteText;
    private final TextView[] presetBtn = new TextView[Audio308Presets.NAMES.length];
    private String activePreset = null;
    private TextView saveBtn, confirmBtn, undoBtn;
    private final FaderView[] faders = new FaderView[2];       // 0 = graves, 1 = agudos
    private final TextView[] faderVal = new TextView[2];
    private SoundStageView stage;
    private EqCurveView curve;
    private int tab;

    private final Runnable disarm = new Runnable() {
        @Override public void run() { loudArmed = false; paint(); }
    };

    private final CallStateHub.Listener callListener = new CallStateHub.Listener() {
        @Override public void onCallState(CallStateHub.Snapshot s) {
            hubCall = s != null && s.known && s.fresh() ? s.state : CallState.UNKNOWN;
            hubCallAt = SystemClock.elapsedRealtime();
        }
    };

    private final DspSettings.Listener dspListener = new DspSettings.Listener() {
        @Override public void onDspConfig(DspConfig c) { main.post(new Runnable() { @Override public void run() { if (shown) paint(); } }); }
    };

    public Audio308Pane(MainActivity host, Ui ui, Nav nav) {
        this.host = host;
        this.ui = ui;
        this.nav = nav;
        this.dsp = DspSettings.get(host);
        final SharedPreferences sp = host.getSharedPreferences("308os_audio_profiles", android.content.Context.MODE_PRIVATE);
        this.storage = new AudioProfileStore.Storage() {
            @Override public String get(String k) { return sp.getString(k, null); }
            @Override public boolean put(String k, String v) { return sp.edit().putString(k, v).commit(); }
            @Override public void remove(String k) { sp.edit().remove(k).commit(); }
        };
        this.store = new AudioProfileStore(storage, Build.FINGERPRINT);
        inputs.caps = AudioCapability.defaults();
    }

    public View view() { return root; }

    // ================= construção =================

    public View build() {
        root = ui.col();
        root.addView(buildHeader(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(Audio308Metrics.HEADER_DP)));
        LinearLayout cols = new LinearLayout(ui.ctx());
        cols.setOrientation(LinearLayout.HORIZONTAL);
        cols.addView(buildLeft(), ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 30f), 0, 0, Audio308Metrics.GAP_DP, 0));
        cols.addView(buildCenter(), ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 42f), 0, 0, Audio308Metrics.GAP_DP, 0));
        cols.addView(buildRight(), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 28f));
        root.addView(cols, ui.margins(Ui.vweight(1), 0, Audio308Metrics.GAP_DP / 2, 0, Audio308Metrics.GAP_DP / 2));
        root.addView(buildFooter(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private TextView btn(CharSequence label, boolean primary, View.OnClickListener l) {
        TextView b = ui.button(label, primary, l);
        b.setMinHeight(ui.dp(Audio308Metrics.BUTTON_DP));
        b.setTextSize(15 * ui.p.fontScale);
        b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return b;
    }

    /** Botão de meia largura: até duas linhas de 14 sp (cabe em 48 dp). */
    private TextView btn2(CharSequence label, boolean primary, View.OnClickListener l) {
        TextView b = btn(label, primary, l);
        b.setTextSize(14 * ui.p.fontScale);
        b.setSingleLine(false);
        b.setMaxLines(2);
        return b;
    }

    private LinearLayout.LayoutParams btnLp(int l, int t, int r, int b) {
        return ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(Audio308Metrics.BUTTON_DP)), l, t, r, b);
    }

    private LinearLayout cardCol() {
        LinearLayout c = ui.card();
        c.setPadding(ui.dp(Audio308Metrics.CARD_PAD_DP), ui.dp(Audio308Metrics.CARD_PAD_DP / 2 + 2),
                ui.dp(Audio308Metrics.CARD_PAD_DP), ui.dp(Audio308Metrics.CARD_PAD_DP / 2 + 2));
        return c;
    }

    private View buildHeader() {
        LinearLayout h = ui.row();
        h.addView(ui.text(Audio308Texts.TITLE, 22, ui.p.text, true), ui.margins(ui.wrap(), 4, 0, 14, 0));
        sourceText = ui.text("", 15, ui.p.textDim, false);
        sourceText.setSingleLine(true);
        sourceText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.addView(sourceText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        blockChip = ui.chip("", ui.p.accentText, ui.p.bad);
        blockChip.setVisibility(View.GONE);
        blockChip.setSingleLine(true);
        h.addView(blockChip, ui.margins(ui.wrap(), 8, 0, 8, 0));
        restoreBtn = btn(Audio308Texts.RESTORE_PROFILE, false, v -> applyPreset(Audio308Presets.MEU_SOM));
        h.addView(restoreBtn, new LinearLayout.LayoutParams(ui.dp(176), ui.dp(Audio308Metrics.BUTTON_DP)));
        return h;
    }

    private View buildLeft() {
        LinearLayout c = cardCol();
        LinearLayout head = ui.row();
        head.addView(ui.text("Posição do som", 15, ui.p.text, true), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        centerBtn = btn("Centro", false, v -> centerStage());
        head.addView(centerBtn, new LinearLayout.LayoutParams(ui.dp(96), ui.dp(Audio308Metrics.BUTTON_DP)));
        c.addView(head, ui.matchW());
        stageHolder = ui.col();
        c.addView(stageHolder, ui.margins(Ui.vweight(1), 0, 4, 0, 4));
        loudBtn = btn("Loudness", false, v -> onLoudness());
        c.addView(loudBtn, btnLp(0, 0, 0, 4));
        LinearLayout hv = ui.row();
        heavyMinus = btn("−", false, v -> heavyStep(-1));
        heavyPlus = btn("+", false, v -> heavyStep(+1));
        heavyText = ui.text("", 13, ui.p.textDim, false);
        heavyText.setMaxLines(3);
        heavyText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hv.addView(heavyMinus, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(Audio308Metrics.BUTTON_DP)));
        hv.addView(heavyText, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f), 4, 0, 4, 0));
        hv.addView(heavyPlus, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(Audio308Metrics.BUTTON_DP)));
        c.addView(hv, ui.margins(ui.matchW(), 0, 0, 0, 2));
        TextView vol = ui.text(Audio308Texts.VOLUME_NOTE, 13, ui.p.textDim, false);
        vol.setMaxLines(2);
        c.addView(vol, ui.matchW());
        return c;
    }

    private View buildCenter() {
        LinearLayout c = cardCol();
        LinearLayout tabs = ui.row();
        tabNative = btn(Audio308Texts.TAB_NATIVE, true, v -> selectTab(0));
        tabDsp = btn(Audio308Texts.TAB_DSP, false, v -> selectTab(1));
        tabs.addView(tabNative, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f), 0, 0, 6, 0));
        tabs.addView(tabDsp, new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f));
        c.addView(tabs, ui.matchW());
        centerFrame = new FrameLayout(ui.ctx());
        c.addView(centerFrame, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        nativeBox = ui.col();
        curve = new EqCurveView(ui.ctx(), ui.p);
        nativeBox.addView(curve, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(Audio308Metrics.CURVE_DP)));
        faderRow = new LinearLayout(ui.ctx());
        faderRow.setOrientation(LinearLayout.HORIZONTAL);
        nativeBox.addView(faderRow, ui.margins(Ui.vweight(1), 0, 4, 0, 0));
        noteText = ui.text(Audio308Texts.NATIVE_NOTE, 13, ui.p.textDim, false);
        noteText.setMaxLines(3);
        noteText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nativeBox.addView(noteText, ui.margins(ui.matchW(), 0, 2, 0, 0));
        centerFrame.addView(nativeBox, Ui.fill());
        dspBox = buildDspBox();
        dspBox.setVisibility(View.GONE);
        centerFrame.addView(dspBox, Ui.fill());
        return c;
    }

    private LinearLayout buildDspBox() {
        LinearLayout b = ui.col();
        LinearLayout step = ui.row();
        TextView lbl = ui.text(Audio308ViewModel.BASS_BOOST_LABEL, 15, ui.p.text, true);
        lbl.setMaxLines(2);
        TextView minus = btn("−", false, v -> bassBoostStep(-1));
        TextView plus = btn("+", false, v -> bassBoostStep(+1));
        bbValue = ui.text("", 16, ui.p.text, true);
        bbValue.setGravity(Gravity.CENTER);
        step.addView(lbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        step.addView(minus, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(Audio308Metrics.BUTTON_DP)));
        step.addView(bbValue, new LinearLayout.LayoutParams(ui.dp(76), LinearLayout.LayoutParams.WRAP_CONTENT));
        step.addView(plus, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(Audio308Metrics.BUTTON_DP)));
        b.addView(step, ui.margins(ui.matchW(), 0, 0, 0, 4));
        bbState = ui.text("", 13, ui.p.textDim, false);
        bbState.setMaxLines(2);
        bbState.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.addView(bbState, ui.margins(ui.matchW(), 0, 0, 0, 6));
        hpfBtn = btn(Audio308ViewModel.HPF_LABEL, false, v -> toggleHpf());
        b.addView(hpfBtn, btnLp(0, 0, 0, 6));
        LinearLayout ab = ui.row();
        abBtn = btn("A/B", false, v -> toggleBypass());
        ab.addView(abBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f), 0, 0, 6, 0));
        ab.addView(btn("Estúdio 10 bandas", false, v -> nav.openStudio()), new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f));
        b.addView(ab, ui.matchW());
        TextView n = ui.text(Audio308Texts.DSP_NOTE, 13, ui.p.textDim, false);
        n.setMaxLines(2);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.addView(n, ui.margins(ui.matchW(), 0, 6, 0, 0));
        return b;
    }

    private View buildRight() {
        LinearLayout c = cardCol();
        for (int row = 0; row < 2; row++) {
            LinearLayout r = ui.row();
            for (int k = 0; k < 2; k++) {
                final String name = Audio308Presets.NAMES[row * 2 + k];
                TextView b = btn(name, false, v -> applyPreset(name));
                presetBtn[row * 2 + k] = b;
                r.addView(b, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f), 0, 0, k == 0 ? 6 : 0, 0));
            }
            c.addView(r, ui.margins(ui.matchW(), 0, row == 0 ? 0 : 6, 0, 0));
        }
        statusText = ui.text("", 13, ui.p.textDim, false);
        statusText.setMaxLines(7);
        statusText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(statusText, ui.margins(Ui.vweight(1), 0, 6, 0, 4));
        LinearLayout r2 = ui.row();
        saveBtn = btn2(Audio308Texts.SAVE_PROFILE, false, v -> saveProfile());
        confirmBtn = btn2(Audio308Texts.CONFIRM_HEARD, false, v -> confirmHeard());
        r2.addView(saveBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f), 0, 0, 6, 0));
        r2.addView(confirmBtn, new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f));
        c.addView(r2, ui.margins(ui.matchW(), 0, 0, 0, 6));
        LinearLayout r3 = ui.row();
        undoBtn = btn2(Audio308Texts.UNDO, false, v -> undo());
        r3.addView(undoBtn, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f), 0, 0, 6, 0));
        r3.addView(btn2(Audio308Texts.PROTECTION, true, v -> nav.openTools()), new LinearLayout.LayoutParams(0, ui.dp(Audio308Metrics.BUTTON_DP), 1f));
        c.addView(r3, ui.matchW());
        return c;
    }

    private View buildFooter() {
        LinearLayout f = cardCol();
        footChain = ui.text("", 14, ui.p.text, true);
        footChain.setSingleLine(true);
        footChain.setEllipsize(android.text.TextUtils.TruncateAt.END);
        footSeals = ui.text("", 13, ui.p.textDim, false);
        footSeals.setMaxLines(2);
        footSeals.setEllipsize(android.text.TextUtils.TruncateAt.END);
        f.addView(footChain, ui.matchW());
        f.addView(footSeals, ui.matchW());
        return f;
    }

    // ================= ciclo de vida =================

    public void onShow() {
        shown = true;
        control = MediaHub.get(host).control();
        dsp.addListener(dspListener);
        CallStateHub.shared().addListener(callListener);
        coord = control == null ? null : new SaveProfileCoordinator(store, storage, SaveProfileCoordinator.bootOf(control.nativeAudio()));
        readState();                       // só o cache (sem I/O); vencido = bloqueado até a leitura de fundo chegar
        rebuildNative();
        paint();
        refreshAsync(true);
        reloadEffectProof();               // também resolve uma gravação interrompida (AU02) antes de mostrar o perfil
        refreshActive();
    }

    /** Leitura ativa (tx 7, SOMENTE leitura) em fundo; sem canal liberado o resultado é "ativo não confirmado" com o motivo. */
    private void refreshActive() {
        final NwdMediaControl c = control;
        if (c == null) return;
        c.readActiveAudio(new NwdMediaControl.ActiveReadListener() {
            @Override public void onActive(NativeAudioActiveRead.Result r) {
                activeRead = r;
                if (shown) paint();
            }
        });
    }

    public void onHide() {
        shown = false;
        loudArmed = false;
        main.removeCallbacks(disarm);
        main.removeCallbacks(sendNext);
        queue.clear();
        sending = false;
        saving = false;
        heavyTarget = null;
        dsp.removeListener(dspListener);
        CallStateHub.shared().removeListener(callListener);
    }

    /** Chamado a 4 Hz pelo EqScreen com o estado das fontes (mesma leitura do "Fonte atual"). */
    public void onSources(SourceStatus[] all) {
        if (!shown || root == null) return;
        inputs.sources = all == null ? new SourceStatus[0] : all;
        readState();                                           // reavalia o TTL do cache (sem I/O)
        if ((tick++ % SNAP_EVERY) == 0 && !sending) refreshAsync(false);
        if (root.getVisibility() == View.VISIBLE) paint();
    }

    /** Resultado de um envio (ouvinte do NwdMediaControl, repassado pelo EqScreen). */
    public void onOutcome(NwdMediaOutcome o) {
        if (!shown || o == null) return;
        Id id = Audio308ViewModel.idOfType(o.eqType());
        if (o.isWarn()) {
            queue.clear();
            sending = false;
            say("Recusado/falhou: " + o.message(SystemClock.elapsedRealtime()));
            heavyTarget = null;
            refreshAsync(true);
            return;
        }
        if (id != null) {
            NwdMediaOutcome.Reflection r = o.reflection();
            if (r == NwdMediaOutcome.Reflection.REFLECTED || r == NwdMediaOutcome.Reflection.SETTINGS_ONLY) session.put(id, AudioCapability.Status.PUBLISHED);
            else session.put(id, AudioCapability.Status.REQUESTED);
        }
        if (!sending) refreshAsync(true);
        paint();
    }

    public void rebuildStage() { stage = null; rebuildNative(); paint(); }

    // ================= leitura de estado =================

    /**
     * Aplica ao modelo a última leitura do Settings (feita em fundo por {@link #refreshAsync}); NÃO faz I/O. Leitura vencida
     * (mais de {@link #STATE_TTL_MS}) = chamada/ré desconhecidas = tudo bloqueado (falha fechada).
     */
    private void readState() {
        NwdMediaGuard.Snapshot sn = rSnap;
        NwdEqBaseline cb = rCur;
        long now = SystemClock.elapsedRealtime();
        boolean fresh = sn != null && cb != null && rAt >= 0 && now - rAt <= STATE_TTL_MS;
        if (fresh) {
            snap = sn;
            cur = cb;
            inputs.nativeBlock = NwdMediaGuard.eqBlockReason(snap);
            long hubAge = hubCallAt < 0 ? -1 : now - hubCallAt;
            inputs.callActive = Audio308ViewModel.callState(snap.keyBtState, hubCall, hubAge);
            inputs.reverseActive = Audio308ViewModel.reverseOf(snap.backcarState);
        } else {
            inputs.nativeBlock = "bloqueado: estado da central não lido agora";
            inputs.callActive = null;
            inputs.reverseActive = null;
        }
        DspConfig d = dsp.config();
        inputs.dspBypass = d.bypass();
        inputs.bassBoostDb = d.bassBoostDb();
        inputs.hpfHz = d.hpfHz();
        if (fresh) {
            int tm = NwdMediaGuard.eqMax(2, snap), bm = NwdMediaGuard.eqMax(13, snap);
            heavyMax = NwdMediaGuard.eqMax(7, snap);
            if (tm != toneMax || bm != bfMax) { toneMax = tm; bfMax = bm; if (root != null && shown) rebuildNative(); }
        }
        if (heavyTarget != null && (now - heavyTargetAt > HEAVY_TARGET_MS || (cur.heavy != null && cur.heavy.equals(heavyTarget)))) heavyTarget = null;
    }

    /** Lê Settings.System FORA da thread de UI e aplica o resultado na main (sincroniza os controles e repinta). */
    private void refreshAsync(final boolean syncUi) {
        final NwdMediaControl c = control;
        if (c == null) return;
        bg.execute(new Runnable() {
            @Override public void run() {
                final NwdMediaGuard.Snapshot s;
                final NwdEqBaseline b;
                try {
                    s = c.readSnapshot();
                    b = c.readBaseline();
                } catch (RuntimeException e) {
                    return;                                    // sem leitura nova: o cache vence e bloqueia
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        rSnap = s;
                        rCur = b;
                        rAt = SystemClock.elapsedRealtime();
                        if (!shown) return;
                        readState();
                        if (syncUi && !sending) syncControls();
                        paint();
                    }
                });
            }
        });
    }

    private void reloadEffectProof() {
        bg.execute(new Runnable() {
            @Override public void run() {
                final Map<String, Integer> c = store.confirmedValues();
                final SaveProfileCoordinator co = coord;
                AudioProfileStore.Record<NwdEqBaseline> r = co == null ? store.loadNative() : co.shownNative();   // shownNative() recupera antes
                final int ver = r == null ? 0 : r.version;
                final NwdEqBaseline rec = r == null ? null : r.value;
                main.post(new Runnable() { @Override public void run() { effect = c; profileVersion = ver; recordedNative = rec; if (shown) paint(); } });
            }
        });
    }

    private Map<String, Integer> effect = new LinkedHashMap<>();

    private Audio308ViewModel.Model freshModel() {
        readState();
        applyProof();
        model = Audio308ViewModel.build(inputs);
        return model;
    }

    private Integer valueOf(Id id) {
        switch (id) {
            case TREBLE: return cur.treble;
            case BASS: return cur.bass;
            case FADER: return cur.fader;
            case BALANCE: return cur.balance;
            case LOUDNESS: return cur.loudness;
            case HEAVY_BASS: return cur.heavy;
            default: return null;
        }
    }

    private void applyProof() {
        inputs.proof.clear();
        for (Map.Entry<Id, AudioCapability.Status> e : session.entrySet()) {
            // "refletido" só vale enquanto o valor lido for o que enviamos (a NWD pode ter mudado por outro caminho)
            Integer sv = sentValue.get(e.getKey()), cv = valueOf(e.getKey());
            if (e.getValue() == AudioCapability.Status.PUBLISHED && sv != null && cv != null && !sv.equals(cv)) continue;
            inputs.proof.put(e.getKey(), e.getValue());
        }
        for (Id id : Id.values()) {
            String key = Audio308ViewModel.settingKey(id);
            Integer v = key == null ? null : effect.get(key);
            if (v != null && v.equals(valueOf(id))) inputs.proof.put(id, AudioCapability.Status.EFFECT_CONFIRMED_BY_USER);
        }
    }

    // ================= pintura =================

    private void paint() {
        if (root == null) return;
        applyProof();
        Audio308ViewModel.Model m = Audio308ViewModel.build(inputs);
        model = m;
        Ui.setTextIfChanged(sourceText, "Fonte: " + m.sourceLabel + (m.route.route == null ? "" : Boolean.TRUE.equals(m.route.dspInPath) ? " · DSP no caminho" : " · sem DSP do app"));
        boolean blocked = m.nativeBlock != null;
        blockChip.setVisibility(blocked ? View.VISIBLE : View.GONE);
        if (blocked) Ui.setTextIfChanged(blockChip, "Ajuste " + m.nativeBlock);
        Ui.setTextIfChanged(footChain, m.footerChain);
        Ui.setTextIfChanged(footSeals, m.footerSeals + (m.footerSeals.isEmpty() ? "" : "  ") + "(" + Audio308ViewModel.NATIVE_IS_GLOBAL + ")");

        ControlView bass = m.control(Id.BASS), treble = m.control(Id.TREBLE), bal = m.control(Id.BALANCE), fad = m.control(Id.FADER);
        float a = bass.enabled ? 1f : 0.5f;
        for (int i = 0; i < 2; i++) if (faders[i] != null) faders[i].setAlpha(i == 0 ? a : (treble.enabled ? 1f : 0.5f));
        if (stage != null) stage.setAlpha(bal.enabled && fad.enabled ? 1f : 0.5f);
        centerBtn.setAlpha(bal.enabled ? 1f : 0.5f);
        paintFaderText();
        ControlView ld = m.control(Id.LOUDNESS);
        boolean on = cur.loudness != null && cur.loudness.intValue() == 1;
        Ui.setTextIfChanged(loudBtn, loudArmed ? "Toque de novo para confirmar" : "Loudness: " + (cur.loudness == null ? "—" : on ? "ligado" : "desligado"));
        prim(loudBtn, on || loudArmed);
        loudBtn.setAlpha(ld.enabled ? 1f : 0.5f);
        ControlView hv = m.control(Id.HEAVY_BASS);
        Integer hvNow = heavyTarget != null ? heavyTarget : cur.heavy;
        Ui.setTextIfChanged(heavyText, hv.label + ": " + (hvNow == null ? "—" : hvNow + (heavyMax > 0 ? "/" + heavyMax : "")) + "\n"
                + hv.seal.text + (hv.enabled || hv.reason == null ? "" : " · " + hv.reason));
        float ha = hv.enabled && hvNow != null && heavyMax > 0 ? 1f : 0.5f;
        heavyMinus.setAlpha(ha);
        heavyPlus.setAlpha(ha);

        ControlView bb = m.control(Id.BASS_BOOST), hp = m.control(Id.HPF);
        Ui.setTextIfChanged(bbState, bb.enabled ? bb.state : Audio308ViewModel.UNAVAILABLE_HERE.equals(bb.state) ? bb.state + " (" + (bb.reason == null ? "" : bb.reason) + ")" : bb.reason);
        Ui.setTextIfChanged(bbValue, "+" + Audio308ViewModel.fmt(inputs.bassBoostDb) + " dB");
        Ui.setTextIfChanged(hpfBtn, Audio308ViewModel.HPF_LABEL + ": " + (inputs.hpfHz > 0 ? "ligado" : "desligado"));
        prim(hpfBtn, inputs.hpfHz > 0);
        hpfBtn.setAlpha(hp.enabled ? 1f : 0.5f);
        Ui.setTextIfChanged(abBtn, br.os308.shell.screens.audio.AbModel.buttonText(inputs.dspBypass));
        abBtn.setAlpha(bb.enabled ? 1f : 0.5f);
        bbValue.setAlpha(bb.enabled ? 1f : 0.5f);
        float pa = blocked && !bb.enabled ? 0.5f : 1f;       // preset sem nativo nem DSP liberados não faz nada agora
        for (int i = 0; i < presetBtn.length; i++) {
            boolean selected = Audio308Presets.NAMES[i].equals(activePreset);
            presetBtn[i].setSelected(selected);
            prim(presetBtn[i], selected);
            presetBtn[i].setAlpha(i == 0 && profileVersion == 0 ? 0.5f : pa);
        }
        undoBtn.setAlpha((undoNative != null || undoDsp != null) && !undoing ? 1f : 0.5f);
        if (noteActive != activeRead || noteRecorded != recordedNative) {      // só recompõe o texto quando a leitura mudou (nada por quadro)
            noteActive = activeRead;
            noteRecorded = recordedNative;
            Ui.setTextIfChanged(noteText, Audio308Texts.NATIVE_NOTE + " " + NativeAudioActiveRead.summary(activeRead, recordedNative));
        }
        restoreBtn.setAlpha(profileVersion > 0 && pa == 1f ? 1f : 0.5f);
    }

    /** setPrimary só quando mudou (cada chamada cria drawables: nada disso a 4 Hz sem necessidade). */
    private void prim(TextView b, boolean primary) {
        Object t = b.getTag();
        if (t instanceof Boolean && ((Boolean) t).booleanValue() == primary) return;
        b.setTag(Boolean.valueOf(primary));
        ui.setPrimary(b, primary);
    }

    private void paintFaderText() {
        Integer[] v = {cur.bass, cur.treble};
        for (int i = 0; i < 2; i++) {
            if (faderVal[i] == null) continue;
            int val = faders[i] != null ? faders[i].value() : (v[i] == null ? 0 : v[i].intValue());
            Ui.setTextIfChanged(faderVal[i], toneMax < 0 ? "—" : br.os308.shell.audio.EqScene.offset(val, toneMax));
        }
        if (curve != null && toneMax > 0) {
            int c = br.os308.shell.audio.EqScene.center(toneMax);
            float half = Math.max(1f, toneMax / 2f);
            float bass = faders[0] == null ? 0f : (faders[0].value() - c) / half, treble = faders[1] == null ? 0f : (faders[1].value() - c) / half;
            curve.setLevels(0f, bass, 0f, treble);
        }
    }

    private void say(String s) { if (statusText != null) Ui.setTextIfChanged(statusText, s); }

    private void selectTab(int k) {
        tab = k;
        nativeBox.setVisibility(k == 0 ? View.VISIBLE : View.GONE);
        dspBox.setVisibility(k == 1 ? View.VISIBLE : View.GONE);
        ui.setPrimary(tabNative, k == 0);
        ui.setPrimary(tabDsp, k == 1);
    }

    // ================= montagem dos controles nativos (faixa lida) =================

    private void rebuildNative() {
        faderRow.removeAllViews();
        stageHolder.removeAllViews();
        String[] names = {"Graves", "Agudos"};
        Integer[] vals = {cur.bass, cur.treble};
        final int[] types = {2, 0};
        for (int i = 0; i < 2; i++) {
            final int k = i;
            LinearLayout col = ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            faderVal[i] = ui.text("—", 20, ui.p.text, true);
            faderVal[i].setGravity(Gravity.CENTER);
            col.addView(faderVal[i]);
            faders[i] = null;
            if (toneMax < 1) {
                col.addView(ui.text("faixa não lida", 13, ui.p.warn, false), Ui.vweight(1));
            } else {
                FaderView fv = new FaderView(ui.ctx(), ui.p, toneMax, vals[i] == null ? EqSceneCenter() : vals[i].intValue(), true);
                fv.setListener(new FaderView.Listener() {
                    @Override public void onMove(int v) { paintFaderText(); }
                    @Override public void onRelease(int v) {
                        paintFaderText();
                        if (!trySend(k == 0 ? Id.BASS : Id.TREBLE, types[k], v)) return;
                        String previousPreset = activePreset;
                        activePreset = Audio308ViewModel.presetAfterManualEdit(activePreset);
                        if (ParamEdit.CUSTOM.equals(activePreset) && !ParamEdit.CUSTOM.equals(previousPreset)) {
                            say("Personalizado: preset " + previousPreset + " preservado; toque nele para voltar");
                            paint();
                        }
                    }
                });
                faders[i] = fv;
                col.addView(fv, Ui.vweight(1));
            }
            TextView nm = ui.text(names[i], 15, ui.p.textDim, true);
            nm.setGravity(Gravity.CENTER);
            col.addView(nm);
            faderRow.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        }
        if (bfMax < 1) {
            stage = null;
            stageHolder.addView(ui.text("faixa não lida (mcu_max_*)", 13, ui.p.warn, false));
        } else {
            int bal = cur.balance == null ? bfMax / 2 : cur.balance.intValue(), fad = cur.fader == null ? bfMax / 2 : cur.fader.intValue();
            stage = new SoundStageView(ui.ctx(), ui.p, bfMax, bal, fad, host.prefs().getBool("eq_flip_x", false), host.prefs().getBool("eq_flip_y", false));
            stage.setListener(new SoundStageView.Listener() {
                @Override public void onRelease(int balance, int fader) {
                    trySend(Id.BALANCE, 13, balance);
                    trySend(Id.FADER, 12, fader);
                }
            });
            stageHolder.addView(stage, Ui.vweight(1));
        }
        selectTab(tab);
    }

    private int EqSceneCenter() { return toneMax / 2; }

    /** Reposiciona os controles com o que a central publica (sem enviar nada). */
    private void syncControls() {
        if (sending) return;
        if (faders[0] != null && cur.bass != null) faders[0].setValue(cur.bass.intValue());
        if (faders[1] != null && cur.treble != null) faders[1].setValue(cur.treble.intValue());
        if (stage != null && cur.balance != null && cur.fader != null) stage.setValues(cur.balance.intValue(), cur.fader.intValue());
        paintFaderText();
    }

    // ================= envio (só eqSet; gate antes de enfileirar e antes de cada envio) =================

    /** Cada envio relê o estado em fundo e só então confere o gate e chama eqSet (na main); nada é enviado com estado vencido. */
    private final Runnable sendNext = new Runnable() {
        @Override public void run() {
            if (!shown) { queue.clear(); sending = false; return; }
            final int[] c = queue.poll();
            sending = c != null;
            if (c == null) return;
            final NwdMediaControl ctl = control;
            bg.execute(new Runnable() {
                @Override public void run() {
                    NwdMediaGuard.Snapshot s0 = null;
                    NwdEqBaseline b0 = null;
                    try { s0 = ctl.readSnapshot(); b0 = ctl.readBaseline(); } catch (RuntimeException ignored) { /* estado não lido: bloqueia abaixo */ }
                    final NwdMediaGuard.Snapshot s = s0;
                    final NwdEqBaseline b = b0;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (!shown) { queue.clear(); sending = false; return; }
                            if (s != null && b != null) { rSnap = s; rCur = b; rAt = SystemClock.elapsedRealtime(); }
                            Audio308ViewModel.Model m = freshModel();
                            if (m.nativeBlock != null) {
                                queue.clear();
                                sending = false;
                                say("Envio cancelado: ajuste " + m.nativeBlock + ".");
                                syncControls();
                                paint();
                                return;
                            }
                            Id id = Audio308ViewModel.idOfType(c[0]);
                            if (id != null) { session.put(id, AudioCapability.Status.REQUESTED); sentValue.put(id, Integer.valueOf(c[1])); }
                            control.eqSet(c[0], c[1]);
                            main.postDelayed(Audio308Pane.this.sendNext, SEND_GAP_MS);
                        }
                    });
                }
            });
        }
    };

    /** Enfileira um ajuste nativo se o gate liberar; senão volta o controle ao valor lido e diz o motivo. */
    private boolean trySend(Id id, int type, int value) {
        if (undoing) { say("Desfazer em andamento: aguarde terminar para ajustar."); syncControls(); return false; }
        Audio308ViewModel.Model m = freshModel();
        ControlView cv = m.control(id);
        if (!cv.enabled) {
            say("Não enviado (" + cv.label + "): " + (cv.reason == null ? "indisponível" : cv.reason) + ".");
            syncControls();
            paint();
            return false;
        }
        captureUndo();
        queue.put(type, value);
        if (!sending) { sending = true; main.post(sendNext); }
        return true;
    }

    /**
     * Snapshot COMPLETO para o Desfazer, tirado UMA vez na primeira mudança da sessão (preset, tons, grave pesado, fader, balanço,
     * loudness; nunca sobrescrito até um Desfazer concluído). Só com leitura fresca; sem ela a mudança segue sem snapshot novo.
     */
    private void captureUndo() {
        if (undoNative == null && rAt >= 0 && SystemClock.elapsedRealtime() - rAt <= STATE_TTL_MS) undoNative = AudioUndoPlanner.copy(cur);
    }

    private void captureUndoDsp() {
        if (undoDsp == null) undoDsp = dsp.config();
    }

    /** Envio bruto para as ferramentas de recuperação (preset da central); mesmo gate e mesmo caminho. */
    public boolean sendRaw(int type, int value) {
        boolean allowed = false;
        for (int t : RAW_ALLOWED) if (t == type) allowed = true;
        if (!allowed) { say("Tipo " + type + " não é enviado pelo 308 Audio: nada enviado."); return false; }
        Id id = Audio308ViewModel.idOfType(type);
        if (id != null) return trySend(id, type, value);
        if (undoing) { say("Desfazer em andamento: aguarde terminar para ajustar."); return false; }
        Audio308ViewModel.Model m = freshModel();
        if (m.nativeBlock != null) { say("Não enviado: ajuste " + m.nativeBlock + "."); return false; }
        captureUndo();
        if (type == 5 && value == 0) tonesTainted = true;     // 5=0 recarrega os tons padrão na memória sem o Settings mostrar
        queue.put(type, value);
        if (!sending) { sending = true; main.post(sendNext); }
        return true;
    }

    /** Grave pesado (tipo 7, experimental): passo de 1 na faixa lida (0..mcu_max_treble_tenor_bass_volume); mesmo gate e eqSet. */
    private void heavyStep(int dir) {
        Audio308ViewModel.Model m = freshModel();
        ControlView hv = m.control(Id.HEAVY_BASS);
        if (!hv.enabled) { say("Não enviado (" + hv.label + "): " + (hv.reason == null ? "indisponível" : hv.reason) + "."); paint(); return; }
        Integer base = heavyTarget != null ? heavyTarget : cur.heavy;
        if (base == null || heavyMax < 1) { say("Grave pesado: valor atual ou faixa não lidos; nada enviado."); return; }
        int v = Math.max(0, Math.min(heavyMax, base.intValue() + dir));
        if (v == base.intValue()) return;
        if (trySend(Id.HEAVY_BASS, 7, v)) {
            heavyTarget = Integer.valueOf(v);
            heavyTargetAt = SystemClock.elapsedRealtime();
            say(hv.label + ": " + v + " solicitado (" + hv.seal.text + "). O valor só vale como refletido depois da leitura de volta.");
        }
        paint();
    }

    private void centerStage() {
        if (stage == null || bfMax < 1) return;
        int c = bfMax / 2;
        Audio308ViewModel.Model m = freshModel();
        if (!m.control(Id.BALANCE).enabled) { say("Não enviado: " + m.control(Id.BALANCE).reason + "."); return; }
        stage.setValues(c, c);
        trySend(Id.BALANCE, 13, c);
        trySend(Id.FADER, 12, c);
    }

    /** Loudness: dois toques (o primeiro arma por 6 s) e gate; muda o som, por isso a confirmação. */
    private void onLoudness() {
        Audio308ViewModel.Model m = freshModel();
        ControlView ld = m.control(Id.LOUDNESS);
        if (!ld.enabled) { say("Loudness não alterado: " + (ld.reason == null ? "indisponível" : ld.reason) + "."); loudArmed = false; paint(); return; }
        if (!loudArmed) {
            loudArmed = true;
            say(Audio308Texts.LOUDNESS_CONFIRM);
            main.removeCallbacks(disarm);
            main.postDelayed(disarm, DISARM_MS);
            paint();
            return;
        }
        main.removeCallbacks(disarm);
        loudArmed = false;
        boolean on = cur.loudness != null && cur.loudness.intValue() == 1;
        trySend(Id.LOUDNESS, 17, on ? 0 : 1);
        say("Loudness " + (on ? "desligado" : "ligado") + " (solicitado). Valor refletido só depois da leitura de volta.");
        paint();
    }

    // ================= presets / perfil =================

    private void applyPreset(final String name) {
        if (undoing) { say("Desfazer em andamento: aguarde terminar para aplicar um preset."); return; }
        final Audio308ViewModel.Model m = freshModel();
        final AudioProfileStore.Record<NwdEqBaseline> nat = store.loadNative();   // só leitura: a recuperação (AU02) roda apenas no executor de fundo
        final AudioProfileStore.Record<DspConfig> dr = store.loadDsp();
        Audio308ViewModel.PresetPlan p = Audio308ViewModel.planPreset(name, m, toneMax, cur, nat == null ? null : nat.value, dsp.config(), dr == null ? null : dr.value);
        if (p.nothingToDo) { say(name + ": " + p.message); paint(); return; }
        captureUndo();                       // snapshot da sessão: não é sobrescrito por um segundo preset
        captureUndoDsp();
        for (int[] s : p.nativeSends) {
            Id id = Audio308ViewModel.idOfType(s[0]);
            if (id != null) trySend(id, s[0], s[1]);
        }
        if (p.dsp != null) dsp.save(p.dsp);
        activePreset = name;
        // a UI acompanha o pedido; "valor refletido" só vem da leitura de volta
        for (int[] s : p.nativeSends) {
            if (s[0] == 2 && faders[0] != null) faders[0].setValue(s[1]);
            if (s[0] == 0 && faders[1] != null) faders[1].setValue(s[1]);
            if (s[0] == 12 && stage != null && cur.balance != null) stage.setValues(cur.balance.intValue(), s[1]);
            if (s[0] == 13 && stage != null && cur.fader != null) stage.setValues(s[1], cur.fader.intValue());
        }
        say(name + ": " + p.message);
        readState();
        paint();
    }

    /**
     * Desfazer (AU01): leva a central de volta ao snapshot COMPLETO da primeira mudança da sessão, em bg, UM envio por vez na ordem de
     * {@link AudioUndoPlanner} (tons, grave pesado, fader, balanço, loudness e o preset por último), reavaliando chamada/ré antes de
     * cada envio, e confere a leitura de volta. Falha em qualquer parte = resultado PARCIAL/FALHOU com o detalhe, nunca sucesso total.
     */
    private void undo() {
        if (undoing) { say("Desfazer já em andamento."); return; }
        if (undoNative == null && undoDsp == null) { say("Nada para desfazer nesta sessão."); return; }
        if (sending || !queue.isEmpty()) { say("Aguarde o ajuste em curso terminar e toque em Desfazer de novo."); return; }
        final NwdMediaControl ctl = control;
        if (ctl == null) { say(BootSignatureGuard.UNREAD_MESSAGE); return; }
        final NwdEqBaseline snapN = undoNative;
        final DspConfig snapD = undoDsp;
        final boolean tainted = tonesTainted;
        undoing = true;
        queue.clear();
        say("Desfazendo: restaurando o som do início da sessão...");
        bg.execute(new Runnable() {
            @Override public void run() {
                final AudioUndoRunner.Result r = AudioUndoRunner.run(new AudioUndoRunner.Port() {
                    @Override public String gate() { return undoGate(ctl); }

                    @Override public NativeAudioStateRepository.SendResult send(int type, int value) {
                        NwdMediaOutcome o = ctl.eqSendAndWait(NwdMediaGuard.Command.eqSetAudioParam(type, value));
                        boolean ok = o.state == NwdMediaOutcome.State.SENT;
                        return new NativeAudioStateRepository.SendResult(ok, o.state == NwdMediaOutcome.State.FAILED, ok ? o.label : o.detail);
                    }

                    @Override public NwdEqBaseline read() {
                        try { return ctl.readBaseline(); } catch (RuntimeException e) { return null; }
                    }

                    @Override public void sleep(long ms) {
                        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    }

                    @Override public NativeAudioActiveRead.Result active() {
                        try { return ctl.readActiveAudioBlocking(); } catch (RuntimeException e) { return NativeAudioActiveRead.Result.unconfirmed(e.getClass().getSimpleName()); }
                    }

                    @Override public String restoreDsp() { return snapD == null ? null : undoRestoreDsp(snapD); }
                }, snapN, snapD != null, tainted);
                main.post(new Runnable() {
                    @Override public void run() {
                        undoing = false;
                        if (r.level == AudioUndoRunner.Level.COMPLETE || r.level == AudioUndoRunner.Level.NOTHING) {
                            undoNative = null;
                            undoDsp = null;
                            tonesTainted = false;
                        }
                        activeRead = null;
                        if (!shown) return;
                        say(r.message);
                        refreshAsync(true);
                        refreshActive();
                        paint();
                    }
                });
            }
        });
    }

    /** Bloqueio (chamada/ré/central) avaliado na main com leitura NOVA, antes de cada envio do Desfazer; sem resposta = bloqueado. */
    private String undoGate(final NwdMediaControl ctl) {
        final NwdMediaGuard.Snapshot s;
        final NwdEqBaseline b;
        try {
            s = ctl.readSnapshot();
            b = ctl.readBaseline();
        } catch (RuntimeException e) {
            return "bloqueado: estado da central não lido";
        }
        return onMain(new java.util.concurrent.Callable<String>() {
            @Override public String call() {
                rSnap = s;
                rCur = b;
                rAt = SystemClock.elapsedRealtime();
                return freshModel().nativeBlock;
            }
        }, "bloqueado: a tela não respondeu");
    }

    /** Restaura o DSP local na main (DspSettings.save) e confere pelo JSON; null = ok. */
    private String undoRestoreDsp(final DspConfig snap) {
        return onMain(new java.util.concurrent.Callable<String>() {
            @Override public String call() {
                ControlView bb = freshModel().control(Id.BASS_BOOST);
                if (!bb.enabled) return bb.reason == null ? "DSP fora do caminho agora" : bb.reason;
                dsp.save(snap);
                return dsp.config().toJson().equals(snap.toJson()) ? null : "a configuração do DSP lida não confere com a restaurada";
            }
        }, "a tela não respondeu");
    }

    /** Executa na main e espera (no máximo 2 s); a thread de fundo nunca toca a UI diretamente. */
    private String onMain(java.util.concurrent.Callable<String> c, String timeoutMsg) {
        java.util.concurrent.FutureTask<String> f = new java.util.concurrent.FutureTask<>(c);
        main.post(f);
        try {
            return f.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return timeoutMsg;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return timeoutMsg;
        }
    }

    /**
     * Salva o ajuste atual como "Meu Som" (AU02): uma operação única e versionada ({@link SaveProfileCoordinator}) que grava o perfil
     * mostrado e o perfil do boot com diário recuperável. A leitura é NOVA e feita em fundo; recusa a assinatura do reset, leitura
     * ausente e central em preset (graves/agudos lidos seriam só memória).
     */
    private void saveProfile() {
        if (saving) return;
        final NwdMediaControl ctl = control;
        final SaveProfileCoordinator co = coord;
        if (ctl == null || co == null) { say(BootSignatureGuard.UNREAD_MESSAGE); return; }
        saving = true;
        final DspConfig d = dsp.config();
        bg.execute(new Runnable() {
            @Override public void run() {
                final NwdEqBaseline live = ctl.readBaseline();
                final NwdEqBaseline now = AudioProfileStore.nativeOf(live);
                final String guard = BootSignatureGuard.rejectReason(now);
                final String presetMsg = guard == null && now.eq != null && now.eq.intValue() != 0
                        ? "Não salvo: a central está no preset " + now.eq + " (graves/agudos lidos são só memória). Mexa em Graves/Agudos ou toque em um preset do 308 Audio e salve de novo."
                        : null;
                final SaveProfileCoordinator.Outcome o = guard == null && presetMsg == null ? co.save(live, d, System.currentTimeMillis()) : null;
                final String consistency = o != null && o.ok ? co.consistency() : "";
                main.post(new Runnable() {
                    @Override public void run() {
                        saving = false;
                        if (!shown) return;
                        if (guard != null) { say(guard); return; }
                        if (presetMsg != null) { say(presetMsg); return; }
                        if (!o.ok) { say(o.message); return; }
                        profileVersion = o.version;
                        recordedNative = now;
                        say(o.message + " " + consistency + (inputs.dspBypass ? " " + Audio308Texts.DSP_BYPASS_NOTE : "") + ".");
                        refreshActive();
                        paint();
                    }
                });
            }
        });
    }

    /**
     * "Confirmei no som": AUTOATESTO do usuário (um toque marca todos os controles com valor publicado de volta, ouvidos ou não); o selo
     * diz "você marcou como ouvido", não "efeito confirmado". Vale enquanto o valor não mudar.
     */
    private void confirmHeard() {
        readState();
        final Map<String, Integer> pick = new LinkedHashMap<>();
        for (Id id : new Id[] {Id.BASS, Id.TREBLE, Id.BALANCE, Id.FADER, Id.LOUDNESS}) {
            AudioCapability.Status st = session.get(id);
            Integer v = valueOf(id);
            String key = Audio308ViewModel.settingKey(id);
            if (st == AudioCapability.Status.PUBLISHED && v != null && key != null) pick.put(key, v);
        }
        if (pick.isEmpty()) { say("Nada ajustado e refletido agora para confirmar. Ajuste, ouça em volume controlado e então confirme."); return; }
        bg.execute(new Runnable() {
            @Override public void run() {
                final boolean ok = store.confirmEffect(pick, System.currentTimeMillis());
                final Map<String, Integer> all = store.confirmedValues();
                main.post(new Runnable() {
                    @Override public void run() {
                        effect = all;
                        say(ok ? Audio308Texts.HEARD_LABEL + ": " + pick.size() + " controle(s) com um só toque (autoatesto, não prova cada controle; vale enquanto o valor não mudar)." : "Não foi possível gravar a marcação.");
                        paint();
                    }
                });
            }
        });
    }

    // ================= DSP digital (DspSettings.save; gate AUDIO_DSP_CHANGE) =================

    private boolean dspAllowed(Id id) {
        if (undoing) { say("Desfazer em andamento: aguarde terminar para mexer no DSP."); return false; }
        Audio308ViewModel.Model m = freshModel();
        ControlView cv = m.control(id);
        if (!cv.enabled) { say(cv.label + ": " + (cv.reason == null ? Audio308ViewModel.UNAVAILABLE_HERE : cv.reason) + "."); paint(); return false; }
        return true;
    }

    private void bassBoostStep(int dir) {
        if (!dspAllowed(Id.BASS_BOOST)) return;
        DspConfig c = dsp.config();
        double db = Math.max(0, Math.min(DspConfig.BASS_MAX_DB, Math.round(c.bassBoostDb()) + dir));
        DspConfig.Builder b = c.toBuilder().setBassBoost(c.bassBoostDb() > 0 ? c.bassFreqHz() : Audio308Presets.SHELF_HZ, db);
        if (db > 0) b.setLimiter(true, DspConfig.CEILING_DEFAULT_DB).setAutoPreamp(true);   // sem clipping ao realçar graves
        String extra = "";
        if (db > 0 && c.hpfHz() <= 0) { b.setHighPass(Audio308Presets.HPF_HZ, 2); extra = " HPF 90 Hz ligado junto: sem subwoofer, não elevar 20-50 Hz."; }
        captureUndoDsp();
        dsp.save(b.build());
        readState();
        say("Bass Boost digital +" + Audio308ViewModel.fmt(db) + " dB (shelf do DSP; vale só no player e na mídia do Android Auto)."
                + (inputs.dspBypass || freshModel().bypass ? " " + Audio308Texts.DSP_BYPASS_NOTE : "") + extra);
        paint();
    }

    private void toggleHpf() {
        if (!dspAllowed(Id.HPF)) return;
        DspConfig c = dsp.config();
        captureUndoDsp();
        dsp.save(c.toBuilder().setHighPass(c.hpfHz() > 0 ? 0 : Audio308Presets.HPF_HZ, 2).build());
        readState();
        say("HPF " + (inputs.hpfHz > 0 ? "ligado" : "desligado") + " (DSP digital; não é a chave física do amplificador)."
                + (inputs.dspBypass || freshModel().bypass ? " " + Audio308Texts.DSP_BYPASS_NOTE : ""));
        paint();
    }

    private void toggleBypass() {
        if (!dspAllowed(Id.BASS_BOOST)) return;
        captureUndoDsp();
        dsp.save(AbModel.toggle(dsp.config()));
        readState();
        say(AbModel.buttonText(inputs.dspBypass) + ".");
        paint();
    }
}
