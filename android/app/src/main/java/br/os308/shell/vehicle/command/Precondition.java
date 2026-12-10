package br.os308.shell.vehicle.command;

/** Pré-condições nomeadas (RAISE_ACTIVE_CONTRACT.json "constraints"). DESCONHECIDO = bloqueado. */
public enum Precondition {
    /** Identidade e versão do APK da NWD (com.nwd.can.setting) conferem com a analisada (sha256 351d63fc...). */
    NWD_IDENTITY_VERIFIED,
    /** Binder do CanService vivo. */
    BINDER_CONNECTED,
    /** ACC ligado E o dado é recente. */
    ACC_FRESH_ON,
    /** Carro parado (primeiro piloto). */
    VEHICLE_STATIONARY,
    /** Sem marcha à ré. */
    NO_REVERSE,
    /** Sem chamada telefônica. */
    NO_PHONE_CALL,
    /** Modo real: nunca SIMULADO. */
    NOT_SIMULATED,
    /** Há como observar a resposta (leitor do log da NWD funcional). */
    RX_OBSERVABLE
}
