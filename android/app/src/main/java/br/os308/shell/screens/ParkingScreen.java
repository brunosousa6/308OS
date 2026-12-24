package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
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
    private TextView note, source, sim, legend, distance, side;
    /** Um selo por setor, na ordem de {@link Sector}: frente (0-3) e traseira (4-7). */
    private final TextView[] sectors = new TextView[8];

    private static final KitSignal[] RE = {KitSignal.RE_1, KitSignal.RE_2, KitSignal.RE_3, KitSignal.RE_4};
    /** 700 ms de validade + este passo < 1 s até a tela dizer "sem leitura". */
    private static final long TICK_MS = 200;
    private static final String LEGEND = "Anéis = proximidade (longe a crítico), não metros. Tracejado = desconhecido: "
            + "sem dado NÃO significa livre.";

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
        info.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        LinearLayout body = ui.col();
        LinearLayout head = ui.row();
        head.addView(ui.section("Sensores de estacionamento"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        sim = ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        ui.scaleText(sim, UiTokens.FONT_NOTE);
        sim.setVisibility(View.GONE);
        head.addView(sim);
        body.addView(head, ui.matchW());
        distance = ui.big("—", 34);
        body.addView(distance, ui.margins(ui.matchW(), 0, 6, 0, 0));
        side = ui.text("Sem distância", 22, ui.p.text, true);
        body.addView(side, ui.matchW());
        sectorRow(body, "Frente (esquerda → direita)", 0);
        sectorRow(body, "Traseira (esquerda → direita)", 4);
        note = ui.text("", 15, ui.p.textDim, true);
        body.addView(note, ui.margins(ui.matchW(), 0, 8, 0, 0));
        legend = ui.label(LEGEND);
        body.addView(legend, ui.margins(ui.matchW(), 0, 8, 0, 0));
        source = ui.label("");
        body.addView(source, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(body);
        info.addView(sv, Ui.vweight(1));
        TextView back = ui.button("Voltar ao Carro", false, v -> host.show("trip"));
        back.setMinHeight(ui.dp(48));
        info.addView(back, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(info, Ui.weight(1));
        return root;
    }

    private void sectorRow(LinearLayout parent, String title, int from) {
        parent.addView(ui.label(title), ui.margins(ui.matchW(), 0, 8, 0, 0));
        LinearLayout r = ui.row();
        for (int i = 0; i < 4; i++) {
            TextView t = ui.pill("desconhecido", ui.p.textDim);
            t.setGravity(Gravity.CENTER);
            t.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), ui.dp(6));
            sectors[from + i] = t;
            r.addView(t, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1), i == 0 ? 0 : 4, 0, 0, 0));
        }
        parent.addView(r, ui.margins(ui.matchW(), 0, 4, 0, 0));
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

    private int color(Level l) {
        switch (l) {
            case NONE: return ui.p.ok;
            case FAR: case MID: return ui.p.accent;
            case NEAR: return ui.p.warn;
            case CRITICAL: return ui.p.bad;
            default: return ui.p.textDim;
        }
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
            showDistance(d.value, d.detail);
        } else showDistance("—", "Sem distância");   // o último número não pode ficar na tela
        legend.setVisibility(active ? View.GONE : View.VISIBLE);   // dá lugar ao número em 600 px de altura
        car.setBodyState(b);
        for (Sector sec : Sector.values()) {
            Level l = b.sensor(sec);
            set(sectors[sec.ordinal()], name(l));
            ui.setPill(sectors[sec.ordinal()], color(l));
        }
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

    /** Número grande só para a medida; frases saem menores para caber no cartão. */
    private void showDistance(String value, String detail) {
        if (Ui.setTextIfChanged(distance, value)) ui.scaleText(distance, value.endsWith("cm") ? UiTokens.FONT_HERO : 34);
        set(side, detail);
        side.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static void set(TextView v, String text) {
        Ui.setTextIfChanged(v, text);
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
