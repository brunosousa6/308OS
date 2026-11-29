package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.projection.ProjectionBackend;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.projection.SimulatedProjection;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;

/**
 * 308 Connect — estado da projeção por backend (indisponível · receptor externo · simulado).
 * O Shell só abre o Headunit Reloaded por intent pública; não lê o estado dele nem mostra o vídeo em janela.
 */
public final class AutoScreen extends Screen {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<TextView> selectors = new ArrayList<>();
    private TextView simChip, stateTxt, detailTxt, connectBtn, disconnectBtn, dropBtn, usbTxt;
    private final UsbPresence.Listener usbListener = m -> { if (usbTxt != null) usbTxt.setText(UsbPhone.status(m)); };
    private ProjectionHub hub;
    private boolean shown;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            hub.active().tick(System.currentTimeMillis());
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    public AutoScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Android Auto"; }

    @Override
    protected View build() {
        hub = ProjectionHub.get(host, host.prefs());
        LinearLayout root = ui.row();
        LinearLayout main = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Android Auto"), Ui.weight(1));
        simChip = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simChip.setVisibility(View.GONE);
        head.addView(simChip);
        main.addView(head, ui.matchW());

        main.addView(ui.label("Projeção"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        LinearLayout sel = ui.row();
        for (ProjectionBackend b : hub.backends()) {
            TextView t = ui.button(b.label(), false, v -> {
                hub.select(b.id());
                ProjectionHub.remember(host.prefs(), b.id());
                refresh();
            });
            t.setTag(b.id());
            t.setTextSize(16);
            selectors.add(t);
            sel.addView(t, ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        main.addView(sel, ui.matchW());

        stateTxt = ui.text("", 24, ui.p.text, true);
        main.addView(stateTxt, ui.margins(ui.matchW(), 0, 16, 0, 0));
        detailTxt = ui.body("");
        main.addView(detailTxt, ui.margins(ui.matchW(), 0, 6, 0, 12));

        LinearLayout actions = ui.row();
        connectBtn = ui.button("Conectar", true, v -> {
            hub.active().connect();
            refresh();
        });
        disconnectBtn = ui.button("Desconectar", false, v -> {
            hub.active().disconnect();
            refresh();
        });
        dropBtn = ui.button("Simular queda", false, v -> {
            if (hub.active() instanceof SimulatedProjection) ((SimulatedProjection) hub.active()).simulateDrop();
            refresh();
        });
        actions.addView(connectBtn, Ui.weight(1));
        actions.addView(disconnectBtn, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        actions.addView(dropBtn, ui.margins(Ui.weight(1), 10, 0, 0, 0));
        main.addView(actions, ui.matchW());
        main.addView(ui.label("O 308 Shell não implementa o protocolo Android Auto nem mostra o vídeo do receptor em janela; o receptor externo abre em tela cheia."),
                ui.margins(ui.matchW(), 0, 14, 0, 0));
        root.addView(main, ui.margins(Ui.weight(1.3f), 0, 0, 12, 0));

        LinearLayout tips = ui.card();
        tips.addView(ui.title("Conexão"));
        tips.addView(ui.label("USB com fio é o caminho observado na coleta (hipótese a validar no carro); sem fio é limitado e não verificado."),
                ui.margins(ui.matchW(), 0, 6, 0, 0));
        usbTxt = ui.body("");   // leitura passiva da lista USB (sem abrir o aparelho); não diz se o HUR está em execução
        tips.addView(usbTxt, ui.margins(ui.matchW(), 0, 8, 0, 0));
        tips.addView(ui.button("Bluetooth (telefone NWD)", false, v -> Apps.launch(host, Apps.NWD_PHONE)), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Wi-Fi", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        tips.addView(ui.button("Ajustes de Bluetooth", false, v -> Apps.start(host, new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))), ui.margins(ui.matchW(), 0, 10, 0, 0));
        root.addView(tips, Ui.weight(1));
        return root;
    }

    static String stateName(ProjectionBackend.State s) {
        switch (s) {
            case UNAVAILABLE: return "Indisponível";
            case IDLE: return "Pronto";
            case CONNECTING: return "Conectando / aberto";
            case CONNECTED: return "Conectado";
            case FAILED: return "Falhou";
            default: return "Desconectado";
        }
    }

    private void refresh() {
        ProjectionBackend b = hub.active();
        ProjectionBackend.State s = b.state();
        for (TextView t : selectors) {
            boolean on = b.id().equals(t.getTag());
            t.setBackground(ui.round(on ? ui.p.accent : ui.p.surface2, 14));
            t.setTextColor(on ? ui.p.accentText : ui.p.text);
        }
        simChip.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
        stateTxt.setText((b.simulated() ? "SIMULADO · " : "") + stateName(s));
        stateTxt.setTextColor(s == ProjectionBackend.State.CONNECTED ? ui.p.ok
                : s == ProjectionBackend.State.FAILED ? ui.p.bad
                : s == ProjectionBackend.State.UNAVAILABLE || s == ProjectionBackend.State.DISCONNECTED ? ui.p.warn : ui.p.text);
        detailTxt.setText(b.detail());
        boolean external = b.id().equals("external");
        connectBtn.setText(external ? "Abrir receptor (HUR)" : s == ProjectionBackend.State.DISCONNECTED || s == ProjectionBackend.State.FAILED ? "Reconectar" : "Conectar");
        boolean canConnect = s != ProjectionBackend.State.UNAVAILABLE && s != ProjectionBackend.State.CONNECTED && (external || s != ProjectionBackend.State.CONNECTING);
        connectBtn.setEnabled(canConnect);
        connectBtn.setAlpha(canConnect ? 1 : 0.5f);
        boolean canDisc = s == ProjectionBackend.State.CONNECTING || s == ProjectionBackend.State.CONNECTED;
        disconnectBtn.setEnabled(canDisc);
        disconnectBtn.setAlpha(canDisc ? 1 : 0.5f);
        dropBtn.setVisibility(b.simulated() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onShow() {
        shown = true;
        UsbPresence.get(host).attach(usbListener);
        refresh();
        handler.postDelayed(tick, 1000);
    }

    @Override
    public void onHide() {
        shown = false;
        UsbPresence.get(host).detach(usbListener);
        handler.removeCallbacks(tick);
    }
}
