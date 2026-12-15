package br.os308.shell.connections;

/**
 * Estado de uma conexão na tela Conexões (contrato ROM 0.9, {@code MODELOS/CONTRATOS.json}). Cada {@link ConnectionRole} tem o
 * seu estado, independente dos outros: o telefone pode estar {@link #CONNECTED} com o OBD em {@link #SPP_STUCK}.
 */
public enum ConnectionState {
    /** Sem leitura da fonte (NWD não respondeu, permissão ausente, app recém-iniciado). Nunca vira "ok" por omissão. */
    UNKNOWN,
    /** Fonte leu e o dispositivo não está ligado/pareado. */
    OFFLINE,
    /** Pareado, sem enlace ativo. */
    PAIRED,
    CONNECTING,
    /** Enlace de transporte de pé (HFP, A2DP, socket SPP aberto, USB do AA). */
    CONNECTED,
    /** Enlace de pé e com tráfego útil (música tocando, PID respondendo, chamada, projeção visível). */
    ACTIVE,
    /** Já esteve ACTIVE, mas o dado venceu (ex.: último PID há mais que o limite). */
    STALE,
    /** Bloqueado de propósito pelo app (chamada, quarentena, dono do socket): não é falha da central. */
    BLOCKED,
    /** A central mantém a instância SPP como conectada sem socket local ({@code already connected : 0}): só reboot recuperou até hoje. */
    SPP_STUCK,
    FAILED;

    /** Estados que a UI mostra como problema. */
    public boolean isProblem() { return this == STALE || this == SPP_STUCK || this == FAILED; }

    /** Estados com enlace de transporte de pé. */
    public boolean isLinked() { return this == CONNECTED || this == ACTIVE || this == STALE; }
}
