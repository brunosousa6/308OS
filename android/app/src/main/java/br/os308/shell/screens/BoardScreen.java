package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BodyInfo;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Computador de bordo (CAN da NWD), SOMENTE LEITURA: mostra o que a caixa CAN entrega no CarInfo (rotação, consumo,
 * odômetro, Trips, cintos, freio de mão...), por campo, com a idade de cada dado. Honesta: "—" quando ausente, "dado de X s
 * atrás" quando desatualizado, valores sem unidade declarada rotulados "bruto" (nunca convertidos), faixa "NÃO VALIDADO EM
 * CAMPO" até a confirmação com o carro ligado/andando (NWD_REVERSE_ENGINEERING §14.7-B). Só mostra dado REAL do provider
 * nwd_can; com outra fonte ativa (inclusive simulada) as linhas ficam em "—" e a tela diz isso. Nenhum dado simulado aqui.
 */
public final class BoardScreen extends Screen {
    private static final int[] LEFT = {NwdCarMerger.SPEED, NwdCarMerger.RPM, NwdCarMerger.COOLANT, NwdCarMerger.WATER,
            NwdCarMerger.OUTSIDE, NwdCarMerger.BATTERY, NwdCarMerger.INST_OIL, NwdCarMerger.AVG_OIL, NwdCarMerger.OIL_UNIT,
            NwdCarMerger.FUEL};
    private static final int[] RIGHT = {NwdCarMerger.ODO, NwdCarMerger.RANGE, NwdCarMerger.TRIP_A, NwdCarMerger.TRIP_B,
            NwdCarMerger.AVG_SPEED, NwdCarMerger.SPEED_UNIT, NwdCarMerger.HANDBRAKE, NwdCarMerger.ACC, NwdCarMerger.BELT_D,
            NwdCarMerger.BELT_P};

    private final TextView[] value = new TextView[NwdCarMerger.COUNT];
    private final TextView[] sub = new TextView[NwdCarMerger.COUNT];
    private TextView status;
    /** Carroceria (CAN): linhas criadas na 1ª atualização (a lista de itens é fixa); só texto/cor mudam depois. */
    private LinearLayout bodyCard;
    private TextView bodyStatus;
    private TextView[] bodyValue, bodySub;

    public BoardScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Dados brutos da caixa CAN"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.chip("NÃO VALIDADO EM CAMPO", 0xFF1A1A1A, ui.p.warn));
        status = ui.label("");
        head.addView(status, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        root.addView(head, ui.matchW());

        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.NO_GRAVITY);
        cols.addView(column("Motor e consumo", LEFT), ui.margins(Ui.weight(1), 0, 8, 6, 0));
        cols.addView(column("Viagem e carroceria", RIGHT), ui.margins(Ui.weight(1), 6, 8, 0, 0));
        root.addView(cols, ui.matchW());

        bodyCard = ui.card();
        bodyCard.addView(ui.title("Carroceria (CAN da NWD)"));
        bodyStatus = ui.label("");
        bodyStatus.setTextSize(12);
        bodyCard.addView(bodyStatus, ui.matchW());
        root.addView(bodyCard, ui.margins(ui.matchW(), 0, 8, 0, 0));

