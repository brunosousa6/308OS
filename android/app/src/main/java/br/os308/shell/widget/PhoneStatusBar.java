package br.os308.shell.widget;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Ui;
import br.os308.shell.link.LinkController;
import br.os308.shell.link.LinkDriver;
import br.os308.shell.link.PhoneLinkService;
import br.os308.shell.link.PhoneScreenModel;
import br.os308.shell.link.PhoneStatusModel;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Bateria do celular na barra de cima e aviso "celular esquecido" (C17). Só desenha e liga os ganchos; as regras estão em
 * {@link PhoneStatusModel} (puro e testado). Função separada e desligada de fábrica: sem a chave "Celular (ponte)" nada aparece;
 * o aviso ainda exige a opção "Avisar se o celular ficou no carro". Dado com mais de 5 min aparece atenuado. Sem número de telefone,
 * nome ou texto: só porcentagem, carga e idade. NÃO VERIFICADO no carro (F08): o que a central faz ao desligar o ACC.
 */
public final class PhoneStatusBar {
    private static final long RESULT_MS = 3_000L;

    private final Ui ui;
    private final KeyValueStore prefs;
    private final LinearLayout view;
    private final TextView battery, alert;
    private long resultUntil;

    public PhoneStatusBar(Ui ui, KeyValueStore prefs) {
        this.ui = ui;
        this.prefs = prefs;
        view = ui.row();
        battery = ui.text("", 16, ui.p.textDim, false);
        battery.setSingleLine(true);
        battery.setPadding(0, 0, ui.dp(10), 0);
        battery.setMaxWidth(ui.dp(210));   // a barra é estreita: nunca invade o relógio (o texto corta com reticência)
        battery.setEllipsize(android.text.TextUtils.TruncateAt.END);
        battery.setVisibility(View.GONE);
        view.addView(battery, ui.wrap());
        alert = ui.chip("", ui.p.accentText, ui.p.accent);
        alert.setTextSize(15);
        alert.setMinHeight(ui.dp(44));
        alert.setGravity(Gravity.CENTER);
        alert.setSingleLine(true);
        alert.setMaxWidth(ui.dp(260));
        alert.setEllipsize(android.text.TextUtils.TruncateAt.END);
        alert.setClickable(true);
        alert.setOnClickListener(v -> ring());
        alert.setVisibility(View.GONE);
        view.addView(alert, ui.margins(ui.wrap(), 0, 0, 10, 0));
    }

    public View view() { return view; }

    /** Alimenta o gatilho do ACC (chamar a cada snapshot: 4 Hz, barato). {@code bodySnapshot} = VehicleApi.bodyOr(...). */
    public void onVehicle(VehicleSnapshot bodySnapshot) {
        if (bodySnapshot != null && Boolean.TRUE.equals(bodySnapshot.reverse)) {   // ré interrompe a leitura em voz alta em qualquer tela
            br.os308.shell.link.MessageSpeaker sp = br.os308.shell.link.MessageSpeaker.peek();
            if (sp != null && sp.speaking()) sp.interrupt();
        }
        if (Prefs.phoneLinkEnabled(prefs)) {
            long mono = SystemClock.elapsedRealtime();
            Boolean acc = bodySnapshot == null || bodySnapshot.simulated ? null : bodySnapshot.accOn;   // simulado nunca dispara
            boolean connected = PhoneLinkService.controller().state() == LinkController.State.CONECTADO;
            boolean feature = PhoneScreenModel.forgottenAlert(prefs);
            if (PhoneLinkService.status().accWatch().onAcc(acc, connected, feature, mono)) view.postDelayed(this::refresh, PhoneStatusModel.ALERT_MS + 100);
        }
        refresh();
    }

    /** Repinta (também a cada 15 s pelo relógio da barra, para a idade do dado avançar). Texto só troca se mudou. */
    public void refresh() {
        boolean on = Prefs.phoneLinkEnabled(prefs);
        long mono = SystemClock.elapsedRealtime();
        PhoneStatusModel st = PhoneLinkService.status();
        PhoneStatusModel.Chip c = st.chip(mono, on);
        boolean showAlert = on && (st.accWatch().active(mono) || mono < resultUntil);
        Ui.setTextIfChanged(battery, c.text);
        setVisible(battery, c.visible && !showAlert);   // o aviso toma o lugar da bateria: nunca os dois juntos
        float a = c.dim ? 0.5f : 1f;
        if (battery.getAlpha() != a) battery.setAlpha(a);
        if (showAlert && mono >= resultUntil) Ui.setTextIfChanged(alert, "Celular no carro? Fazer tocar");
        setVisible(alert, showAlert);
    }

    private void ring() {
        LinkDriver d = PhoneLinkService.driver();
        boolean sent = d != null && d.ringAsync();
        PhoneLinkService.status().accWatch().dismiss();
        resultUntil = SystemClock.elapsedRealtime() + RESULT_MS;
        Ui.setTextIfChanged(alert, sent ? "Pedido enviado ao celular" : "Celular não conectado");
        refresh();
        view.postDelayed(this::refresh, RESULT_MS + 100);
    }

    private static void setVisible(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }
}
