package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.adas.RearHub;
import br.os308.shell.kit.KitCompare;
import br.os308.shell.kit.KitGate;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitSignal;
import br.os308.shell.kit.KitStore;
import br.os308.shell.kit.KitView;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

/** Tela "Kit do carro" (K08): módulos, ofertas e sinais. Usar um sinal é por toque (K09); 2 Hz só com a tela visível. IP nunca aparece. */
public final class KitScreen extends Screen {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 500);
        }
    };
    private final KitSignal[] signals = KitSignal.values();
    private final Ui.DataRow[] rows = new Ui.DataRow[signals.length];
    private final TextView[] states = new TextView[signals.length], inUse = new TextView[signals.length];
    private final TextView[] noteRows = new TextView[signals.length];
    private final LinearLayout[] groupCards = new LinearLayout[KitView.GROUPS.length];
    private final LinearLayout[] groupClosed = new LinearLayout[KitView.GROUPS.length];
    /** As linhas de cada grupo existem uma vez só: ficam no cartão (com dado) ou dentro do bloco recolhido (sem dado). */
    private final LinearLayout[] groupBodies = new LinearLayout[KitView.GROUPS.length], groupHolders = new LinearLayout[KitView.GROUPS.length];
    private final TextView[] groupCounts = new TextView[KitView.GROUPS.length];
    private final int[] groupTotal = new int[KitView.GROUPS.length], groupData = new int[KitView.GROUPS.length];
    private Ui.ToggleRow reader;
    private final boolean[] groupOpen = new boolean[KitView.GROUPS.length];
    private final LinearLayout[] nodeCards = new LinearLayout[KitView.NODES.length];
    private final TextView[] nodeStates = new TextView[KitView.NODES.length];
    private final TextView[] nodeRows = new TextView[KitView.NODES.length];
    private LinearLayout offState, noneState;
    private final TextView[] offers = new TextView[KitView.NODES.length];
    private final String[] offerIds = new String[KitView.NODES.length];
    private final String[] confirm = new String[KitView.NODES.length];
    private TextView head, sim, error, front;
    /** K09: botão por sinal, resposta curta e prazo do segundo toque ("conferi no painel"). */
    private static final long PANEL_MS = 30_000;
    private final TextView[] useButtons = new TextView[signals.length];
    private final String[] notes = new String[signals.length];
    private final long[] noteAt = new long[signals.length], panelAt = new long[signals.length];

    public KitScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Kit do carro"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout top = ui.row();
        head = ui.pill("", ui.p.textDim);
        top.addView(head, ui.wrap());
        sim = ui.simPill();
        sim.setVisibility(View.GONE);
        top.addView(sim, ui.margins(ui.wrap(), 8, 0, 0, 0));
        error = ui.pill("", ui.p.warn);
        error.setVisibility(View.GONE);
        top.addView(error, ui.margins(ui.wrap(), 8, 0, 0, 0));
        root.addView(top, ui.matchW());
        reader = ui.toggleRow("Ler o motor pelo leitor", null, false, v -> toggleReader());   // K10
        reader.view.setBackground(ui.cardBg(ui.p.surface));
        reader.view.setPadding(ui.dp(18), ui.dp(6), ui.dp(18), ui.dp(6));
        root.addView(reader.view, ui.margins(ui.matchW(), 0, 8, 0, 0));

        offState = ui.empty(Icon.Kind.CHIP, KitView.OFF, "Ligue o kit em Ajustes e volte a esta tela.");
        offState.setVisibility(View.GONE);
        root.addView(offState, ui.matchW());
        noneState = ui.empty(Icon.Kind.CHIP, "Nenhum módulo no ar",
                "Ligue o módulo e aguarde o pedido de autorização nesta tela.");
        noneState.setVisibility(View.GONE);
        root.addView(noneState, ui.matchW());

        LinearLayout nodes = ui.row();
        nodes.setGravity(Gravity.NO_GRAVITY);
        LinearLayout[] half = {ui.col(), ui.col()};   // em pé, os quatro módulos empurravam os sinais para fora da tela
        for (int i = 0; i < KitView.NODES.length; i++) {
            final int n = i;
            LinearLayout card = ui.card();
            LinearLayout line = ui.row();
            line.addView(ui.iconBadge(Icon.Kind.CHIP, ui.p.accent, 36));
            line.addView(ui.text(KitView.nodeName(KitView.NODES[i]), 18, ui.p.text, true),
                    ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 12, 0, 8, 0));
            nodeStates[i] = ui.pill("", ui.p.textDim);
            line.addView(nodeStates[i], ui.wrap());
            card.addView(line, ui.matchW());
            nodeRows[i] = ui.label("");
            card.addView(nodeRows[i], ui.margins(ui.matchW(), 0, 6, 0, 0));
            offers[i] = compact(ui.button("", true, v -> authorize(n)));
            offers[i].setVisibility(View.GONE);
            card.addView(offers[i], ui.margins(ui.matchW(), 0, 8, 0, 0));
            card.setVisibility(View.GONE);
            nodeCards[i] = card;
            half[i % 2].addView(card, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        nodes.addView(half[0], ui.margins(Ui.weight(1), 0, 0, 4, 0));
        nodes.addView(half[1], ui.margins(Ui.weight(1), 4, 0, 0, 0));
        root.addView(nodes, ui.matchW());

        LinearLayout columns = ui.row();
        columns.setGravity(Gravity.NO_GRAVITY);
        LinearLayout[] column = {ui.col(), ui.col()};
        int[] weight = new int[column.length];
        for (int g = 0; g < KitView.GROUPS.length; g++) {
            int count = 0;
            for (KitSignal s : signals) if (KitView.group(s) == g) count++;
            if (count == 0) continue;   // grupo sem sinal no kit: nada a mostrar
            int side = weight[0] <= weight[1] ? 0 : 1;
            weight[side] += count;
            LinearLayout card = ui.card();
            card.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(8));
            LinearLayout title = ui.row();
            title.addView(ui.section(KitView.GROUPS[g]), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            groupCounts[g] = ui.label("");
            title.addView(groupCounts[g], ui.wrap());
            card.addView(title, ui.matchW());
            final LinearLayout body = ui.col(), holder = ui.col();
            groupTotal[g] = count;
            boolean first = true;
            for (int i = 0; i < signals.length; i++) {
                if (KitView.group(signals[i]) != g) continue;
                if (!first) body.addView(ui.divider());
                first = false;
                body.addView(signalView(i), ui.matchW());
            }
            groupBodies[g] = body;
            groupHolders[g] = holder;
            holder.addView(body, ui.matchW());
            card.setVisibility(View.GONE);
            groupCards[g] = card;
            column[side].addView(card, ui.margins(ui.matchW(), 0, 8, 0, 0));
            LinearLayout closed = ui.details(KitView.GROUPS[g] + " · 0 de " + count + " com dado", () -> holder);
            closed.setBackground(ui.cardBg(ui.p.surface));
            closed.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            groupClosed[g] = closed;
            column[side].addView(closed, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        columns.addView(column[0], ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 0, 0, 4, 0));
        columns.addView(column[1], ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), 4, 0, 0, 0));
        root.addView(columns, ui.matchW());

        LinearLayout radar = ui.card();
        radar.addView(ui.section("Radar da frente (só conta, não avisa)"), ui.matchW());   // K16
        front = ui.text("", 16, ui.p.text, false);
        radar.addView(front, ui.margins(ui.matchW(), 0, 8, 0, 0));
        root.addView(radar, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        return sv;
    }

    /** Uma linha de sinal: nome, hoje e valor do kit; selos e botão embaixo; resposta ao toque por último. */
    private View signalView(int i) {
        LinearLayout box = ui.col();
        Ui.DataRow row = ui.dataRow(signals[i].label);
        row.note.setVisibility(View.VISIBLE);
        ui.scaleText(row.value, 26);
        rows[i] = row;
        box.addView(row.view, ui.matchW());
        LinearLayout foot = ui.row();
        LinearLayout pills = ui.col();
        states[i] = ui.pill("", ui.p.textDim);
        pills.addView(states[i], ui.wrap());
        inUse[i] = ui.pill("em uso", ui.p.accent);
        inUse[i].setVisibility(View.GONE);
        pills.addView(inUse[i], ui.margins(ui.wrap(), 0, 4, 0, 0));
        foot.addView(pills, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        useButtons[i] = compact(ui.button("Usar este sinal", false, v -> use(i)));
        useButtons[i].setVisibility(View.GONE);
        foot.addView(useButtons[i], ui.margins(ui.wrap(), 8, 0, 0, 0));
        box.addView(foot, ui.margins(ui.matchW(), 0, 0, 0, 6));
        noteRows[i] = ui.label("");
        noteRows[i].setTextColor(ui.p.text);
        noteRows[i].setVisibility(View.GONE);
        box.addView(noteRows[i], ui.margins(ui.matchW(), 0, 0, 0, 8));
        return box;
    }

    private TextView compact(TextView b) {
        b.setMinHeight(ui.dp(48));
        b.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        ui.scaleText(b, 16);
        return b;
    }

    private static void show(View v, boolean visible) {
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    @Override public void onShow() {
        handler.removeCallbacks(tick);
        tick.run();
    }

    @Override public void onHide() {
        handler.removeCallbacks(tick);
        for (int i = 0; i < confirm.length; i++) confirm[i] = null;
        for (int i = 0; i < signals.length; i++) { notes[i] = null; panelAt[i] = 0; }
    }

    private void toggleReader() {
        boolean on = !KitHub.obdReader(host.prefs());
        if (KitHub.enabled(host.prefs())) KitHub.get(host.getApplicationContext()).setObdReader(on);
        else host.prefs().putBool(KitHub.KEY_OBD_READER, on);   // kit desligado: vale quando ligar
        refresh();
    }

    private void authorize(int n) {
        KitHub hub = KitHub.peek();
        String id = offerIds[n];
        if (hub == null || id == null) return;
        String node = KitView.NODES[n];
        if (KitView.needsConfirm(hub.store().allowedId(node), id) && !id.equals(confirm[n])) {
            confirm[n] = id;
        } else {
            confirm[n] = null;
            hub.authorize(node, id);
        }
        refresh();
    }

    private void refresh() {
        if (head == null) return;
        boolean enabled = KitHub.enabled(host.prefs());
        KitHub hub = enabled ? KitHub.get(host.getApplicationContext()) : null;
        KitStore store = hub == null ? null : hub.store();
        long now = MonoClock.ELAPSED.nowMs();
        boolean simulated = false;
        int online = 0;
        boolean anyOffer = false;
        Map<String, String> offered = store == null ? null : store.offers();
        for (int i = 0; i < KitView.NODES.length; i++) {
            String id = KitView.NODES[i];
            KitStore.Node node = store == null ? null : store.node(id);
            boolean up = node != null && hub.running() && store.online(id, now);
            if (node == null) {
                set(nodeRows[i], "");
            } else {
                if (up) {
                    online++;
                    simulated |= node.simulated;
                }
                // status é lido por chave no store (cópia sincronizada)
                java.util.Map<String, String> st = new java.util.HashMap<>();
                for (String k : new String[] {"a_kbps", "b_kbps", "k"}) st.put(k, store.status(id, k));
                String line = KitView.nodeLine(id, up, node.firmware, node.lost, node.restarts, st);
                String prefix = KitView.nodeName(id) + ": ";   // o nome já está no topo do cartão
                set(nodeRows[i], line.startsWith(prefix) ? line.substring(prefix.length()) : line);
            }
            offerIds[i] = offered == null ? null : offered.get(id);
            anyOffer |= offerIds[i] != null;
            if (offerIds[i] == null) {
                offers[i].setVisibility(View.GONE);
            } else {
                offers[i].setVisibility(View.VISIBLE);
                set(offers[i], offerIds[i].equals(confirm[i]) ? "Toque de novo para trocar o módulo autorizado"
                        : KitView.offer(id, offerIds[i]));
            }
            set(nodeStates[i], node == null ? "aguardando autorização" : up ? "no ar" : "fora do ar");
            ui.setPill(nodeStates[i], node == null ? ui.p.accent : up ? ui.p.ok : ui.p.textDim);
            show(nodeRows[i], node != null);
            show(nodeCards[i], node != null || offerIds[i] != null);
        }
        set(head, KitView.header(enabled, online));
        ui.setPill(head, online > 0 ? ui.p.accent : ui.p.textDim);
        show(offState, !enabled);
        show(noneState, enabled && online == 0 && !anyOffer);   // com pedido pendente, o botão fica no alto
        set(front, RearHub.frontText(host.prefs()));

        boolean useReader = KitHub.obdReader(host.prefs());
        if (reader.on() != useReader) reader.set(useReader);
        reader.note(hub != null && hub.obdViaReader() ? "Motor agora pelo leitor."
                : useReader ? "Motor pela fonte de sempre: o leitor assume quando a linha K responder firme." : "");
        String err = hub == null ? null : hub.lastError();
        set(error, err == null || err.isEmpty() ? "" : "Falha na escuta do kit");   // o texto cru pode trazer IP
        show(error, error.length() > 0);

        VehicleSnapshot can = VehicleApi.get().lastCan(), obd = VehicleApi.get().lastObd();
        long obdNow = MonoClock.SYSTEM.nowMs();
        java.util.Arrays.fill(groupOpen, false);
        java.util.Arrays.fill(groupData, 0);
        for (int i = 0; i < signals.length; i++) {
            KitSignal s = signals[i];
            if (store == null) {
                set(rows[i].value, KitView.NONE);
                set(rows[i].note, "");
                states[i].setVisibility(View.GONE);
                inUse[i].setVisibility(View.GONE);
                noteRows[i].setVisibility(View.GONE);
                useButtons[i].setVisibility(View.GONE);
                continue;
            }
            KitStore.Reading r = store.read(s, now);
            Double kit = hub.running() ? r.value : null;
            simulated |= kit != null && r.simulated;
            Double today = KitHub.reference(s, can, obd, obdNow);
            boolean todaySim = today == null;
            if (todaySim) today = KitHub.today(s, can, obd, obdNow);
            boolean on = hub.gate().mode(s) == KitGate.Mode.ON;
            KitCompare c = hub.gate().compare(s);
            KitCompare.Verdict verdict = c.verdict();
            boolean noted = notes[i] != null && now - noteAt[i] <= PANEL_MS;
            set(rows[i].value, KitView.value(s, kit));
            set(rows[i].note, KitView.todayText(s, today, todaySim) + (kit != null && r.simulated ? " · kit SIMULADO" : ""));
            states[i].setVisibility(View.VISIBLE);
            set(states[i], KitView.verdict(s, verdict, c.pairs(), c.toggles(), c.p90()));
            ui.setPill(states[i], verdict == KitCompare.Verdict.MATCH ? ui.p.ok : verdict == KitCompare.Verdict.DIVERGES ? ui.p.warn
                    : verdict == KitCompare.Verdict.COLLECTING ? ui.p.accent : ui.p.textDim);
            show(inUse[i], on);
            set(noteRows[i], noted ? notes[i] : "");
            show(noteRows[i], noted);
            show(useButtons[i], on || (kit != null && s.net != KitSignal.Net.K));
            set(useButtons[i], on ? "Parar de usar" : "Usar este sinal");
            groupOpen[KitView.group(s)] |= kit != null || today != null || on || noted;
            if (kit != null || today != null) groupData[KitView.group(s)]++;
        }
        for (int g = 0; g < groupCards.length; g++) {
            if (groupCards[g] == null) continue;
            set(groupCounts[g], groupData[g] + " de " + groupTotal[g] + " com dado");
            LinearLayout home = groupOpen[g] ? groupCards[g] : groupHolders[g];
            if (groupBodies[g].getParent() != home) {   // só quando o grupo ganha ou perde dado
                ((LinearLayout) groupBodies[g].getParent()).removeView(groupBodies[g]);
                home.addView(groupBodies[g], ui.matchW());
            }
            show(groupCards[g], groupOpen[g]);
            show(groupClosed[g], !groupOpen[g]);
        }
        show(sim, simulated);
    }

    private static void set(TextView v, String text) {
        Ui.setTextIfChanged(v, text);
    }

    /** Liga com o carro parado; desligar volta à fonte de hoje e é aceito sempre. */
    private void use(int i) {
        KitHub hub = KitHub.peek();
        if (hub == null) return;
        KitSignal s = signals[i];
        long now = MonoClock.ELAPSED.nowMs();
        if (hub.gate().mode(s) == KitGate.Mode.ON) {
            hub.turnOff(s);
            say(i, "Voltou para a fonte de hoje.", now);
        } else {
            Boolean parked = BoardFeed.get().parked();
            if (!Boolean.TRUE.equals(parked)) {
                say(i, parked == null ? "Não sei se o carro está parado: falta velocidade." : "Só com o carro parado.", now);
            } else {
                boolean seen = panelAt[i] != 0 && now - panelAt[i] <= PANEL_MS;
                KitGate.Answer a = hub.turnOn(s, seen, now);
                panelAt[i] = a == KitGate.Answer.NEEDS_PANEL_CHECK ? now : 0;
                say(i, answerText(a), now);
            }
        }
        refresh();
    }

    private void say(int i, String text, long now) {
        notes[i] = text;
        noteAt[i] = now;
    }

    static String answerText(KitGate.Answer a) {
        switch (a) {
            case OK: return "Ligado: o app usa o sinal do kit.";
            case NEEDS_MORE_DATA: return "Ainda faltam dados para comparar.";
            case DIVERGES: return "Não bate com a fonte de hoje. Continua só comparando.";
            case NEEDS_PANEL_CHECK: return "Confira no painel do carro. Se for igual, toque de novo para confirmar.";
            case SIMULATED: return "Sinal simulado não pode ser usado.";
            default: return "O motor entra pelo OBD, não por aqui.";
        }
    }
}
