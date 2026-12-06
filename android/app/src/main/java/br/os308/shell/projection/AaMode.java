package br.os308.shell.projection;

/** Modo de apresentação do Android Auto (0.6.0). O MINIMIZADO é o padrão: a sessão fica viva e a tela da central não muda. */
public enum AaMode {
    MINIMIZED("min"), SPLIT("split"), FULL("full");

    public final String id;

    AaMode(String id) { this.id = id; }

    /** Rótulo curto para a UI. */
    public String label() { return this == MINIMIZED ? "minimizado" : this == SPLIT ? "dividido" : "tela cheia"; }

    /** Valor desconhecido/nulo cai no padrão MINIMIZADO. */
    public static AaMode fromId(String id) {
        if (id != null) for (AaMode m : values()) if (m.id.equals(id)) return m;
        return MINIMIZED;
    }
}
