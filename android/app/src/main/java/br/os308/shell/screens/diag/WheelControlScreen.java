package br.os308.shell.screens.diag;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.keys.KeyEventLog;
import br.os308.shell.keys.KeyEventReceiver;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Volante: últimos eventos de tecla, rota decidida e estado da chave wheel_typed_bridge. Não altera nada. */
public final class WheelControlScreen extends DiagReadScreen {
    private static final int MAX_ROWS = 12;

    public WheelControlScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Volante"; }

    @Override protected String subtitle() { return "Eventos observados, rota decidida e ponte tipada. " + DiagFormat.WHEEL_TWO_TAPS_NOTE + "."; }

    @Override protected String render(VehicleSnapshot s) {
        StringBuilder b = new StringBuilder();
        b.append(DiagFormat.bridgeState(host.prefs().getBool("wheel_typed_bridge", false))).append('\n');
        b.append(DiagFormat.WHEEL_TWO_TAPS_NOTE).append("\n\n");
        KeyEventLog log = KeyEventReceiver.log();
        if (log == null) return b.append("Sem registro: receptor de teclas não iniciado.").toString();
        List<KeyEventLog.Record> all = log.snapshot();
        b.append("Eventos: ").append(log.total()).append(" · descartados por taxa: ").append(log.rateDropped()).append("\n\n");
        if (all.isEmpty()) return b.append("Nenhum evento de volante ainda.").toString();
        long now = android.os.SystemClock.elapsedRealtime();
        int from = Math.max(0, all.size() - MAX_ROWS);
        for (int i = all.size() - 1; i >= from; i--) {
            KeyEventLog.Record r = all.get(i);
            b.append(DiagFormat.wheelRow(r.seq, r.codeText, r.typeText, String.valueOf(r.phase), r.forwarded, now - r.atMs)).append('\n');
        }
        return b.toString();
    }
}
