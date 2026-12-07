package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspDesign;
import br.os308.shell.MainActivity;
import br.os308.shell.audio.AaDspTelemetry;
import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.audio.DspSettings;
import br.os308.shell.audio.EqQueue;
import br.os308.shell.audio.EqScene;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.player.LocalPlayer;
import br.os308.shell.player.PlayerStateMachine;
import br.os308.shell.player.PlayerTelemetry;
import br.os308.shell.screens.audio.AaStats;
import br.os308.shell.screens.audio.AbModel;
import br.os308.shell.screens.audio.CurveCalc;
import br.os308.shell.screens.audio.GraphicPane;
import br.os308.shell.screens.audio.ParamPane;
import br.os308.shell.screens.audio.SourcePane;
import br.os308.shell.screens.audio.StudioMath;
import br.os308.shell.screens.audio.TuningPane;
import br.os308.shell.screens.audio.MeterModel;
import br.os308.shell.screens.audio.SourceStatus;
import br.os308.shell.screens.audio.StudioHost;
import br.os308.shell.widget.DspCurveView;
import br.os308.shell.widget.EqCurveView;
import br.os308.shell.widget.FaderView;
import br.os308.shell.widget.LevelMeterView;
import br.os308.shell.widget.SoundStageView;

/**
 * Audio Studio — interface do 308 OS Audio DSP (EQ gráfico de 10 bandas, paramétrico, pré-amp, bass boost, HPF/LPF,
 * limitador, presets, A/B, medidor de pico/clipping e "Fonte atual") mais a seção "Hardware (NWD/PT2313)" com os controles
 * do processador da central (agudos/médios/graves/balanço/fader/loudness; ADR-008, só com arm_ctrl_ic = 1).
 *
 * <p>O EQ do framework (android.media.audiofx.Equalizer) NÃO é mais aberto na sessão do player próprio: o DspChain já
 * processa essa faixa e um segundo EQ ficaria em cascata. Config gravada só ao soltar o controle (a rampa do DSP evita
 * estalos); durante o arraste só a curva e os rótulos mudam. Medidor e fontes atualizam a 4 Hz, só com a tela visível.
 */
public final class EqScreen extends Screen implements StudioHost {
    private static final String[] TABS = {"Gráfico", "Paramétrico", "Ajustes", "Fonte atual", "Hardware"};
    private static final int TAB_HW = 4;
    private static final long POLL_MS = 250;
    private static final long AA_STALE_MS = 1500;