        TextView foot = ui.label("Dados lidos do CarInfo do serviço CAN da NWD (somente leitura). Valores \"bruto\": a NWD já os "
                + "escalou (divisão inteira), mas o código não declara a unidade; nada é convertido aqui. Dois objetos CarInfo "
                + "alternam: vale o último valor válido de cada campo. Fonte: docs/research/NWD_REVERSE_ENGINEERING.md §14.");
        foot.setTextSize(12);
        root.addView(foot, ui.margins(ui.matchW(), 0, 8, 0, 0));
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        return sv;
    }

    private View column(String title, int[] ids) {
        LinearLayout card = ui.card();
        card.addView(ui.title(title));
        for (int id : ids) {
            NwdCarMerger.Def d = NwdCarMerger.def(id);
            LinearLayout line = ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = ui.label(d.label);
            line.addView(name, Ui.weight(1.1f));
            LinearLayout vcol = ui.col();
            value[id] = ui.text("—", 18, ui.p.text, true);
            value[id].setGravity(Gravity.END);
            sub[id] = ui.label("");
            sub[id].setTextSize(11);
            sub[id].setGravity(Gravity.END);
            vcol.addView(value[id], ui.matchW());
            vcol.addView(sub[id], ui.matchW());
            line.addView(vcol, Ui.weight(1f));
            card.addView(line, ui.margins(ui.matchW(), 0, 5, 0, 0));
        }
        return card;
    }

    @Override public void onShow() { refresh(System.currentTimeMillis(), VehicleApi.get().last()); }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(System.currentTimeMillis(), s); }

    private static String text(NwdCarMerger.Def d, int id, Object v) {
        if (v instanceof Boolean) {
            boolean b = (Boolean) v;
            if (id == NwdCarMerger.HANDBRAKE) return (b ? "bit 1" : "bit 0") + " (não confiável)";
            if (id == NwdCarMerger.ACC) return b ? "ligado" : "desligado";
            return b ? "ligada" : "apagada";
        }
        String t = NwdCarMerger.formatValue(d, v);
        if (d.raw) return t + " (bruto)";
        return d.unit.isEmpty() ? t : t + " " + d.unit;
    }

    /** Cria as linhas de carroceria (duas colunas) na primeira vez; depois só atualiza texto e cor (sem alocar views). */
    private void ensureBody(java.util.List<BodyInfo.Item> items) {
        if (bodyValue != null) return;
        bodyValue = new TextView[items.size()];
        bodySub = new TextView[items.size()];
        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.NO_GRAVITY);
        LinearLayout[] col = {ui.col(), ui.col()};
        int half = (items.size() + 1) / 2;
        for (int i = 0; i < items.size(); i++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(ui.label(items.get(i).label), Ui.weight(1f));
            LinearLayout vcol = ui.col();
            bodyValue[i] = ui.text("?", 18, ui.p.textDim, true);
            bodyValue[i].setGravity(Gravity.END);
            bodySub[i] = ui.label("");
            bodySub[i].setTextSize(11);
            bodySub[i].setGravity(Gravity.END);
            vcol.addView(bodyValue[i], ui.matchW());
            vcol.addView(bodySub[i], ui.matchW());
            line.addView(vcol, Ui.weight(1.3f));
            col[i < half ? 0 : 1].addView(line, ui.margins(ui.matchW(), 0, 5, 0, 0));
        }
        cols.addView(col[0], ui.margins(Ui.weight(1), 0, 0, 8, 0));
        cols.addView(col[1], ui.margins(Ui.weight(1), 8, 0, 0, 0));
        bodyCard.addView(cols, ui.matchW());
    }

    /**
     * Carroceria do CAN com estado triplo: aberta/ligada (cor de aviso nas portas), fechada/apagada ou DESCONHECIDO ("?" em
     * cinza; nunca vira "fechada"), com origem, idade e a confiança do sinal. O capô sai "não monitorado" (a caixa não o dá).
     */
    private void refreshBody() {
        VehicleSnapshot b = VehicleApi.get().bodySnapshot();
        if (b == null) b = new VehicleSnapshot();
        java.util.List<BodyInfo.Item> items = BodyInfo.items(b);
        ensureBody(items);
        bodyStatus.setText((b.simulated ? "SIMULADO · " : "") + "fonte: " + b.source
                + ". Portas só chegam na mudança: o estado vale enquanto a ligação com o serviço da NWD estiver viva; ao cair,"
                + " volta a \"?\" até um novo evento. \"?\" = sem evidência (não é fechada).");
        for (int i = 0; i < items.size() && i < bodyValue.length; i++) {
            BodyInfo.Item it = items.get(i);
            bodyValue[i].setText(it.valueText);
            boolean door = it.key.startsWith("doors.");
            bodyValue[i].setTextColor(!it.known() ? ui.p.textDim : it.state == BodyInfo.Tri.SIM ? (door ? ui.p.warn : ui.p.text)
                    : door ? ui.p.ok : ui.p.text);
            String d = it.detail();
            bodySub[i].setText(d.isEmpty() ? it.confidence : d + " · " + it.confidence);
        }
    }

    private void refresh(long now, VehicleSnapshot s) {
        if (status == null) return;
        refreshBody();
        VehicleApi api = VehicleApi.get();
        NwdCanProvider p = api.nwdCan();
        boolean on = api.nwdCanRunning();   // CAN também roda em paralelo ao OBD-II
        NwdCarMerger m = p.merger();
        if (!on) {
            status.setText("Fonte ativa: " + api.active().id() + (api.active().isSimulated() ? " (SIMULADA)" : "")
                    + ". Esta tela só mostra dado real da caixa CAN: escolha a fonte nwd_can em Ajustes.");
        } else {
            status.setText(p.description() + " · quadros A/B: " + m.frameCount(NwdCarMerger.ORG_CARCASE) + "/"
                    + m.frameCount(NwdCarMerger.ORG_COMMON));
        }
        for (int id = 0; id < NwdCarMerger.COUNT; id++) {
            if (value[id] == null) continue;
            NwdCarMerger.Def d = NwdCarMerger.def(id);
            NwdCarMerger.Obs o = on ? m.observe(id, now) : null;
            if (o == null || o.state == NwdCarMerger.ST_ABSENT) {
                value[id].setText("—");
                value[id].setTextColor(ui.p.textDim);
                sub[id].setText(on ? "sem dado (ausente ou sentinela)" : "fonte nwd_can inativa");
            } else if (o.state == NwdCarMerger.ST_STALE) {
                value[id].setText(text(d, id, o.value));
                value[id].setTextColor(ui.p.textDim);
                sub[id].setText("dado de " + NwdCarMerger.ageText(o.ageMs) + " atrás (desatualizado)");
            } else {
                value[id].setText(text(d, id, o.value));
                value[id].setTextColor(ui.p.text);
                sub[id].setText("origem " + (o.origin == NwdCarMerger.ORG_CARCASE ? "A" : "B") + " · há " + NwdCarMerger.ageText(o.ageMs));
            }
        }
    }
}
