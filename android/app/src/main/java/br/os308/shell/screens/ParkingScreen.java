package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.kit.KitGate;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitSignal;
import br.os308.shell.kit.KitStore;
import br.os308.shell.kit.ParkingRange;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Sector;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.VehicleGeometry;
import br.os308.shell.widget.VehicleInteractiveView;

import java.util.Arrays;

/**
 * Estacionamento: subfluxo do Carro (não é aba). Reutiliza o carro vetorial com camada de sensores. Mostra NÍVEIS por
 * setor. Setor sem dado é "desconhecido" e NUNCA "livre". Distância em cm só com o kit: sinais RE_1..RE_4 ligados no
 * {@link KitGate} (ou pacote simulado, com selo) e depois de chegar ao menos uma leitura.
 */
public final class ParkingScreen extends Screen {
    private VehicleInteractiveView car;
    private TextView front, rear, note, source, sim, legend, distance, side;
    private LinearLayout distanceBox;

    private static final KitSignal[] RE = {KitSignal.RE_1, KitSignal.RE_2, KitSignal.RE_3, KitSignal.RE_4};
    /** 700 ms de validade + este passo < 1 s até a tela dizer "sem leitura". */
    private static final long TICK_MS = 200;
    private static final String LEGEND = "Anéis acesos = nível de proximidade (longe, médio, perto, crítico). Tracejado = desconhecido: "
            + "sem dado NÃO significa livre. Não são metros: não há fonte validada de distância.";

