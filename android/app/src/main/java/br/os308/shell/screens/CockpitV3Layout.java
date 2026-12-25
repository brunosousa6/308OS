package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.Palette;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.vehicle.TripNowUiModel;
import br.os308.shell.widget.AaHomeCard;
import br.os308.shell.widget.CallCard;
import br.os308.shell.widget.CallCardModel;
import br.os308.shell.widget.CockpitVehicleStage;
import br.os308.shell.widget.EcoLeafView;
import br.os308.shell.widget.MessageCard;
import br.os308.shell.widget.MessageCardModel;
import br.os308.shell.widget.SpeedArcView;

/**
 * Árvore de views da Home Cockpit V3 (miolo entre o cabeçalho de 60 dp do shell e o dock; sem rolagem; ~996 x ~458 dp a 1024x600):
 * <pre>
 *  esquerda 27%                 centro 40%                      direita 33%
 *  velocímetro (57%)            cumprimento                     mini-player Android Auto (52%, espaço PERMANENTE)
 *    arco + número 72 sp        palco do carro (CarHero)        Minha viagem (48%)
 *    autonomia retida (1 linha)   luz ambiente/piso estáticos     km/L km / L duração / custo / origem
 *  ECO (43%)                    aberturas + faróis (abaixo)     C19: com chamada, o cartão dela toma o espaço do
 *    folha quadrada 72 dp + texto grande                          mini-player (chamada > mensagem > viagem)
 * </pre>
 * Só constrói e expõe as views; os dados chegam pela {@link HomeScreen} (nada é calculado aqui). {@link #bindTrip} só troca texto que mudou.
 */
final class CockpitV3Layout {
    /** Destinos de toque (a Home decide o que abrir). */
    interface Nav { void profiles(); void car(); void tripCost(); }

    static final int GAP_DP = 10;

    /** C32 (F18): letras da tela de dirigir — o teste DrivingLegibilityTest varra estas listas; manter em sincronia com
     *  os tamanhos usados abaixo. nota = rótulo/unidade/origem/legenda (>= UiTokens.DRIVE_FONT_NOTE); texto = leitura
     *  principal e números (>= UiTokens.DRIVE_FONT_TEXT). Se não couber, corta palavra e o detalhe fica a um toque. */
    public static final int[] DRIVE_NOTE_SP = {14, 14, 14, 14, 14, 14, 14, 14, 16};   // unidade e rótulo da célula, tag da velocidade, " km", legenda da autonomia, "ECO · nesta viagem", origem ECO, origem da viagem, "km/h"
    public static final int[] DRIVE_TEXT_SP = {17, 17, 22, 23, 32, 76};           // "Minha viagem", "Detalhes ›", autonomia/células L-duração-custo, manchete ECO, células km/L e km, velocidade
    private static final float W_LEFT = 0.27f, W_CENTER = 0.40f, W_RIGHT = 0.33f;
    private static final float H_SPEED = 0.57f, H_ECO = 0.43f, H_AA = 0.52f, H_TRIP = 0.48f;
    private static final String NONE = "—";

    final Ui ui;
    final LinearLayout root;
    // esquerda
    final SpeedArcView arc;
    final TextView speedNum, speedTag, rangeNum, rangeLegend;
    final EcoLeafView ecoLeaf;
    final TextView ecoHeadline, ecoOrigin;
    final View ecoPanel;
    // centro
    final CockpitVehicleStage stage;
    // direita
    final AaHomeCard aaCard;
    final CallCard callCard;
    final View tripCard;
    final MessageCard msgCard;
    final Cell tnKmpl, tnKm, tnLiters, tnDur, tnCost;
    final TextView tnSource;
    private final View tnValues, tnEmpty;
    private boolean tnDim;

    /** Rótulo curto (opcional) sobre valor + unidade na mesma linha. */
    static final class Cell {
        final LinearLayout box;
        final TextView v, u;

