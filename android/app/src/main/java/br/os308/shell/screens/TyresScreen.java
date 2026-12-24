package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitPacket;
import br.os308.shell.kit.TyreBook;
import br.os308.shell.kit.TyreText;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Tela "Pneus" (K13): quatro rodas à esquerda, ajuste da roda escolhida à direita. Só usa o hub que já existir. */
public final class TyresScreen extends Screen {
    private static final TyreBook.Wheel[] WHEELS = TyreBook.Wheel.values();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 500);
        }
    };
    private final LinearLayout[] cards = new LinearLayout[WHEELS.length];
    private final TextView[] pressure = new TextView[WHEELS.length];
    private final TextView[] state = new TextView[WHEELS.length];
    private final TextView[] verdict = new TextView[WHEELS.length];
    private final TextView[] detail = new TextView[WHEELS.length];
    /** O que faltava na última leitura com a tampinha posta. */
    private final Double[] lastMissing = new Double[WHEELS.length];
    private TextView head, plan, sim, editTitle, sensor, pairButton, useButton, message;
    private EditText target;
    private View editor, sideBox;
    private TextView editLocked;
    private TyreBook.Wheel editing = TyreBook.Wheel.DE;
    private TyreText.Pairing pairing;
    private String offered;
    private boolean targetLoaded;

    public TyresScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Pneus"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout top = ui.row();
        head = ui.label("");
        top.addView(head, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        sim = ui.simPill();
        sim.setVisibility(View.GONE);
        editLocked = ui.label("Edição disponível com o veículo parado");
        editLocked.setVisibility(View.GONE);
        top.addView(editLocked, ui.margins(ui.wrap(), 0, 0, 8, 0));
        top.addView(sim);
        root.addView(top, ui.matchW());
        plan = ui.text("", 17, ui.p.text, true);
        plan.setVisibility(View.GONE);
        root.addView(plan, ui.margins(ui.matchW(), 0, 4, 0, 0));

        LinearLayout body = ui.row();
        body.setGravity(Gravity.NO_GRAVITY);
        LinearLayout grid = ui.col();
        LinearLayout line = null;
        for (int i = 0; i < WHEELS.length; i++) {
            if (i % 2 == 0) {
                line = ui.row();
                line.setGravity(Gravity.NO_GRAVITY);
                grid.addView(line, ui.margins(Ui.vweight(1), 0, i == 0 ? 0 : 8, 0, 0));
            }
            final TyreBook.Wheel w = WHEELS[i];
            LinearLayout c = ui.card();
            c.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(6));
            c.setClickable(true);
            c.setOnClickListener(v -> select(w));
            LinearLayout name = ui.row();
            name.addView(ui.text(w.label, 15, ui.p.textDim, false),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            state[i] = ui.pill("", ui.p.textDim);
            name.addView(state[i]);
            c.addView(name, ui.matchW());
            pressure[i] = ui.big("", 38);
            c.addView(pressure[i]);
            verdict[i] = ui.text("", 15, ui.p.text, true);
            c.addView(verdict[i], ui.margins(ui.matchW(), 0, 2, 0, 0));
            detail[i] = ui.text("", 14, ui.p.textDim, false);
            c.addView(detail[i], ui.margins(ui.matchW(), 0, 4, 0, 0));
            cards[i] = c;
            line.addView(c, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1), 0, 0, 8, 0));
        }
        body.addView(grid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.6f));

        LinearLayout side = ui.col();
        LinearLayout panel = ui.card();
        panel.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        editor = panel;
        editTitle = ui.text("", 18, ui.p.text, true);
        panel.addView(editTitle);
        // o campo fica no alto para não sumir sob o teclado
        panel.addView(ui.label("Pressão certa a frio, da etiqueta do carro (psi)"), ui.margins(ui.matchW(), 0, 4, 0, 0));
        target = ui.field("psi");
        target.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));   // aceita vírgula
        target.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        target.setImeOptions(EditorInfo.IME_ACTION_DONE);
        target.setContentDescription("Pressão certa em psi");
        panel.addView(target, ui.margins(ui.matchW(), 0, 4, 0, 0));
        pair(panel, compact(ui.button("Salvar nesta roda", true, v -> save(false))),
                compact(ui.button("Salvar nas duas do eixo", false, v -> save(true))));
        message = ui.label("");
        panel.addView(message, ui.margins(ui.matchW(), 0, 4, 0, 0));
        sensor = ui.label("");
        panel.addView(sensor, ui.margins(ui.matchW(), 0, 6, 0, 0));
        pairButton = compact(ui.button("Parear sensor", false, v -> togglePairing()));
        pair(panel, pairButton, compact(ui.button("Esquecer sensor", false, v -> forget())));
        useButton = compact(ui.button("", true, v -> useOffered()));
        useButton.setVisibility(View.GONE);
        panel.addView(useButton, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sideBox = sv;
        side.addView(panel, ui.matchW());
        sv.addView(side);
        body.addView(sv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));

        root.addView(body, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        select(editing);
        return root;
    }

    private TextView compact(TextView b) {
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        ui.scaleText(b, 15);
        return b;
    }

    private void pair(LinearLayout parent, TextView a, TextView b) {
        LinearLayout r = ui.row();
        r.addView(a, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1), 0, 0, 3, 0));
        r.addView(b, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1), 3, 0, 0, 0));
        parent.addView(r, ui.margins(ui.matchW(), 0, 6, 0, 0));
    }

    @Override public void onShow() {
        targetLoaded = false;
        handler.removeCallbacks(tick);
        tick.run();
    }

    @Override public void onHide() {
        handler.removeCallbacks(tick);
        stopPairing();
    }

    @Override public void onVehicle(VehicleSnapshot s) { noteSpeed(s); }

    /** Entrega a velocidade do app ao kit (se ele existir). Valor segurado, vencido ou ausente não conta. */
    public static void noteSpeed(VehicleSnapshot s) {
        KitHub hub = KitHub.peek();
        if (hub == null || s == null || s.speedKmh == null || s.stale.contains("speed_kmh") || s.unavailable.contains("speed_kmh")
                || s.noData.contains("speed_kmh") || s.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return;
        hub.noteSpeed(s.speedKmh, s.simulated);
    }

    private void select(TyreBook.Wheel w) {
        editing = w;
        stopPairing();
        targetLoaded = false;
        for (int i = 0; i < cards.length; i++) {   // contorno, não fundo colorido: o texto mantém o contraste
            android.graphics.drawable.GradientDrawable g = ui.cardBg(ui.p.surface);
            if (i == w.ordinal()) g.setStroke(ui.dp(2), ui.p.accent);
            cards[i].setBackground(g);
        }
        editTitle.setText(w.label);
        target.setText("");
        message.setText("");
        refresh();
    }

    private void save(boolean axle) {
        KitHub hub = KitHub.peek();
        if (hub == null) { message.setText("Ligue em Ajustes > Avançado > Kit do carro."); return; }
        double v;
        try { v = Double.parseDouble(target.getText().toString().trim().replace(',', '.')); }
        catch (NumberFormatException bad) { message.setText("Digite em psi, de 15 a 60."); return; }
        if (!hub.tyreTarget(editing, v)) { message.setText("Recusado: em psi, de 15 a 60."); return; }
        if (axle) hub.tyreTarget(WHEELS[editing.ordinal() ^ 1], v);   // ordem DE,DD,TE,TD: o par do eixo
        message.setText(axle ? "Salvo nas duas do eixo." : "Salvo.");
        refresh();
    }

    private void togglePairing() {
        KitHub hub = KitHub.peek();
        if (pairing != null) { stopPairing(); refresh(); return; }
        if (hub == null || !hub.running()) { message.setText("Ligue em Ajustes > Avançado > Kit do carro."); return; }
        pairing = new TyreText.Pairing(MonoClock.ELAPSED.nowMs());
        message.setText("");
        refresh();
    }

    private void stopPairing() {
        pairing = null;
        offered = null;
        if (useButton != null) useButton.setVisibility(View.GONE);
    }

    private void useOffered() {
        KitHub hub = KitHub.peek();
        if (hub == null || offered == null) return;
        if (hub.pairTyre(editing, offered)) {
            lastMissing[editing.ordinal()] = null;
            stopPairing();
            message.setText("Sensor pareado.");
        } else {
            message.setText("Recusado: este sensor já está em outra roda.");
        }
        refresh();
    }

    private void forget() {
        KitHub hub = KitHub.peek();
        if (hub == null) return;
        stopPairing();
        hub.pairTyre(editing, null);
        lastMissing[editing.ordinal()] = null;
        message.setText("Sensor esquecido.");
        refresh();
    }

    /** Dirigindo: some só a edição; as quatro rodas seguem visíveis. O pareamento em curso continua (a tampinha fala com a roda girando). */
    private void lockEditor(boolean lock) {
        int v = lock ? View.GONE : View.VISIBLE;
        if (editor.getVisibility() == v) return;
        if (lock && target.hasFocus()) {
            ((android.view.inputmethod.InputMethodManager) ui.ctx().getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(target.getWindowToken(), 0);
            target.clearFocus();
        }
        editor.setVisibility(v);
        editLocked.setVisibility(lock ? View.VISIBLE : View.GONE);
        sideBox.setVisibility(lock ? View.GONE : View.VISIBLE);   // em condução as rodas usam a largura toda
    }

    private void refresh() {
        if (head == null) return;
        lockEditor(host.driveActive() && host.prefs().driveBlockConfig());
        KitHub hub = KitHub.peek();
        boolean running = hub != null && hub.running();
        long now = MonoClock.ELAPSED.nowMs();
        Boolean moving = running ? hub.moving(now) : null;
        Double[] missing = new Double[WHEELS.length];
        boolean anyHot = false, anyUnknown = false;
        for (int i = 0; i < WHEELS.length; i++) {
            TyreBook.Wheel w = WHEELS[i];
            if (!running) {
                set(pressure[i], TyreText.psi(null));
                set(verdict[i], "sem dado: kit desligado");
                set(detail[i], "");
                detail[i].setVisibility(View.GONE);
                badge(i, "kit desligado", ui.p.textDim);
                continue;
            }
            TyreBook book = hub.tyres();
            String id = book.sensor(w);
            long heard = id == null ? Long.MIN_VALUE : hub.store().tyreAt(id);
            TyreBook.State level = TyreText.effective(book.state(w, Boolean.TRUE.equals(moving), now), heard, now, moving, hub.movedAt());
            boolean live = level != TyreBook.State.NO_SENSOR && level != TyreBook.State.NO_SIGNAL;
            Double psi = live ? book.psi(w) : null;
            long parked = live ? hub.parkedMs(heard, now) : -1;
            boolean hot = TyreText.hot(parked);
            Double miss = TyreText.pressured(psi) ? book.missingPsi(w) : null;
            if (TyreText.pressured(psi)) lastMissing[i] = hot ? null : miss;
            missing[i] = miss;
            anyHot |= hot && miss != null;
            anyUnknown |= parked < 0 && miss != null;
            set(pressure[i], TyreText.psi(psi));
            set(verdict[i], TyreText.verdict(level, psi, miss, lastMissing[i], parked));
            String last = level == TyreBook.State.NO_SIGNAL && book.psi(w) != null ? " · última: " + TyreText.psi(book.psi(w)) : "";
            set(detail[i], id == null ? "" : TyreText.detail(live ? book.tempC(w) : null, book.battery(w)) + TyreText.trend(live ? book.weeklyTrend(w) : null)
                    + "\n" + TyreText.age(heard, now) + last);
            detail[i].setVisibility(id == null ? View.GONE : View.VISIBLE);
            seal(i, level, miss, hot, parked);
        }
        sim.setVisibility(running && hub.tyresSimulated() ? View.VISIBLE : View.GONE);
        set(head, !running ? "Kit desligado: ligue em Ajustes > Avançado > Kit do carro."
                : hub.store().allowedId("can") == null ? "Autorize o módulo CAN em Mais > Kit do carro."
                : "Toque na roda para ajustar. As tampinhas medem a temperatura delas, não a do ar.");
        String calibration = TyreText.calibration(missing, anyHot, anyUnknown);
        set(plan, calibration == null ? "" : calibration);
        plan.setVisibility(calibration == null ? View.GONE : View.VISIBLE);

        String current = hub == null ? null : hub.tyres().sensor(editing);
        set(sensor, current == null ? "Sem sensor nesta roda." : "Sensor " + current);
        if (!targetLoaded && hub != null) {   // só ao escolher a roda: o tique não sobrescreve o que está sendo digitado
            double t = hub.tyreTarget(editing);
            if (t > 0 && target.length() == 0) target.setText(t == Math.rint(t) ? String.valueOf((long) t) : String.valueOf(t));
            targetLoaded = true;
        }
        set(pairButton, pairing == null ? "Parear sensor" : "Cancelar pareamento");
        if (pairing != null) offer(hub, running);
    }

    /** Selo curto; a frase completa de {@link TyreText#verdict} fica abaixo. Verde só a frio e no certo. */
    private void seal(int i, TyreBook.State level, Double miss, boolean hot, long parked) {
        switch (level) {
            case NO_SENSOR: badge(i, "sem sensor", ui.p.textDim); return;
            case NO_SIGNAL: badge(i, "sem sinal", ui.p.textDim); return;
            case CAP_OFF: badge(i, "solta ou vazio", ui.p.bad); return;
            case LEAKING: badge(i, "vazando", ui.p.bad); return;
            case CRITICAL: badge(i, "muito baixo", ui.p.bad); return;
            case LOW: badge(i, "baixo", ui.p.warn); return;
            default:
        }
        if (hot) badge(i, "pneu quente", ui.p.textDim);
        else if (level == TyreBook.State.NO_TARGET || miss == null) badge(i, "sem julgar", ui.p.textDim);
        else if (parked < 0) badge(i, "meça a frio", ui.p.textDim);
        else if (Math.abs(miss) < 0.5) badge(i, "no certo", ui.p.ok);
        else badge(i, miss > 0 ? "faltando" : "sobrando", ui.p.accent);
    }

    private void badge(int i, String text, int color) {
        set(state[i], text);
        ui.setPill(state[i], color);
    }

    private void offer(KitHub hub, boolean running) {
        if (!running) { stopPairing(); return; }
        for (KitPacket.Tyre t : hub.store().tyres()) pairing.observe(t.id, t.kpa, hub.store().tyreAt(t.id));
        List<String> found = pairing.candidates();
        offered = null;
        String taken = null;
        for (String id : found) {
            TyreBook.Wheel owner = null;
            for (TyreBook.Wheel w : WHEELS) if (w != editing && id.equals(hub.tyres().sensor(w))) owner = w;
            if (owner == null) offered = id;   // o mais recente que caiu
            else taken = "O sensor " + id + " já está na " + TyreText.where(owner) + ": recusado.";
        }
        useButton.setVisibility(offered == null ? View.GONE : View.VISIBLE);
        if (offered != null) set(useButton, "Usar sensor " + offered);
        set(message, offered != null ? "Pressão caiu a zero neste sensor." : taken != null ? taken : TyreText.PAIR_HELP);
    }

    private static void set(TextView v, String text) {
        Ui.setTextIfChanged(v, text);
    }
}
