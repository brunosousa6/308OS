package br.os308.shell.screens;

import android.content.Intent;
import android.graphics.Typeface;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.CanLearnSession;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdCanScreenTrigger;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.NwdTripLog;
import br.os308.shell.vehicle.PanelClockCheck;
import br.os308.shell.vehicle.RaiseFrameBook;
import br.os308.shell.vehicle.RaiseObservation;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.vehicle.command.TripQueryAction;
import br.os308.shell.widget.Icon;

/**
 * Caixa CAN ao vivo (C39): um cartão por tipo de quadro FD da caixa Raise — nome, valor, idade, quantas vezes mudou e grau de
 * certeza (confirmado / a confirmar / desconhecido). Inclui os tipos que a NWD recebe e o app ignorava (0x37 avisos do painel,
 * 0x38 ajustes do carro, 0x3A diagnóstico, 0x3B/0x3D/0x3F piloto): quadro de conteúdo desconhecido aparece em HEXADECIMAL,
 * com destaque de cor quando muda; tipo fora do catálogo ganha cartão "não catalogado". Quadro com soma errada é contado e
 * nunca exibido como valor (aceite do C39). Sem fonte de log ativa a tela DIZ isso e mostra o catálogo inteiro em "—", nunca
 * vazia. Somente leitura e OBSERVAÇÃO: nada desta tela vai para o cockpit, BoardModel ou Trip A/B (aceite do C39) — a fonte
 * é o leitor {@link NwdTripLog} que JÁ existe; nenhum logcat novo, nenhuma escrita, nenhuma transmissão.
 *
 * <p>Chave "Caixa CAN" em Ajustes, DESLIGADA de fábrica (contrato 1.1.0 REV02): desligada a tela mostra só o aviso
 * "Desligada. Ligue em Ajustes &gt; Avançado &gt; Caixa CAN." e o leitor não alimenta o livro (nada é gravado); ligada restaura os cartões.
 *
 * <p>C42 (Relógio do painel): cartão no topo com a verificação da hora do ANDROID ({@link PanelClockCheck}, relógio injetado,
 * sem referência no app hoje = "não verificado", NUNCA "hora certa") e o último quadro 0xA6 VISTO no log (envio NWD → caixa;
 * ao vivo o leitor só entrega as tags CAN, então chega por captura/replay). Ajuste de hora = tela nativa do Android
 * (Settings.ACTION_DATE_SETTINGS); o app NÃO envia quadro nenhum — quem envia é a própria NWD (confirmado em campo
 * 15/12/2026). Se o visor não acompanhar o quadro, o texto manda registrar como NÃO SUPORTADO (aceite do C42).
 *
 * <p>C40 (Aprender um ajuste): cartão com o roteiro guiado de 3 repetições — 10 s de silêncio, UM ajuste na tela da NWD,
 * 10 s de silêncio, desfazer — alimentado por {@link CanLearnSession} (lógica pura, relógio injetado). Continua sendo
 * SÓ OBSERVAÇÃO: o app não envia quadro nenhum; a sessão lê o que JÁ chegou ao livro ({@link RaiseFrameBook}) e classifica
 * cada quadro pelo instante da publicação. Candidato só quando o MESMO hex aparece nas 3 repetições e nos dois sentidos;
 * nada enviado = "por esta caixa não dá" (aceite do C40). Nada daqui vai para log, caixa-preta ou exportação.
 */
public final class CanBoxScreen extends Screen {
    /** Janela do destaque de mudança: só troca de cor (nenhuma animação; regra de movimento da 1.1). */
    static final long CHANGE_HIGHLIGHT_MS = 5000;

    /** Cartão montado (um por tipo; a posição é a do livro): TextViews só de texto/cor, sem realocar views no 1 Hz. */
    private static final class Card {
        final TextView[] value;
        final TextView[] sub;
        final TextView footer;

        Card(TextView[] value, TextView[] sub, TextView footer) {
            this.value = value;
            this.sub = sub;
            this.footer = footer;
        }
    }

    private final List<Card> cards = new ArrayList<>();
    /** C42: verificação do relógio do Android (hora civil por relógio injetado — a view não lê o sistema direto). */
    private final PanelClockCheck clock = new PanelClockCheck(PanelClockCheck.SYSTEM_WALL);
    private LinearLayout unknownBox, disabledBox;   // disabledBox: chave desligada, só o aviso
    private ScrollView liveBox;
    private TextView source, sourceTech, totals;
    private TextView clockNow, clockStatus, clockBtn, clockSent;   // C42: cartão do relógio
    private boolean clockWarn;   // C42: último estilo do botão de ajuste (só reaplica na transição)