    // ---- Audio Studio (DSP)
    private DspSettings dsp;
    private DspConfig working = DspConfig.defaults();
    private boolean previewing, refreshPending, shown;
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService bg = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "studio-bg"); t.setDaemon(true); return t; });
    private LinearLayout page;
    private FrameLayout screenRoot;
    private LinearLayout summaryPage;
    private SourcePane summarySources;
    private TextView summaryLine;
    private GraphicPane graphic;
    private ParamPane param;
    private TuningPane tuning;
    private SourcePane sources;
    private final View[] tabViews = new View[5];
    private final TextView[] tabBtns = new TextView[5];
    private LinearLayout meterBox;
    private String lastPeakText = "", lastSrcText = "";
    private int tab;
    private TextView abBtn, peakText, clipChip, srcLine, abLine;
    private LevelMeterView meterBar;
    private final MeterModel meter = new MeterModel();
    private int meterSrc = -1;
    private final double[] curveBuf = new double[DspCurveView.freqs().length];
    private DspConfig exactFor;
    private double exactTotal, exactAuto;
    private volatile AaStats lastAa;
    private volatile long lastAaAt;
    private volatile boolean aaBusy;
    private static final ExecutorService aaExec = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "studio-aa"); t.setDaemon(true); return t; });
    private int pollN;
    private NwdMediaDecode.Pick lastPick = NwdMediaDecode.Pick.NONE;
    private SourceStatus[] lastSources = new SourceStatus[0];

    // ---- Hardware (NWD)
    private LinearLayout nwdBox;
    private TextView nwdNote, nwdStatusView;
    private NwdMediaControl nwdControl;

    public EqScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Som"; }

    @Override
    protected View build() {
        dsp = DspSettings.get(host);
        working = dsp.config();
        screenRoot = new FrameLayout(ui.ctx());
        summaryPage = ui.col();
        summaryPage.addView(ui.title("Som"));
        summaryLine = ui.text("Verificando fonte de áudio…", 20, ui.p.text, true);
        summaryPage.addView(summaryLine, ui.margins(ui.matchW(), 0, 8, 0, 8));
        summaryPage.addView(ui.label("O estado do processamento só aparece como ativo quando o app confirma o caminho de áudio."), ui.margins(ui.matchW(), 0, 0, 0, 12));
        summarySources = new SourcePane(ui);
        summaryPage.addView(summarySources.view(), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout summaryActions = ui.row();
        summaryActions.addView(ui.button("Ajustes avançados de som", true, v -> showStudio(true)), Ui.weight(1));
        summaryActions.addView(ui.button("Som da central", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.margins(Ui.weight(1), 0, 0, 0, 0));
        summaryPage.addView(summaryActions, ui.margins(ui.matchW(), 0, 8, 0, 0));
        page = ui.col();
        LinearLayout studioNav = ui.row();
        studioNav.addView(ui.button("‹ Voltar ao som", false, v -> showStudio(false)), ui.margins(new LinearLayout.LayoutParams(ui.dp(176), ui.dp(56)), 0, 0, 10, 0));
        studioNav.addView(ui.text("Audio Studio · ajustes do 308 OS", 18, ui.p.textDim, true), Ui.weight(1));
        page.addView(studioNav, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)));

        // cabeçalho: abas + A/B + medidor
        LinearLayout header = ui.row();
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            TextView b = ui.button(TABS[i], i == 0, v -> selectTab(k));
            b.setTextSize(15);
            b.setMinHeight(ui.dp(48));
            b.setPadding(ui.dp(2), 0, ui.dp(2), 0);
            b.setSingleLine(true);
            tabBtns[i] = b;
            header.addView(b, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(48), 1f), 0, 0, 6, 0));
        }
        abBtn = ui.button(AbModel.buttonText(false), true, v -> commit(AbModel.toggle(working)));
        abBtn.setTextSize(15);
        abBtn.setMinHeight(ui.dp(48));
        abBtn.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        abBtn.setSingleLine(true);
        header.addView(abBtn, ui.margins(new LinearLayout.LayoutParams(ui.dp(176), ui.dp(48)), 4, 0, 10, 0));
        meterBox = ui.col();
        meterBox.setClickable(true);
        meterBox.setOnClickListener(v -> resetMeter());
        LinearLayout mt = ui.row();
        peakText = ui.text("Sem áudio no DSP", 14, ui.p.textDim, true);
        peakText.setSingleLine(true);
        mt.addView(peakText, Ui.weight(1));
        clipChip = ui.chip("CLIP", ui.p.accentText, ui.p.bad);
        clipChip.setVisibility(View.GONE);
        mt.addView(clipChip, ui.wrap());
        meterBox.addView(mt, ui.matchW());
        meterBar = new LevelMeterView(ui.ctx(), ui.p);
        meterBox.addView(meterBar, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(10)), 0, 6, 0, 0));
        header.addView(meterBox, new LinearLayout.LayoutParams(ui.dp(190), LinearLayout.LayoutParams.MATCH_PARENT));
        page.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)));

        // linha de estado: fonte atual (resumo) e aviso do A/B
        LinearLayout status = ui.row();
        srcLine = ui.text("", 14, ui.p.textDim, false);
        srcLine.setSingleLine(true);
        srcLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.addView(srcLine, Ui.weight(1));
        abLine = ui.text("", 14, ui.p.warn, false);
        abLine.setSingleLine(true);
        abLine.setGravity(Gravity.RIGHT);
        abLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.addView(abLine, Ui.weight(1.2f));
        page.addView(status, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(22)));
        statusRow = status;

        FrameLayout frame = new FrameLayout(ui.ctx());
        page.addView(frame, ui.margins(Ui.vweight(1), 0, 4, 0, 0));
        graphic = new GraphicPane(ui, this);
        param = new ParamPane(ui, this);
        tuning = new TuningPane(ui, this);
        sources = new SourcePane(ui);
        tabViews[0] = graphic.view();
        tabViews[1] = param.view();
        tabViews[2] = tuning.view();
        tabViews[3] = sources.view();
        tabViews[TAB_HW] = buildHardware();
        for (View v : tabViews) { v.setVisibility(View.GONE); frame.addView(v, Ui.fill()); }
        selectTab(0);
        bindAll();
        page.setVisibility(View.GONE);
        screenRoot.addView(summaryPage, Ui.fill());
        screenRoot.addView(page, Ui.fill());
        return screenRoot;
    }

    private void showStudio(boolean visible) {
        if (page == null || summaryPage == null) return;
        page.setVisibility(visible ? View.VISIBLE : View.GONE);
        summaryPage.setVisibility(visible ? View.GONE : View.VISIBLE);
    }

    private LinearLayout statusRow;

    private void selectTab(int k) {
        tab = k;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
            ui.setPrimary(tabBtns[i], i == k);
        }
        statusRow.setVisibility(k == TAB_HW ? View.GONE : View.VISIBLE);   // Hardware: mais altura para os faders da NWD
        if (k == 3 && lastSources.length > 0) sources.update(lastSources);
    }

    /** Aba Hardware: controles reais do processador da central (NWD); sem o EQ do framework (ele ficaria em cascata com o DSP). */
    private View buildHardware() {
        LinearLayout col = ui.col();
        col.addView(ui.text("Hardware (NWD/PT2313): controles do chip da central, independentes do DSP do 308 OS (só com arm_ctrl_ic = 1).",
                13, ui.p.textDim, false), ui.margins(ui.matchW(), 2, 0, 2, 4));
        FrameLayout panes = new FrameLayout(ui.ctx());
        col.addView(panes, Ui.vweight(1));
        nwdBox = ui.col();
        panes.addView(nwdBox, Ui.fill());
        LinearLayout amp = ui.card();
        amp.addView(ui.button("‹ Voltar ao som", true, v -> advanced(false)), ui.margins(ui.matchW(), 0, 0, 0, 8));
        amp.addView(ui.title("Processador de áudio NWD"));
        advBox = ui.col();
        amp.addView(advBox, ui.matchW());
        nwdStatusView = ui.text(AudioPolicy.nwdStatus(), 13, ui.p.textDim, false);
        amp.addView(nwdStatusView, ui.margins(ui.matchW(), 0, 12, 0, 12));
        amp.addView(ui.button("Abrir áudio NWD", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.matchW());
        if (Apps.installed(host, Apps.VIPER)) amp.addView(ui.button("ViPER4Android", false, v -> Apps.launch(host, Apps.VIPER)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(amp);
        sv.setVisibility(View.GONE);
        panes.addView(sv, Ui.fill());
        advPane = sv;
        return col;
    }

    // ---- Audio Studio: estado, curva, A/B

    @Override public DspConfig cfg() { return working; }

    @Override public void preview(DspConfig c) {
        working = c;
        previewing = true;
        if (!refreshPending) { refreshPending = true; page.postOnAnimation(refreshRun); }
    }

    @Override public void commit(DspConfig c) {
        working = c;
        previewing = false;
        if (c != dsp.config()) dsp.save(c);   // soltar sem mudar nada não regrava
        bindAll();
        computeExact(c);
    }

    private final Runnable refreshRun = new Runnable() {
        @Override public void run() { refreshPending = false; refreshCurves(); }
    };

    private final DspSettings.Listener dspListener = new DspSettings.Listener() {
        @Override public void onDspConfig(DspConfig cfg) {
            main.post(() -> {
                if (!shown || previewing) return;          // o próprio save() e mudanças durante o arraste não reconstroem os controles
                DspConfig latest = dsp.config();
                if (latest == working) return;
                working = latest;
                bindAll();
                computeExact(latest);
            });
        }
    };

    private void bindAll() {
        graphic.bind(working);
        param.bind(working);
        tuning.bind(working);
        abBtn.setText(AbModel.buttonText(working.bypass()));
        ui.setPrimary(abBtn, !working.bypass());
        refreshCurves();
    }

    private void refreshCurves() {
        CurveCalc.shape(working, DspCurveView.freqs(), curveBuf);
        boolean exact = exactFor == working;
        double total = exact ? exactTotal : AbModel.approxTotalGainDb(working, curveBuf);
        String gt = "ganho geral " + StudioMath.db(total);
        String dim = working.bypass() ? "DSP DESLIGADO (A): o app não processa esta faixa" : "";
        for (DspCurveView cv : new DspCurveView[] {graphic.curve(), param.curve()}) {
            cv.setCurve(curveBuf);
            cv.setGain(total, gt);
            cv.setDimmed(working.bypass(), dim);
        }
        tuning.setAutoDb(exact ? Double.valueOf(exactAuto) : Double.valueOf(total - working.preampDb()));
        abLine.setText(AbModel.levelNote(working.bypass(), total));
    }

    /** Projeta o filtro completo (pré-amp automática exata) fora da main e atualiza os textos. */
    private void computeExact(final DspConfig c) {
        bg.execute(() -> {
            try {
                DspDesign d = DspDesign.of(c, 48000);
                final double t = d.totalGainDb(), a = d.autoPreampDb();
                main.post(() -> {
                    if (!shown || working != c) return;
                    exactFor = c; exactTotal = t; exactAuto = a;
                    refreshCurves();
                });
            } catch (RuntimeException ignored) { /* mantém a estimativa */ }
        });
    }

    // ---- medidor e "Fonte atual" (4 Hz, só com a tela visível)

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            pollOnce();
            main.postDelayed(this, POLL_MS);
        }
    };

    private void resetMeter() {
        meter.rebase();
        final AaDspTelemetry.Provider p = AaDspTelemetry.get();
        if (p != null) aaExec.execute(() -> { try { p.resetDspStats(); } catch (RuntimeException ignored) { } });
    }

    private void requestAa() {
        final AaDspTelemetry.Provider p = AaDspTelemetry.get();
        if (p == null) { lastAa = null; return; }
        if (aaBusy) return;
        aaBusy = true;
        aaExec.execute(() -> {
            try {
                lastAa = AaStats.parse(p.dspStatsJson());
                lastAaAt = SystemClock.elapsedRealtime();
            } catch (RuntimeException e) {
                lastAa = null;
            } finally {
                aaBusy = false;
            }
        });
    }

    private void pollOnce() {
        long now = SystemClock.elapsedRealtime();
        LocalPlayer lp = LocalPlayer.get(host);
        PlayerTelemetry t = lp.telemetry();
        MediaHub hub = MediaHub.get(host);
        if ((pollN++ & 3) == 0) {
            try { lastPick = hub.current().pick; } catch (RuntimeException e) { lastPick = NwdMediaDecode.Pick.NONE; }
        }
        requestAa();
        AaStats aa = now - lastAaAt <= AA_STALE_MS ? lastAa : null;
        boolean playing = lp.isPlaying();
        boolean dspPath = lp.dspActive();
        SourceStatus[] all = {
            SourceStatus.player(dspPath, t.engine == PlayerStateMachine.Engine.FALLBACK, lp.dspNote(), playing, working.bypass()),
            SourceStatus.androidAuto(aa),
            SourceStatus.bluetooth(lastPick == NwdMediaDecode.Pick.BLUETOOTH),
            SourceStatus.radio(hub.radioIsSource())
        };
        lastSources = all;
        String sum = SourceStatus.summary(all);
        if (!sum.equals(lastSrcText)) { lastSrcText = sum; srcLine.setText(sum); }
        if (summaryLine != null) summaryLine.setText(sum);
        if (summarySources != null) summarySources.update(all);
        if (tab == 3) sources.update(all);

        // medidor: só mede o que realmente passa pelo DSP
        String prefix;
        int src;
        if (playing && dspPath && t.dspActive) {
            src = 0;
            prefix = "Pico da faixa: ";
            if (meterSrc != 0) meter.clear();
            meter.update(t.peak, t.clipCount, now);
        } else if (aa != null && aa.processedRecently(SourceStatus.RECENT_MS)) {   // fluxo alocado não prova PCM
            src = 1;
            prefix = "Pico (AA): ";
            if (meterSrc != 1) meter.clear();
            meter.update(aa.peak, aa.clip, now);
        } else {
            src = -1;
            prefix = "";
            meter.clear();
        }
        meterSrc = src;
        String pt = src < 0 ? "Sem áudio no DSP" : prefix + meter.value();
        if (!pt.equals(lastPeakText)) { lastPeakText = pt; peakText.setText(pt); }
        boolean clip = meter.clipping(now);
        meterBar.set(meter.fraction(), clip);
        clipChip.setVisibility(clip ? View.VISIBLE : View.GONE);
    }

    // ---- Hardware (NWD): inalterado em comportamento; sem o EQ do framework

    private void advanced(boolean on) {
        advPane.setVisibility(on ? View.VISIBLE : View.GONE);
        nwdBox.setVisibility(on ? View.GONE : View.VISIBLE);
        Motion.enter(on ? advPane : nwdBox, 0, 0);
    }

    // ---- Processador de áudio NWD (ADR-008): só com arm_ctrl_ic == 1; cada ajuste passa pelo NwdMediaGuard

    private static final String[] CH_NAMES = {"Bass Boost", "Graves", "Médios", "Agudos"};
    private static final long SEND_GAP_MS = 180;
    private final FaderView[] faders = new FaderView[4];
    private final TextView[] faderText = new TextView[4];
    private final int[] faderMax = new int[4];
    private EqCurveView curve;
    private TextView loudBtn;
    private TextView presetLabel;
    private int[] presetVal;
    private TextView refInfo;
    private boolean loud;
    private LinearLayout advBox;
    private View advPane;
    private final EqQueue queue = new EqQueue();
    private final Handler sender = new Handler(Looper.getMainLooper());
    private boolean sending;

    private final Runnable sendNext = new Runnable() {
        @Override public void run() {
            int[] c = queue.poll();
            sending = c != null;
            if (c == null) return;
            nwdControl.eqSet(c[0], c[1]);
            sender.postDelayed(this, SEND_GAP_MS);
        }
    };

    /** Um ajuste por vez: o guarda recusa rajadas. */
    private void send(int type, int value) {
        queue.put(type, value);
        if (!sending) { sending = true; sender.post(sendNext); }
    }

    private void stopSending() {
        queue.clear();
        sender.removeCallbacks(sendNext);
        sending = false;
    }

    private final NwdMediaControl.Listener nwdListener = new NwdMediaControl.Listener() {
        @Override public void onOutcome(NwdMediaOutcome o) {
            if (o != null && o.isWarn()) { stopSending(); buildNwd(); return; }   // recusado/falhou: relê o Settings e reposiciona os controles (e reexibe o motivo)
            if (o != null && o == nwdControl.last()) showOutcome(o);              // resultado velho não reescreve a nota
            if (refInfo != null) refInfo.setText(referenceText());
            // preset nativo: a NWD recarrega agudos/médios/graves; depois da leitura de volta a tela mostra o PUBLICADO, não o local
            if (o != null && o.eqType() == 5 && o.isResolved()) syncFromPublished();
        }
    };

    private void showOutcome(NwdMediaOutcome o) {
        if (nwdNote == null || o == null) return;
        long now = SystemClock.elapsedRealtime();
        nwdNote.setText(o.message(now));
        nwdNote.setTextColor(o.isWarn() ? ui.p.warn : ui.p.textDim);
        if (o.waiting(now)) {   // reescreve quando a espera acabar ("sem confirmação")
            nwdNote.postDelayed(() -> { if (nwdNote != null && nwdControl.last() == o) showOutcome(o); }, NwdMediaOutcome.WAIT_MS + 100);
        }
    }

    private int settingValue(NwdEqBaseline cur, int type) {
        Integer v;
        switch (type) {
            case 0: v = cur.treble; break;
            case 1: v = cur.tenor; break;
            case 2: v = cur.bass; break;
            case 5: v = cur.eq; break;
            case 7: v = cur.heavy; break;
            case 12: v = cur.fader; break;
            case 13: v = cur.balance; break;
            default: v = cur.loudness; break;
        }
        return v == null ? 0 : v.intValue();
    }

    private void buildNwd() {
        stopSending();
        nwdBox.removeAllViews();
        advBox.removeAllViews();
        nwdControl = MediaHub.get(host).control();
        NwdMediaGuard.Snapshot snap = nwdControl.readSnapshot();
        String block = NwdMediaGuard.eqBlockReason(snap);
        nwdStatusView.setText(block == null ? AudioPolicy.nwdStatusActive() : AudioPolicy.nwdStatus());
        if (block != null) {
            nwdNote = null;
            for (String c : AudioPolicy.NWD_CONTROLS) {
                LinearLayout r = ui.row();
                r.addView(ui.body(c), Ui.weight(1));
                r.addView(ui.text("INDISPONÍVEL", 15, ui.p.warn, true));
                nwdBox.addView(r, ui.margins(ui.matchW(), 12, 8, 12, 0));
            }
            nwdBox.addView(ui.text("Motivo: " + block + ". Nada é enviado.", 14, ui.p.warn, false), ui.margins(ui.matchW(), 12, 10, 12, 0));
            nwdBox.addView(ui.button("Avançado", false, v -> advanced(true)), ui.margins(ui.matchW(), 12, 12, 12, 0));
            return;
        }
        NwdEqBaseline cur = nwdControl.readBaseline();
        LinearLayout line = ui.row();
        line.setGravity(Gravity.NO_GRAVITY);

        // esquerda: curva + mesa de quatro faders
        LinearLayout desk = ui.card();
        curve = new EqCurveView(ui.ctx(), ui.p);
        desk.addView(curve, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(44)));
        LinearLayout strip = ui.row();
        strip.setGravity(Gravity.NO_GRAVITY);
        for (int i = 0; i < 4; i++) {
            final int ch = i;
            int max = NwdMediaGuard.eqMax(EqScene.TYPES[i], snap);
            faderMax[i] = max;
            faders[i] = null;
            LinearLayout col = ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            faderText[i] = ui.text("—", 20, ui.p.text, true);
            faderText[i].setGravity(Gravity.CENTER);
            col.addView(faderText[i]);
            if (max < 0) {
                col.addView(ui.text("faixa não lida", 13, ui.p.warn, false), Ui.vweight(1));
            } else {
                FaderView fv = new FaderView(ui.ctx(), ui.p, max, settingValue(cur, EqScene.TYPES[i]), i != 0);
                fv.setListener(new FaderView.Listener() {
                    @Override public void onMove(int v) { paintDesk(); }
                    @Override public void onRelease(int v) { paintDesk(); send(EqScene.TYPES[ch], v); }
                });
                faders[i] = fv;
                col.addView(fv, Ui.vweight(1));
            }
            TextView nm = ui.text(CH_NAMES[i], 15, i == 0 ? ui.p.accent : ui.p.textDim, true);
            nm.setGravity(Gravity.CENTER);
            col.addView(nm);
            strip.addView(col, Ui.weight(1));
        }
        desk.addView(strip, ui.margins(Ui.vweight(1), 0, 6, 0, 0));
        line.addView(desk, ui.margins(Ui.weight(1.45f), 0, 0, 10, 0));

        // direita: palco, loudness, cenas
        LinearLayout side = ui.col();
        LinearLayout stageCard = ui.card();
        stageCard.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        int bf = NwdMediaGuard.eqMax(13, snap);
        LinearLayout sh = ui.row();
        sh.addView(ui.label("Posição do som"), Ui.weight(1));
        stageCard.addView(sh, ui.matchW());
        if (bf < 0) stageCard.addView(ui.text("faixa não lida (mcu_max_*)", 13, ui.p.warn, false));
        else {
            SoundStageView st = new SoundStageView(ui.ctx(), ui.p, bf, settingValue(cur, 13), settingValue(cur, 12),
                    host.prefs().getBool("eq_flip_x", false), host.prefs().getBool("eq_flip_y", false));
            st.setListener((ba, fa) -> { send(13, ba); send(12, fa); });
            stageCard.addView(st, Ui.vweight(1));
            TextView ctr = ui.button("Centro", false, v -> { st.setValues(EqScene.center(bf), EqScene.center(bf)); send(13, EqScene.center(bf)); send(12, EqScene.center(bf)); });
            ctr.setTextSize(15);
            sh.addView(ctr, new LinearLayout.LayoutParams(ui.dp(110), ui.dp(64)));
        }
        side.addView(stageCard, Ui.vweight(1));
        loud = settingValue(cur, 17) == 1;
        loudBtn = ui.button("", loud, v -> { loud = !loud; paintDesk(); send(17, loud ? 1 : 0); });
        side.addView(loudBtn, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)), 0, 8, 0, 0));
        line.addView(side, Ui.weight(1));
        nwdBox.addView(line, Ui.vweight(1));

        LinearLayout scenes = ui.row();
        for (int i = 0; i < EqScene.NAMES.length; i++) {
            final int sc = i;
            TextView b = ui.button(EqScene.NAMES[i], false, v -> applyScene(sc));
            b.setTextSize(16);
            b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            scenes.addView(b, ui.margins(Ui.weight(1), i == 0 ? 0 : 8, 0, 0, 0));
        }
        TextView more = ui.button("Avançado", true, v -> advanced(true));
        more.setTextSize(16);
        more.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        scenes.addView(more, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        nwdBox.addView(scenes, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)), 0, 8, 0, 0));
        nwdNote = ui.text("", 13, ui.p.textDim, false);
        nwdNote.setSingleLine(true);
        nwdBox.addView(nwdNote, ui.margins(ui.matchW(), 4, 4, 0, 0));
        paintDesk();

        // avançado: presets da NWD (nomes não verificados), sentido do palco e restauração
        LinearLayout pr = ui.row();
        pr.setGravity(Gravity.CENTER_VERTICAL);
        final int[] preset = {settingValue(cur, 5)};
        final TextView pl = ui.body(presetText(cur.eq));
        presetLabel = pl;
        presetVal = preset;
        pr.addView(ui.button("‹", false, v -> sendPreset(pl, preset, -1)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 0, 0, 8, 0));
        pr.addView(pl, Ui.weight(1));
        pr.addView(ui.button("›", false, v -> sendPreset(pl, preset, +1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        advBox.addView(pr, ui.margins(ui.matchW(), 0, 6, 0, 4));
        advBox.addView(ui.text("Presets 1-5 recarregam agudos/médios/graves; depois da leitura de volta os controles passam a mostrar o valor publicado pela NWD (isso não mede o som).", 12, ui.p.textDim, false), ui.matchW());
        advBox.addView(ui.text("O sentido da posição do som não foi conferido no carro. Se sair trocado, inverta:", 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 8, 0, 4));
        LinearLayout fl = ui.row();
        fl.addView(flip("Inverter lados", "eq_flip_x"), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        fl.addView(flip("Inverter frente", "eq_flip_y"), Ui.weight(1));
        advBox.addView(fl, ui.matchW());
        advBox.addView(ui.button("Restaurar como estava", false, v -> { stopSending(); nwdControl.eqRestore(); }), ui.margins(ui.matchW(), 0, 8, 0, 0));
        refInfo = ui.text(referenceText(), 12, ui.p.textDim, false);
        advBox.addView(refInfo, ui.margins(ui.matchW(), 4, 0, 0, 0));
        showOutcome(nwdControl.last());
    }

    private TextView flip(String label, String key) {
        TextView b = ui.button(label, host.prefs().getBool(key, false), null);
        b.setTextSize(15);
        b.setOnClickListener(v -> { host.prefs().putBool(key, !host.prefs().getBool(key, false)); buildNwd(); });
        return b;
    }

    private void paintDesk() {
        float[] lv = new float[4];
        for (int i = 0; i < 4; i++) {
            if (faders[i] == null) continue;
            int v = faders[i].value(), max = faderMax[i];
            // Bass Boost: 0..max; os demais em torno do centro
            faderText[i].setText(i == 0 ? String.valueOf(v) : EqScene.offset(v, max));
            lv[i] = i == 0 ? v / (float) max * 0.7f : (v - EqScene.center(max)) / Math.max(1f, max / 2f);
        }
        curve.setLevels(lv[0], lv[1], lv[2], lv[3]);
        loudBtn.setText("Loudness: " + (loud ? "ligado" : "desligado"));
        ui.setPrimary(loudBtn, loud);
    }

    private void applyScene(int sc) {
        for (int i = 0; i < 4; i++) {
            if (faders[i] == null) continue;
            int v = EqScene.raw(sc, i, faderMax[i]);
            faders[i].setValue(v);
            send(EqScene.TYPES[i], v);
        }
        loud = EqScene.raw(sc, 4, 1) == 1;
        send(17, loud ? 1 : 0);
        paintDesk();
    }

    private void sendPreset(TextView label, int[] preset, int delta) {
        preset[0] = (preset[0] + delta + 6) % 6;
        label.setText("Preset da central: " + preset[0] + " (solicitado)");   // só vira "publicado" depois da leitura de volta
        send(5, preset[0]);
    }

    /** Texto do preset conforme o Settings: valor publicado, ou indisponível se a NWD não publica a chave. */
    private static String presetText(Integer published) {
        return published == null ? "Preset da central: indisponível (a NWD não publica mcu_eq)" : "Preset da central: " + published + " (publicado pela NWD)";
    }

    private String referenceText() {
        if (nwdControl == null || !nwdControl.hasEqBaseline()) return "Sem referência salva: ela é gravada antes do primeiro ajuste.";
        String when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                .format(new java.util.Date(nwdControl.eqReferenceSavedAt()));
        return "Referência salva em " + when + (nwdControl.eqReferencePersisted() ? "" : " (só em memória: não foi possível gravar)")
                + ". Nada é restaurado sozinho.";
    }

    /**
     * Relê o EQ publicado pela NWD e reposiciona os controles SEM enviar nada (usado depois de um preset nativo, que recarrega
     * agudos/médios/graves). Se há ajustes na fila, não mexe: o usuário está operando.
     */
    private void syncFromPublished() {
        if (sending || nwdControl == null || presetLabel == null) return;
        NwdEqBaseline cur = nwdControl.readBaseline();
        for (int i = 0; i < 4; i++) {
            if (faders[i] != null) faders[i].setValue(settingValue(cur, EqScene.TYPES[i]));
        }
        loud = settingValue(cur, 17) == 1;
        if (presetVal != null) presetVal[0] = settingValue(cur, 5);
        presetLabel.setText(presetText(cur.eq));
        if (loudBtn != null && curve != null) paintDesk();
    }


    @Override public void onShow() {
        shown = true;
        previewing = false;
        LocalPlayer.get(host);   // cria/adota a sessão de áudio real do player antes de qualquer consulta de estado
        working = dsp.config();
        exactFor = null;
        dsp.addListener(dspListener);
        bindAll();
        computeExact(working);
        selectTab(tab);
        buildNwd();
        nwdControl.addListener(nwdListener);
        main.removeCallbacks(poll);
        main.post(poll);
    }

    @Override public void onHide() {
        shown = false;
        main.removeCallbacks(poll);
        dsp.removeListener(dspListener);
        stopSending();
        if (nwdControl != null) nwdControl.removeListener(nwdListener);
    }
}
