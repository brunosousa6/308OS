package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;

/** O que as abas do Audio Studio precisam da tela: config de trabalho, pré-visualização (sem salvar) e gravação. */
public interface StudioHost {
    /** Config de trabalho (inclui edições ainda não gravadas). */
    DspConfig cfg();

    /** Aplica à curva/rótulos sem gravar (durante o arraste). */
    void preview(DspConfig c);

    /** Grava (DspSettings.save) — só ao soltar o controle. */
    void commit(DspConfig c);
}
