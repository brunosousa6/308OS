package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ConsumptionBar;
import br.os308.shell.widget.DashGauge;
import br.os308.shell.widget.MetricCard;

/**
 * Computador de bordo, versão 2 (2026-12-01, pedido do usuário: "mais bonito e funcional").
 * Esquerda: mostrador grande (velocidade no arco externo, rotação no anel interno) — o que se lê de relance dirigindo.
 * Direita: painel de consumo (médio grande + barra do instantâneo com marca da média) e 4 cartões compactos
 * (autonomia, temp. do motor, temp. externa e tanque calculado — C36, chave "Tanque calculado" em Ajustes; desligada,
 * o lugar do tanque volta a ser o tile "Distância da viagem", como na 1.0) com a ORIGEM de cada leitura.
 * Regras mantidas: seleção por métrica em {@link BoardModel} (CAN → OBD-II → Estimado → "—"); consumo em km/L;
 * fonte simulada rotulada SIMULADO; nenhum valor inventado.
 */
public final class BordoScreen extends Screen {
    private static final BoardModel.Metric[] TILES = {
            BoardModel.Metric.RANGE, BoardModel.Metric.TRIP, BoardModel.Metric.COOLANT, BoardModel.Metric.OUTSIDE};

    /** C32 (F18): letras do Painel lido dirigindo — o teste DrivingLegibilityTest varra; manter em sincronia com os
     *  tamanhos usados abaixo. nota >= UiTokens.DRIVE_FONT_NOTE; texto/botão >= UiTokens.DRIVE_FONT_TEXT. */
    public static final int[] DRIVE_NOTE_SP = {14, 15, 18};          // fonte ativa (selo), origens, escala 0/30, chip SIMULADO, rótulos dos cartões, unidade dos cartões, "km/L"
    public static final int[] DRIVE_TEXT_SP = {17, 28, 30, 38};      // botões do cabeçalho, "Agora", valores dos cartões, média da viagem

    private final MetricCard[] tiles = new MetricCard[TILES.length];
    private br.os308.shell.widget.TankCard tankCard;
    private android.app.AlertDialog refuelDialog;   // C36: pergunta "Você abasteceu?" (uma por vez)
    private boolean refuelAsking;
    private boolean avgHint;
    private int outsideShown = -1;   // 1 = cartão Temp. externa visível; some quando não há leitura
    private final br.os308.shell.widget.ImmersiveMenu menu = new br.os308.shell.widget.ImmersiveMenu();
    private DashGauge gauge;
    private ConsumptionBar bar;
    private TextView source, simChip, avgValue, avgOrigin, instValue, instOrigin;

    public BordoScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Painel"; }

    @Override
    protected View build() {
        entrance.reset();
        LinearLayout root = ui.col();

        // botões no alto da coluna do mostrador e fonte no pé dela: a coluna dos cartões fica com a altura toda
        LinearLayout head = ui.row();
        LinearLayout foot = ui.row();
                simChip = ui.chip(ui.theme.text("sim_label").toUpperCase(Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
        ui.scaleText(simChip, UiTokens.DRIVE_FONT_NOTE);   // C32: selo lido de relance, 13 -> 14 sp
        simChip.setVisibility(View.GONE);
        foot.addView(simChip, ui.margins(ui.wrap(), 0, 0, 8, 0));
        source = ui.pill("", ui.p.textDim);
        source.setSingleLine(true);
        source.setEllipsize(android.text.TextUtils.TruncateAt.END);
        foot.addView(source, ui.wrap());
        head.addView(footButton("Dados brutos", v -> host.show("bordoraw")), new LinearLayout.LayoutParams(ui.dp(176), ui.dp(UiTokens.DRIVE_TOUCH)));   // C32: 56 dp; 176 dp para a letra de 17 sp não cortar
        head.addView(footButton("Opções", v -> {
            // popup NÃO focável: o PopupMenu do framework tirava o foco da Activity e as barras do Android invadiam o topo
            menu.show(ui, v, new String[] {"Reiniciar percurso do painel"}, new Runnable[] {() -> {
                BoardFeed.get().resetTrip();
                refresh();
            }});
        }), ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(UiTokens.DRIVE_TOUCH)), 8, 0, 0, 0));

        LinearLayout body = ui.row();
        body.setGravity(Gravity.NO_GRAVITY);

        // esquerda: mostrador
        LinearLayout left = ui.col();   // mostrador direto sobre o fundo
        gauge = new DashGauge(ui.ctx(), ui.p);
        left.addView(head, ui.matchW());
        left.addView(gauge, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        left.addView(foot, ui.matchW());
        body.addView(left, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.46f), 0, 0, 6, 0));   // sem dados o painel não fica com meia tela escura: mostrador e cartões equilibrados

