package br.os308.shell.media;

/**
 * Resultado honesto de um comando de mídia/áudio (ADR-008), sem android.*: "enviado, aguardando NWD" até que a NWD
 * reflita (broadcast/Settings), "sem confirmação" depois de {@link #WAIT_MS}, ou o motivo da recusa/falha.
 * Leitura de volta de Settings NÃO prova o efeito sonoro (o hardware pode falhar em silêncio): o texto diz isso.
 */
public final class NwdMediaOutcome {
    public enum State { SENT, REFUSED, FAILED }

    /**
     * O que se sabe do efeito de um comando ENVIADO (AUDIO-01): PENDING = solicitado, sem leitura ainda; REFLECTED = a NWD refletiu
     * (evento ou valor); SETTINGS_ONLY = só o Settings mudou (não prova efeito sonoro); UNAVAILABLE = a NWD não publica a
     * configuração (chave ausente), logo não há como confirmar; NOT_CONFIRMED = publica OUTRO valor depois de esperar.
     * Nenhuma destas prova o efeito acústico no hardware.
     */
    public enum Reflection { PENDING, REFLECTED, SETTINGS_ONLY, UNAVAILABLE, NOT_CONFIRMED }

    public static final long WAIT_MS = 4000;
    public static final long SHOW_MS = 12000;

    public final State state;
    public final String label, detail;
    public final long at;
    private volatile boolean reflected;
    private volatile boolean settingsOnly;
    private volatile boolean unavailable, notConfirmed;
    private volatile String published = "";
    /** Tipo de tx 6 (EQ) do comando, ou -1 se o resultado não é de EQ. */
    private volatile int eqType = -1;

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

    /** A NWD não publica esta configuração (chave ausente depois da espera). */
    public void markUnavailable() { if (!reflected) unavailable = true; }

    /** A NWD publica {@code publishedValue}, diferente do pedido, depois da espera. */
    public void markNotConfirmed(String publishedValue) {
        if (reflected) return;
        notConfirmed = true;
        published = publishedValue == null ? "" : publishedValue;
    }

    public NwdMediaOutcome withEqType(int type) {
        eqType = type;
        return this;
    }

    public int eqType() { return eqType; }

    public Reflection reflection() {
        if (state != State.SENT) return Reflection.PENDING;
        if (reflected) return settingsOnly ? Reflection.SETTINGS_ONLY : Reflection.REFLECTED;
        if (unavailable) return Reflection.UNAVAILABLE;
        if (notConfirmed) return Reflection.NOT_CONFIRMED;
        return Reflection.PENDING;
    }

    /** Já houve uma conclusão sobre a leitura de volta (refletido, indisponível ou não confirmado). */
    public boolean isResolved() { return state == State.SENT && reflection() != Reflection.PENDING; }

    /** Rótulo curto: solicitado / refletido / indisponível / não confirmado. */
    public String reflectionLabel() {
        switch (reflection()) {
            case REFLECTED: case SETTINGS_ONLY: return "refletido";
            case UNAVAILABLE: return "indisponível";
            case NOT_CONFIRMED: return "não confirmado";
            default: return "solicitado";
        }
    }

    public boolean isWarn() { return state != State.SENT; }

    /** Ainda esperando a NWD (precisa de tick para atualizar o texto). */
    public boolean waiting(long now) { return state == State.SENT && !reflected && !unavailable && !notConfirmed && now - at < WAIT_MS; }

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
                if (unavailable) return label + ": a NWD não publica esta configuração (indisponível); efeito sonoro não verificado";
                if (notConfirmed) return label + ": enviado; a NWD publica " + published + " (não confirmado)";
                return now - at < WAIT_MS ? label + ": enviado, aguardando NWD" : label + ": enviado; sem confirmação da NWD";
        }
    }
}