    // C40: roteiro de aprendizado (só observação; o app NÃO envia quadro nenhum)
    private final CanLearnSession learn = new CanLearnSession(MonoClock.ELAPSED);
    /** Último instante reportado à sessão por tipo: a ponte lê o livro a 1 Hz e só reporta chegadas NOVAS. */
    private final Map<Integer, Long> learnSeenAt = new HashMap<>();
    private TextView learnState, learnObs, learnStartBtn, learnConfirmBtn;
    private boolean learnPrimary;   // último estilo do botão iniciar/cancelar (só reaplica na transição)

    // C41 (D6): botão "Atualizar Trip e autonomia" (3 pedidos FD 04 8F 33/34/35 pela fachada TripQueryAction); chave própria em Ajustes
    private LinearLayout tripCard;
    private TextView tripBtn, tripStatus, tripStopBtn;
    private boolean tripBusy;

    // C46: eventos que fazem a NWD abrir a tela CAN (tecla 0x20 / aviso 0x3F); só exibição
    private TextView trigCount, trigList;
    private long trigVersion = -1;   // versão da lista já pintada: só remonta o texto quando chega evento (sem alocar no 1 Hz)

    public CanBoxScreen(MainActivity h, Ui ui) {
        super(h, ui);
        applyBookSwitch(h.prefs().canBoxEnabled());   // chave gravada: o livro é alimentado desde o boot (igual ao C39 ligado)
    }

    @Override public String title() { return "Caixa CAN ao vivo"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        // Chave "Caixa CAN" (Ajustes) desligada de fábrica (contrato 1.1.0): a tela mostra SÓ o aviso
        disabledBox = ui.card();
        disabledBox.addView(ui.empty(Icon.Kind.CAR, "Desligada. Ligue em Ajustes > Avançado > Caixa CAN.",
                "Desligada, o leitor não grava nada."), ui.matchW());
        root.addView(disabledBox, ui.matchW());
        liveBox = buildLive();
        root.addView(liveBox, ui.margins(Ui.vweight(1), 0, 0, 0, 0));
        applySwitch();
        return root;
    }