        // direita: consumo + cartões
        LinearLayout right = ui.col();
        right.addView(buildConsumption(), ui.matchW());   // altura do conteúdo: a escala nunca é cortada; o resto é dos cartões
        for (int row = 0; row < 2; row++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.NO_GRAVITY);
            for (int col = 0; col < 2; col++) {
                int i = row * 2 + col;   // grade pré-C36: autonomia, viagem, temp. motor, temp. externa
                tiles[i] = new MetricCard(ui, TILES[i].label, true);
                // C32: rótulo (filho 0) e origem (filho 3) do cartão compacto sobem para o mínimo de nota de quem lê dirigindo
                ui.scaleText((TextView) tiles[i].view.getChildAt(0), UiTokens.DRIVE_FONT_NOTE);
                ui.scaleText((TextView) tiles[i].view.getChildAt(3), UiTokens.DRIVE_FONT_NOTE);
                View cell = tiles[i].view;
                if (row == 0 && col == 1) {                     // C36: tanque calculado ao lado da autonomia (chave em Ajustes)
                    tankCard = new br.os308.shell.widget.TankCard(ui);
                    ui.scaleText((TextView) tankCard.view.getChildAt(3), UiTokens.DRIVE_FONT_NOTE);   // C32: origem do tanque (filho 3)
                    cell = tankCard.view;
                    line.addView(tiles[1].view, ui.margins(Ui.weight(1), 5, 0, 0, 0));   // tile "viagem" no MESMO espaço (applyTankSwitch troca)
                }
                line.addView(cell, ui.margins(Ui.weight(1), col == 0 ? 0 : 5, 0, col == 1 ? 0 : 5, 0));
            }
            right.addView(line, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        }
        applyTankSwitch(host.prefs().tankEnabled());
        body.addView(right, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.54f), 6, 0, 0, 0));
        root.addView(body, ui.margins(Ui.vweight(1), 0, 6, 0, 0));

        return root;
    }

    private TextView footButton(String label, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        b.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));   // C32: alvo de toque >= 56 dp onde se mexe dirigindo
        ui.scaleText(b, UiTokens.DRIVE_FONT_TEXT);
        return b;
    }

    private View buildConsumption() {
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        LinearLayout top = ui.row();
        top.setGravity(Gravity.BOTTOM);

        LinearLayout avg = ui.col();
        avg.addView(ui.label("Média da viagem"));
        LinearLayout av = ui.row();
        av.setGravity(Gravity.BOTTOM);
        avgValue = ui.text("—", 38, ui.p.text, true);
        av.addView(avgValue);
        TextView u = ui.label("km/L");
        u.setTextSize(18);
        u.setPadding(ui.dp(6), 0, 0, ui.dp(8));
        av.addView(u);
        avg.addView(av);
        avgOrigin = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.accent, true);
        avg.addView(avgOrigin);
        top.addView(avg, Ui.weight(1));

        LinearLayout inst = ui.col();
        inst.setGravity(Gravity.END);
        TextView il = ui.label("Agora");
        il.setGravity(Gravity.END);
        inst.addView(il, ui.matchW());
        instValue = ui.text("—", 28, ui.p.text, true);
        instValue.setGravity(Gravity.END);
        inst.addView(instValue, ui.matchW());
        instOrigin = ui.text("", UiTokens.DRIVE_FONT_NOTE, ui.p.accent, true);
        instOrigin.setGravity(Gravity.END);
        inst.addView(instOrigin, ui.matchW());
        top.addView(inst, Ui.weight(1));
        card.addView(top, ui.matchW());

        bar = new ConsumptionBar(ui.ctx(), ui.p);
        card.addView(bar, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(12)), 0, 2, 0, 0));   // C10: 18 -> 12 dp; a escala (0 / 30 km/L) deixava de ser cortada pela borda do cartão
        LinearLayout scale = ui.row();
        TextView s0 = ui.label("0");
        ui.scaleText(s0, UiTokens.DRIVE_FONT_NOTE);   // C32: escala lida de relance
        scale.addView(s0, Ui.weight(1));
        TextView s1 = ui.label((int) ConsumptionBar.MAX + " km/L  ·  traço = média");
        ui.scaleText(s1, UiTokens.DRIVE_FONT_NOTE);   // C32
        s1.setGravity(Gravity.END);
        scale.addView(s1, Ui.weight(1));
        card.addView(scale, ui.matchW());
        return card;
    }

    /** Chave "Tanque calculado" (Ajustes, desligada de fábrica): ligada mostra o cartão do tanque (C36); desligada devolve
     *  o tile "Distância da viagem" no mesmo espaço e a pergunta "Você abasteceu?" não aparece — Painel igual ao da 1.0. */
    private void applyTankSwitch(boolean on) {
        if (tankCard == null || tiles[1] == null) return;
        tankCard.view.setVisibility(on ? View.VISIBLE : View.GONE);
        tiles[1].view.setVisibility(on ? View.GONE : View.VISIBLE);   // tiles[1] = TRIP ("Distância da viagem")
    }

    @Override public void onHide() {
        menu.dismiss();
        if (gauge != null) gauge.stop();   // tela escondida: nada de animação pendente
        if (refuelDialog != null && refuelDialog.isShowing()) refuelDialog.dismiss();   // C36: a pergunta volta se sobrar detecção
        refuelAsking = false;
    }

    private final br.os308.shell.core.Motion.FirstShow entrance = new br.os308.shell.core.Motion.FirstShow();

    @Override public void onShow() {
        BoardFeed.get().bsiTry(br.os308.shell.vehicle.BsiReader.Trigger.SCREEN_OPEN);   // C38: uma leitura ao abrir a tela (parado, chave ligada)
        BoardFeed.get().refresh();
        if (br.os308.shell.vehicle.VehicleApi.get().last() == null) refresh();   // com snapshot, o MainActivity chama onVehicle em seguida
        if (entrance.take(host.driveActive())) gauge.sweep();   // F18: só na primeira exibição, nunca dirigindo
    }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }

    private static Float f(BoardModel.Reading r) {
        return r.value == null || r.state != BoardModel.State.LIVE ? null : r.value.floatValue();
    }

    private void bindText(TextView value, TextView origin, BoardModel.Reading r) { bindText(value, origin, r, null); }

    /** {@code originOverride}: texto no lugar da origem (dica de motor) sem passar pelo rótulo e voltar a cada atualização. */
    private void bindText(TextView value, TextView origin, BoardModel.Reading r, String originOverride) {
        Ui.setTextIfChanged(value, r.display());
        value.setTextColor(r.state == BoardModel.State.LIVE ? ui.p.text : ui.p.textDim);
        Ui.setTextIfChanged(origin, originOverride != null ? originOverride : br.os308.shell.widget.RaiseNote.label(r, BoardFeed.get().model().raise()));
        origin.setTextColor(r.isSimulated() ? ui.simText() : r.state == BoardModel.State.LIVE ? ui.p.accent : r.state == BoardModel.State.STALE ? ui.p.warn : ui.p.textDim);
    }

    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    private void refresh() {
        if (source == null) return;
        BoardModel model = BoardFeed.get().model();
        boolean sim = false;
        for (int i = 0; i < TILES.length; i++) {
            BoardModel.Reading r = TILES[i] == BoardModel.Metric.RANGE ? model.rangeCard() : model.reading(TILES[i]);
            if (TILES[i] == BoardModel.Metric.OUTSIDE) {   // sem leitura: esconde o cartão (o do motor ocupa a linha toda)
                int vis = r.state == BoardModel.State.MISSING ? 0 : 1;
                if (vis != outsideShown) {
                    outsideShown = vis;
                    tiles[i].view.setVisibility(vis == 1 ? View.VISIBLE : View.GONE);
                }
            }
            tiles[i].bind(r, model.raise());
            sim |= r.isSimulated();
        }
        br.os308.shell.vehicle.BoardFeed.TankFeed tank = BoardFeed.get().tank();
        boolean tankOn = host.prefs().tankEnabled();   // desligada: o cálculo de fundo segue contando, só o visível muda
        applyTankSwitch(tankOn);
        if (tankOn) tankCard.bind(tank);   // C36: faixa + "calculado"; sem tanque cheio conhecido não mostra nível
        if (tankOn && tank.takeRefuelQuestion() && !refuelAsking) askRefueled(tank);
        BoardModel.Reading sp = model.reading(BoardModel.Metric.SPEED), rpm = model.reading(BoardModel.Metric.RPM);
        BoardModel.Reading avg = model.reading(BoardModel.Metric.AVG), inst = model.instantCard();
        avgHint = avg.state == BoardModel.State.MISSING && BoardFeed.displacementL(host.prefs()) == null;
        sim |= sp.isSimulated() || rpm.isSimulated() || avg.isSimulated() || inst.isSimulated();
        gauge.setValues(f(sp), f(rpm), sp.isSimulated() ? "SIMULADO" : sp.state == BoardModel.State.LIVE ? sp.originText() : "");
        bindText(avgValue, avgOrigin, avg, avgHint ? "Escolha o motor em Ajustes" : null);
        BoardModel.Reading lph = model.reading(BoardModel.Metric.FUEL_LH);
        // km/L é a leitura principal; parado usa a média (ou o L/h, por preferência) e o outro vira linha pequena
        br.os308.shell.vehicle.ConsumptionDisplay.Result cd = br.os308.shell.vehicle.ConsumptionDisplay.choose(
                host.prefs().getBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG, true),
                inst.value == null ? null : inst.value, avg.value == null ? null : avg.value, lph.value == null ? null : lph.value);
        if (inst.value == null && (lph.value != null || avg.value != null)) {   // parado: "cut-off" = 0,0 L/h legítimo
            Ui.setTextIfChanged(instValue, cd.primary);
            instValue.setTextColor(ui.p.text);
            String o = cd.fromLph ? lph.label() : avg.label();
            Ui.setTextIfChanged(instOrigin, (cd.tag.isEmpty() ? "" : cd.tag + " • ") + (cd.secondary.isEmpty() ? o : cd.secondary + " • " + o));
            instOrigin.setTextColor(lph.isSimulated() || avg.isSimulated() ? ui.simText() : ui.p.accent);
            sim |= lph.isSimulated() || avg.isSimulated();
        } else {
            bindText(instValue, instOrigin, inst);
        }
        bar.setValues(f(inst), f(avg));
        VehicleApi api = VehicleApi.get();
        simChip.setVisibility(sim || api.active().isSimulated() ? View.VISIBLE : View.GONE);
        // resumo do computador original (A/B, autonomia) saiu: está na aba Computador
        Ui.setTextIfChanged(source, "Fonte ativa: " + api.active().description());
    }

    /** C36: a autonomia do painel subiu >= 50 km com o carro parado. "Enchi" cria o nível; litros avulsos seguem em Ajustes,
     *  onde UM toque registra o abastecimento E atualiza o nível. */
    private void askRefueled(br.os308.shell.vehicle.BoardFeed.TankFeed tank) {
        refuelAsking = true;
        br.os308.shell.vehicle.FuelLog log = BoardFeed.get().fuelLog();
        final br.os308.shell.widget.FuelPicker fuel = new br.os308.shell.widget.FuelPicker(ui,
                br.os308.shell.vehicle.FuelChoice.forTank(host.prefs().getInt(BoardFeed.KEY_FUEL, -1),
                        log == null ? null : log.entries()));
        fuel.view.setPadding(ui.dp(20), 0, ui.dp(20), 0);
        refuelDialog = new android.app.AlertDialog.Builder(host)
                .setTitle("Você abasteceu?")
                .setMessage("A autonomia do painel subiu mais de 50 km com o carro parado. Qual combustível?")
                .setView(fuel.view)
                .setPositiveButton("Enchi o tanque", (d, w) -> {
                    refuelAsking = false;
                    tank.answerRefuel(true);
                    host.prefs().putInt(BoardFeed.KEY_FUEL, fuel.pct());   // só o combustível atual: sem litros não há lançamento
                    BoardFeed.get().applyEngine(host.prefs());
                    refresh();
                })
                .setNeutralButton("Coloquei litros", (d, w) -> {
                    refuelAsking = false;
                    tank.answerRefuel(false);
                    br.os308.shell.vehicle.FuelChoice.handOff(fuel.pct());   // o formulário abre já com a escolha
                    host.show("settings");   // registra lá: um toque lança o registro E o nível
                })
                .setNegativeButton("Não", (d, w) -> {
                    refuelAsking = false;
                    tank.answerRefuel(false);
                })
                .setOnCancelListener(d -> refuelAsking = false)
                .show();
    }
}
