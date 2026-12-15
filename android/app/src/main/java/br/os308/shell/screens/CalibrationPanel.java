package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.TripCalibrationMath;

/** Painel passivo de calibração baseado na referência OEM Trip A. */
public final class CalibrationPanel {
    static final String AUTO_RESET_DISABLED = "RESET_CAN_PENDENTE: comando real ainda não capturado";
    private static String beforeSnapshot = "Antes: —";
    private static String afterSnapshot = "Depois: —";

    private CalibrationPanel() { }

    public static View create(MainActivity host, Ui ui) {
        LinearLayout root = ui.col();
        root.addView(ui.title("Calibração do consumo"));
        root.addView(ui.label("Fonte: OEM Trip A (referência do painel, não medição)"));
        root.addView(ui.label("Km válidos: " + currentKm()));
        root.addView(ui.label("L/100 OEM: " + currentL100()));
        root.addView(ui.label("Litros OEM: " + currentOemLiters()));
        root.addView(ui.label("Litros SpeedDensity base: — (janela equivalente indisponível)"));
        root.addView(ui.label("Fator atual: " + format(BoardFeed.veFactor(host.prefs()))));
        TripCalibrationMath.Result calibration = BoardFeed.get().model().tripCalibration();
        boolean candidate = calibration != null && calibration.status == TripCalibrationMath.Status.CANDIDATO;
        root.addView(ui.label("Fator candidato: " + (candidate ? format(calibration.factor) : "—")));
        int version = CalibrationLedger.version(host.prefs());
        root.addView(ui.label("Viagens válidas: " + (calibration == null ? 0 : calibration.n)));
        root.addView(ui.label(version == 0 ? "Estado: ainda não calibrado" : "Estado: aplicado v" + version));

        TextView autoZero = ui.button("Autozerar Trip A\n" + AUTO_RESET_DISABLED, false, null);
        autoZero.setEnabled(false);
        autoZero.setAlpha(0.65f);
        root.addView(autoZero);

        TextView before = ui.label(beforeSnapshot);
        TextView after = ui.label(afterSnapshot);
        root.addView(ui.button("Reset manual assistido", true, v -> {
            beforeSnapshot = "Antes: " + snapshot();
            before.setText(beforeSnapshot);
            afterSnapshot = "Depois: —";
            after.setText(afterSnapshot);
        }));
        root.addView(ui.label("Roteiro: com o veículo parado, segure a haste por mais de 2 s com Trip A selecionada. O app não envia comando."));
        root.addView(ui.button("Registrar snapshot depois", false, v -> {
            afterSnapshot = "Depois: " + snapshot();
            after.setText(afterSnapshot);
        }));
        root.addView(before);
        root.addView(after);
        return root;
    }

    private static String currentKm() {
        NwdTripStore.Stamped s = currentTripA();
        return s == null || s.frame.third == null ? "—" : format(s.frame.third);
    }

    private static String currentL100() {
        NwdTripStore.Stamped s = currentTripA();
        return s == null || !s.frame.fd || s.frame.oil == null ? "—" : format(s.frame.oil);
    }

    private static String currentOemLiters() {
        NwdTripStore.Stamped s = currentTripA();
        if (s == null || !s.frame.fd || s.frame.third == null || s.frame.oil == null) return "—";
        return format(s.frame.third * s.frame.oil / 100.0);
    }

    private static NwdTripStore.Stamped currentTripA() {
        NwdTripStore.Stamped s = NwdTripStore.get().latest(NwdTripFrame.TRIP_A);
        long age = s == null ? Long.MAX_VALUE : NwdTripStore.get().nowMs() - s.atMs;
        return s != null && !s.restored && !s.simulated && age >= 0 && age <= NwdTripStore.TTL_MS ? s : null;
    }

    private static String snapshot() {
        return frame(NwdTripFrame.TRIP_A) + " / " + frame(NwdTripFrame.TRIP_B);
    }

    private static String frame(int type) {
        NwdTripStore.Stamped s = NwdTripStore.get().latest(type);
        if (s == null || s.restored || s.simulated) return "0x" + Integer.toHexString(type) + " indisponível";
        long age = NwdTripStore.get().nowMs() - s.atMs;
        if (age < 0 || age > NwdTripStore.TTL_MS) return "0x" + Integer.toHexString(type) + " vencido";
        return "0x" + Integer.toHexString(type) + " " + s.frame.hex;
    }

    private static String format(double value) {
        return String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.1f", value);
    }
}