    /** Conteúdo ao vivo (o build de antes da chave): cabeçalho, cartões do catálogo, totais e rodapé. */
    private ScrollView buildLive() {
        LinearLayout root = ui.col();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.pill("SOMENTE LEITURA", ui.p.textDim));
        source = ui.label("");
        source.setTextSize(15);
        head.addView(source, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        root.addView(head, ui.matchW());

        totals = ui.label("");
        totals.setTextSize(15);
        root.addView(totals, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(ui.section("Painel e ajustes"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        root.addView(buildClockCard(), ui.margins(ui.matchW(), 0, 8, 0, 0));
        root.addView(buildLearnCard(), ui.margins(ui.matchW(), 0, 8, 0, 0));   // C40: roteiro de aprendizado
        root.addView(buildTriggerCard(), ui.margins(ui.matchW(), 0, 8, 0, 0));   // C46: eventos que abrem a tela CAN da NWD
        root.addView(buildTripQueryCard(), ui.margins(ui.matchW(), 0, 8, 0, 0));   // C41: botão de consulta da Trip (chave própria)
        root.addView(ui.details("Quadros ao vivo por tipo (técnico)", this::buildFrames), ui.margins(ui.matchW(), 0, 8, 0, 0));

        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        return sv;
    }

    /** Cartões por tipo de quadro e notas técnicas: criados só quando o bloco é aberto. */
    private View buildFrames() {
        LinearLayout box = ui.col();
        sourceTech = ui.label("");
        box.addView(sourceTech, ui.matchW());
        List<RaiseFrameBook.Entry> es = RaiseObservation.get().book().entries();
        for (int i = 0; i < RaiseFrameBook.catalogSize() && i < es.size(); i++) {
            box.addView(buildCard(es.get(i)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        unknownBox = ui.col();
        box.addView(unknownBox, ui.matchW());
        TextView foot = ui.label("Um cartão por tipo de quadro FD da caixa Raise (FD len tipo payload ck; ck = soma len..payload, "
                    + "formato confirmado em campo 2026-12-06). Ao vivo o leitor existente entrega só 0x33/0x34/0x35 aos cartões (C46: 0x02/0x20 e 0x3F alimentam só o cartão de eventos); o 0x7D vai ao "
                    + "árbitro de velocidade e o 0x36/0x38 chega em parte pelo CarInfo. Tipos ignorados (0x37, 0x38, 0x3A, 0x3B, "
                    + "0x3D, 0x3F) e não catalogados aparecem em hexadecimal quando houver quadro (captura de campo ou replay do "
                    + "flavor eval, sempre rotulado SIMULADO). Quadro com soma errada é contado, nunca exibido. Nada desta tela "
                    + "alimenta o cockpit, o BoardModel ou o Trip A/B. Relógio (C42): verificação da hora do Android e último "
                    + "0xA6 visto — sem transmissão; envio e efeito no visor: docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md §D. "
                    + "Catálogo: 06_TANQUE_E_CAIXA_CAN.md (esteira 1.1.0 REV02); "
                    + "graus: docs/research/RAISE_CAPTURE_ANALYSIS.md.");
        foot.setTextSize(br.os308.shell.core.UiTokens.FONT_NOTE);
        box.addView(foot, ui.margins(ui.matchW(), 0, 8, 0, 0));
        refresh();
        return box;
    }

    /**
     * Cartão "Relógio do painel" (C42): a NWD É que envia a hora do Android à caixa (quadro 0xA6, na mudança da hora e no
     * tique de cada minuto — confirmado em campo 15/12/2026); o 308 OS NÃO envia quadro nenhum. Aqui: hora do Android
     * agora, verificação honesta ({@link PanelClockCheck} — sem referência no app hoje = "não verificado", nunca "hora
     * certa"), ajuste pela tela nativa do Android e o último 0xA6 VISTO no log para conferir no visor.
     */
    private View buildClockCard() {
        LinearLayout card = ui.card();
        card.addView(ui.section("Relógio do painel"));
        TextView note = ui.label("O 308 OS NÃO envia quadro nenhum: a própria NWD manda a hora do Android à caixa no 0xA6. "
                + "Para o visor acertar, a hora do ANDROID é que precisa estar certa.");
        note.setTextSize(14);
        clockNow = ui.label("Agora no Android: —");
        card.addView(clockNow, ui.margins(ui.matchW(), 0, 8, 0, 0));
        clockStatus = ui.text("—", 15, ui.p.text, true);
        card.addView(clockStatus, ui.margins(ui.matchW(), 0, 4, 0, 0));
        clockBtn = ui.button("Ajustar data e hora do Android", false,
                v -> Apps.start(host, new Intent(Settings.ACTION_DATE_SETTINGS)));
        card.addView(clockBtn, ui.margins(ui.matchW(), 0, 8, 0, 0));
        card.addView(ui.details("Como conferir no visor (técnico)", () -> {
            LinearLayout tech = ui.col();
            clockSent = ui.label("Último 0xA6 visto: —");
            tech.addView(clockSent, ui.matchW());
            TextView check = ui.label("Confire o visor superior: a hora ali deve acompanhar o último quadro acima. Se o visor "
                    + "NÃO mudar quando o quadro mudar, o efeito do 0xA6 no visor é NÃO SUPORTADO neste perfil — registre no "
                    + "livro de campo (aceite do C42).");
            tech.addView(check, ui.margins(ui.matchW(), 0, 6, 0, 0));
            tech.addView(note, ui.margins(ui.matchW(), 0, 6, 0, 0));
            refresh();
            return tech;
        }), ui.matchW());
        return card;
    }

    /** Chave "Caixa CAN" (Ajustes, desligada de fábrica): ligada alimenta o livro e mostra os cartões; desligada mostra só
     *  o aviso e o leitor NÃO grava nada no livro (nenhuma memória extra). */
    private void applySwitch() {
        boolean on = host.prefs().canBoxEnabled();
        applyBookSwitch(on);
        if (disabledBox == null || liveBox == null) return;
        disabledBox.setVisibility(on ? View.GONE : View.VISIBLE);
        liveBox.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** Aplica a chave ao livro da observação. Estático (mesmo padrão de {@code Motion.setLight}) para o Ajustes aplicar
     *  na hora da troca — ligar começa a gravar e desligar PARA imediatamente — sem o Ajustes referenciar a ponte. */
    static void applyBookSwitch(boolean on) {
        RaiseObservation.get().setBookEnabled(on);
        NwdCanScreenTrigger.Log.shared().setEnabled(on);   // C46: mesma chave; desligada não guarda nem um evento
    }

    /** Monta o cartão do tipo (uma vez); a posição na lista é a ordem do livro: catálogo fixo, depois não catalogados. */
    private View buildCard(RaiseFrameBook.Entry e) {
        List<String> labels = RaiseFrameBook.fieldLabels(e.type);
        LinearLayout card = ui.card();
        card.addView(ui.section(String.format(Locale.ROOT, "0x%02X · %s", e.type, e.name)));
        TextView note = ui.label(e.appNote);
        note.setTextSize(14);

        TextView[] value = new TextView[labels.isEmpty() ? 1 : labels.size()];
        TextView[] sub = new TextView[value.length];
        String[] names = labels.isEmpty() ? new String[] {"Quadro (hex)"} : labels.toArray(new String[0]);
        for (int i = 0; i < value.length; i++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = ui.label(names[i]);
            line.addView(name, Ui.weight(1f));
            LinearLayout vcol = ui.col();
            value[i] = ui.text("—", labels.isEmpty() ? 16 : 24, ui.p.text, true);
            if (labels.isEmpty()) value[i].setTypeface(Typeface.MONOSPACE);
            value[i].setGravity(Gravity.END);
            sub[i] = ui.label("");
            sub[i].setTextSize(14);
            sub[i].setGravity(Gravity.END);
            vcol.addView(value[i], ui.matchW());
            vcol.addView(sub[i], ui.matchW());
            line.addView(vcol, Ui.weight(1.4f));
            card.addView(line, ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        TextView footer = ui.label("");
        footer.setTextSize(14);
        card.addView(footer, ui.margins(ui.matchW(), 0, 4, 0, 0));
        card.addView(note, ui.margins(ui.matchW(), 0, 4, 0, 0));
        cards.add(new Card(value, sub, footer));
        return card;
    }

    @Override public void onShow() { applySwitch(); refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) {   // tique de ~1 Hz enquanto visível
        if (host.prefs().tripQueryEnabled()) {   // C41: só alimenta as pré-condições com a chave ligada
            br.os308.shell.vehicle.CallMonitor.start(host.getApplicationContext());   // só leitura; idempotente (estado de chamada)
            TripQueryAction a = tripAction();
            a.observe(s, VehicleApi.get().lastObd());
            a.observeBinder(VehicleApi.get().nwdCanBinder() != null);
        }
        refresh();
    }

    // ------------------------------------------------------------------ C41: botão "Atualizar Trip e autonomia" (D6)

    /** Fachada única do processo; a chave é lida de novo a cada decisão (sem capturar a Activity). */
    private TripQueryAction tripAction() {
        final android.content.Context app = host.getApplicationContext();
        return TripQueryAction.shared(app, () -> new Prefs(app).tripQueryEnabled(), () -> VehicleApi.get().nwdCanBinder());
    }

    private View buildTripQueryCard() {
        tripCard = ui.card();
        tripCard.addView(ui.section("Atualizar Trip e autonomia"));
        TextView note = ui.label("Pede à caixa os 3 quadros de Trip (0x33 autonomia, 0x34 Trip A, 0x35 Trip B) pelo serviço da NWD: "
                + "FD 04 8F 33 / 34 / 35. Só com o carro parado, dois toques para confirmar, uma tentativa, no máximo 3 quadros por 10 s. "
                + "Sem resposta no log: \"enviado, sem confirmação\". Não existe campo para digitar bytes.");
        note.setTextSize(14);
        TextView warning = ui.label("Envia um pedido à caixa CAN. Só com o carro parado; dois toques para confirmar.");
        warning.setTextSize(15);
        tripCard.addView(warning, ui.margins(ui.matchW(), 0, 6, 0, 0));
        tripBtn = ui.button("Atualizar Trip e autonomia", false, v -> onTripTap());
        tripCard.addView(tripBtn, ui.margins(ui.matchW(), 0, 8, 0, 0));
        tripStatus = ui.label("");
        tripCard.addView(tripStatus, ui.margins(ui.matchW(), 0, 6, 0, 0));
        tripStopBtn = ui.button("Parar consultas (até reiniciar o app)", false, v -> {
            tripAction().emergencyStop();
            Ui.setTextIfChanged(tripStatus, "Parada de emergência: nenhuma consulta sai até reiniciar o app.");
        });
        tripCard.addView(tripStopBtn, ui.margins(ui.matchW(), 0, 6, 0, 0));
        tripCard.addView(ui.details("Como funciona (técnico)", () -> note), ui.matchW());
        tripCard.setVisibility(View.GONE);   // chave desligada de fábrica
        return tripCard;
    }

    private void onTripTap() {
        if (tripBusy || !host.prefs().tripQueryEnabled()) return;
        final TripQueryAction a = tripAction();
        if (!a.confirm()) {
            Ui.setTextIfChanged(tripStatus, "Carro parado? Toque de novo em até 5 s para confirmar.");
            return;
        }
        tripBusy = true;
        tripBtn.setEnabled(false);
        Ui.setTextIfChanged(tripStatus, "Consultando...");
        new Thread(() -> {   // Binder fora da thread de UI
            final TripQueryAction.Outcome o = a.requestAndWait();
            host.runOnUiThread(() -> {
                tripBusy = false;
                tripBtn.setEnabled(true);
                Ui.setTextIfChanged(tripStatus, o.text);
            });
        }, "trip-query").start();
    }

    private void updateTripQuery() {
        if (tripCard == null) return;
        boolean on = host.prefs().tripQueryEnabled();
        tripCard.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void refresh() {
        applySwitch();   // a chave pode ter mudado em Ajustes (a view é construída uma vez)
        if (source == null) return;
        long now = MonoClock.ELAPSED.nowMs();
        RaiseFrameBook book = RaiseObservation.get().book();
        List<RaiseFrameBook.Entry> es = book.entries();
        // tipos fora do catálogo (captura/replay): o cartão nasce quando o quadro chega
        while (unknownBox != null && cards.size() < es.size()) {
            unknownBox.addView(buildCard(es.get(cards.size())), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        int seenTypes = 0, refused = 0;
        for (int i = 0; i < es.size(); i++) {
            RaiseFrameBook.Entry e = es.get(i);
            if (e.seen) seenTypes++;
            refused += e.refused;
            if (i < cards.size()) updateCard(cards.get(i), e, now);
        }
        updateClock(es, now);   // C42: relógio do painel (verificação + último 0xA6 visto)
        if (host.prefs().canBoxEnabled()) learnTick(es);   // C40: desligada a chave, a sessão congela
        updateTriggers();   // C46
        updateTripQuery();   // C41
        boolean granted = NwdTripLog.granted(host);
        boolean running = NwdTripLog.running();
        String s, tech;
        if (!granted) {
            s = "Sem leitura ao vivo: o app não tem permissão para ler o registro da central.";
            tech = "SEM FONTE AO VIVO: sem permissão de leitura de log (READ_LOGS). Nada chega; os cartões seguem em “—”.";
        } else if (!running) {
            s = "Sem leitura ao vivo: o leitor do registro da central está parado.";
            tech = "SEM FONTE AO VIVO: leitor do log da NWD parado" + (book.downReason() != null ? " — " + book.downReason() : "")
                    + ". Ele liga com a permissão e o log da NWD ativo (canapp_debug).";
        } else {
            s = NwdTripLog.logcatAlive() ? "Ao vivo" : "Reiniciando a leitura";
            tech = "Ao vivo: leitor " + (NwdTripLog.logcatAlive() ? "rodando" : "reiniciando");
            if (seenTypes == 0) {
                s += " · nenhum quadro ainda";
                tech += " · nenhum quadro ainda (log da NWD desligado? modo raise da ROM off?)";
            }
        }
        boolean simulated = false;
        for (int i = 0; i < es.size(); i++) simulated |= es.get(i).seen && es.get(i).simulated;
        Ui.setTextIfChanged(source, simulated ? "SIMULADO · " + s : s);
        Ui.setTextIfChanged(totals, seenTypes + " de " + es.size() + " tipos de quadro recebidos");
        if (sourceTech != null) Ui.setTextIfChanged(sourceTech, tech + "\nSoma errada (contada, nunca exibida): " + refused
                + " · linhas malformadas: " + book.malformed());
    }

    private void updateCard(Card c, RaiseFrameBook.Entry e, long now) {
        boolean fresh = e.changedRecently(now, CHANGE_HIGHLIGHT_MS);
        if (e.fields.isEmpty()) {   // conteúdo desconhecido: o quadro inteiro em hexadecimal
            Ui.setTextIfChanged(c.value[0], e.seen ? e.hex : "—");
            c.value[0].setTextColor(!e.seen ? ui.p.textDim : fresh ? ui.p.accent : ui.p.text);
            Ui.setTextIfChanged(c.sub[0], e.seen ? "conteúdo desconhecido · grau desconhecido"
                    : "sem quadro; aparece aqui em hexadecimal quando chegar");
        } else {
            for (int i = 0; i < c.value.length && i < e.fields.size(); i++) {
                RaiseFrameBook.Field f = e.fields.get(i);
                String v = f.value == null ? "—" : Ui.fmt(f.value, i == 0 ? 1 : 0)
                        + (f.unit.isEmpty() ? " (unidade a confirmar)" : " " + f.unit);
                Ui.setTextIfChanged(c.value[i], v);
                c.value[i].setTextColor(f.value == null ? ui.p.textDim : fresh ? ui.p.accent : ui.p.text);
                String g = RaiseFrameBook.gradeText(f.grade);
                Ui.setTextIfChanged(c.sub[i], f.value == null
                        ? "— · " + g + " · sem dado (sentinela, faixa ou layout não reconhecido)"
                        : f.samples == 0 ? g + " · sem amostra de painel válida"
                        : g + " · " + f.samples + (f.samples == 1 ? " amostra de painel" : " amostras de painel"));
            }
        }
        String foot = e.seen
                ? (e.simulated ? "SIMULADO · " : "") + "idade " + NwdCarMerger.ageText(e.ageMs(now))
                        + " · mudou " + e.changes + (e.changes == 1 ? " vez" : " vezes")
                : "nenhum quadro íntegro ainda";
        if (e.refused > 0) foot += " · soma errada: " + e.refused + " (contada, nunca exibida)";
        Ui.setTextIfChanged(c.footer, foot);
    }

    /**
     * Cartão do relógio (C42): verificação com referência null — o app ainda NÃO tem fonte de hora confiável (GPS fix ou
     * hora do celular), então o resultado honesto é "não verificado", NUNCA "hora certa". Último 0xA6 visto: quadro não
     * catalogado do livro (ao vivo o leitor entrega só as tags CAN; o 0xA6 sai na tag nwdapp_UartCommunication da NWD e
     * chega aqui por captura de campo ou replay — sempre rotulado SIMULADO quando for o caso).
     */
    private void updateClock(List<RaiseFrameBook.Entry> es, long now) {
        if (clockStatus == null) return;
        PanelClockCheck.Result r = clock.check(null);
        Ui.setTextIfChanged(clockNow, "Agora no Android: " + fmtWall(clock.nowWallMs()));
        Ui.setTextIfChanged(clockStatus, r.text);
        clockStatus.setTextColor(r.openTimeSettings ? ui.p.warn : ui.p.text);
        if (clockWarn != r.openTimeSettings) {   // aviso liga/desliga: só na transição (sem retrabalho no 1 Hz)
            clockWarn = r.openTimeSettings;
            ui.setPrimary(clockBtn, clockWarn);
        }
        RaiseFrameBook.Entry a6 = null;
        for (RaiseFrameBook.Entry e : es) if (e.type == 0xA6 && e.seen) { a6 = e; break; }
        String sent;
        if (a6 == null) {
            sent = "Último 0xA6 visto: nenhum ainda. Ao vivo o leitor entrega as tags CAN da NWD; o 0xA6 (envio NWD → caixa) "
                    + "sai na tag nwdapp_UartCommunication e chega aqui por captura de campo ou replay (SIMULADO).";
        } else {
            PanelClockCheck.A6 d = PanelClockCheck.decodeA6(a6.hex);
            sent = "Último 0xA6 visto: " + (d != null ? d.text() : a6.hex) + (a6.simulated ? " · SIMULADO" : "")
                    + " · há " + NwdCarMerger.ageText(a6.ageMs(now)) + " · mudou " + a6.changes
                    + (a6.changes == 1 ? " vez" : " vezes");
        }
        if (clockSent != null) Ui.setTextIfChanged(clockSent, sent);
    }

    // ------------------------------------------------------------------ C46: eventos que abrem a tela CAN da NWD (só exibição)

    /**
     * Cartão "Eventos da tela CAN da NWD" (C46 item 2): últimos {@value NwdCanScreenTrigger#KEEP} quadros que fazem a NWD
     * abrir {@code com.nwd.can.setting} — tecla 0x20 (confirmado em log; origem física PROVÁVEL = haste do computador de
     * bordo) e aviso do painel 0x3F (provável, só pelo código da NWD). Hora e contador por evento. O app NÃO envia nada e
     * não grava nada: lista só em memória, esvaziada ao desligar a chave "Caixa CAN".
     */
    private View buildTriggerCard() {
        LinearLayout card = ui.card();
        card.addView(ui.section("Eventos que abrem a tela CAN da central"));
        TextView note = ui.label("Quadro 0x02 com dado 0x20 (FD 04 02 20 26) chega 4–8 ms antes de a NWD abrir a tela CAN; "
                + "0x3F é o aviso do painel. Só observação: o app não envia nada. Roteiro: docs/field/C46_ROTEIRO_CAUSA.md.");
        note.setTextSize(14);
        trigCount = ui.text("Nenhum evento ainda.", 15, ui.p.text, true);
        card.addView(trigCount, ui.margins(ui.matchW(), 0, 8, 0, 0));
        card.addView(ui.details("Lista e detalhes técnicos", () -> {
            LinearLayout tech = ui.col();
            trigList = ui.label("");
            tech.addView(trigList, ui.matchW());
            tech.addView(note, ui.margins(ui.matchW(), 0, 6, 0, 0));
            trigVersion = -1;
            updateTriggers();
            return tech;
        }), ui.matchW());
        return card;
    }

    private void updateTriggers() {
        if (trigCount == null) return;
        NwdCanScreenTrigger.Log log = NwdCanScreenTrigger.Log.shared();
        long v = log.version();
        if (v == trigVersion) return;   // nada novo: sem texto, sem alocação
        trigVersion = v;
        List<NwdCanScreenTrigger.Event> ev = log.recent();
        Ui.setTextIfChanged(trigCount, ev.isEmpty() ? "Nenhum evento ainda."
                : "Pela tecla: " + log.keyCount() + " · Por aviso do painel: " + log.warnCount());
        if (trigList == null) return;
        StringBuilder b = new StringBuilder();
        TimeZone tz = TimeZone.getDefault();
        for (NwdCanScreenTrigger.Event e : ev) {
            if (b.length() > 0) b.append('\n');
            b.append(e.line(tz));
        }
        Ui.setTextIfChanged(trigList, b.toString());
    }

    // ------------------------------------------------------------------ C40: aprender um ajuste observando a NWD (nada é enviado)

    /**
     * Cartão "Aprender um ajuste" (C40): roteiro guiado de 3 repetições — 10 s de silêncio, UM ajuste na tela
     * da NWD, 10 s de silêncio, desfazer — começando por zerar Trip A, unidade de consumo, luz de
     * acompanhamento e idioma. O app NÃO envia quadro nenhum: só observa o que JÁ chegou ao livro (C39). Ao
     * vivo a tag CAN entrega o que a CAIXA manda (caixa → NWD); o envio da NWD sai na tag
     * nwdapp_UartCommunication, que o leitor atual não lê — a sessão só enxerga esse TX em captura/replay, e a
     * separação de sentidos de verdade se faz na captura do log no PC (docs/research/RAISE_COMANDOS_APRENDIDOS.md).
     */
    private View buildLearnCard() {
        LinearLayout card = ui.card();
        card.addView(ui.section("Aprender um ajuste"));
        TextView how = ui.label("Mude um ajuste na tela da central quando pedido e desfaça depois, 3 vezes. O app não envia nada.");
        how.setTextSize(15);
        card.addView(how, ui.margins(ui.matchW(), 0, 6, 0, 0));
        TextView note = ui.label("Roteiro: 10 s de silêncio, mude UM ajuste na tela da NWD, 10 s de silêncio, "
                + "desfaça — 3 vezes. Comece por: zerar Trip A, unidade de consumo, luz de acompanhamento, idioma. "
                + "O app NÃO envia quadro nenhum: só observa o que chega ao livro. Ao vivo ele lê o que a CAIXA "
                + "manda (tag CAN); o que a NWD ENVIA sai na tag nwdapp_UartCommunication — para separar os "
                + "sentidos de verdade, capture o log no PC no momento do ajuste.");
        note.setTextSize(14);
        learnState = ui.text("Parado.", 15, ui.p.text, true);
        card.addView(learnState, ui.margins(ui.matchW(), 0, 8, 0, 0));
        learnStartBtn = ui.button("Iniciar roteiro (3 repetições)", true, v -> {
            CanLearnSession.Snapshot s = learn.snap();
            if (s.phase == CanLearnSession.Phase.IDLE || s.phase == CanLearnSession.Phase.DONE) learn.start();
            else learn.cancel();
            refresh();
        });
        card.addView(learnStartBtn, ui.margins(ui.matchW(), 0, 8, 0, 0));
        learnConfirmBtn = ui.button("Mudei o ajuste — confirmar", false, v -> {
            if (!learn.confirmChange()) learn.confirmUndo();
            refresh();
        });
        card.addView(learnConfirmBtn, ui.margins(ui.matchW(), 0, 8, 0, 0));
        card.addView(ui.details("Registro e roteiro (técnico)", () -> {
            LinearLayout tech = ui.col();
            learnObs = ui.label("");
            tech.addView(learnObs, ui.matchW());
            tech.addView(note, ui.margins(ui.matchW(), 0, 6, 0, 0));
            updateLearn(learn.snap());
            return tech;
        }), ui.matchW());
        return card;
    }

    /**
     * Ponte livro → sessão e TICK das fases (o refresh é 1 Hz). Reporta só chegadas NOVAS por tipo com o
     * instante da PUBLICAÇÃO ({@code atMono}), não o do refresh — o quadro pertence à fase em que foi
     * publicado. Limitação honesta da via: entre dois tiques o livro guarda só o último quadro de cada tipo;
     * a captura completa de um ajuste segue sendo o logcat no PC. Falha da sessão nunca derruba a tela.
     */
    private void learnTick(List<RaiseFrameBook.Entry> es) {
        for (RaiseFrameBook.Entry e : es) {
            if (!e.seen || e.atMono == Long.MIN_VALUE) continue;
            Long last = learnSeenAt.get(e.type);
            if (last != null && e.atMono <= last) continue;
            learnSeenAt.put(e.type, e.atMono);
            try {
                learn.onFrame(e.hex, CanLearnSession.directionOfKnown(e.type), e.atMono, e.simulated);
            } catch (RuntimeException ignored) {
                // observação: nunca derruba a tela nem o leitor
            }
        }
        updateLearn(learn.snap());
    }

    /** Pinta o cartão C40 a partir do snapshot (a lógica toda é da sessão; aqui só texto e estilo). */
    private void updateLearn(CanLearnSession.Snapshot s) {
        if (learnState == null) return;
        String state;
        switch (s.phase) {
            case SILENCE_BEFORE:
                state = "Repetição " + s.repetition + " de " + CanLearnSession.REPETITIONS
                        + " · silêncio antes de mudar: " + secsLeft(s.silenceLeftMs) + " — não toque em nada.";
                break;
            case CHANGE:
                state = "Repetição " + s.repetition + " de " + CanLearnSession.REPETITIONS
                        + " · MUDE UM ajuste na tela da central e confirme aqui.";
                break;
            case SILENCE_MID:
                state = "Repetição " + s.repetition + " de " + CanLearnSession.REPETITIONS
                        + " · silêncio depois de mudar: " + secsLeft(s.silenceLeftMs) + ".";
                break;
            case UNDO:
                state = "Repetição " + s.repetition + " de " + CanLearnSession.REPETITIONS
                        + " · DESFAÇA o ajuste na tela da central e confirme aqui.";
                break;
            case DONE:
                state = verdictText(s);
                break;
            default:
                state = "Parado.";
                break;
        }
        if (s.simulated) state += " · SIMULADO";
        Ui.setTextIfChanged(learnState, state);

        boolean running = s.phase != CanLearnSession.Phase.IDLE && s.phase != CanLearnSession.Phase.DONE;
        Ui.setTextIfChanged(learnStartBtn, running ? "Cancelar roteiro" : "Iniciar roteiro (3 repetições)");
        if (learnPrimary != running) {   // aviso liga/desliga: só na transição (sem retrabalho no 1 Hz)
            learnPrimary = running;
            ui.setPrimary(learnStartBtn, !running);   // parado: "iniciar" é a ação destacada
        }
        boolean manual = s.phase == CanLearnSession.Phase.CHANGE || s.phase == CanLearnSession.Phase.UNDO;
        Ui.setTextIfChanged(learnConfirmBtn, s.phase == CanLearnSession.Phase.UNDO
                ? "Desfizei o ajuste — confirmar" : "Mudei o ajuste — confirmar");
        learnConfirmBtn.setEnabled(manual);
        if (learnObs != null) Ui.setTextIfChanged(learnObs, obsText(s));
    }

    /** Veredito ao fim das 3 repetições (aceites do C40, texto honesto: nada é afirmado sem eco nos dois sentidos). */
    private static String verdictText(CanLearnSession.Snapshot s) {
        switch (s.verdict) {
            case CANDIDATE_FOUND:
                return "Roteiro completo — CANDIDATO (apareceu nas " + CanLearnSession.REPETITIONS
                        + " repetições e nos dois sentidos): " + joinHex(s.candidates) + ".";
            case ONE_WAY_ONLY:
                return "Roteiro completo — sem eco nos dois sentidos, nada afirmado. Enviado visto nas "
                        + CanLearnSession.REPETITIONS + " sem eco: "
                        + (s.txAlwaysNoEcho.isEmpty() ? "nenhum quadro repetido" : joinHex(s.txAlwaysNoEcho))
                        + " — conferir com a captura no computador.";
            default:
                return "Roteiro completo — POR ESTA CAIXA NÃO DÁ: o que a central envia à caixa não chegou a esta tela. "
                        + "Antes de descartar, faça a captura no computador no momento do ajuste.";
        }
    }

    /** Registro por repetição: durante o roteiro mostra a corrente; ao fim, as três em sequência. */
    private static String obsText(CanLearnSession.Snapshot s) {
        if (s.phase == CanLearnSession.Phase.IDLE || s.reps.isEmpty()) return "Nada registrado ainda.";
        StringBuilder b = new StringBuilder();
        int upto = s.phase == CanLearnSession.Phase.DONE ? s.reps.size() : 1;
        for (int i = 0; i < upto; i++) {
            CanLearnSession.RepView r = s.reps.get(i);
            if (b.length() > 0) b.append('\n');
            b.append("r").append(i + 1).append(" · mudar TX: ").append(hexOrNone(r.changeTx))
                    .append(" · RX: ").append(hexOrNone(r.changeRx))
                    .append(" · desfazer TX: ").append(hexOrNone(r.undoTx))
                    .append(" · RX: ").append(hexOrNone(r.undoRx))
                    .append(" · fundo do silêncio: ").append(r.silenceArrivals)
                    .append(r.silenceArrivals == 1 ? " chegada (" : " chegadas (")
                    .append(r.silenceDistinct).append(r.silenceDistinct == 1 ? " quadro)" : " quadros)");
        }
        if (s.outOfSession > 0) b.append("\nFora do roteiro (contado, nunca registrado): ").append(s.outOfSession);
        return b.toString();
    }

    private static String hexOrNone(List<String> hex) { return hex.isEmpty() ? "—" : joinHex(hex); }

    private static String joinHex(List<String> hex) {
        StringBuilder b = new StringBuilder();
        for (String h : hex) {
            if (b.length() > 0) b.append(" · ");
            b.append(h);
        }
        return b.toString();
    }

    /** "7 s" — segundos que faltam do silêncio, arredondados para cima (a contagem regressiva da tela). */
    private static String secsLeft(long leftMs) { return ((leftMs + 999) / 1000) + " s"; }

    /** "dd/mm/aaaa hh:mm" — por minuto: o texto só muda na virada do minuto (sem redesenho a cada segundo). */
    private static String fmtWall(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(Locale.ROOT, "%02d/%02d/%04d %02d:%02d", c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }
}
