package br.os308.shell.screens;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.os308.audiodsp.DspConfig;
import br.os308.audiodsp.DspDesign;
import br.os308.shell.MainActivity;
import br.os308.shell.audio.AaDspTelemetry;
import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.audio.DspSettings;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NativeAudioBootCoordinator;
import br.os308.shell.media.NativeAudioStateRepository;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.media.NwdReferenceProfile;
import br.os308.shell.player.LocalPlayer;
import br.os308.shell.player.PlayerStateMachine;
import br.os308.shell.player.PlayerTelemetry;
import br.os308.shell.screens.audio.AaStats;
import br.os308.shell.screens.audio.Audio308Pane;
import br.os308.shell.screens.audio.Audio308Texts;
import br.os308.shell.screens.audio.BootSignatureGuard;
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
import br.os308.shell.widget.LevelMeterView;

/**
 * 308 Audio (página principal: {@link Audio308Pane}, honesta por fonte) + "Proteção e recuperação" (Meu som / restauração ao ligar /
 * ferramentas de recuperação) + Audio Studio (DSP).
 *
 * <p>Audio Studio — interface do 308 OS Audio DSP (EQ gráfico de 10 bandas, paramétrico, pré-amp, bass boost, HPF/LPF,
 * limitador, presets, A/B, medidor de pico/clipping e "Fonte atual") mais a seção "Hardware (NWD/PT2313)" com os controles
 * do processador da central (agudos/médios/graves/balanço/fader/loudness; ADR-008, só com arm_ctrl_ic = 1).
 *
 * <p>O EQ do framework (android.media.audiofx.Equalizer) NÃO é mais aberto na sessão do player próprio: o DspChain já
 * processa essa faixa e um segundo EQ ficaria em cascata. Config gravada só ao soltar o controle (a rampa do DSP evita
 * estalos); durante o arraste só a curva e os rótulos mudam. Medidor e fontes atualizam a 4 Hz, só com a tela visível.
 */
public final class EqScreen extends Screen implements StudioHost {
    private static final String[] TABS = {"Gráfico", "Paramétrico", "Ajustes", "Fonte atual"};
    private static final int PAGE_AUDIO = 0, PAGE_TOOLS = 1, PAGE_STUDIO = 2;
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
    private LinearLayout summaryPage;     // página "Proteção e recuperação"
    private View audioPage;
    private Audio308Pane pane;
    private TextView summaryLine, toolsMsg, presetLabel;
    // Resumo (Som da central / perfil de referência / DSP avançado)
    private NwdReferenceProfile profile;
    private final TextView[] sumBadge = new TextView[4], sumText = new TextView[4];
    private final String[] sumKey = new String[4];
    private GraphicPane graphic;
    private ParamPane param;
    private TuningPane tuning;
    private SourcePane sources;
    private final View[] tabViews = new View[4];
    private final TextView[] tabBtns = new TextView[4];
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

    // ---- NWD
    private NwdMediaControl nwdControl;

    // ---- Meu som — Peugeot 308 (áudio nativo real, Cockpit V3 §5): ler / capturar / aplicar / restaurar, 4 níveis por controle
    private NativeAudioStateRepository nativeAudio;
    private TextView mineHead, mineNote, mineBands, mineMsg;
    private final TextView[] mineRow = new TextView[NativeAudioStateRepository.Control.values().length];
    private TextView mineCapture, mineApply, mineRestore, mineConfirm;
    // vc48: restauração ao ligar (opt-in)
    private TextView mineAttest, mineHeard, mineRevalidate, mineAuto, mineRevoke, mineBootLine;
    private volatile AutoView autoView;
    private static final String AUTO_HELP = "A central pode redefinir ajustes no boot; o 308OS espera a NWD estabilizar e só reaplica o perfil confirmado.";
    private static final String NOTE_OFF = AudioPolicy.KEEP_CURRENT + ": nada é aplicado sozinho (nem ao ligar). Publicado pela NWD não prova que o som mudou: "
            + "o efeito só conta quando você ouvir e confirmar.";
    private static final String NOTE_ON = "Restauração ao ligar LIGADA por você: ao ligar, só o perfil que você confirmou é reaplicado, depois de a central estabilizar "
            + "(sem ré nem chamada, uma vez por inicialização). Publicado pela NWD não prova que o som mudou.";
    private boolean mineBusy, applyArmed;
    private final Runnable disarmApply = new Runnable() {
        @Override public void run() { applyArmed = false; paintMineButtons(null); }
    };
    private volatile NativeAudioStateRepository.State mineState;

