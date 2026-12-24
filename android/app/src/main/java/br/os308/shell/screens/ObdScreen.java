package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.DtcHistory;
import br.os308.shell.vehicle.EngineInfo;
import br.os308.shell.vehicle.ExtendedDiag;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdEngineView;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.ObdMetrics;
import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.ObdProtocolMemory;
import br.os308.shell.vehicle.SensorCharts;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.EngineChartView;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.ScrollHint;

/**
 * "Motor (OBD-II)": grade dos 16 PIDs do ObdScheduler (código do PID em cada cartão; 52/5C/1F "só se a ECU declarar suporte"),
 * cartão do adaptador (estado, protocolo confirmado por ATDPN, taxa de respostas válidas, protocolo fixo), gráfico dos últimos
 * 60 s de rpm e carga e diagnóstico (MIL/DTC do PID 01, km com MIL do PID 21). SOMENTE LEITURA (ADR-004): apagar códigos NÃO é
 * feito pelo 308 OS. Sem leitura viva (OBD desligado, pausado por chamada, vencido) = "—". Formatação em {@link ObdEngineView}.
 * Views criadas uma vez; a ~2 Hz só trocam textos/cores (e só quando mudam).
 */
public final class ObdScreen extends Screen {
    private static final int COLS = 4, N = 16;
    private final TextView[] values = new TextView[N], units = new TextView[N], notes = new TextView[N],
            labels = new TextView[N], pidTags = new TextView[N];
    private final View[] cards = new View[N];
    private final LinearLayout[] gridRows = new LinearLayout[N / COLS];
    private TextView hiddenInfo, adDetailHint;
    private LinearLayout adDetail;
    private String adSource = "";
    private final String[] lastValue = new String[N], lastNote = new String[N];
    private TextView source, adState, adProto, adRate, adRecent, adCaps, adFixed, chartLegend, milLine, kmLine, codes, ext;
    private EngineChartView chart;
    private long lastUiMs = Long.MIN_VALUE / 2, lastAdapterMs = Long.MIN_VALUE / 2;

    public ObdScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Motor (OBD-II)"; }

    private TextView small(String s, int sp) {
        TextView t = ui.label(s);
        t.setTextSize(sp);
        return t;
    }

    private LinearLayout rightCard() {
        LinearLayout c = ui.card();
        c.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        return c;
    }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        // C06: porta de entrada do grupo Mais — dois atalhos discretos (48 dp) acima da grade; a contagem de PIDs ocultos fica no pé da grade
        LinearLayout top = ui.row();
        top.addView(shortcut(Icon.Kind.FUEL, "Calibração do consumo", "calib"), ui.wrap());
        top.addView(shortcut(Icon.Kind.BOX, "Caixa-preta", "blackbox"), ui.margins(ui.wrap(), 8, 0, 0, 0));
        top.addView(shortcut(Icon.Kind.DIAG, "Diagnóstico", "diag"), ui.margins(ui.wrap(), 8, 0, 0, 0));

