package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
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
    private final TextView[] rows = new TextView[signals.length];
    private final TextView[] nodeRows = new TextView[KitView.NODES.length];
    private final TextView[] offers = new TextView[KitView.NODES.length];
    private final String[] offerIds = new String[KitView.NODES.length];
    private final String[] confirm = new String[KitView.NODES.length];
    private TextView head, sim, error, reader, readerNow, front;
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
        head = ui.text("", 18, ui.p.text, true);
        root.addView(head, ui.matchW());
        sim = ui.chip("SIMULADO", 0xFF1A1A1A, ui.p.warn);
        sim.setVisibility(View.GONE);
        root.addView(sim);
        error = ui.label("");
        root.addView(error, ui.matchW());
        reader = ui.button("", false, v -> toggleReader());   // K10
        root.addView(reader, ui.margins(ui.matchW(), 6, 0, 0, 0));
        readerNow = ui.label("");
        root.addView(readerNow, ui.matchW());
        for (int i = 0; i < KitView.NODES.length; i++) {
            final int n = i;
            nodeRows[i] = ui.label("");
            root.addView(nodeRows[i], ui.margins(ui.matchW(), 6, 0, 0, 0));
            offers[i] = ui.button("", false, v -> authorize(n));
            offers[i].setVisibility(View.GONE);
            root.addView(offers[i], ui.margins(ui.matchW(), 6, 0, 0, 0));
        }
        for (int g = 0; g < KitView.GROUPS.length; g++) {
            boolean titled = false;
            for (int i = 0; i < signals.length; i++) {
                if (KitView.group(signals[i]) != g) continue;
                if (!titled) root.addView(ui.title(KitView.GROUPS[g]), ui.margins(ui.matchW(), 10, 0, 0, 0));
                titled = true;
                rows[i] = ui.text("", 15, ui.p.text, false);
                root.addView(rows[i], ui.margins(ui.matchW(), 4, 0, 0, 0));
                final int n = i;
                useButtons[i] = ui.button("Usar este sinal", false, v -> use(n));
                useButtons[i].setVisibility(View.GONE);
                root.addView(useButtons[i], ui.margins(ui.matchW(), 4, 0, 0, 0));
            }
        }
        root.addView(ui.title("Radar da frente (só conta, não avisa)"), ui.margins(ui.matchW(), 10, 0, 0, 0));   // K16
        front = ui.text("", 15, ui.p.text, false);
        root.addView(front, ui.margins(ui.matchW(), 4, 0, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        return sv;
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
        Map<String, String> offered = store == null ? null : store.offers();
        for (int i = 0; i < KitView.NODES.length; i++) {
            String id = KitView.NODES[i];
            KitStore.Node node = store == null ? null : store.node(id);
            if (node == null) {
                set(nodeRows[i], "");
            } else {
                boolean up = hub.running() && store.online(id, now);
                if (up) {
                    online++;
                    simulated |= node.simulated;
                }
                // status é lido por chave no store (cópia sincronizada)
                java.util.Map<String, String> st = new java.util.HashMap<>();
                for (String k : new String[] {"a_kbps", "b_kbps", "k"}) st.put(k, store.status(id, k));
                set(nodeRows[i], KitView.nodeLine(id, up, node.firmware, node.lost, node.restarts, st));
            }
            offerIds[i] = offered == null ? null : offered.get(id);
            if (offerIds[i] == null) {
                offers[i].setVisibility(View.GONE);
            } else {
                offers[i].setVisibility(View.VISIBLE);
                set(offers[i], offerIds[i].equals(confirm[i]) ? "Toque de novo para trocar o módulo autorizado"
                        : KitView.offer(id, offerIds[i]));
            }
        }
        set(head, KitView.header(enabled, online));
        set(front, RearHub.frontText(host.prefs()));

        boolean useReader = KitHub.obdReader(host.prefs());
        set(reader, "Ler o motor pelo leitor: " + (useReader ? "ligado" : "desligado"));
        set(readerNow, hub != null && hub.obdViaReader() ? "Motor agora pelo leitor."
                : useReader ? "Motor pela fonte de sempre: o leitor assume quando a linha K responder firme." : "");
        String err = hub == null ? null : hub.lastError();
        set(error, err == null || err.isEmpty() ? "" : "Falha na escuta do kit");   // o texto cru pode trazer IP

        VehicleSnapshot can = VehicleApi.get().lastCan(), obd = VehicleApi.get().lastObd();
        long obdNow = MonoClock.SYSTEM.nowMs();
        for (int i = 0; i < signals.length; i++) {
            KitSignal s = signals[i];
            if (store == null) {
                set(rows[i], s.label + " · " + KitView.NONE);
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
            set(rows[i], s.label + " · " + KitView.kitText(s, kit, r.simulated) + " · "
                    + KitView.todayText(s, today, todaySim) + " · "
                    + KitView.verdict(s, c.verdict(), c.pairs(), c.toggles(), c.p90())
                    + (on ? " · EM USO" : "") + (notes[i] != null && now - noteAt[i] <= PANEL_MS ? "\n" + notes[i] : ""));
            useButtons[i].setVisibility(on || (kit != null && s.net != KitSignal.Net.K) ? View.VISIBLE : View.GONE);
            set(useButtons[i], on ? "Parar de usar" : "Usar este sinal");
        }
        sim.setVisibility(simulated ? View.VISIBLE : View.GONE);
    }

    private static void set(TextView v, String text) {
        if (!text.contentEquals(v.getText())) v.setText(text);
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
