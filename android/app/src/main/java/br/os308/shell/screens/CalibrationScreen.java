package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.widget.ScrollHint;

/**
 * "Calibração" (C06): o painel de calibração do consumo (referência OEM Trip A) como tela própria do grupo
 * Carro &gt; Mais. Mesmo conteúdo do Diagnóstico — os dois caminhos seguem funcionando; nada de lógica nova aqui.
 */
public final class CalibrationScreen extends Screen {

    public CalibrationScreen(MainActivity host, Ui ui) { super(host, ui); }

    @Override public String title() { return "Calibração"; }

    @Override protected View build() {
        LinearLayout body = ui.card();
        body.addView(CalibrationPanel.create(host, ui));
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.setFillViewport(true);
        scroll.addView(body);
        return ScrollHint.wrap(ui, scroll);
    }
}
