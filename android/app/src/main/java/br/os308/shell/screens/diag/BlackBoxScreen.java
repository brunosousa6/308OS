package br.os308.shell.screens.diag;

import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.diagnostics.BlackBoxExporter;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.diagnostics.IncidentRecorder;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Caixa-preta: linha do tempo dos incidentes retidos e exportação redigida (zip) fora de ré. */
public final class BlackBoxScreen extends DiagReadScreen {
    private TextView exportMsg;

    public BlackBoxScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Caixa-preta"; }

    @Override protected String subtitle() { return "Incidentes retidos na memória (até " + IncidentRecorder.MAX_KEPT + "). A exportação remove dados sensíveis."; }

    @Override protected void addActions(LinearLayout parent) {
        parent.addView(ui.button("Exportar incidentes (zip)", true, new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) { export(); }
        }), ui.margins(ui.matchW(), 0, 0, 0, 8));
        exportMsg = ui.label("");
        parent.addView(exportMsg, ui.margins(ui.matchW(), 0, 0, 0, 10));
    }

    private static List<IncidentRecorder.Incident> incidents() {
        DiagnosticsHub h = DiagnosticsHub.peek();
        return h == null ? new ArrayList<IncidentRecorder.Incident>() : new ArrayList<IncidentRecorder.Incident>(h.recorder().incidents());
    }

    private static boolean reversing() {
        VehicleSnapshot v = VehicleApi.get().last();
        return v != null && Boolean.TRUE.equals(v.reverse);
    }

    @Override protected String render(VehicleSnapshot s) {
        List<IncidentRecorder.Incident> list = incidents();
        if (DiagnosticsHub.peek() == null) return "Caixa-preta inativa (hub não iniciado).";
        if (list.isEmpty()) return "Nenhum incidente registrado.";
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        for (int i = list.size() - 1; i >= 0; i--) {
            IncidentRecorder.Incident in = list.get(i);
            b.append(DiagFormat.incidentRow(in.trigger.name(), now - in.triggerWallMs, in.events.size(), in.detail)).append('\n');
        }
        return b.toString();
    }

    private void export() {
        if (host.driveActive()) { exportMsg.setText("Exportação bloqueada em condução."); return; }
        final List<IncidentRecorder.Incident> list = incidents();
        List<List<BlackBoxEvent>> groups = new ArrayList<List<BlackBoxEvent>>();
        for (IncidentRecorder.Incident in : list) groups.add(in.events);
        final List<BlackBoxEvent> events = DiagFormat.mergeEvents(groups);
        String why = DiagFormat.exportBlockReason(reversing(), events.size());
        if (why != null) { exportMsg.setText("Exportação " + why + "."); return; }
        File dir = host.getExternalFilesDir(null);
        if (dir == null) { exportMsg.setText("Sem armazenamento disponível."); return; }
        final File out = new File(dir, "blackbox-" + System.currentTimeMillis() + ".zip");
        final long from = events.get(0).monoMs, to = events.get(events.size() - 1).monoMs;
        exportMsg.setText("Exportando...");
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                FileOutputStream fo = null;
                try {
                    fo = new FileOutputStream(out);
                    ok = BlackBoxExporter.export(events, from, to, fo);
                } catch (Throwable ignored) {
                    ok = false;
                } finally {
                    if (fo != null) try { fo.close(); } catch (Throwable ignored) { }
                }
                final boolean done = ok;
                host.runOnUiThread(new Runnable() {
                    @Override public void run() { exportMsg.setText(done ? "Exportado: " + out.getAbsolutePath() : "Falha ao exportar."); }
                });
            }
        }, "blackbox-export").start();
    }
}
