package br.os308.shell.screens;

import android.graphics.Rect;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.CarDiary;
import br.os308.shell.vehicle.MaintenancePlan;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

/**
 * Indicadores de manutenção (óleo, filtro de ar, velas, correia, pneus, revisão). Esquerda: situação de cada item;
 * direita: editor do item escolhido (último serviço em km e data, intervalo em km e meses). Os intervalos padrão são
 * PREMISSAS do projeto: o manual do proprietário manda. A parte em km só calcula com hodômetro REAL (CAN) atual.
 */
public final class MaintenanceScreen extends Screen {
    private LinearLayout listBox;
    private TextView odoTxt, diary, editTitle;   // diary (C24): próximo serviço por km e por data num só olhar
    private EditText lastKm, lastDate, intKm, intMonths;
    private String editing;
    private int shownLevelHash = Integer.MIN_VALUE;
    private View rootView;
    private ScrollView formScroll;
    private boolean imeUp;   // teclado visível: navegação (segmentos/dock) escondida para sobrar altura ao formulário
    private final Rect frame = new Rect();   // reutilizados: nada de alocação a cada layout
    private final android.graphics.Point realSize = new android.graphics.Point();
    private final int[] loc = new int[2];
    private final ViewTreeObserver.OnGlobalLayoutListener imeWatcher = this::onLayoutChanged;

    public MaintenanceScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Manutenção"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        left.addView(ui.text("Manutenção", 22, ui.p.text, true));
        odoTxt = ui.label("");
        ui.scaleText(odoTxt, 14);
        left.addView(odoTxt, ui.margins(ui.matchW(), 0, 2, 0, 6));
        diary = ui.label("");   // C24: diário — o mais perto do vencimento por km e por data
        ui.scaleText(diary, 14);
        left.addView(diary, ui.margins(ui.matchW(), 0, 2, 0, 6));
        listBox = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(listBox);
        left.addView(sv, Ui.vweight(1));
        TextView note = ui.label(MaintenancePlan.NOTE);
        ui.scaleText(note, 14);
        left.addView(note, ui.margins(ui.matchW(), 4, 0, 0, 0));
        root.addView(left, ui.margins(Ui.weight(1.3f), 0, 0, 12, 0));

