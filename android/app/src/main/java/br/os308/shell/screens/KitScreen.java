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
import br.os308.shell.kit.KitCompare;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitSignal;
import br.os308.shell.kit.KitStore;
import br.os308.shell.kit.KitView;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Tela "Kit do carro" (K08): módulos, ofertas e sinais. Só leitura; 2 Hz só com a tela visível. IP nunca aparece. */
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
    private TextView head, sim, error;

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
            }
        }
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
        String err = hub == null ? null : hub.lastError();
        set(error, err == null || err.isEmpty() ? "" : "Falha na escuta do kit");   // o texto cru pode trazer IP

        VehicleSnapshot can = VehicleApi.get().lastCan(), obd = VehicleApi.get().lastObd();
        for (int i = 0; i < signals.length; i++) {
            KitSignal s = signals[i];
            if (store == null) {
                set(rows[i], s.label + " · " + KitView.NONE);
                continue;
            }
            KitStore.Reading r = store.read(s, now);
            Double kit = hub.running() ? r.value : null;
            simulated |= kit != null && r.simulated;
            VehicleSnapshot from = s.net == KitSignal.Net.K ? obd : can;
            Double today = today(from, s);
            if (today == null) {
                from = from == can ? obd : can;
                today = today(from, s);
            }
            KitCompare c = hub.gate().compare(s);
            set(rows[i], s.label + " · " + KitView.kitText(s, kit, r.simulated) + " · "
                    + KitView.todayText(s, today, today != null && from.simulated) + " · "
                    + KitView.verdict(s, c.verdict(), c.pairs(), c.toggles(), c.p90()));
        }
        sim.setVisibility(simulated ? View.VISIBLE : View.GONE);
    }

    private static void set(TextView v, String text) {
        if (!text.contentEquals(v.getText())) v.setText(text);
    }

    /** Valor de hoje; null se ausente, vencido ou se veio do próprio kit. */
    private static Double today(VehicleSnapshot v, KitSignal s) {
        String id = s.target;
        if (v == null || id == null || v.stale.contains(id) || v.unavailable.contains(id) || v.noData.contains(id)
                || v.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return null;
        VehicleSnapshot.Evidence e = v.evidence.get(id);
        if (e != null && (e.held || br.os308.shell.kit.KitOverlay.ORIGIN.equals(e.origin))) return null;
        switch (id) {
            case "speed_kmh": return num(v.speedKmh);
            case "rpm": return num(v.rpm);
            case "reverse": return flag(v.reverse);
            case "fuel_level_pct": return num(v.fuelLevelPct);
            case "range_km": return num(v.rangeKm);
            case "odometer_km": return num(v.odometerKm);
            case "outside_temp_c": return num(v.outsideTempC);
            case "coolant_temp_c": return num(v.coolantTempC);
            case "instant_consumption_l100": return num(v.instantConsumptionL100);
            case "doors.front_left": return flag(v.doors.frontLeft);
            case "doors.front_right": return flag(v.doors.frontRight);
            case "doors.rear_left": return flag(v.doors.rearLeft);
            case "doors.rear_right": return flag(v.doors.rearRight);
            case "doors.trunk": return flag(v.doors.trunk);
            case "battery_v": return num(v.batteryV);
            case "intake_temp_c": return num(v.intakeTempC);
            case "engine_load_pct": return num(v.engineLoadPct);
            case "fuel_trim_short_pct": return num(v.fuelTrimShortPct);
            case "fuel_trim_long_pct": return num(v.fuelTrimLongPct);
            case "map_kpa": return num(v.mapKpa);
            case "timing_advance_deg": return num(v.timingAdvanceDeg);
            case "throttle_pct": return num(v.throttlePct);
            default: return null;
        }
    }

    private static Double num(Float f) { return f == null ? null : (double) f; }

    private static Double flag(Boolean b) { return b == null ? null : b ? 1.0 : 0.0; }
}