        Cell(Ui ui, String caption, int valueSp, String unit, Palette p) {
            box = ui.col();
            if (caption != null) {
                TextView c = ui.text(caption, UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
                c.setSingleLine(true);
                box.addView(c);
            }
            LinearLayout line = ui.row();
            line.setGravity(Gravity.BOTTOM);
            v = ui.text(NONE, valueSp, p.text, true);
            v.setSingleLine(true);
            u = ui.text(unit, UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
            u.setSingleLine(true);
            u.setPadding(ui.dp(4), 0, 0, ui.dp(2));
            line.addView(v);
            line.addView(u);
            box.addView(line);
        }
    }

    CockpitV3Layout(Ui ui, ThemeSpec th, Nav nav, AaHomeCard.Actions aa, CallCard.Actions call, MessageCard.Actions msg) {
        this.ui = ui;
        Palette p = ui.p;
        root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        // ------------------------------------------------------------ esquerda: velocímetro + ECO
        LinearLayout left = ui.col();

        LinearLayout speed = ui.col();
        speed.setBackground(ui.cardBg(p.surface));
        speed.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        FrameLayout gauge = new FrameLayout(ui.ctx());
        arc = new SpeedArcView(ui.ctx(), Palette.withAlpha(p.text, 0x22), p.accent, Palette.withAlpha(p.glow, (int) (0x14 + 0x50 * p.glowK)), ui.dp(13));
        gauge.addView(arc, Ui.fill());
        LinearLayout num = ui.col();
        num.setGravity(Gravity.CENTER_HORIZONTAL);
        speedNum = ui.text(NONE, 76, p.text, true);
        speedNum.setSingleLine(true);
        // WRAP_CONTENT explícito: com o default MATCH_PARENT o setText não pede relayout e "23" cortava na largura do "3" (campo vc43)
        num.addView(speedNum, ui.wrap());
        num.addView(ui.text("km/h", 16, p.textDim, false), ui.wrap());   // centrado sob o número (pai CENTER_HORIZONTAL)
        speedTag = ui.text(br.os308.shell.vehicle.HeroProvenance.NONE, UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
        speedTag.setGravity(Gravity.CENTER_HORIZONTAL);
        speedTag.setSingleLine(true);
        speedTag.setEllipsize(android.text.TextUtils.TruncateAt.END);
        num.addView(speedTag, ui.margins(new LinearLayout.LayoutParams(ui.dp(130), LinearLayout.LayoutParams.WRAP_CONTENT), 0, 2, 0, 0));   // largura fixa entre as pontas do arco: "sem dado" não encolhe junto com o traço
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ui.dp(170), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        np.topMargin = ui.dp(-6);
        gauge.addView(num, np);
        speed.addView(gauge, Ui.vweight(1f));
        speed.addView(ui.divider());   // separa o número protagonista da linha secundária
        // autonomia retida (vc42): continua visível como linha secundária do bloco de velocidade
        LinearLayout rr = ui.row();
        rr.setMinimumHeight(ui.dp(34));
        rangeNum = ui.text(NONE, 22, p.text, true);
        rangeNum.setSingleLine(true);
        rr.addView(rangeNum);
        TextView ru = ui.text(" km", UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
        ru.setPadding(0, 0, 0, ui.dp(2));
        rr.addView(ru, ui.wrap());
        rangeLegend = ui.text("", UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
        rangeLegend.setMaxLines(2);
        rangeLegend.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        rangeLegend.setEllipsize(android.text.TextUtils.TruncateAt.END);
        CockpitVehicleStage.noHyphen(rangeLegend);
        rr.addView(rangeLegend, ui.margins(Ui.weight(1f), 8, 0, 0, 0));
        speed.addView(rr, ui.margins(ui.matchW(), 2, 0, 2, 0));
        left.addView(speed, ui.vweight(H_SPEED));

        LinearLayout eco = ui.col();
        eco.setBackground(ui.cardBg(p.surface));
        eco.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        eco.setClickable(true);
        eco.setOnClickListener(v -> nav.tripCost());
        TextView eh = ui.text("ECO · nesta viagem", UiTokens.DRIVE_FONT_NOTE, p.textDim, true);
        eh.setSingleLine(true);
        eco.addView(eh, ui.matchW());
        LinearLayout er = ui.row();
        ecoLeaf = new EcoLeafView(ui.ctx(), p.textDim, Palette.over(p.surface, p.bgBottom));
        er.addView(ecoLeaf, new LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)));   // QUADRADA: a folha desenha em quadrado
        ecoHeadline = ui.text("Aguardando viagem", 23, p.textDim, true);
        ecoHeadline.setMaxLines(3);
        ecoHeadline.setEllipsize(android.text.TextUtils.TruncateAt.END);
        CockpitVehicleStage.noHyphen(ecoHeadline);
        er.addView(ecoHeadline, ui.margins(Ui.weight(1f), 10, 0, 0, 0));
        eco.addView(er, ui.margins(ui.matchW(), 0, 6, 0, 0));
        ecoOrigin = ui.text("", UiTokens.DRIVE_FONT_NOTE, p.textDim, false);   // 1 linha de origem; 2 porque termina em qualificadores de honestidade (estimado, vencido); C32: detalhe da origem fica a um toque (o cartão abre a viagem)
        ecoOrigin.setMaxLines(2);
        ecoOrigin.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ecoOrigin.setGravity(Gravity.BOTTOM);
        CockpitVehicleStage.noHyphen(ecoOrigin);
        eco.addView(ecoOrigin, ui.margins(Ui.vweight(1f), 0, 6, 0, 0));
        ecoPanel = eco;
        left.addView(eco, ui.margins(ui.vweight(H_ECO), 0, GAP_DP, 0, 0));
        root.addView(left, ui.margins(Ui.weight(W_LEFT), 0, 0, GAP_DP, 0));

        // ------------------------------------------------------------ centro: o carro
        stage = new CockpitVehicleStage(ui, th, v -> nav.profiles(), v -> nav.car());
        root.addView(stage, ui.margins(Ui.weight(W_CENTER), 0, 0, GAP_DP, 0));

        // ------------------------------------------------------------ direita: Android Auto + Minha viagem
        LinearLayout right = ui.col();
        // C19: o cartão de chamada ocupa o MESMO espaço do mini-player (chamada > mensagem > viagem); um dos dois
        // fica sempre GONE, então a coluna nunca muda de tamanho.
        callCard = new CallCard(ui, call);
        callCard.view().setVisibility(View.GONE);
        right.addView(callCard.view(), ui.vweight(H_AA));
        aaCard = new AaHomeCard(ui, aa);
        right.addView(aaCard.view(), ui.vweight(H_AA));

        LinearLayout trip = ui.col();
        trip.setBackground(ui.cardBg(p.surface));
        trip.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        trip.setClickable(true);
        trip.setOnClickListener(v -> nav.tripCost());
        TextView th0 = ui.text("Minha viagem", UiTokens.DRIVE_FONT_TEXT, p.text, true);
        th0.setSingleLine(true);
        TextView more = ui.text("Detalhes ›", UiTokens.DRIVE_FONT_TEXT, p.accent, true);
        more.setSingleLine(true);
        LinearLayout titleRow = ui.row();
        titleRow.addView(th0, Ui.weight(1f));
        titleRow.addView(more, ui.wrap());
        trip.addView(titleRow, ui.matchW());
        LinearLayout vals = ui.col();
        vals.setGravity(Gravity.CENTER_VERTICAL);
        tnValues = vals;
        tnKmpl = new Cell(ui, "Consumo", 32, " km/L", p);
        tnKm = new Cell(ui, "Distância", 32, " km", p);
        tnLiters = new Cell(ui, "Combustível", 22, " L", p);
        tnDur = new Cell(ui, "Duração", 22, "", p);
        tnCost = new Cell(ui, null, 22, "", p);   // só com preço configurado; o "R$" já diz o que é
        vals.addView(row2(tnKmpl.box, tnKm.box), ui.matchW());
        vals.addView(row2(tnLiters.box, tnDur.box), ui.margins(ui.matchW(), 0, 4, 0, 0));
        vals.addView(tnCost.box, ui.margins(ui.matchW(), 0, 4, 0, 0));
        trip.addView(vals, ui.margins(ui.vweight(1f), 0, 4, 0, 0));
        LinearLayout none = ui.row();   // sem viagem: uma frase no lugar de quatro traços
        none.addView(ui.iconBadge(br.os308.shell.widget.Icon.Kind.ROUTE, p.accent, 56));
        LinearLayout nt = ui.col();
        nt.addView(ui.text("Pronto para sair", 20, p.text, true));
        TextView ns = ui.text("A viagem começa sozinha quando o carro liga.", UiTokens.DRIVE_FONT_NOTE, p.textDim, false);
        CockpitVehicleStage.noHyphen(ns);
        nt.addView(ns, ui.margins(ui.matchW(), 0, 4, 0, 0));
        none.addView(nt, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f), 14, 0, 0, 0));
        tnEmpty = none;
        trip.addView(none, ui.margins(ui.vweight(1f), 0, 4, 0, 0));
        tnSource = ui.text("", UiTokens.DRIVE_FONT_NOTE, p.textDim, false);   // C32: origem resumida; o detalhe fica a um toque (o cartão abre a viagem)
        tnSource.setSingleLine(true);
        tnSource.setEllipsize(android.text.TextUtils.TruncateAt.END);
        trip.addView(tnSource, ui.matchW());
        tripCard = trip;
        right.addView(trip, ui.margins(ui.vweight(H_TRIP), 0, GAP_DP, 0, 0));
        // C14: o cartão do WhatsApp ocupa o MESMO espaço de "Minha viagem" (mesmo peso e margem); um dos dois fica sempre GONE,
        // então a coluna e o mini-player do Android Auto nunca mudam de lugar nem de tamanho.
        msgCard = new MessageCard(ui, msg);
        msgCard.view().setVisibility(View.GONE);
        right.addView(msgCard.view(), ui.margins(ui.vweight(H_TRIP), 0, GAP_DP, 0, 0));
        root.addView(right, Ui.weight(W_RIGHT));

        bindTrip(null);
    }

