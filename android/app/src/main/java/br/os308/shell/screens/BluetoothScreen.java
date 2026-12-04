package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Profiles;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.BtAutoReconnect;
import br.os308.shell.media.BtDevicePrefs;
import br.os308.shell.media.BtPresence;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaControl;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.vehicle.BtBonded;

/**
 * Bluetooth próprio do 308 OS (ADR-013): substitui as telas de Bluetooth/telefone da NWD. O rádio BT continua sendo o
 * da central (pilha GOC); os comandos passam pelo NwdMediaGuard (conectar/desconectar/discar/atender/desligar).
 * Esquerda: aparelho conectado + lista de pareados (toque = conectar). Direita: teclado de discagem.
 * Lista de pareados = BluetoothAdapter.getBondedDevices(), que nesta central devolve a lista da pilha GOC.
 * Parear aparelho novo continua no menu Bluetooth da NWD (busca/pareamento ficam fora da lista do guarda).
 */
public final class BluetoothScreen extends Screen implements NwdMediaControl.Listener {
    private static final long POLL_MS = 3000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView now, nowSub, number, msg, callBtn, hangBtn, autoBtn, autoSt;
    private LinearLayout list;
    private final StringBuilder dial = new StringBuilder();
    private boolean shown;
    /** Aparelho conectado da última montagem da lista (só remonta quando muda: não engolir toques). */
    private String listFor = "?";
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            readStatus();
            h.postDelayed(this, POLL_MS);
        }
    };

    public BluetoothScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Bluetooth"; }

    private BtDevicePrefs bt() { return new BtDevicePrefs(host.prefs()); }

    private NwdMediaControl ctl() { return MediaHub.get(host).control(); }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        left.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        now = ui.text("—", 24, ui.p.text, true);
        left.addView(now, ui.matchW());
        nowSub = ui.label("");
        left.addView(nowSub, ui.matchW());
        LinearLayout nowBtns = ui.row();
        nowBtns.addView(ui.button("Desconectar", false, v -> { BtAutoReconnect.get().onUserDisconnect(); ctl().btDisconnect(); updateAuto(); }), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        nowBtns.addView(ui.button("Música BT", false, v -> {
            ctl().btMusicPlay();   // fonte 0 + tirar mudo do A2DP + tocar (campo 2026-12-01)
            host.show("music");
        }), ui.margins(Ui.weight(1), 4, 0, 0, 0));
        left.addView(nowBtns, ui.margins(ui.matchW(), 0, 8, 0, 0));
        LinearLayout autoRow = ui.row();
        autoRow.setGravity(Gravity.CENTER_VERTICAL);
        autoSt = ui.label("");
        autoSt.setTextSize(12);
        autoRow.addView(autoSt, Ui.weight(1));
        autoBtn = ui.button("", false, v -> {
            BtDevicePrefs p = bt();
            p.setAutoReconnect(!p.autoReconnect());
            if (p.autoReconnect()) BtAutoReconnect.get().restart();
            updateAuto();
        });
        autoRow.addView(autoBtn, new LinearLayout.LayoutParams(ui.dp(190), ui.dp(44)));
        left.addView(autoRow, ui.margins(ui.matchW(), 8, 0, 0, 0));
        left.addView(ui.text("Aparelhos pareados", 17, ui.p.text, true), ui.margins(ui.matchW(), 0, 12, 0, 4));
        ScrollView sv = new ScrollView(ui.ctx());
        list = ui.col();
        sv.addView(list);
        left.addView(sv, Ui.vweight(1));
        TextView hint = ui.label("Parear/despareamento real: menu Bluetooth da central (NWD). \"Esquecer\" só tira do 308 OS e da reconexão automática.");
        hint.setTextSize(12);
        left.addView(hint, ui.margins(ui.matchW(), 0, 6, 0, 0));
        root.addView(left, ui.margins(Ui.weight(1), 0, 0, 6, 0));

        LinearLayout right = ui.card();
        right.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        LinearLayout numRow = ui.row();
        numRow.setGravity(Gravity.CENTER_VERTICAL);
        number = ui.text("", 30, ui.p.text, true);
        number.setGravity(Gravity.CENTER);
        number.setSingleLine(true);
        numRow.addView(number, Ui.weight(1));
        numRow.addView(ui.button("⌫", false, v -> { if (dial.length() > 0) dial.setLength(dial.length() - 1); showNumber(); }),
                new LinearLayout.LayoutParams(ui.dp(72), ui.dp(52)));
        right.addView(numRow, ui.matchW());
        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
        for (String[] row : keys) {
            LinearLayout r = ui.row();
            for (int i = 0; i < row.length; i++) {
                final String k = row[i];
                TextView b = ui.button(k, false, v -> { if (dial.length() < 20) dial.append(k); showNumber(); });
                b.setTextSize(24);
                if ("0".equals(k)) b.setOnLongClickListener(v -> { if (dial.length() < 20) dial.append('+'); showNumber(); return true; });
                r.addView(b, ui.margins(new LinearLayout.LayoutParams(0, ui.dp(54), 1f), i == 0 ? 0 : 4, 0, i == 2 ? 0 : 4, 0));
            }
            right.addView(r, ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        LinearLayout act = ui.row();
        callBtn = ui.button("Ligar", true, v -> callOrAnswer());
        act.addView(callBtn, ui.margins(Ui.weight(1), 0, 0, 4, 0));
        hangBtn = ui.button("Desligar", false, v -> ctl().btHangup());
        act.addView(hangBtn, ui.margins(Ui.weight(1), 4, 0, 0, 0));
        right.addView(act, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)), 0, 8, 0, 0));
        msg = ui.text("", 13, ui.p.accent, true);
        right.addView(msg, ui.margins(ui.matchW(), 0, 4, 0, 0));
        root.addView(right, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        return root;
    }

    private void showNumber() { number.setText(dial.length() == 0 ? "" : dial.toString()); }

    private void callOrAnswer() {
        if (ctl().btInCall()) { ctl().btAnswer(); return; }
        if (dial.length() == 0) { msg.setText("Digite um número."); return; }
        ctl().btDial(dial.toString());
    }

    @Override public void onShow() {
        shown = true;
        ctl().addListener(this);
        listFor = "?";
        updateAuto();
        fillPaired(null);
        listFor = "?";                 // a 1ª leitura de estado remonta com o aparelho conectado
        h.removeCallbacks(poll);
        h.post(poll);
    }

    @Override public void onHide() {
        shown = false;
        h.removeCallbacks(poll);
        ctl().removeListener(this);
    }

    @Override public void onOutcome(NwdMediaOutcome o) {
        if (msg != null && o != null) msg.setText(o.label + (o.detail == null || o.detail.isEmpty() ? "" : " — " + o.detail));
        h.postDelayed(this::readStatus, 1200);   // conexão/chamada mudam alguns segundos depois
    }

    private void readStatus() {
        ctl().btStatus((mac, name, hfp, call, err) -> {
            if (now == null) return;
            if (err != null) {
                now.setText("Bluetooth da central indisponível");
                nowSub.setText(err);
                return;
            }
            BtPresence.set(mac, name);
            BtAutoReconnect.get().noteConnected(mac, name);
            updateAuto();
            boolean inCall = ctl().btInCall();
            now.setText(mac == null ? "Nenhum aparelho conectado" : (name == null || name.isEmpty() ? "Aparelho" : name));
            Profiles.Profile owner = mac == null ? null : host.prefs().profiles().findByPhone(mac);
            nowSub.setText(mac == null ? "Toque em um aparelho pareado para conectar."
                    : (hfp ? "Telefone conectado" : "Conectado (sem telefone)") + (owner != null ? " · perfil " + owner.name : "")
                    + (inCall ? " · EM CHAMADA" : ""));
            callBtn.setText(inCall ? "Atender" : "Ligar");
            hangBtn.setText(inCall ? "Desligar / recusar" : "Desligar");
            String key = mac == null ? "" : mac;
            if (!key.equals(listFor)) fillPaired(mac);
        });
    }

    private void updateAuto() {
        if (autoBtn == null) return;
        boolean on = bt().autoReconnect();
        autoBtn.setText(on ? "Reconexão: ligada" : "Reconexão: desligada");
        ui.setPrimary(autoBtn, on);
        autoSt.setText(on ? BtAutoReconnect.get().status() : "Reconexão automática desligada.");
    }

    private void fillPaired(String connected) {
        listFor = connected == null ? "" : connected;
        list.removeAllViews();
        BtBonded.Result r = BtBonded.list();
        if (r.error != null) { list.addView(ui.label(r.error)); return; }
        BtDevicePrefs prefs = bt();
        int hidden = 0;
        for (BtBonded.Entry e : r.devices) {
            if (prefs.isForgotten(e.address) && !br.os308.shell.core.BtAddr.same(connected, e.address)) { hidden++; continue; }
            boolean on = br.os308.shell.core.BtAddr.same(connected, e.address);
            Profiles.Profile owner = host.prefs().profiles().findByPhone(e.address);
            LinearLayout row = ui.row();
            TextView b = ui.button((on ? "● " : "") + e.name + (owner != null ? "  ·  " + owner.name : ""), on, v -> {
                if (on) msg.setText("Já conectado.");
                else { BtAutoReconnect.get().onUserConnect(); ctl().btConnect(e.address); }
            });
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            row.addView(b, Ui.weight(1));
            row.addView(ui.button("Esquecer", false, v -> {
                bt().forget(e.address);
                msg.setText("\"" + e.name + "\" esquecido no 308 OS (o pareamento continua na central).");
                fillPaired(connected);
            }), ui.margins(new LinearLayout.LayoutParams(ui.dp(110), LinearLayout.LayoutParams.MATCH_PARENT), 6, 0, 0, 0));
            list.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(58)), 0, 0, 0, 6));
        }
        if (hidden > 0) {
            final int n = hidden;
            list.addView(ui.button("Mostrar " + n + " esquecido" + (n > 1 ? "s" : ""), false, v -> { bt().restoreAll(); fillPaired(connected); }),
                    ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48)), 0, 4, 0, 0));
        }
    }
}
