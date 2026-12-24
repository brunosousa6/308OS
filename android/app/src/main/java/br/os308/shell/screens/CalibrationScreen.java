package br.os308.shell.screens;

import android.app.AlertDialog;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.TripCalibrationMath;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ScrollHint;

/**
 * "Calibração" (C06): o painel de calibração do consumo (referência OEM Trip A) como tela própria do grupo
 * Carro &gt; Mais. C07: painel vivo — atualiza a cada 2 s, só com a tela visível. C09: aplicar o fator candidato
 * (só com o carro parado, confirmação com o antes e o depois) e desfazer (volta ao fator anterior, nova versão).
 */
public final class CalibrationScreen extends Screen {
    private CalibrationPanel panel;
    private TextView applyButton, undoButton, applyLine;
    private long lastRefreshMs = Long.MIN_VALUE / 2;

    public CalibrationScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Calibração"; }

    @Override
    protected View build() {
        LinearLayout body = ui.col();
        panel = new CalibrationPanel(host, ui);
        LinearLayout live = ui.card();
        live.addView(panel.build());
        body.addView(live, ui.matchW());
        body.addView(applyControls(), ui.margins(ui.matchW(), 0, 10, 0, 0));
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.setFillViewport(true);
        scroll.addView(body);
        return ScrollHint.wrap(ui, scroll);
    }

    /** C09: aplicar o candidato com confirmação antes/depois e desfazer para o fator da versão anterior. */
    private View applyControls() {
        LinearLayout box = ui.card();
        box.addView(ui.section("Aplicar o fator"));
        applyLine = ui.label("");
        box.addView(applyLine, ui.margins(ui.matchW(), 0, 6, 0, 0));
        applyButton = ui.button("Aplicar fator", false, v -> confirmApply());
        box.addView(applyButton, ui.margins(ui.matchW(), 0, 8, 0, 8));
        undoButton = ui.button("Desfazer", false, v -> confirmUndo());
        box.addView(undoButton, ui.margins(ui.matchW(), 0, 0, 0, 0));
        return box;
    }

    @Override public void onShow() {
        lastRefreshMs = Long.MIN_VALUE / 2;   // atualiza imediatamente ao (re)abrir a tela
        if (panel != null) { panel.refresh(); refreshApply(); }
    }

    /** Atualiza a cada 2 s, só com a tela visível (onVehicle do Screen chega ~1 Hz apenas enquanto visível). */
    @Override public void onVehicle(VehicleSnapshot s) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRefreshMs < CalibrationPanel.REFRESH_MS) return;
        lastRefreshMs = now;
        panel.refresh();
        refreshApply();
    }

    /** Religa botões e motivo: aplicar exige CANDIDATO e carro parado; desfazer exige uma versão aplicada. */
    private void refreshApply() {
        if (applyButton == null) return;
        TripCalibrationMath.Result r = BoardFeed.get().model().tripCalibration();
        boolean candidato = r != null && r.status == TripCalibrationMath.Status.CANDIDATO;
        boolean parado = carroParado();
        Ui.setTextIfChanged(applyButton, candidato ? "Aplicar fator " + f3(r.factor) : "Aplicar fator");
        applyButton.setEnabled(candidato && parado);
        Ui.setTextIfChanged(applyLine, (!candidato ? "Aplicar: — · aguardando " + CalibrationPanel.Model.JANELAS_NECESSARIAS
                + " janelas válidas" : parado ? "Aplicar: pronto, carro parado" : "Aplicar: — · pare o carro para aplicar")
                + " (o fator novo vale para as estimativas futuras)");
        boolean podeDesfazer = CalibrationLedger.canUndo(host.prefs());
        Double anterior = podeDesfazer ? CalibrationLedger.previousFactor(host.prefs()) : null;
        Ui.setTextIfChanged(undoButton, !podeDesfazer ? "Desfazer (nada a desfazer)"
                : "Desfazer (volta a " + f3(anterior == null ? 1.0 : anterior) + ")");
        undoButton.setEnabled(podeDesfazer);
    }

    /** Carro parado de verdade: velocidade REAL ao vivo (não simulada) em zero; sem leitura, não está parado. */
    private static boolean carroParado() {
        BoardModel.Reading sp = BoardFeed.get().model().reading(BoardModel.Metric.SPEED);
        return sp.state == BoardModel.State.LIVE && sp.value != null && sp.value <= 0 && !sp.isSimulated();
    }

    /** Confirmação com o antes e o depois; aplicar grava histórico e fator na mesma operação (C09). */
    private void confirmApply() {
        TripCalibrationMath.Result r = BoardFeed.get().model().tripCalibration();
        if (r == null || r.status != TripCalibrationMath.Status.CANDIDATO) return;
        new AlertDialog.Builder(host).setTitle("Aplicar fator")
                .setMessage("Fator atual: " + f3(BoardFeed.veFactor(host.prefs()))
                        + "\nNovo fator: " + f3(r.factor)
                        + "\nAs estimativas futuras passam a usar o fator novo; os litros já gravados não mudam.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Aplicar", (d, b) -> doApply(r))
                .show();
    }

    private void doApply(TripCalibrationMath.Result r) {
        if (!carroParado()) {   // o carro pode ter se movido com o diálogo aberto
            Toast.makeText(host, "Pare o carro para aplicar", Toast.LENGTH_LONG).show();
            return;
        }
        int versao = BoardFeed.get().applyVeFactor(host.prefs(), r.factor, r.n);
        Toast.makeText(host, versao > 0 ? "Fator aplicado: versão " + versao : "Não foi possível aplicar o fator",
                Toast.LENGTH_LONG).show();
        panel.refresh();
        refreshApply();
    }

    /** Desfazer volta ao fator da versão anterior e registra nova versão (o histórico é acrescentado, nunca reescrito). */
    private void confirmUndo() {
        if (!CalibrationLedger.canUndo(host.prefs())) return;
        Double anterior = CalibrationLedger.previousFactor(host.prefs());
        new AlertDialog.Builder(host).setTitle("Desfazer calibração")
                .setMessage("Fator atual: " + f3(BoardFeed.veFactor(host.prefs()))
                        + "\nVolta para: " + (anterior == null ? "padrão " + f3(1.0) : f3(anterior))
                        + "\nUma nova versão é registrada no histórico.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Desfazer", (d, b) -> doUndo(anterior))
                .show();
    }

    private void doUndo(Double anterior) {
        int versao = BoardFeed.get().applyVeFactor(host.prefs(), anterior, CalibrationLedger.UNDO);
        Toast.makeText(host, versao > 0 ? "Voltado ao fator anterior: versão " + versao : "Não foi possível desfazer",
                Toast.LENGTH_LONG).show();
        panel.refresh();
        refreshApply();
    }

    private static String f3(double v) { return String.format(Locale.forLanguageTag("pt-BR"), "%.3f", v); }
}