    private LinearLayout row2(View a, View b) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        r.addView(a, Ui.weight(1f));
        r.addView(b, Ui.weight(1f));
        return r;
    }

    /** "Minha viagem" agora (TripNowPresenter é o formatador único): km/L, km, L ("~" se estimado), duração, custo SÓ com preço, 1 linha de origem. */
    void bindTrip(TripNowUiModel m) {
        if (m == null) m = new br.os308.shell.vehicle.TripNowUiModel(false, NONE, NONE, NONE, false, NONE, null, "Sem viagem", null, NONE, false);
        Ui.setTextIfChanged(tnKmpl.v, m.kmPerL);
        Ui.setTextIfChanged(tnKmpl.u, " " + m.consumptionUnit);
        Ui.setTextIfChanged(tnKm.v, m.km);
        Ui.setTextIfChanged(tnLiters.v, m.litersEstimated && !NONE.equals(m.liters) ? "~" + m.liters : m.liters);
        Ui.setTextIfChanged(tnDur.v, m.duration);
        boolean hasCost = m.cost != null;
        setVisible(tnCost.box, hasCost);
        Ui.setTextIfChanged(tnCost.v, hasCost ? m.cost : "");
        Ui.setTextIfChanged(tnCost.u, hasCost && m.costPartial ? " (parcial)" : "");
        String src;
        if (!m.available) src = (m.simulated ? "SIMULADO · " : "") + "Sem viagem em andamento";
        else src = m.source + (m.idle ? " · parado" : "") + (m.stale ? " · dado vencido" : "");
        Ui.setTextIfChanged(tnSource, src);
        ui.markSim(tnSource, ui.p.textDim);
        setVisible(tnValues, m.available);
        setVisible(tnEmpty, !m.available);
        setVisible(tnSource, m.available || m.simulated);
        boolean dim = m.stale;   // dado vencido atenua os números; eles nunca viram zero
        if (dim != tnDim) { tnDim = dim; tnValues.setAlpha(dim ? 0.6f : 1f); }
    }

    /**
     * C19: liga o cartão de chamada (modelo fundido pelo {@link HomeScreen} a partir do backend) e decide quem fica no
     * espaço do mini-player: com chamada, o cartão dela (mensagem/mídia e linha de viagem saem junto com o mini-player);
     * sem chamada, tudo como antes. A troca de visibilidade só no mudou (nada de relayout por tique).
     */
    void bindCall(CallCardModel.Ui m) {
        if (m == null) m = CallCardModel.Ui.HIDDEN;
        callCard.show(m);
        setVisible(callCard.view(), m.visible());
        setVisible(aaCard.view(), !m.visible());
    }

    /**
     * C14: decide quem fica no slot de "Minha viagem": o cartão do WhatsApp (modelo visível) ou a viagem. Chamada com chamada
     * em curso passa HIDDEN (a chamada tem prioridade). A troca de visibilidade só acontece quando muda.
     */
    void bindMessage(MessageCardModel.Ui m) {
        if (m == null) m = MessageCardModel.Ui.HIDDEN;
        msgCard.show(m);
        setVisible(msgCard.view(), m.visible);
        setVisible(tripCard, !m.visible);
    }

    private static void setVisible(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }
}