        // ---- grade dos 16 PIDs
        LinearLayout grid = ui.col();
        List<ObdEngineView.Item> base = ObdEngineView.grid(null, false);
        for (int row = 0; row < N / COLS; row++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.NO_GRAVITY);
            for (int col = 0; col < COLS; col++) {
                int i = row * COLS + col;
                ObdEngineView.Item it = base.get(i);
                LinearLayout card = ui.card();
                cards[i] = card;
                card.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
                card.setGravity(Gravity.CENTER_VERTICAL);
                TextView lb = small(it.label, 14);   // rótulo na largura toda do cartão; PID discreto na linha do valor
                labels[i] = lb;
                lb.setSingleLine(true);
                lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(lb, ui.matchW());
                LinearLayout vr = ui.row();
                vr.setGravity(Gravity.BOTTOM);
                values[i] = ui.text("—", 32, ui.p.text, true);
                values[i].setSingleLine(true);
                vr.addView(values[i]);
                units[i] = small("", 14);
                units[i].setPadding(ui.dp(4), 0, 0, ui.dp(3));
                vr.addView(units[i]);
                TextView pid = ui.text(it.pid, UiTokens.FONT_NOTE, ui.p.textDim, false);
                pidTags[i] = pid;
                pid.setSingleLine(true);
                pid.setGravity(Gravity.END);
                pid.setPadding(ui.dp(4), 0, 0, ui.dp(3));
                vr.addView(pid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                card.addView(vr, ui.matchW());
                notes[i] = small(it.note, UiTokens.FONT_NOTE);   // C10: 10 -> 12 sp (estado de cada PID legível a 160 dpi), contraste >= 4,5:1
                notes[i].setMaxLines(2);
                notes[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(notes[i], ui.matchW());
                line.addView(card, ui.margins(Ui.weight(1), col == 0 ? 0 : 4, 0, col == COLS - 1 ? 0 : 4, 0));
            }
            gridRows[row] = line;
            // altura pelo conteúdo + peso: sobra é dividida entre as linhas; com 16 PIDs a grade rola em vez de cortar o texto
            grid.addView(line, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1), 0, row == 0 ? 0 : 8, 0, 0));
        }
        hiddenInfo = small("", UiTokens.FONT_NOTE);
        hiddenInfo.setVisibility(View.GONE);
        grid.addView(hiddenInfo, ui.margins(ui.matchW(), 0, 4, 0, 0));
        ScrollView gridScroll = new ScrollView(ui.ctx());
        gridScroll.setFillViewport(true);
        gridScroll.addView(grid);
        LinearLayout left = ui.col();
        left.addView(top, ui.margins(ui.matchW(), 0, 0, 0, 8));
        left.addView(ScrollHint.wrap(ui, gridScroll), Ui.vweight(1));
        root.addView(left, ui.margins(Ui.weight(1.6f), 0, 0, 12, 0));

        // ---- coluna da direita: adaptador, gráfico, diagnóstico
        LinearLayout right = ui.col();
        LinearLayout ad = rightCard();
        LinearLayout adHead = ui.row();
        adHead.setGravity(Gravity.CENTER_VERTICAL);
        adHead.addView(ui.text("Adaptador ELM327", 15, ui.p.text, true), Ui.weight(1));
        adState = ui.text("—", 14, ui.p.textDim, true);
        adState.setSingleLine(true);
        adHead.addView(adState);
        ad.addView(adHead, ui.matchW());
        adProto = small("Protocolo: —", 14);
        adRate = small("Respostas válidas: —", 14);
        adRecent = small("Recente: —", UiTokens.FONT_NOTE);   // janelas 60 s / 5 min (detalhe: atrás de toque)
        adRecent.setMaxLines(12);
        adRecent.setEllipsize(android.text.TextUtils.TruncateAt.END);
        adCaps = small("PIDs da ECU: —", UiTokens.FONT_NOTE);
        adCaps.setMaxLines(8);   // contagens primeiro, lista de PIDs depois; 5 linhas no pior caso (ObdScreenFitC10Test); só então reticências
        adCaps.setEllipsize(android.text.TextUtils.TruncateAt.END);
        adFixed = small("Protocolo fixo: desligado", UiTokens.FONT_NOTE);
        source = small("", UiTokens.FONT_NOTE);
        source.setMaxLines(2);
        // SIMULADO sempre visível sob o cabeçalho (fica GONE só quando não é simulado); a fonte completa vai no detalhe
        ad.addView(source, ui.matchW());
        ad.addView(adProto, ui.matchW());
        ad.addView(adRate, ui.matchW());
        adDetailHint = small("Toque para detalhes técnicos", UiTokens.FONT_NOTE);
        ad.addView(adDetailHint, ui.matchW());
        adDetail = ui.col();
        adDetail.setVisibility(View.GONE);
        adDetail.addView(adRecent, ui.matchW());
        adDetail.addView(adCaps, ui.matchW());
        adDetail.addView(adFixed, ui.matchW());
        ad.addView(adDetail, ui.matchW());
        ad.setOnClickListener(v -> {
            boolean open = adDetail.getVisibility() != View.VISIBLE;
            adDetail.setVisibility(open ? View.VISIBLE : View.GONE);
            adDetailHint.setText(open ? "Toque para recolher" : "Toque para detalhes técnicos");
        });
        right.addView(ad, ui.matchW());   // altura pelo conteúdo: o gráfico cede espaço, nunca o texto de estado

        LinearLayout ch = rightCard();
        LinearLayout chHead = ui.row();
        chHead.setGravity(Gravity.CENTER_VERTICAL);
        chHead.addView(ui.text("Últimos 60 s", 15, ui.p.text, true), Ui.weight(1));
        chartLegend = small("rpm — · carga —", UiTokens.FONT_NOTE);
        chHead.addView(chartLegend);
        ch.addView(chHead, ui.matchW());
        chart = new EngineChartView(ui.ctx(), ui);
        ch.addView(chart, Ui.vweight(1));
        chart.setMinimumHeight(ui.dp(40));
        ch.setMinimumHeight(ui.dp(110));
        right.addView(ch, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f), 0, 8, 0, 0));

        LinearLayout dg = rightCard();
        dg.addView(ui.text("Luz de injeção e códigos", 15, ui.p.text, true), ui.matchW());
        milLine = ui.text("", UiTokens.FONT_NOTE, ui.p.text, false);
        kmLine = small("", UiTokens.FONT_NOTE);
        codes = small("Códigos de falha: sem leitura", UiTokens.FONT_NOTE);
        codes.setMaxLines(2);
        codes.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ext = small("", UiTokens.FONT_NOTE);   // diagnóstico ampliado + histórico de DTC: só aparece com a chave ligada (Ajustes)
        ext.setMaxLines(4);
        ext.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ext.setVisibility(View.GONE);
        dg.addView(milLine, ui.matchW());
        dg.addView(kmLine, ui.matchW());
        dg.addView(codes, ui.matchW());
        dg.addView(ext, ui.matchW());
        dg.addView(small("Só leitura: o 308 OS não apaga códigos.", UiTokens.FONT_NOTE), ui.matchW());
        right.addView(dg, ui.margins(ui.matchW(), 0, 8, 0, 0));
        // com os detalhes abertos a coluna passa da altura útil: rola, em vez de empurrar o diagnóstico para fora
        ScrollView rightScroll = new ScrollView(ui.ctx());
        rightScroll.setFillViewport(true);
        rightScroll.addView(right);
        root.addView(rightScroll, Ui.weight(1));
        return root;
    }

    /** Atalho discreto: ícone e nome num cartão de 48 dp; não disputa com os dados. */
    private View shortcut(Icon.Kind kind, String label, String route) {
        LinearLayout b = ui.row();
        b.setMinimumHeight(ui.dp(UiTokens.TOUCH_MIN));
        b.setPadding(ui.dp(8), ui.dp(6), ui.dp(14), ui.dp(6));
        b.setBackground(ui.cardBg(ui.p.surface2));
        b.addView(ui.iconBadge(kind, ui.p.accent, 32));
        b.addView(ui.text(label, 15, ui.p.text, true), ui.margins(ui.wrap(), 8, 0, 0, 0));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> host.show(route));
        Ui.press(b);
        return b;
    }

    /** Diagnóstico ampliado (experimental): resumo do último ciclo + últimos DTC do histórico persistido. Oculto com a chave desligada. */
    private long extAtMs = Long.MIN_VALUE / 2;
    private String extRaw = null, extSummary = null, extHistText = "";

    private void showExtended() {
        if (!ExtendedDiag.enabled(host.prefs())) { ext.setVisibility(View.GONE); extSummary = null; return; }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - extAtMs < 1000 && ext.getVisibility() == View.VISIBLE) return;   // no máx. 1x/s (nada de String por snapshot)
        extAtMs = now;
        String raw = host.prefs().getString(DtcHistory.KEY, "");
        if (!raw.equals(extRaw)) {           // histórico só é relido/parseado quando o texto persistido muda
            extRaw = raw;
            List<DtcHistory.Entry> h = DtcHistory.load(host.prefs());
            StringBuilder hb = new StringBuilder("\nHistórico de DTC: ").append(h.isEmpty() ? "vazio" : h.size() + " registro(s)");
            for (int i = 0; i < h.size() && i < 2; i++) hb.append("\n  ").append(DtcHistory.describe(h.get(i)));
            extHistText = hb.toString();
            extSummary = null;
        }
        String sum = ExtendedDiag.latestSummary();
        if (!sum.equals(extSummary)) {
            extSummary = sum;
            ext.setText((sum.isEmpty() ? "Diagnóstico ampliado (experimental): aguardando leitura do adaptador" : sum) + extHistText);
        }
        ext.setVisibility(View.VISIBLE);
    }

    @Override public void onShow() { lastUiMs = Long.MIN_VALUE / 2; lastAdapterMs = Long.MIN_VALUE / 2; onVehicle(VehicleApi.get().last()); }

    private static void setIfChanged(TextView t, String[] cache, int i, String v) {
        if (!v.equals(cache[i])) { cache[i] = v; t.setText(v); }
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        if (values[0] == null) return;
        long mono = android.os.SystemClock.elapsedRealtime();
        if (mono - lastUiMs < 500) return;   // ~2 Hz: o OBD publica a 4 Hz e a grade não precisa de mais
        lastUiMs = mono;
        VehicleSnapshot obd = VehicleApi.get().lastObd();
        VehicleSnapshot d = obd != null ? obd : s != null ? s : new VehicleSnapshot();
        boolean paused = ObdEngineView.paused();
        List<EngineInfo.Row> rows = ObdEngineView.currentRows();
        List<ObdEngineView.Item> grid = ObdEngineView.grid(rows, paused);
        bindGrid(grid);
        boolean sim = ObdEngineView.anySimulated(grid) || d.simulated;
        String desc = VehicleApi.get().active().description();
        int cut = desc.indexOf(" — ");   // "NWD CAN (somente leitura) — ligado, aguardando dados": o estado vem do adaptador
        adSource = "Fonte: " + (cut > 0 ? desc.substring(0, cut) : desc);
        Ui.setTextIfChanged(source, sim ? "SIMULADO · " + adSource : "");
        source.setVisibility(sim ? View.VISIBLE : View.GONE);
        source.setTextColor(ui.simText());

        Ui.setTextIfChanged(milLine, "Luz de injeção (MIL): " + ObdEngineView.milText(d.milOn, paused) + "  ·  códigos armazenados: "
                + ObdEngineView.dtcText(d.dtcCount, paused));
        milLine.setTextColor(!paused && Boolean.TRUE.equals(d.milOn) ? ui.p.warn : ui.p.text);
        Ui.setTextIfChanged(kmLine, "Km com a luz de injeção acesa: " + ObdEngineView.milKmText(rows, paused));
        Ui.setTextIfChanged(codes, paused || d.dtcCodes == null ? "Códigos de falha: sem leitura"
                : d.dtcCodes.isEmpty() ? "Códigos de falha: nenhum" : "Códigos de falha: " + android.text.TextUtils.join("  ·  ", d.dtcCodes));
        codes.setTextColor(!paused && d.dtcCodes != null && !d.dtcCodes.isEmpty() ? ui.p.warn : ui.p.textDim);

        updateChart(grid, sim);
        if (mono - lastAdapterMs >= 1000) { lastAdapterMs = mono; updateAdapter(); }
        showExtended();
    }

    /** PID sem suporte (ECU não suporta ou só declarado e sem leitura): sai da grade, entra na contagem discreta. */
    private static boolean dead(ObdEngineView.Item it) {
        return !it.live && (it.declared || "não suportado".equals(it.note));
    }

    /** Valor de correção de combustível em % (pt-BR "+53,1"); NaN sem leitura. */
    private static double pct(String v) {
        try { return Double.parseDouble(v.replace(',', '.').replace("+", "").trim()); } catch (RuntimeException e) { return Double.NaN; }
    }

    private int shownGridCols = -1, shownDead = -1;
    private final int[] slotVisibility = new int[N];

    /** Só os PIDs com suporte, em grade de 3 ou 4 colunas (a posição dos cartões muda; views são as mesmas, sem alocar). */
    private void bindGrid(List<ObdEngineView.Item> grid) {
        int visible = 0, deadN = 0;
        for (ObdEngineView.Item it : grid) { if (dead(it)) deadN++; else visible++; }
        int cols = visible <= 9 ? 3 : COLS;
        int j = 0;
        boolean[] rowUsed = new boolean[gridRows.length];   // 4 booleans a ~2 Hz: fora do caminho de desenho
        for (int slot = 0; slot < N; slot++) slotVisibility[slot] = slot % COLS >= cols ? View.GONE : View.INVISIBLE;
        for (int i = 0; i < N; i++) {
            ObdEngineView.Item it = grid.get(i);
            if (dead(it)) continue;
            int slot = (j / cols) * COLS + j % cols;
            j++;
            rowUsed[slot / COLS] = true;
            slotVisibility[slot] = View.VISIBLE;
            Ui.setTextIfChanged(labels[slot], it.label);
            Ui.setTextIfChanged(pidTags[slot], it.pid);
            setIfChanged(values[slot], lastValue, slot, it.value);
            String note = it.note;
            boolean alert = it.tone == ObdMetrics.Tone.WARN;
            if ("07".equals(it.pid) && it.live && Math.abs(pct(it.value)) > 25) {   // só exibição: valor extremo destacado, sem diagnóstico
                note = "mistura muito corrigida — verificar";
                alert = true;
            }
            values[slot].setTextColor(alert ? ui.p.warn : it.live ? ui.p.text : ui.p.textDim);
            Ui.setTextIfChanged(units[slot], it.unit);
            setIfChanged(notes[slot], lastNote, slot, note);
            notes[slot].setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
            notes[slot].setTextColor(alert && !it.note.equals(note) ? ui.p.warn : it.simulated ? ui.simText() : ui.p.textDim);
        }
        // visibilidade final aplicada uma vez: nada de piscar INVISIBLE/VISIBLE a cada tique
        for (int slot = 0; slot < N; slot++) if (cards[slot].getVisibility() != slotVisibility[slot]) cards[slot].setVisibility(slotVisibility[slot]);
        for (int r = 0; r < gridRows.length; r++) gridRows[r].setVisibility(rowUsed[r] ? View.VISIBLE : View.GONE);
        if (deadN != shownDead) {
            shownDead = deadN;
            hiddenInfo.setText(deadN + " sem suporte (ocultos)");
            hiddenInfo.setVisibility(deadN > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void updateChart(List<ObdEngineView.Item> grid, boolean sim) {
        SensorCharts sc = SensorCharts.get();
        chart.set(sc.series(SensorCharts.Kind.RPM), sc.loadSeries(), System.currentTimeMillis(), sc.simulatedSeen() || sim);
        ObdEngineView.Item r = grid.get(0), l = grid.get(1);
        Ui.setTextIfChanged(chartLegend, "rpm " + r.value + " · carga " + l.value + (l.live ? "%" : ""));
    }

    /** 1 Hz: estado do enlace, protocolo confirmado (ATDPN), taxa de DATA e protocolo fixo. Só lê o provedor. */
    private void updateAdapter() {
        Obd2VehicleProvider p = ObdEngineView.provider();
        Obd2VehicleProvider.ObdInfo info = p == null ? null : p.lastInfo();
        ObdEngineView.AdapterState st = info == null ? ObdEngineView.adapterState(null, null, false, false)
                : ObdEngineView.adapterState(info.linkState, info.cause, info.adapterSynced, info.ecuResponding);
        Ui.setTextIfChanged(adState, st.text);
        // laranja só quando pede ação (bloqueado); desligado, conectando ou em espera são estados normais
        adState.setTextColor(st.good ? ui.p.ok : info != null && info.linkState == ObdLinkState.BLOCKED ? ui.p.warn : ui.p.textDim);
        ObdProtocolMemory pm = p == null ? null : p.protocolMemory();
        boolean ecu = info != null && info.ecuResponding;
        String proto = ObdEngineView.protocolText(pm == null ? null : pm.proto(), pm == null ? 0 : pm.count(), ecu);
        int pc = proto.indexOf(" · ");   // "confirmado por ATDPN..." fica fora da linha principal
        Ui.setTextIfChanged(adProto, "Protocolo: " + (pc > 0 ? proto.substring(0, pc) : proto));
        String simTag = p != null && p.isReplay() ? "SIMULADO · " : "";   // replay nunca passa por dado real
        String rate = ObdEngineView.rateLine(p == null ? null : p.metrics().rows(0L));
        int rc = rate.indexOf(" · ");
        Ui.setTextIfChanged(adRate, simTag + (rc > 0 ? rate.substring(0, rc) : rate));
        Ui.setTextIfChanged(adRecent, simTag + adSource + "\n" + (proto.length() > 0 ? "Protocolo: " + proto + "\n" : "") + rate + "\n" + recentText(p));
        Ui.setTextIfChanged(adCaps, simTag + ObdEngineView.capabilityText(p == null ? null : p.capabilities()));
        Ui.setTextIfChanged(adFixed, "Protocolo fixo (experimental): " + ObdEngineView.fixedText(pm != null && pm.fixedEnabled(),
                p != null && p.fixedProtoActive(), pm == null ? 0 : pm.count()));
    }

    /** Janelas recentes (só leitura de métricas; sem consulta à ECU). Sem provedor = "sem amostra". */
    private static String recentText(Obd2VehicleProvider p) {
        if (p == null) return ObdEngineView.recentLine(null, null);
        ObdPidMetrics.Recent w60 = p.signalRecent(60_000L);
        StringBuilder sb = new StringBuilder(ObdEngineView.recentLine(w60, p.signalRecent(300_000L)));
        ObdPidMetrics.Recent rpm = p.pidRecent("010C", 60_000L);
        ObdPidMetrics.Row rr = p.metrics().row("010C", 0L);
        sb.append('\n').append(ObdEngineView.recentPidLine("RPM", "010C", rpm, rr == null ? -1 : rr.p90));
        String alert = ObdEngineView.recentAlert(p.layers(), w60);
        if (!alert.isEmpty()) sb.append('\n').append(alert);
        return sb.toString();
    }
}
