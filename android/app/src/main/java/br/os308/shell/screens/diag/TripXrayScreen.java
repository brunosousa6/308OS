package br.os308.shell.screens.diag;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.MyTripRecorder;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripCalibrationMath;
import br.os308.shell.vehicle.TripSegment;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Raio-X da viagem: trechos de ~1 km da viagem atual e relatório de calibração. Só leitura; nenhuma transmissão CAN. */
public final class TripXrayScreen extends DiagReadScreen {
    private static final int MAX_ROWS = 15;

    public TripXrayScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Raio-X da viagem"; }

    @Override protected String subtitle() { return "Trechos da viagem atual (combustível estimado pelo OBD) e calibração. Sem escrita no carro."; }

    @Override protected String render(VehicleSnapshot s) {
        StringBuilder b = new StringBuilder();
        TripCalibrationMath.Result r = BoardFeed.get().model().tripCalibration();
        b.append(r == null ? DiagFormat.calibration(null, 0, Double.NaN, Double.NaN)
                : DiagFormat.calibration(r.status.name(), r.n, r.factor, r.standardDeviation)).append("\n\n");
        MyTripRecorder rec = MyTripService.get().recorder();
        if (rec == null) return b.append("Sem gravador de viagem ativo (sem dado).").toString();
        List<TripSegment> segs = rec.currentSegments();
        if (segs.isEmpty()) return b.append("Nenhum trecho fechado na viagem atual.").toString();
        b.append("Trechos: ").append(segs.size()).append('\n');
        int from = Math.max(0, segs.size() - MAX_ROWS);
        for (int i = segs.size() - 1; i >= from; i--) b.append(DiagFormat.segmentRow(segs.get(i))).append('\n');
        return b.toString();
    }
}