        // Coluna direita: título fixo, campos rolando e o botão Salvar FIXO no rodapé (sempre acima do teclado)
        LinearLayout right = ui.card();
        editTitle = ui.text("Escolha um item", 20, ui.p.text, true);
        right.addView(editTitle);
        LinearLayout form = ui.col();
        lastKm = field("Hodômetro no último serviço (km)", "km", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lastDate = field("Data do último serviço (dd/mm/aaaa)", "dd/mm/aaaa", InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        intKm = field("Intervalo (km), vazio = sem", "vazio = sem", InputType.TYPE_CLASS_NUMBER);
        intMonths = field("Intervalo (meses), vazio = sem", "vazio = sem", InputType.TYPE_CLASS_NUMBER);
        intMonths.setImeOptions(EditorInfo.IME_ACTION_DONE);   // último campo: o botão do teclado fecha o IME
        form.addView(pairRow("Último serviço (km)", lastKm, "Data do serviço", lastDate), ui.margins(ui.matchW(), 0, 6, 0, 0));
        form.addView(pairRow("Intervalo (km)", intKm, "Intervalo (meses)", intMonths), ui.margins(ui.matchW(), 0, 8, 0, 0));
        form.addView(ui.button("Voltar aos intervalos padrão", false, v -> resetDefaults()), ui.margins(ui.matchW(), 0, 12, 0, 0));
        formScroll = new ScrollView(ui.ctx());
        formScroll.setClipToPadding(false);
        formScroll.setVerticalScrollBarEnabled(true);
        formScroll.setScrollbarFadingEnabled(false);   // barra sempre visível: indica que há mais campos abaixo
        formScroll.addView(form);
        right.addView(formScroll, Ui.vweight(1));
        LinearLayout foot = ui.row();   // fora da rolagem: as duas ações ficam sempre à vista
        TextView done = ui.button("Feito agora", false, v -> doneNow());
        done.setContentDescription("Feito agora (hoje e hodômetro atual)");
        foot.addView(done, ui.margins(Ui.weight(1f), 0, 0, 8, 0));
        foot.addView(ui.button("Salvar", true, v -> save()), Ui.weight(1f));
        right.addView(foot, ui.margins(ui.matchW(), 0, 8, 0, 0));
        root.addView(right, Ui.weight(1f));
        rootView = root;
        return root;
    }

    private EditText field(String description, String hint, int type) {
        EditText e = ui.field(hint);
        e.setContentDescription(description);   // sonda vc42: campo vazio sem rótulo acessível
        e.setInputType(type);
        // ao focar, rola até o campo ficar visível (o IME reduz a janela com adjustResize)
        e.setOnFocusChangeListener((v, has) -> { if (has) v.post(() -> scrollToField(v)); });
        return e;
    }

    /** Dois campos lado a lado, cada um com o rótulo em cima (o campo preenchido perde a dica). */
    private LinearLayout pairRow(String leftLabel, EditText left, String rightLabel, EditText right) {
        LinearLayout row = ui.row();
        row.setBaselineAligned(false);
        row.addView(labelled(leftLabel, left), ui.margins(Ui.weight(1f), 0, 0, 8, 0));
        row.addView(labelled(rightLabel, right), Ui.weight(1f));
        return row;
    }

    private LinearLayout labelled(String name, EditText e) {
        LinearLayout c = ui.col();
        c.addView(ui.label(name));
        c.addView(e, ui.margins(ui.matchW(), 0, 4, 0, 0));
        return c;
    }

    private void scrollToField(View f) {
        if (formScroll == null || !f.isAttachedToWindow()) return;
        f.requestRectangleOnScreen(new Rect(0, 0, f.getWidth(), f.getHeight() + ui.dp(8)), false);
    }

    /**
     * Detecta o IME pela área visível da janela (API 25: sem WindowInsets do IME) e libera altura escondendo só a navegação
     * (a barra superior com o rótulo SIMULADO fica). Em tela cheia/imersivo o adjustResize é ignorado pelo framework: então o
     * formulário também ganha padding inferior = quanto da sua base está sob o teclado (0 quando a janela já foi redimensionada).
     */
    private void onLayoutChanged() {
        if (rootView == null) return;
        View top = rootView.getRootView();
        top.getWindowVisibleDisplayFrame(frame);
        host.getWindowManager().getDefaultDisplay().getRealSize(realSize);
        boolean up = realSize.y - frame.bottom > ui.dp(160);   // barra de sistema ~48 dp; teclado numérico/alfa ≥ 200 dp
        rootView.getLocationOnScreen(loc);
        int under = up ? Math.max(0, loc[1] + rootView.getHeight() - frame.bottom) : 0;
        if (under != rootView.getPaddingBottom()) rootView.setPadding(rootView.getPaddingLeft(), rootView.getPaddingTop(), rootView.getPaddingRight(), under);
        if (up == imeUp) return;
        imeUp = up;
        host.setNavChromeVisible(!up);
        if (up) {
            View f = rootView.findFocus();
            if (f != null) f.post(() -> scrollToField(f));
        }
    }

    @Override public void onShow() {
        // somente enquanto esta tela está visível: o resto do app segue em adjustPan
        host.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        if (rootView != null) {
            rootView.getViewTreeObserver().removeOnGlobalLayoutListener(imeWatcher);   // idempotente (onResume repete onShow)
            rootView.getViewTreeObserver().addOnGlobalLayoutListener(imeWatcher);
        }
        if (listBox != null) { shownLevelHash = Integer.MIN_VALUE; refresh(); }
    }

    @Override public void onHide() {
        if (rootView != null && rootView.getViewTreeObserver().isAlive()) rootView.getViewTreeObserver().removeOnGlobalLayoutListener(imeWatcher);
        if (imeUp) { imeUp = false; host.setNavChromeVisible(true); }
        if (rootView != null) rootView.setPadding(rootView.getPaddingLeft(), rootView.getPaddingTop(), rootView.getPaddingRight(), 0);
        host.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
    }

    @Override public void onVehicle(VehicleSnapshot s) { if (listBox != null) refresh(); }

    private void refresh() {
        MaintenancePlan plan = BoardFeed.get().maintenance();
        long now = System.currentTimeMillis();
        Double odo = BoardFeed.get().model().odometerKm(now);
        odoTxt.setText(odo == null ? "Hodômetro: indisponível (sem leitura REAL do CAN agora); a parte em km não é calculada, a de datas sim."
                : "Hodômetro (CAN): " + BoardModel.formatDec(odo, 0) + " km");
        if (plan == null) {
            odoTxt.setText("Plano de manutenção indisponível");
            Ui.setTextIfChanged(diary, "Diário indisponível (armazenamento não iniciado)");
            return;
        }
        List<MaintenancePlan.Status> all = plan.evaluateAll(odo, now);
        Ui.setTextIfChanged(diary, CarDiary.nextService(all).text());   // C24: sem hodômetro real, nada de data prometida
        StringBuilder sig = new StringBuilder();
        for (MaintenancePlan.Status s : all) sig.append(s.level).append(s.text()).append(s.item.defaults).append(s.item.lastMs);
        int hash = sig.toString().hashCode();
        if (hash == shownLevelHash) return;   // nada mudou: não reconstruir
        shownLevelHash = hash;
        listBox.removeAllViews();
        for (MaintenancePlan.Status s : all) addRow(s);
    }

    private void addRow(MaintenancePlan.Status st) {
        MaintenancePlan.Item it = st.item;
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(72));
        row.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        boolean sel = it.id.equals(editing);
        row.setBackground(ui.round(sel ? Palette.withAlpha(ui.p.accent, 0x40) : Palette.withAlpha(ui.p.text, 14), 12));
        row.setOnClickListener(v -> select(it.id));
        int col = st.level == MaintenancePlan.Level.DUE || st.level == MaintenancePlan.Level.INVALID ? ui.p.warn
                : st.level == MaintenancePlan.Level.SOON ? ui.p.accent : st.level == MaintenancePlan.Level.OK ? ui.p.ok : ui.p.textDim;
        row.addView(ui.iconBadge(icon(it.id), col, 40));
        LinearLayout body = ui.col();
        LinearLayout head = ui.row();
        head.addView(ui.text(it.label, 17, ui.p.text, true), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(ui.pill(levelText(st.level), col), ui.margins(ui.wrap(), 8, 0, 0, 0));
        body.addView(head, ui.matchW());
        body.addView(ui.text(st.text(), 14, ui.p.text, false), ui.matchW());
        String last = (it.lastKm == null ? "km —" : BoardModel.formatDec(it.lastKm, 0) + " km") + " · " + MaintenancePlan.formatDate(it.lastMs);
        String iv = (it.intervalKm == null ? "—" : it.intervalKm + " km") + " / " + (it.intervalMonths == null ? "—" : it.intervalMonths + " meses")
                + (it.defaults ? " (padrão do projeto, premissa)" : " (definido por você)");
        body.addView(ui.label("Último: " + last + "  ·  Intervalo: " + iv), ui.matchW());
        row.addView(body, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f), 10, 0, 0, 0));   // altura do conteúdo: preencher cortava a última linha
        listBox.addView(row, ui.margins(ui.matchW(), 0, 0, 0, 6));
    }

    private static Icon.Kind icon(String id) {
        switch (id) {
            case "oil": return Icon.Kind.ENGINE;
            case "air_filter": return Icon.Kind.FAN;
            case "spark_plugs": return Icon.Kind.BATTERY;
            case "timing_belt": return Icon.Kind.WHEEL;
            case "tires": return Icon.Kind.TYRE;
            default: return Icon.Kind.WRENCH;
        }
    }

    private static String levelText(MaintenancePlan.Level l) {
        switch (l) {
            case OK: return "em dia";
            case SOON: return "em breve";
            case DUE: return "VENCIDO";
            case INVALID: return "conferir";
            default: return "sem dados";
        }
    }

    private void select(String id) {
        MaintenancePlan plan = BoardFeed.get().maintenance();
        MaintenancePlan.Item it = plan == null ? null : plan.item(id);
        if (it == null) return;
        editing = id;
        editTitle.setText(it.label);
        lastKm.setText(it.lastKm == null ? "" : String.valueOf(Math.round(it.lastKm)));
        lastDate.setText(it.lastMs <= 0 ? "" : MaintenancePlan.formatDate(it.lastMs));
        intKm.setText(it.intervalKm == null ? "" : String.valueOf(it.intervalKm));
        intMonths.setText(it.intervalMonths == null ? "" : String.valueOf(it.intervalMonths));
        shownLevelHash = Integer.MIN_VALUE;
        refresh();
    }

    private static Double num(EditText e) throws NumberFormatException {
        String t = e.getText().toString().trim().replace(',', '.');
        if (t.isEmpty()) return null;
        double d = Double.parseDouble(t);
        if (Double.isNaN(d) || Double.isInfinite(d)) throw new NumberFormatException();
        return Double.valueOf(d);
    }

    private void save() {
        MaintenancePlan plan = BoardFeed.get().maintenance();
        MaintenancePlan.Item cur = plan == null || editing == null ? null : plan.item(editing);
        if (cur == null) {
            toast("Escolha um item na lista");
            return;
        }
        try {
            Double km = num(lastKm), ik = num(intKm), im = num(intMonths);
            String d = lastDate.getText().toString().trim();
            long ms = d.isEmpty() ? 0 : MaintenancePlan.parseDate(d);
            if (ms < 0) {
                toast("Data inválida: use dd/mm/aaaa");
                return;
            }
            Integer ikm = ik == null ? null : Integer.valueOf((int) Math.round(ik)), imo = im == null ? null : Integer.valueOf((int) Math.round(im));
            MaintenancePlan.Item n = cur.withLast(km, ms);
            boolean sameInt = (ikm == null ? cur.intervalKm == null : ikm.equals(cur.intervalKm)) && (imo == null ? cur.intervalMonths == null : imo.equals(cur.intervalMonths));
            if (!sameInt) n = n.withInterval(ikm, imo);
            if (!plan.update(n)) {
                toast("Valores inválidos: " + n.validate());
                return;
            }
            toast("Salvo");
            shownLevelHash = Integer.MIN_VALUE;
            refresh();
        } catch (NumberFormatException ex) {
            toast("Número inválido");
        }
    }

    private void doneNow() {
        MaintenancePlan plan = BoardFeed.get().maintenance();
        MaintenancePlan.Item cur = plan == null || editing == null ? null : plan.item(editing);
        if (cur == null) {
            toast("Escolha um item na lista");
            return;
        }
        long now = System.currentTimeMillis();
        Double odo = BoardFeed.get().model().odometerKm(now);   // só hodômetro REAL e atual; senão o km fica em branco
        plan.update(MaintenancePlan.markDone(cur, odo, now));   // sem odômetro real mantém o km anterior
        toast(odo == null ? "Data registrada; sem hodômetro real agora (km anterior mantido): informe o km no campo e salve" : "Registrado com o hodômetro atual");
        select(cur.id);
    }

    private void resetDefaults() {
        MaintenancePlan plan = BoardFeed.get().maintenance();
        if (plan == null || editing == null || !plan.resetIntervals(editing)) {
            toast("Escolha um item na lista");
            return;
        }
        select(editing);
    }

    private void toast(String m) { Toast.makeText(host, m, Toast.LENGTH_LONG).show(); }
}
