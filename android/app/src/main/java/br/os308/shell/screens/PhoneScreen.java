package br.os308.shell.screens;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.link.FilePinStore;
import br.os308.shell.link.LinkController;
import br.os308.shell.link.LinkDriver;
import br.os308.shell.link.MessageSpeaker;
import br.os308.shell.link.PhoneLinkService;
import br.os308.shell.link.PhoneScreenModel;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Tela Celular (C13, ADR-023): chave geral "Celular (ponte)" (desligada de fábrica), estado em português claro, código de 8
 * caracteres para comparar com o celular, parear (só com o carro parado), testar ("fazer tocar") e esquecer. Opções: mostrar
 * texto parado, ler em voz alta, respostas prontas (até 4) e aviso do celular esquecido. Toda a lógica está em
 * {@link PhoneScreenModel}/{@link LinkController}; aqui só há view. Nome, número e texto de mensagem nunca aparecem nesta tela
 * (só o nome do aparelho do celular).
 *
 * <p>Não verificado no carro: o pareamento com um celular real (F05/F06).
 */
public final class PhoneScreen extends Screen {
    private TextView headline, detail, code, pair, test, forget, note, testNote;
    private Ui.ToggleRow master, voice;
    private final List<EditText> replyFields = new ArrayList<>();
    private boolean moving = true;          // até o primeiro snapshot, assume em movimento (lado seguro)
    private boolean forgetArmed;
    private long forgetArmedAt;
    private long testShownAt;

    public PhoneScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Celular"; }

    /** Liga/desliga a função toda: grava a chave e inicia ou derruba o serviço. Desligada, nada abre rede. */
    public static void setSwitch(MainActivity host, boolean on) {
        host.prefs().setPhoneLinkEnabled(on);
        PhoneLinkService.apply(host, on);
        if (!on) PhoneLinkService.inbox().clear();
    }