    public EqScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "308 Audio"; }

    @Override
    protected View build() {
        dsp = DspSettings.get(host);
        working = dsp.config();
        screenRoot = new FrameLayout(ui.ctx());
        pane = new Audio308Pane(host, ui, new Audio308Pane.Nav() {
            @Override public void openStudio() { showPage(PAGE_STUDIO); }
            @Override public void openTools() { showPage(PAGE_TOOLS); }
        });
        audioPage = pane.build();
        summaryPage = buildTools();
        page = ui.col();
        LinearLayout studioNav = ui.row();
        studioNav.addView(ui.button("‹ Voltar ao 308 Audio", false, v -> showPage(PAGE_AUDIO)), ui.margins(new LinearLayout.LayoutParams(ui.dp(220), ui.dp(56)), 0, 0, 10, 0));
        studioNav.addView(ui.text("Estúdio DSP · 10 bandas, paramétrico, HPF/LPF e limitador", 18, ui.p.textDim, true), Ui.weight(1));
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
        for (View v : tabViews) { v.setVisibility(View.GONE); frame.addView(v, Ui.fill()); }
        selectTab(0);
        bindAll();
        page.setVisibility(View.GONE);
        summaryPage.setVisibility(View.GONE);
        screenRoot.addView(audioPage, Ui.fill());
        screenRoot.addView(summaryPage, Ui.fill());
        screenRoot.addView(page, Ui.fill());
        return screenRoot;
    }

    // ---- Proteção e recuperação (página secundária; rolagem permitida aqui): Meu som / restauração ao ligar / referência / recuperação

    private LinearLayout buildTools() {
        InputStream in = null;
        try { in = host.getAssets().open(NwdReferenceProfile.ASSET); } catch (IOException | RuntimeException ignored) { }
        profile = NwdReferenceProfile.load(in);   // null = ausente/inválido: a seção avisa, nada quebra

        LinearLayout pg = ui.col();
        LinearLayout bar = ui.row();
        bar.addView(ui.button("‹ Voltar ao 308 Audio", false, v -> showPage(PAGE_AUDIO)), ui.margins(new LinearLayout.LayoutParams(ui.dp(220), ui.dp(56)), 0, 0, 10, 0));
        bar.addView(ui.title(Audio308Texts.PROTECTION), Ui.weight(1));
        pg.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)));

        // esquerda: Meu som + restauração ao ligar + referência; direita: ferramentas de recuperação + DSP por fonte
        LinearLayout lower = ui.row();
        lower.setGravity(Gravity.NO_GRAVITY);
        ScrollView refScroll = new ScrollView(ui.ctx());
        LinearLayout leftCol = ui.col();
        leftCol.addView(buildMineCard(), ui.margins(ui.matchW(), 0, 0, 0, 8));
        leftCol.addView(buildReferenceCard());
        refScroll.addView(leftCol);
        lower.addView(refScroll, ui.margins(Ui.weight(1.15f), 0, 0, 10, 0));
        ScrollView rightScroll = new ScrollView(ui.ctx());
        LinearLayout rightCol = ui.col();
        rightCol.addView(buildRecoveryTools(), ui.margins(ui.matchW(), 0, 0, 0, 8));
        rightCol.addView(buildDspCard());
        rightScroll.addView(rightCol);
        lower.addView(rightScroll, Ui.weight(1f));
        pg.addView(lower, Ui.vweight(1));
        return pg;
    }

    // ---- recovery-tools-begin
    /** Ferramentas de recuperação (diagnóstico avançado): ÚNICO lugar com botões para o app de áudio da NWD, que continua instalado como reserva. */
    private LinearLayout buildRecoveryTools() {
        LinearLayout c = ui.card();
        c.addView(ui.text(Audio308Texts.RECOVERY_TITLE, 19, ui.p.text, true), ui.matchW());
        c.addView(ui.text(Audio308Texts.RECOVERY_NOTE, 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 2, 0, 8));
        TextView sound = ui.button(Audio308Texts.NWD_SOUND_BUTTON, false, v -> launchNwdAudio());
        TextView open = ui.button(Audio308Texts.NWD_OPEN_BUTTON, false, v -> launchNwdAudio());
        for (TextView b : new TextView[] {sound, open}) { b.setMinHeight(ui.dp(48)); b.setTextSize(15); }
        c.addView(sound, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)));
        c.addView(open, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)), 0, 6, 0, 0));
        if (Apps.installed(host, Apps.VIPER)) c.addView(ui.button("ViPER4Android", false, v -> Apps.launch(host, Apps.VIPER)), ui.margins(ui.matchW(), 0, 6, 0, 0));
        toolsMsg = ui.text("", 13, ui.p.warn, false);
        c.addView(toolsMsg, ui.margins(ui.matchW(), 0, 4, 0, 0));
        addRecoveryControls(c);
        return c;
    }

    private void launchNwdAudio() {
        if (!Apps.launch(host, Apps.NWD_AUDIO)) toolsMsg.setText(Audio308Texts.NWD_MISSING);
        else toolsMsg.setText("");
    }
    // ---- recovery-tools-end

    /** Preset da central (1-5, avançado), sentido do palco e "Restaurar como estava" (tudo pelos mesmos caminhos e travas). */
    private void addRecoveryControls(LinearLayout c) {
        c.addView(ui.text("Preset da central (avançado)", 15, ui.p.text, true), ui.margins(ui.matchW(), 0, 12, 0, 4));
        LinearLayout pr = ui.row();
        presetLabel = ui.text("Preset da central: lendo…", 14, ui.p.text, false);
        pr.addView(ui.button("‹", false, v -> stepCentralPreset(-1)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(56)), 0, 0, 8, 0));
        pr.addView(presetLabel, Ui.weight(1));
        pr.addView(ui.button("›", false, v -> stepCentralPreset(+1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(56)));
        c.addView(pr, ui.matchW());
        c.addView(ui.text("Presets 1-5 recarregam agudos/médios/graves; depois da leitura de volta mostra-se o valor publicado pela NWD (não mede o som). "
                + "Preset 1 com loudness desligado é a assinatura do reset da central: não é salvo como perfil.", 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 4, 0, 0));
        c.addView(ui.text("O sentido da posição do som não foi conferido no carro. Se sair trocado, inverta:", 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 8, 0, 4));
        LinearLayout fl = ui.row();
        fl.addView(flip("Inverter lados", "eq_flip_x"), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        fl.addView(flip("Inverter frente", "eq_flip_y"), Ui.weight(1));
        c.addView(fl, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)));
        c.addView(ui.button("Restaurar como estava", false, v -> { if (nwdControl != null) nwdControl.eqRestore(); }), ui.margins(ui.matchW(), 0, 8, 0, 0));
        refInfo = ui.text(referenceText(), 13, ui.p.textDim, false);
        c.addView(refInfo, ui.margins(ui.matchW(), 4, 0, 0, 0));
    }

    private int centralPreset = -1;

    private void stepCentralPreset(int delta) {
        int base = centralPreset < 0 ? 0 : centralPreset;
        int next = (base + delta + 6) % 6;
        if (pane != null && pane.sendRaw(5, next)) {
            centralPreset = next;
            presetLabel.setText("Preset da central: " + next + " (solicitado)");   // só vira "publicado" depois da leitura de volta
        }
    }

    private TextView refInfo;

    private TextView flip(String label, String key) {
        TextView b = ui.button(label, host.prefs().getBool(key, false), null);
        b.setTextSize(15);
        b.setOnClickListener(v -> {
            host.prefs().putBool(key, !host.prefs().getBool(key, false));
            ui.setPrimary(b, host.prefs().getBool(key, false));
            pane.rebuildStage();
        });
        return b;
    }

    // ---- Meu som — Peugeot 308

    private NativeAudioStateRepository repo() {
        if (nativeAudio == null) nativeAudio = MediaHub.get(host).control().nativeAudio();
        return nativeAudio;
    }

    private LinearLayout buildMineCard() {
        LinearLayout c = ui.card();
        c.addView(ui.text(NativeAudioStateRepository.PROFILE_NAME, 19, ui.p.text, true), ui.matchW());
        mineHead = ui.text("Lendo o som da central…", 13, ui.p.textDim, false);
        c.addView(mineHead, ui.margins(ui.matchW(), 0, 2, 0, 0));
        mineNote = ui.text(NOTE_OFF, 13, ui.p.warn, false);
        c.addView(mineNote, ui.margins(ui.matchW(), 0, 3, 0, 6));
        NativeAudioStateRepository.Control[] ctl = NativeAudioStateRepository.Control.values();
        for (int i = 0; i < ctl.length; i++) {
            mineRow[i] = ui.text("", 13, ui.p.text, false);
            mineRow[i].setMaxLines(2);
            mineRow[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(mineRow[i], ui.margins(ui.matchW(), 0, 1, 0, 0));
        }
        mineBands = ui.text("", 13, ui.p.textDim, false);
        c.addView(mineBands, ui.margins(ui.matchW(), 0, 6, 0, 4));
        mineMsg = ui.text("", 13, ui.p.text, false);
        c.addView(mineMsg, ui.margins(ui.matchW(), 0, 2, 0, 6));
        LinearLayout r1 = ui.row();
        mineCapture = ui.button("Capturar o som atual", false, v -> onMineCapture());
        mineApply = ui.button("Aplicar meu som", true, v -> onMineApply());
        r1.addView(mineCapture, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 0, 8, 0));
        r1.addView(mineApply, new LinearLayout.LayoutParams(0, ui.dp(52), 1f));
        c.addView(r1, ui.matchW());
        LinearLayout r2 = ui.row();
        mineRestore = ui.button("Restaurar som anterior", false, v -> onMineRestore());
        mineConfirm = ui.button("Confirmei no som", false, v -> onMineConfirm());
        r2.addView(mineRestore, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 8, 8, 0));
        r2.addView(mineConfirm, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 8, 0, 0));
        c.addView(r2, ui.matchW());
        // vc48: restaurar o som ao ligar (opt-in). Nada aqui envia à central: confirmar e revalidar só leem.
        mineAttest = ui.text("", 13, ui.p.textDim, false);
        c.addView(mineAttest, ui.margins(ui.matchW(), 0, 12, 0, 4));
        mineHeard = ui.button("Ouvi e confirmei este perfil", false, v -> onMineHeard());
        c.addView(mineHeard, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)), 0, 0, 0, 0));
        mineAuto = ui.button("Restaurar meu som ao ligar: DESLIGADO", false, v -> onMineAutoToggle());
        c.addView(mineAuto, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(52)), 0, 8, 0, 0));
        LinearLayout r4 = ui.row();
        mineRevalidate = ui.button("Revalidar agora", false, v -> onMineRevalidate());
        mineRevoke = ui.button("Revogar confirmação", false, v -> onMineRevoke());
        r4.addView(mineRevalidate, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 8, 8, 0));
        r4.addView(mineRevoke, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(52), 1f), 0, 8, 0, 0));
        c.addView(r4, ui.matchW());
        mineBootLine = ui.text("Última inicialização: —", 13, ui.p.text, false);
        c.addView(mineBootLine, ui.margins(ui.matchW(), 0, 8, 0, 0));
        c.addView(ui.text(AUTO_HELP, 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 2, 0, 0));
        for (TextView b : new TextView[] {mineCapture, mineApply, mineRestore, mineConfirm, mineHeard, mineRevalidate, mineAuto, mineRevoke}) {
            b.setTextSize(15);
            b.setSingleLine(true);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        }
        return c;
    }

    private static String yn(Boolean b) { return b == null ? "—" : b ? "sim" : "não"; }

    private String mineRowText(NativeAudioStateRepository.ControlStatus s) {
        StringBuilder b = new StringBuilder(s.control.label).append(": ").append(s.current == null ? "—" : String.valueOf(s.current));
        if (!s.supported) return b.append("  · sem suporte: ").append(s.supportNote).toString();
        NativeAudioStateRepository.Op op = s.op;
        b.append("  · perfil ").append(s.profileValue == null ? "—" : String.valueOf(s.profileValue));
        b.append(" · solicitado ").append(op == null || op.requested == null ? "—" : String.valueOf(op.requested));
        b.append(" · aceito ").append(op == null ? "—" : yn(op.accepted));
        b.append(" · publicado ").append(op == null ? "—" : op.published == null ? "—" : op.published ? "sim" : "não" + (op.publishedValue == null ? "" : " (" + op.publishedValue + ")"));
        b.append(" · efeito ").append(s.effectConfirmed ? "confirmado por você" : "não confirmado");
        if (op != null && op.result() != NativeAudioStateRepository.Result.NONE && !op.detail.isEmpty()) b.append("  [").append(op.detail).append(']');
        else if (!s.supportNote.isEmpty()) b.append("  [").append(s.supportNote).append(']');
        return b.toString();
    }

    private void paintMine(NativeAudioStateRepository.State st) {
        if (mineHead == null || st == null) return;
        mineState = st;
        String when = java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date(st.readAtMs));
        Ui.setTextIfChanged(mineHead, "Fonte atual: " + st.sourceLabel + " · lido às " + when + " · "
                + (st.armOk ? "controle ARM liberado (arm_ctrl_ic = 1)" : "INDISPONÍVEL: " + st.blockReason));
        for (int i = 0; i < mineRow.length && i < st.controls.size(); i++) {
            NativeAudioStateRepository.ControlStatus cs = st.controls.get(i);
            Ui.setTextIfChanged(mineRow[i], mineRowText(cs));
            mineRow[i].setTextColor(cs.supported ? ui.p.text : ui.p.warn);
        }
        StringBuilder bd = new StringBuilder("Bandas DSP (leitura):");
        for (NativeAudioStateRepository.BandStatus b : st.bands) bd.append(' ').append(b.hz).append(' ').append(b.value == null ? "—" : String.valueOf(b.value)).append(" ·");
        Ui.setTextIfChanged(mineBands, bd.toString() + "\n" + st.bandsNote);
        java.text.DateFormat df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        String prof = !st.hasMine ? "Nenhum som capturado ainda. Ajuste a central como gosta (app NWD) e toque em Capturar."
                : "Meu som capturado em " + df.format(new java.util.Date(st.mineAt)) + (st.mineMatchesCurrent ? " (igual ao que está na central)." : " (difere do que está na central).")
                + (st.hasPrev ? " Som anterior guardado em " + df.format(new java.util.Date(st.prevAt)) + "." : "");
        NativeAudioStateRepository.Report rep = st.last;
        Ui.setTextIfChanged(mineMsg, rep == null ? prof : rep.headline + "\n" + prof);
        NativeAudioStateRepository.ControlStatus pc = st.control(NativeAudioStateRepository.Control.PRESET);
        if (presetLabel != null && pc != null) {
            if (pc.current != null) centralPreset = pc.current.intValue();
            Ui.setTextIfChanged(presetLabel, pc.current == null ? "Preset da central: indisponível (a NWD não publica mcu_eq)"
                    : "Preset da central: " + pc.current + " (publicado pela NWD)");
        }
        paintMineButtons(st);
        paintAuto(st);
    }

    /** Leitura de fundo do bloco "ao ligar" (atestado, opção e último resultado); só leitura. */
    private static final class AutoView {
        boolean enabled;
        NativeAudioStateRepository.Attestation att;
        NativeAudioBootCoordinator.Status status;
    }

    private NativeAudioBootCoordinator bootCoordinator() { return NativeAudioBootCoordinator.get(host); }

    private AutoView readAuto(NativeAudioStateRepository r) {
        AutoView v = new AutoView();
        NativeAudioBootCoordinator c = bootCoordinator();
        v.enabled = c.enabled();
        v.att = r.attestation();
        v.status = c.lastStatus();
        return v;
    }

    private void paintAuto(NativeAudioStateRepository.State st) {
        AutoView v = autoView;
        if (mineAuto == null || v == null) return;
        java.text.DateFormat df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        Ui.setTextIfChanged(mineAttest, v.att == null
                ? "Perfil ainda não confirmado por você. Ajuste o som, ouça e toque em \"Ouvi e confirmei este perfil\" (não envia nada)."
                : "Perfil confirmado por você em " + df.format(new java.util.Date(v.att.atMs)) + (NativeAudioStateRepository.ORIGIN_APPLIED_308OS.equals(v.att.origin)
                        ? " (aplicado pelo 308OS e ouvido)." : " (ajustado no app NWD e ouvido)."));
        Ui.setTextIfChanged(mineNote, v.enabled ? NOTE_ON : NOTE_OFF);
        Ui.setTextIfChanged(mineAuto, "Restaurar meu som ao ligar: " + (v.enabled ? "LIGADO" : "DESLIGADO"));
        ui.setPrimary(mineAuto, v.enabled);
        mineAuto.setAlpha(v.enabled || v.att != null ? 1f : 0.45f);      // desligar sempre funciona; ligar só com atestado
        boolean idle = !mineBusy;
        mineHeard.setAlpha(idle && st != null && st.hasMine ? 1f : 0.45f);
        mineRevalidate.setAlpha(idle ? 1f : 0.45f);
        mineRevoke.setAlpha(idle && v.att != null ? 1f : 0.45f);
        NativeAudioBootCoordinator.Status s = v.status;
        Ui.setTextIfChanged(mineBootLine, "Última inicialização: " + NativeAudioBootCoordinator.describe(s)
                + (s != null && s.wallMs > 0 ? " · " + df.format(new java.util.Date(s.wallMs)) : ""));
    }

    /** Roda {@code work} em fundo (pode gravar/ler), relê tudo e mostra {@code msg} na main. */
    private void autoAction(final java.util.concurrent.Callable<String> work) {
        if (mineBusy) return;
        mineBusy = true;
        applyArmed = false;
        paintMineButtons(null);
        bg.execute(new Runnable() {
            @Override public void run() {
                String m;
                try {
                    m = work.call();
                } catch (Exception e) {
                    m = "Falhou: " + e.getClass().getSimpleName();
                }
                final String msg = m;
                NativeAudioStateRepository.State s0 = null;
                AutoView a0 = null;
                try {
                    NativeAudioStateRepository r = repo();
                    s0 = r.state();
                    a0 = readAuto(r);
                } catch (RuntimeException ignored) { /* a tela mantém o último estado; o botão nunca fica preso */ }
                final NativeAudioStateRepository.State st = s0;
                final AutoView av = a0;
                main.post(new Runnable() {
                    @Override public void run() {
                        mineBusy = false;
                        if (av != null) autoView = av;
                        if (st != null) paintMine(st); else paintMineButtons(null);
                        mineMsg.setText(msg);
                    }
                });
            }
        });
    }

    private void onMineHeard() {
        final NativeAudioStateRepository.State st = mineState;
        if (mineBusy || st == null) return;
        if (!st.hasMine) { mineMsg.setText("Capture primeiro o som atual (que você ajustou e ouviu)."); return; }
        mineMsg.setText("Conferindo o perfil com a central (só leitura)…");
        autoAction(new java.util.concurrent.Callable<String>() {
            @Override public String call() {
                String why = bootCoordinator().confirmHeard();
                return why == null ? "Confirmado: este perfil (conferido de novo na central; nada foi enviado) vale para a restauração ao ligar. Agora você pode ligar a opção."
                        : "Não confirmado: " + why;
            }
        });
    }

    private void onMineAutoToggle() {
        if (mineBusy) return;
        final NativeAudioBootCoordinator c = bootCoordinator();
        final AutoView v = autoView;
        final boolean on = v != null ? v.enabled : c.enabled();   // lido direto: desligar não depende da leitura de fundo nem do hardware
        final boolean want = !on;
        if (want && (v == null || v.att == null)) { mineMsg.setText("Para ligar, confirme antes: toque em \"Ouvi e confirmei este perfil\"."); return; }
        autoAction(new java.util.concurrent.Callable<String>() {
            @Override public String call() {
                String why = c.setEnabled(want);
                if (why != null) return "Não alterado: " + why;
                return want ? "Restauração ao ligar LIGADA. Nesta inicialização nada é reaplicado; vale a partir do próximo ligar."
                        : "Restauração ao ligar DESLIGADA.";
            }
        });
    }

    private void onMineRevalidate() {
        if (mineBusy) return;
        final NativeAudioBootCoordinator c = bootCoordinator();
        mineMsg.setText("Revalidando (só leitura)…");
        autoAction(new java.util.concurrent.Callable<String>() {
            @Override public String call() { return "Revalidação: " + c.revalidate(); }
        });
    }

    private void onMineRevoke() {
        final AutoView v = autoView;
        if (mineBusy || v == null || v.att == null) return;
        final NativeAudioBootCoordinator c = bootCoordinator();
        autoAction(new java.util.concurrent.Callable<String>() {
            @Override public String call() {
                c.setEnabled(false);          // sem confirmação não há restauração
                repo().revokeAttestation();
                return "Confirmação revogada e restauração ao ligar DESLIGADA.";
            }
        });
    }

    private void paintMineButtons(NativeAudioStateRepository.State st) {
        if (st == null) st = mineState;
        if (mineApply == null) return;
        boolean can = st != null && st.applyBlock == null && !mineBusy;
        mineApply.setText(applyArmed ? "Toque de novo: aplicar agora" : "Aplicar meu som");
        mineApply.setAlpha(can ? 1f : 0.45f);
        mineCapture.setAlpha(mineBusy ? 0.45f : 1f);
        mineRestore.setAlpha(st != null && st.hasPrev && !mineBusy ? 1f : 0.45f);
        mineConfirm.setAlpha(st != null && st.last != null && st.last.sentAnything && !mineBusy ? 1f : 0.45f);
    }

    /** Lê o estado em fundo (Settings.System, só leitura) e pinta na main. */
    private void refreshMine() {
        if (mineHead == null) return;
        final NativeAudioStateRepository r = repo();
        bg.execute(new Runnable() {
            @Override public void run() {
                final NativeAudioStateRepository.State st = r.state();
                final AutoView av = readAuto(r);
                main.post(new Runnable() { @Override public void run() { if (shown) { autoView = av; paintMine(st); } } });
            }
        });
    }

    private void onMineCapture() {
        if (mineBusy) return;
        applyArmed = false;
        final NativeAudioStateRepository r = repo();
        bg.execute(new Runnable() {
            @Override public void run() {
                // leitura NOVA imediatamente antes de capturar; assinatura do reset da NWD (preset 1 + loudness 0) não vira perfil
                String block;
                try {
                    NativeAudioStateRepository.State fresh = r.state();
                    NativeAudioStateRepository.ControlStatus pr = fresh.control(NativeAudioStateRepository.Control.PRESET),
                            ld = fresh.control(NativeAudioStateRepository.Control.LOUDNESS);
                    block = BootSignatureGuard.rejectReason(pr == null ? null : pr.current, ld == null ? null : ld.current);
                } catch (RuntimeException e) {
                    block = "leitura do preset/loudness falhou (a proteção do boot exige leitura nova).";
                }
                final String why = block != null ? block : r.capture();
                final NativeAudioStateRepository.State st = r.state();
                final AutoView av = readAuto(r);
                main.post(new Runnable() {
                    @Override public void run() {
                        autoView = av;
                        paintMine(st);
                        mineMsg.setText(why == null ? "Som atual capturado como \"" + NativeAudioStateRepository.PROFILE_NAME
                                + "\". Nada foi enviado à central." : "Não capturado: " + why);
                    }
                });
            }
        });
    }

    /** Dois toques: o primeiro arma (6 s), o segundo envia. Só com perfil e cópia do som atual guardada pelo repositório. */
    private void onMineApply() {
        NativeAudioStateRepository.State st = mineState;
        if (mineBusy || st == null) return;
        if (st.applyBlock != null) { mineMsg.setText("Não é possível aplicar: " + st.applyBlock); return; }
        if (!applyArmed) {
            applyArmed = true;
            paintMineButtons(st);
            mineMsg.setText("Baixe o volume antes. Isto envia o seu som à central (cópia do som atual é guardada antes). "
                    + "Toque de novo para aplicar; \"Restaurar som anterior\" desfaz.");
            main.removeCallbacks(disarmApply);
            main.postDelayed(disarmApply, 6000);
            return;
        }
        main.removeCallbacks(disarmApply);
        applyArmed = false;
        runMine(false);
    }

    private void onMineRestore() {
        NativeAudioStateRepository.State st = mineState;
        if (mineBusy || st == null) return;
        if (!st.hasPrev) { mineMsg.setText("Não há som anterior guardado (ele é gravado antes de cada aplicação)."); return; }
        applyArmed = false;
        runMine(true);
    }

    private void runMine(final boolean restore) {
        mineBusy = true;
        mineMsg.setText(restore ? "Restaurando o som anterior…" : "Aplicando…");
        paintMineButtons(null);
        final NativeAudioStateRepository r = repo();
        bg.execute(new Runnable() {
            @Override public void run() {
                if (restore) r.restorePrevious(); else r.apply();
                final NativeAudioStateRepository.State st = r.state();
                final AutoView av = readAuto(r);
                main.post(new Runnable() {
                    @Override public void run() { mineBusy = false; autoView = av; paintMine(st); }
                });
            }
        });
    }

    private void onMineConfirm() {
        NativeAudioStateRepository.State st = mineState;
        if (mineBusy || st == null || st.last == null || !st.last.sentAnything) {
            mineMsg.setText("Nada aplicado para confirmar. Aplique, ouça em volume controlado e então confirme.");
            return;
        }
        final NativeAudioStateRepository r = repo();
        bg.execute(new Runnable() {
            @Override public void run() {
                final boolean ok = r.confirmEffect();
                final NativeAudioStateRepository.State s2 = r.state();
                final AutoView av = readAuto(r);
                main.post(new Runnable() {
                    @Override public void run() {
                        autoView = av;
                        paintMine(s2);
                        mineMsg.setText(ok ? "Efeito confirmado por você nos controles publicados de volta." : "Nenhum controle publicado de volta para confirmar.");
                    }
                });
            }
        });
    }

    /** Perfil do usuário: curva dos 31 pontos e recomendações como ORIENTAÇÃO manual; nada é enviado à central. */
    private LinearLayout buildReferenceCard() {
        LinearLayout c = ui.card();
        c.addView(ui.text("Meu perfil de referência", 19, ui.p.text, true), ui.matchW());
        if (profile == null) {
            c.addView(ui.text("Perfil de referência indisponível (arquivo ausente ou inválido). Nada é enviado à central.",
                    14, ui.p.warn, false), ui.margins(ui.matchW(), 0, 6, 0, 0));
            return c;
        }
        c.addView(ui.text(profile.name(), 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 2, 0, 0));
        c.addView(ui.text("Orientação para configurar MANUALMENTE no app NWD. Não é preset nativo validado e o 308 OS não a aplica sozinho.",
                13, ui.p.warn, false), ui.margins(ui.matchW(), 0, 4, 0, 6));
        c.addView(new RefCurveView(ui.ctx(), profile, ui.p.accent, ui.p.warn, ui.p.line, ui.p.textDim, ui.dp(13), ui.dp(2)),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(110)));
        c.addView(ui.text(profile.bandCount() + " pontos (Hz, dB):", 13, ui.p.textDim, true), ui.margins(ui.matchW(), 0, 6, 0, 0));
        c.addView(ui.text(profile.bandsList(6), 13, ui.p.text, false), ui.margins(ui.matchW(), 0, 2, 0, 8));
        c.addView(ui.text("Configurar no app NWD:", 14, ui.p.text, true), ui.matchW());
        for (String line : profile.recommendationLines()) c.addView(ui.text("• " + line, 14, ui.p.text, false), ui.margins(ui.matchW(), 0, 2, 0, 0));
        c.addView(ui.text("Ajuste físico do amplificador:", 14, ui.p.warn, true), ui.margins(ui.matchW(), 0, 8, 0, 0));
        for (String line : profile.hardwareLines()) c.addView(ui.text("• " + line, 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 2, 0, 0));
        return c;
    }

    /** DSP do 308 OS: seção secundária, só para as fontes que o motor próprio realmente cobre. */
    private LinearLayout buildDspCard() {
        LinearLayout c = ui.card();
        c.addView(ui.text("DSP avançado", 19, ui.p.text, true), ui.matchW());
        c.addView(ui.text(AudioPolicy.DSP_SCOPE, 13, ui.p.textDim, false), ui.margins(ui.matchW(), 0, 2, 0, 6));
        summaryLine = ui.text("Verificando fonte de áudio…", 15, ui.p.text, true);
        c.addView(summaryLine, ui.margins(ui.matchW(), 0, 0, 0, 6));
        SourceStatus.Source[] src = SourceStatus.Source.values();
        for (int i = 0; i < src.length && i < sumBadge.length; i++) {
            LinearLayout head = ui.row();
            head.addView(ui.text(src[i].label, 14, ui.p.text, true), Ui.weight(1));
            sumBadge[i] = ui.text("", 13, ui.p.text, true);
            sumBadge[i].setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
            head.addView(sumBadge[i], ui.wrap());
            c.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(24)));
            sumText[i] = ui.text("", 13, ui.p.textDim, false);
            sumText[i].setMaxLines(2);
            sumText[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(sumText[i], ui.margins(ui.matchW(), 0, 0, 0, 4));
        }
        c.addView(ui.button("Abrir Audio Studio (DSP)", false, v -> showPage(PAGE_STUDIO)), ui.margins(ui.matchW(), 0, 6, 0, 0));
        return c;
    }

    /** Quais fontes passam pelo DSP AGORA (prova de caminho do SourceStatus); nada é inferido além disso. */
    private static String processedNow(SourceStatus[] all) {
        StringBuilder b = new StringBuilder();
        for (SourceStatus s : all) {
            if (s == null || s.level != SourceStatus.Level.ACTIVE || !s.inUse) continue;
            b.append(b.length() == 0 ? "" : ", ").append(s.source.label);
        }
        return b.length() == 0 ? "Nenhuma fonte passa pelo DSP agora" : "Processada pelo DSP agora: " + b;
    }

    /** Atualiza as linhas por fonte (4 Hz); só mexe nas views que mudaram. */
    private void updateSummaryRows(SourceStatus[] all) {
        for (int i = 0; i < sumBadge.length && i < all.length; i++) {
            SourceStatus s = all[i];
            if (sumBadge[i] == null || s == null) continue;
            String key = s.level + "|" + s.inUse + "|" + s.text;
            if (key.equals(sumKey[i])) continue;
            sumKey[i] = key;
            boolean quiet = s.level == SourceStatus.Level.NONE || s.level == SourceStatus.Level.IDLE;
            int color = s.level == SourceStatus.Level.ACTIVE ? ui.p.ok : quiet ? ui.p.surface2 : ui.p.warn;
            sumBadge[i].setText(s.inUse ? s.badge() + " · EM USO" : s.badge());
            sumBadge[i].setTextColor(quiet ? ui.p.text : ui.p.accentText);
            sumBadge[i].setBackground(ui.round(color, 20));
            sumText[i].setText(s.text);
        }
    }

    /** Curva de referência (31 pontos) em barras: Paint/Rect pré-alocados, nada é criado em onDraw. */
    private static final class RefCurveView extends View {
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG), axisPaint = new Paint(), txtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int boost, cut;
        private final float labelH;
        private final double[] db;
        private final String[] hzLbl;
        private final String topLbl, botLbl;
        private final double scale;

        RefCurveView(android.content.Context ctx, NwdReferenceProfile p, int boost, int cut, int axis, int text, int textPx, int axisPx) {
            super(ctx);
            this.boost = boost; this.cut = cut;
            int n = p.bandCount();
            db = new double[n];
            hzLbl = new String[n];
            double maxAbs = 0;
            for (int i = 0; i < n; i++) {
                db[i] = p.db(i);
                hzLbl[i] = NwdReferenceProfile.hzLabel(p.hz(i));
                maxAbs = Math.max(maxAbs, Math.abs(db[i]));
            }
            scale = Math.max(6, Math.ceil(maxAbs / 2) * 2);
            topLbl = NwdReferenceProfile.dbLabel(scale) + " dB";
            botLbl = NwdReferenceProfile.dbLabel(-scale) + " dB";
            axisPaint.setColor(axis);
            axisPaint.setStrokeWidth(axisPx);
            txtPaint.setColor(text);
            txtPaint.setTextSize(textPx);
            labelH = textPx * 1.5f;
            setContentDescription("Curva de referência com " + n + " pontos, de " + hzLbl[0] + " Hz a " + hzLbl[n - 1] + " Hz");
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(), n = db.length;
            float top = 2, bottom = h - labelH, mid = (top + bottom) / 2, half = (bottom - top) / 2;
            float slot = w / (float) n, bw = slot * 0.62f;
            c.drawLine(0, mid, w, mid, axisPaint);
            txtPaint.setTextAlign(Paint.Align.LEFT);
            c.drawText(topLbl, 2, top + txtPaint.getTextSize(), txtPaint);
            c.drawText(botLbl, 2, bottom - 3, txtPaint);
            txtPaint.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i++) {
                float x = i * slot + (slot - bw) / 2, len = (float) (db[i] / scale) * half;
                barPaint.setColor(db[i] >= 0 ? boost : cut);
                if (len >= 0) c.drawRect(x, mid - Math.max(len, 2), x + bw, mid, barPaint);
                else c.drawRect(x, mid, x + bw, mid - len, barPaint);
                if (i % 5 == 0) c.drawText(hzLbl[i], x + bw / 2, h - 2, txtPaint);
            }
        }
    }

    private LinearLayout statusRow;
    private int pageNow = PAGE_AUDIO;

    private void showPage(int pg) {
        if (page == null || summaryPage == null || audioPage == null) return;
        pageNow = pg;
        audioPage.setVisibility(pg == PAGE_AUDIO ? View.VISIBLE : View.GONE);
        summaryPage.setVisibility(pg == PAGE_TOOLS ? View.VISIBLE : View.GONE);
        page.setVisibility(pg == PAGE_STUDIO ? View.VISIBLE : View.GONE);
    }

    private void selectTab(int k) {
        tab = k;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
            ui.setPrimary(tabBtns[i], i == k);
        }
        if (k == 3 && lastSources.length > 0) sources.update(lastSources);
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
        if (summaryLine != null) Ui.setTextIfChanged(summaryLine, processedNow(all));
        updateSummaryRows(all);
        if (pane != null) pane.onSources(all);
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

    // ---- NWD: ouvinte dos envios (o 308 Audio e as ferramentas de recuperação usam o mesmo caminho: NwdMediaControl.eqSet)

    private final NwdMediaControl.Listener nwdListener = new NwdMediaControl.Listener() {
        @Override public void onOutcome(NwdMediaOutcome o) {
            if (pane != null) pane.onOutcome(o);
            if (refInfo != null) refInfo.setText(referenceText());
            if (!mineBusy) refreshMine();
        }
    };

    private String referenceText() {
        if (nwdControl == null || !nwdControl.hasEqBaseline()) return "Sem referência salva: ela é gravada antes do primeiro ajuste.";
        String when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                .format(new java.util.Date(nwdControl.eqReferenceSavedAt()));
        return "Referência salva em " + when + (nwdControl.eqReferencePersisted() ? "" : " (só em memória: não foi possível gravar)")
                + ". Nada é restaurado sozinho.";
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
        nwdControl = MediaHub.get(host).control();
        pane.onShow();
        showPage(PAGE_AUDIO);
        refreshMine();
        nwdControl.addListener(nwdListener);
        main.removeCallbacks(poll);
        main.post(poll);
    }

    @Override public void onHide() {
        shown = false;
        applyArmed = false;
        main.removeCallbacks(disarmApply);
        main.removeCallbacks(poll);
        dsp.removeListener(dspListener);
        if (pane != null) pane.onHide();
        if (nwdControl != null) nwdControl.removeListener(nwdListener);
    }
}
