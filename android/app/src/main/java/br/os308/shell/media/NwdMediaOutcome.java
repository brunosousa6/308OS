package br.os308.shell.media;

/**
 * Resultado honesto de um comando de mídia/áudio (ADR-008), sem android.*: "enviado, aguardando NWD" até que a NWD
 * reflita (broadcast/Settings), "sem confirmação" depois de {@link #WAIT_MS}, ou o motivo da recusa/falha.
 * Leitura de volta de Settings NÃO prova o efeito sonoro (o hardware pode falhar em silêncio): o texto diz isso.
 */
public final class NwdMediaOutcome {
    public enum State { SENT, REFUSED, FAILED }

    public static final long WAIT_MS = 4000;
    public static final long SHOW_MS = 12000;

    public final State state;
    public final String label, detail;
    public final long at;
    private volatile boolean reflected;
    private volatile boolean settingsOnly;

    private NwdMediaOutcome(State state, String label, String detail, long at) {
        this.state = state;
        this.label = label;
        this.detail = detail;
        this.at = at;
    }

    public static NwdMediaOutcome sent(String label, long now) { return new NwdMediaOutcome(State.SENT, label, "", now); }

    public static NwdMediaOutcome refused(String reason, long now) { return new NwdMediaOutcome(State.REFUSED, "", reason, now); }

    public static NwdMediaOutcome failed(String why, long now) { return new NwdMediaOutcome(State.FAILED, "", why, now); }

    /** A NWD refletiu (evento de rádio/BT ou valor em Settings); {@code settingsOnly}: só o Settings mudou. */
    public void markReflected(boolean settingsOnly) {
        this.settingsOnly = settingsOnly;
        this.reflected = true;
    }

    public boolean isReflected() { return reflected; }

    public boolean isWarn() { return state != State.SENT; }

    /** Ainda esperando a NWD (precisa de tick para atualizar o texto). */
    public boolean waiting(long now) { return state == State.SENT && !reflected && now - at < WAIT_MS; }

    public boolean visible(long now) { return now - at < SHOW_MS; }

    /** Texto para a UI; vazio quando já não é mais relevante. */
    public String message(long now) {
        if (!visible(now)) return "";
        switch (state) {
            case REFUSED: return "Recusado: " + detail;
            case FAILED: return "Falhou: " + detail;
            default:
                if (reflected) {
                    return settingsOnly ? label + ": gravado no Settings (efeito sonoro não verificado)"
                            : label + ": a NWD refletiu a mudança";
                }
                return now - at < WAIT_MS ? label + ": enviado, aguardando NWD" : label + ": enviado; sem confirmação da NWD";
        }
    }
}