    /** O que o kit diz agora. {@code cm[i]} null = sem leitura utilizável; {@code use[i]} = o kit manda neste setor. */
    private final Double[] cm = new Double[RE.length];
    private final boolean[] use = new boolean[RE.length];
    private boolean active, kitSim, arrived;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Double[] before = cm.clone();
            boolean[] used = use.clone();
            boolean wasActive = active, wasSim = kitSim;
            VehicleSnapshot s = snapshot();
            readKit(s);
            if (active != wasActive || kitSim != wasSim || !Arrays.equals(before, cm) || !Arrays.equals(used, use)) render(s);
            handler.postDelayed(this, TICK_MS);
        }
    };

    public ParkingScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Estacionamento"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.card();
        car = new VehicleInteractiveView(ui.ctx(), ui.p);
        car.setLayers(VehicleGeometry.LAYER_SHADOW | VehicleGeometry.LAYER_SENSORS);
        left.addView(car, Ui.vweight(1));
        root.addView(left, ui.margins(Ui.weight(0.9f), 0, 0, 12, 0));

        LinearLayout info = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Sensores de estacionamento"), Ui.weight(1));
        sim = ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        head.addView(sim);
        info.addView(head, ui.matchW());
        distanceBox = ui.col();
        distance = ui.text("", 48, ui.p.text, true);
        distanceBox.addView(distance, ui.matchW());
        side = ui.text("", 20, ui.p.text, true);
        distanceBox.addView(side, ui.matchW());
        distanceBox.setVisibility(View.GONE);
        info.addView(distanceBox, ui.margins(ui.matchW(), 0, 6, 0, 0));
        info.addView(ui.label("Frente (esquerda → direita)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        front = ui.text("", 19, ui.p.text, true);
        info.addView(front, ui.margins(ui.matchW(), 0, 2, 0, 0));
        info.addView(ui.label("Traseira (esquerda → direita)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        rear = ui.text("", 19, ui.p.text, true);
        info.addView(rear, ui.margins(ui.matchW(), 0, 2, 0, 0));
        note = ui.text("", 16, ui.p.warn, true);
        info.addView(note, ui.margins(ui.matchW(), 0, 14, 0, 0));
        legend = ui.label(LEGEND);
        info.addView(legend, ui.margins(ui.matchW(), 0, 14, 0, 0));
        source = ui.label("");
        info.addView(source, ui.margins(ui.matchW(), 0, 8, 0, 0));
        View fill = new View(ui.ctx());
        info.addView(fill, Ui.vweight(1));
        info.addView(ui.button("Voltar ao Carro", false, v -> host.show("trip")), ui.matchW());
        root.addView(info, Ui.weight(1));
        return root;
    }

    private static String name(Level l) {
        switch (l) {
            case NONE: return "sem obstáculo";
            case FAR: return "longe";
            case MID: return "médio";
            case NEAR: return "perto";
            case CRITICAL: return "crítico";
            default: return "desconhecido";
        }
    }

    private static String line(VehicleBodyState b, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ·  ");
            sb.append(name(b.sensor(Sector.values()[from + i])));
        }
        return sb.toString();
    }

    @Override
    public void onShow() {
        handler.removeCallbacks(tick);
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) onVehicle(s);
        tick.run();
    }

    @Override
    public void onHide() {
        handler.removeCallbacks(tick);
    }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        VehicleSnapshot bs = VehicleApi.get().bodyOr(s);   // sensores vêm do CAN mesmo com o OBD-II ativo
        readKit(bs);
        render(bs);
    }

    private static VehicleSnapshot snapshot() {
        VehicleSnapshot s = VehicleApi.get().last();
        return s == null ? new VehicleSnapshot() : VehicleApi.get().bodyOr(s);
    }

    /** Atualiza cm/use/active/kitSim. Kit desligado ou sem nenhuma leitura até hoje: active=false e a tela fica como sem kit. */
    private void readKit(VehicleSnapshot s) {
        Arrays.fill(cm, null);
        Arrays.fill(use, false);
        KitHub hub = KitHub.enabled(host.prefs()) ? KitHub.peek() : null;
        if (hub == null || !hub.running()) {
            active = false;
            kitSim = false;
            arrived = false;
            return;
        }
        KitStore store = hub.store();
        KitGate gate = hub.gate();
        long now = MonoClock.ELAPSED.nowMs();
        KitStore.Reading[] r = new KitStore.Reading[RE.length];
        boolean simNow = false, heard = false;
        for (int i = 0; i < RE.length; i++) {
            r[i] = store.read(RE[i], now);
            if (r[i].ageMs < 0) continue;
            heard = true;
            simNow |= r[i].simulated;
        }
        if (heard) kitSim = simNow;       // módulo esquecido (religou) não apaga a origem do que já se mostrou
        boolean eligible = false;
        for (int i = 0; i < RE.length; i++) {
            use[i] = kitSim || gate.mode(RE[i]) == KitGate.Mode.ON;
            if (!use[i]) continue;
            eligible = true;
            if (r[i].ageMs >= 0) arrived = true;
        }
        if (!eligible) arrived = false;
        active = arrived;
        if (!active) {
            Arrays.fill(use, false);
            return;
        }
        Boolean reverse;
        if (kitSim) {
            reverse = store.read(KitSignal.RE, now).on();
        } else {
            Double v = gate.value(KitSignal.RE, now);
            reverse = v != null ? Boolean.valueOf(v != 0) : s.reverse;
        }
        for (int i = 0; i < RE.length; i++) {
            if (!use[i]) continue;
            Double v = kitSim ? r[i].value : gate.value(RE[i], now);
            cm[i] = DistanceText.usable(v, reverse);
        }
    }

    /** Número e setores saem da mesma leitura; o snapshot entregue nunca é alterado. */
    private void render(VehicleSnapshot bs) {
        VehicleBodyState b = VehicleBodyState.fromSnapshot(bs);
        if (active) {
            VehicleBodyState.Builder over = b.toBuilder();
            Level[] levels = {Level.NONE, Level.FAR, Level.MID, Level.NEAR, Level.CRITICAL};
            for (int i = 0; i < RE.length; i++) {
                if (!use[i]) continue;
                Integer n = ParkingRange.level(cm[i], Boolean.TRUE);   // cm já passou pelo filtro de ré
                over.sensor(Sector.values()[4 + i], n == null ? Level.UNKNOWN : levels[n]);
            }
            b = over.build();
            DistanceText d = DistanceText.of(cm);
            set(distance, d.value);
            set(side, d.detail);
            side.setVisibility(d.detail.isEmpty() ? View.GONE : View.VISIBLE);
        }
        distanceBox.setVisibility(active ? View.VISIBLE : View.GONE);
        legend.setVisibility(active ? View.GONE : View.VISIBLE);   // dá lugar ao número em 600 px de altura
        car.setBodyState(b);
        set(front, line(b, 0));
        set(rear, line(b, 4));
        boolean any = b.anySensorKnown();
        boolean allKnown = true;
        for (Sector sec : Sector.values()) if (b.sensor(sec) == Level.UNKNOWN) allKnown = false;
        set(note, !any ? "Sem dados dos sensores nesta fonte: não é possível afirmar que está livre."
                : allKnown ? "" : "Alguns setores sem dado: desconhecido não significa livre.");
        note.setVisibility(note.length() == 0 ? View.GONE : View.VISIBLE);
        boolean simulated = bs.simulated || active && kitSim;
        sim.setVisibility(simulated ? View.VISIBLE : View.GONE);
        String src = bs.source == null || bs.source.isEmpty() ? VehicleApi.get().active().description()
                : bs.source.startsWith("nwd_can") ? VehicleApi.get().nwdCan().description() : VehicleApi.get().active().description();
        set(source, "Fonte: " + src + (active ? "  ·  distância: kit" : "") + (simulated ? "  ·  DADOS SIMULADOS" : ""));
    }

    private static void set(TextView v, String text) {
        if (!text.contentEquals(v.getText())) v.setText(text);
    }

    /** Menor distância e lado, sem Android (testável na JVM). */
    public static final class DistanceText {
        /** Na ordem de RE_1..RE_4, da esquerda para a direita. */
        private static final String[] SIDES = {"esquerda", "centro-esquerda", "centro-direita", "direita"};

        public final String value, detail;

        private DistanceText(String value, String detail) {
            this.value = value;
            this.detail = detail;
        }

        /** Leitura que pode aparecer: sem ré confirmada não vale (o kit só é alimentado com a ré). */
        public static Double usable(Double cm, Boolean reverse) {
            return ParkingRange.level(cm, reverse) == null ? null : cm;
        }

        /** @param cm quatro leituras; null = sem leitura. 255 = nada por perto. */
        public static DistanceText of(Double[] cm) {
            StringBuilder missing = new StringBuilder();
            int heard = 0;
            for (int i = 0; i < SIDES.length; i++) {
                if (cm[i] != null) heard++;
                else missing.append(missing.length() == 0 ? "" : ", ").append(SIDES[i]);
            }
            if (heard == 0) return new DistanceText("Sem leitura", "Sem ré confirmada ou sem resposta dos sensores");
            Double min = ParkingRange.nearest(cm);
            if (min == null) {
                return heard == SIDES.length ? new DistanceText("Nada por perto", "Atrás do carro")
                        : new DistanceText("Leitura parcial", "Nada nos que respondem; sem leitura: " + missing);
            }
            int at = 0;
            while (!min.equals(cm[at])) at++;                  // empate: o primeiro da esquerda
            String side = Character.toUpperCase(SIDES[at].charAt(0)) + SIDES[at].substring(1);
            // Trunca: 39,6 é setor crítico (< 40) e 254,6 não é o 255 de "nada por perto".
            return new DistanceText(min.intValue() + " cm", missing.length() == 0 ? side : side + "  ·  sem leitura: " + missing);
        }
    }
}
