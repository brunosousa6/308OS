package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.NwdTripLog;
import br.os308.shell.vehicle.RaiseFrameBook;
import br.os308.shell.vehicle.RaiseObservation;
import br.os308.shell.vehicle.VehicleSnapshot;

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
 * "Desligada. Ligue em Ajustes &gt; Caixa CAN." e o leitor não alimenta o livro (nada é gravado); ligada restaura os cartões.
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
    private LinearLayout unknownBox, disabledBox;   // disabledBox: chave desligada, só o aviso
    private ScrollView liveBox;
    private TextView source, totals;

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
        TextView off = ui.text("Desligada. Ligue em Ajustes > Caixa CAN.", 16, ui.p.text, true);
        disabledBox.addView(off, ui.matchW());
        root.addView(disabledBox, ui.margins(ui.matchW(), 8, 0, 0, 0));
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
        head.addView(ui.chip("SOMENTE LEITURA", 0xFF1A1A1A, ui.p.warn));
        source = ui.label("");
        head.addView(source, ui.margins(Ui.weight(1), 12, 0, 0, 0));
        root.addView(head, ui.matchW());

        RaiseFrameBook book = RaiseObservation.get().book();
        List<RaiseFrameBook.Entry> es = book.entries();
        for (int i = 0; i < RaiseFrameBook.catalogSize() && i < es.size(); i++) {
            root.addView(buildCard(es.get(i)), ui.margins(ui.matchW(), 6, 8, 0, 0));
        }

        unknownBox = ui.col();
        root.addView(unknownBox, ui.matchW());

        totals = ui.label("");
        totals.setTextSize(12);
        root.addView(totals, ui.margins(ui.matchW(), 8, 0, 0, 0));

        TextView foot = ui.label("Um cartão por tipo de quadro FD da caixa Raise (FD len tipo payload ck; ck = soma len..payload, "
                + "formato confirmado em campo 2026-12-06). Ao vivo o leitor existente entrega só 0x33/0x34/0x35; o 0x7D vai ao "
                + "árbitro de velocidade e o 0x36/0x38 chega em parte pelo CarInfo. Tipos ignorados (0x37, 0x38, 0x3A, 0x3B, "
                + "0x3D, 0x3F) e não catalogados aparecem em hexadecimal quando houver quadro (captura de campo ou replay do "
                + "flavor eval, sempre rotulado SIMULADO). Quadro com soma errada é contado, nunca exibido. Nada desta tela "
                + "alimenta o cockpit, o BoardModel ou o Trip A/B. Catálogo: 06_TANQUE_E_CAIXA_CAN.md (esteira 1.1.0 REV02); "
                + "graus: docs/research/RAISE_CAPTURE_ANALYSIS.md.");
        foot.setTextSize(12);
        root.addView(foot, ui.margins(ui.matchW(), 6, 0, 0, 0));

        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(root);
        return sv;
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
    static void applyBookSwitch(boolean on) { RaiseObservation.get().setBookEnabled(on); }

    /** Monta o cartão do tipo (uma vez); a posição na lista é a ordem do livro: catálogo fixo, depois não catalogados. */
    private View buildCard(RaiseFrameBook.Entry e) {
        List<String> labels = RaiseFrameBook.fieldLabels(e.type);
        LinearLayout card = ui.card();
        card.addView(ui.title(String.format(Locale.ROOT, "0x%02X · %s", e.type, e.name)));
        TextView note = ui.label(e.appNote);
        note.setTextSize(12);
        card.addView(note, ui.matchW());

        TextView[] value = new TextView[labels.isEmpty() ? 1 : labels.size()];
        TextView[] sub = new TextView[value.length];
        String[] names = labels.isEmpty() ? new String[] {"Quadro (hex)"} : labels.toArray(new String[0]);
        for (int i = 0; i < value.length; i++) {
            LinearLayout line = ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = ui.label(names[i]);
            line.addView(name, Ui.weight(1f));
            LinearLayout vcol = ui.col();
            value[i] = ui.text("—", labels.isEmpty() ? 16 : 18, ui.p.text, true);
            value[i].setGravity(Gravity.END);
            sub[i] = ui.label("");
            sub[i].setTextSize(11);
            sub[i].setGravity(Gravity.END);
            vcol.addView(value[i], ui.matchW());
            vcol.addView(sub[i], ui.matchW());
            line.addView(vcol, Ui.weight(1.4f));
            card.addView(line, ui.margins(ui.matchW(), 0, 5, 0, 0));
        }
        TextView footer = ui.label("");
        footer.setTextSize(11);
        card.addView(footer, ui.margins(ui.matchW(), 4, 0, 0, 0));
        cards.add(new Card(value, sub, footer));
        return card;
    }

    @Override public void onShow() { applySwitch(); refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }   // tique de ~1 Hz enquanto visível

    private void refresh() {
        applySwitch();   // a chave pode ter mudado em Ajustes (a view é construída uma vez)
        if (source == null) return;
        long now = MonoClock.ELAPSED.nowMs();
        RaiseFrameBook book = RaiseObservation.get().book();
        List<RaiseFrameBook.Entry> es = book.entries();
        // tipos fora do catálogo (captura/replay): o cartão nasce quando o quadro chega
        while (cards.size() < es.size()) {
            unknownBox.addView(buildCard(es.get(cards.size())), ui.margins(ui.matchW(), 6, 0, 0, 0));
        }
        int seenTypes = 0, refused = 0;
        for (int i = 0; i < es.size(); i++) {
            RaiseFrameBook.Entry e = es.get(i);
            if (e.seen) seenTypes++;
            refused += e.refused;
            if (i < cards.size()) updateCard(cards.get(i), e, now);
        }
        boolean granted = NwdTripLog.granted(host);
        boolean running = NwdTripLog.running();
        String s;
        if (!granted) {
            s = "SEM FONTE AO VIVO: sem permissão de leitura de log (READ_LOGS). Nada chega; os cartões seguem em “—”.";
        } else if (!running) {
            s = "SEM FONTE AO VIVO: leitor do log da NWD parado" + (book.downReason() != null ? " — " + book.downReason() : "")
                    + ". Ele liga com a permissão e o log da NWD ativo (canapp_debug).";
        } else {
            s = "Ao vivo: leitor " + (NwdTripLog.logcatAlive() ? "rodando" : "reiniciando");
            if (seenTypes == 0) s += " · nenhum quadro ainda (log da NWD desligado? modo raise da ROM off?)";
        }
        Ui.setTextIfChanged(source, s);
        Ui.setTextIfChanged(totals, "Tipos com quadro íntegro: " + seenTypes + " de " + es.size()
                + " · soma errada (contada, nunca exibida): " + refused + " · linhas malformadas: " + book.malformed());
    }

    private void updateCard(Card c, RaiseFrameBook.Entry e, long now) {
        boolean fresh = e.changedRecently(now, CHANGE_HIGHLIGHT_MS);
        if (e.fields.isEmpty()) {   // conteúdo desconhecido: o quadro inteiro em hexadecimal
            Ui.setTextIfChanged(c.value[0], e.seen ? e.hex : "—");
            c.value[0].setTextColor(!e.seen ? ui.p.textDim : fresh ? ui.p.warn : ui.p.text);
            Ui.setTextIfChanged(c.sub[0], e.seen ? "conteúdo desconhecido · grau desconhecido"
                    : "sem quadro; aparece aqui em hexadecimal quando chegar");
        } else {
            for (int i = 0; i < c.value.length && i < e.fields.size(); i++) {
                RaiseFrameBook.Field f = e.fields.get(i);
                String v = f.value == null ? "—" : Ui.fmt(f.value, i == 0 ? 1 : 0)
                        + (f.unit.isEmpty() ? " (unidade a confirmar)" : " " + f.unit);
                Ui.setTextIfChanged(c.value[i], v);
                c.value[i].setTextColor(f.value == null ? ui.p.textDim : fresh ? ui.p.warn : ui.p.text);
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
}