    @Override
    protected View build() {
        ScrollView scroll = new ScrollView(ui.ctx());
        LinearLayout columns = ui.row();
        columns.setBaselineAligned(false);

        LinearLayout left = ui.col();
        left.addView(ui.title("Celular (ponte do WhatsApp)"));
        LinearLayout card = ui.card();   // estado do pareamento no alto
        headline = ui.text("", 20, ui.p.text, true);
        detail = ui.body("");
        code = ui.text("", 52, ui.p.accent, true);
        code.setLetterSpacing(0.08f);
        card.addView(headline, ui.matchW());
        card.addView(detail, ui.margins(ui.matchW(), 0, 6, 0, 6));
        card.addView(code, ui.matchW());
        left.addView(card, ui.margins(ui.matchW(), 0, 8, 0, 8));

        master = ui.toggleRow("Celular (ponte)", null, host.prefs().phoneLinkEnabled(),
                v -> { setSwitch(host, !host.prefs().phoneLinkEnabled()); refresh(); });
        LinearLayout masterCard = ui.card();
        masterCard.addView(master.view, ui.matchW());
        left.addView(masterCard, ui.margins(ui.matchW(), 0, 0, 0, 8));

        LinearLayout actions = ui.row();
        pair = ui.button("", true, v -> onPair());
        test = ui.button("Testar: fazer o celular tocar", false, v -> onTest());
        actions.addView(pair, ui.margins(Ui.weight(1), 0, 0, 8, 0));
        actions.addView(test, ui.margins(Ui.weight(1), 0, 0, 0, 0));
        left.addView(actions, ui.margins(ui.matchW(), 0, 0, 0, 8));
        testNote = ui.label("");
        left.addView(testNote, ui.margins(ui.matchW(), 0, 0, 0, 8));
        forget = ui.button("Esquecer celular", false, v -> onForget());
        left.addView(forget, ui.margins(ui.matchW(), 0, 0, 0, 4));
        note = ui.label(PhoneScreenModel.FORGET_NOTE);
        left.addView(note, ui.matchW());

        LinearLayout right = ui.col();
        right.addView(ui.section("Opções"));
        LinearLayout options = ui.card();
        options.addView(optionToggle("Mostrar o texto só com o carro parado", PhoneScreenModel.KEY_TEXT_PARKED, true).view, ui.matchW());
        options.addView(ui.divider());
        voice = optionToggle("Ler a mensagem em voz alta", PhoneScreenModel.KEY_VOICE, br.os308.shell.core.Prefs.FACTORY_ON);
        options.addView(voice.view, ui.matchW());   // C15: a nota mostra o resultado da medição do motor de voz
        options.addView(ui.divider());
        options.addView(optionToggle("Avisar se o celular ficou no carro", PhoneScreenModel.KEY_FORGOTTEN_ALERT, br.os308.shell.core.Prefs.FACTORY_ON).view, ui.matchW());
        right.addView(options, ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.section("Respostas prontas (até 4)"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        List<String> replies = PhoneScreenModel.replies(host.prefs());
        for (int i = 0; i < PhoneScreenModel.MAX_REPLIES; i++) {
            EditText e = ui.field("Resposta " + (i + 1) + " (em branco = não usar)");
            e.setText(i < replies.size() ? replies.get(i) : "");
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setOnFocusChangeListener((v, has) -> { if (!has) saveReplies(); });
            replyFields.add(e);
            right.addView(e, ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        right.addView(ui.details("Como preparar o celular", () -> ui.label(PhoneScreenModel.GUIDE)), ui.margins(ui.matchW(), 0, 8, 0, 0));

        columns.addView(left, ui.margins(Ui.weight(1), 0, 0, 10, 0));
        columns.addView(right, Ui.weight(1));
        scroll.addView(columns, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        refresh();
        return scroll;
    }

    private Ui.ToggleRow optionToggle(String label, String key, boolean def) {
        final Ui.ToggleRow[] row = new Ui.ToggleRow[1];
        row[0] = ui.toggleRow(label, null, host.prefs().getBool(key, def), v -> {
            host.prefs().putBool(key, !host.prefs().getBool(key, def));
            row[0].set(host.prefs().getBool(key, def));
        });
        return row[0];
    }

    private void saveReplies() {
        if (replyFields.isEmpty()) return;
        List<String> in = new ArrayList<>();
        for (EditText e : replyFields) in.add(e.getText().toString());
        PhoneScreenModel.setReplies(host.prefs(), in);
    }

    private void onPair() {
        LinkController c = PhoneLinkService.controller();
        if (PhoneScreenModel.pairGate(c, moving) != PhoneScreenModel.PairGate.PODE) return;
        c.requestPairing();
        PhoneLinkService.apply(host, true);   // garante o serviço de pé; o próximo passo do relógio inicia o pareamento
        refresh();
    }

    private void onTest() {
        LinkDriver d = PhoneLinkService.driver();
        testShownAt = android.os.SystemClock.elapsedRealtime();
        if (d != null && d.ringAsync()) testNote.setText("Pedido enviado ao celular. Ele deve tocar; se não tocar, o KDE Connect pode estar sem permissão.");
        else testNote.setText("Celular não conectado agora. Veja o estado acima.");
    }

    private void onForget() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!forgetArmed || now - forgetArmedAt > 4000) {   // dois toques: evita apagar sem querer
            forgetArmed = true;
            forgetArmedAt = now;
            forget.setText("Toque de novo para esquecer o celular");
            return;
        }
        forgetArmed = false;
        LinkDriver d = PhoneLinkService.driver();
        if (d != null) d.forgetNow();
        else {   // serviço parado: apaga do mesmo jeito
            new FilePinStore(new File(host.getFilesDir(), "link")).forgetAll();
            PhoneLinkService.controller().forget();
            PhoneLinkService.inbox().clear();
        }
        testNote.setText("");
        refresh();
    }

    private void refresh() {
        if (master == null) return;
        LinkController c = PhoneLinkService.controller();
        boolean on = host.prefs().phoneLinkEnabled();
        master.set(on);
        Ui.setTextIfChanged(headline, PhoneScreenModel.headline(c));
        Ui.setTextIfChanged(detail, PhoneScreenModel.detail(c));
        String cd = PhoneScreenModel.codeText(c);
        Ui.setTextIfChanged(code, cd);
        code.setVisibility(cd.isEmpty() ? View.GONE : View.VISIBLE);
        PhoneScreenModel.PairGate g = PhoneScreenModel.pairGate(c, moving);
        Ui.setTextIfChanged(pair, PhoneScreenModel.pairLabel(g));
        boolean canPair = g == PhoneScreenModel.PairGate.PODE;
        pair.setEnabled(canPair);
        boolean connected = c.state() == LinkController.State.CONECTADO;
        test.setEnabled(connected);
        forget.setEnabled(on || c.paired());
        if (forgetArmed && android.os.SystemClock.elapsedRealtime() - forgetArmedAt > 4000) forgetArmed = false;
        if (!forgetArmed) Ui.setTextIfChanged(forget, "Esquecer celular");
        for (EditText e : replyFields) {
            e.setEnabled(!moving);
            e.setAlpha(moving ? 0.5f : 1f);
        }
        if (voice != null) {   // C15: o motor de voz só é criado com a ponte ligada
            MessageSpeaker sp = on ? MessageSpeaker.get(host) : MessageSpeaker.peek();
            if (sp != null && on) sp.probe();
            voice.note(PhoneScreenModel.voiceText(sp == null || !on ? MessageSpeaker.Voice.NAO_MEDIDA : sp.voice()));
        }
        LinkDriver d = PhoneLinkService.driver();
        if (d != null && d.testResult() != 0 && android.os.SystemClock.elapsedRealtime() - testShownAt < 8000) {
            testNote.setText(d.testResult() == 1 ? "Enviado ao celular." : "Não foi possível enviar ao celular.");
        }
    }

    @Override public void onShow() { refresh(); }

    @Override public void onHide() {
        saveReplies();
        forgetArmed = false;
    }

    @Override public void onVehicle(VehicleSnapshot s) {
        moving = s.isMoving();
        refresh();
    }
}
