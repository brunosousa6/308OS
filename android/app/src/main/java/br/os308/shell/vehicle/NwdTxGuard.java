package br.os308.shell.vehicle;

/**
 * Lista de permissões (allowlist) dos códigos de transação Binder que o 308 OS pode enviar ao CanService da NWD
 * (pacote com.nwd.can.setting). Classe PURA (sem android.*), testada na JVM. Padrão = RECUSAR.
 *
 * Origem dos códigos: jadx de com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature.Stub (TRANSACTION_*), CONFIRMADO no
 * código descompilado; não validado em hardware. Só entram inscrições/cancelamentos de callback de leitura do CarInfo:
 * o 308 OS NUNCA envia nada que gere escrita na UART/caixa CAN (ADR-004, ADR-006). Qualquer outro código — inclusive
 * os que não escrevem mas não são necessários — é recusado ANTES de qualquer transact.
 */
public final class NwdTxGuard {
    private NwdTxGuard() {}

    /** Descritor da interface do serviço (token escrito no início de cada transação). */
    public static final String DESCRIPTOR = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature";

    /** addCarInfoCallBack: lista que recebe onDistributeCarInfo (CarInfo) quando o modo tipado está ativo. */
    public static final int TX_ADD_CAR_INFO_CALLBACK = 17;
    public static final int TX_REMOVE_CAR_INFO_CALLBACK = 18;
    /** addCanCarInfoCallBack: apenas sinaliza ao serviço o modo CarInfo tipado (isNewCanCarInfo); ver ADR-006. */
    public static final int TX_ADD_CAN_CAR_INFO_CALLBACK = 27;
    public static final int TX_REMOVE_CAN_CAR_INFO_CALLBACK = 28;

    private static final int[] ALLOWED = {
            TX_ADD_CAR_INFO_CALLBACK, TX_REMOVE_CAR_INFO_CALLBACK,
            TX_ADD_CAN_CAR_INFO_CALLBACK, TX_REMOVE_CAN_CAR_INFO_CALLBACK};

    /** Recusa de uma transação fora da lista (lançada antes de montar/enviar qualquer Parcel). */
    public static final class Refused extends SecurityException {
        public final int code;

        Refused(int code) {
            super("NwdTxGuard: transação " + code + " RECUSADA (fora da lista de leitura permitida)");
            this.code = code;
        }
    }

    public static boolean isAllowed(int code) {
        for (int c : ALLOWED) if (c == code) return true;
        return false;
    }

    /** Ponto único de verificação: lança {@link Refused} se o código não estiver na lista. */
    public static void require(int code) {
        if (!isAllowed(code)) throw new Refused(code);
    }

    /** Cópia dos códigos permitidos (para testes/diagnóstico). */
    public static int[] allowedCodes() { return ALLOWED.clone(); }

    /** Nome legível apenas dos códigos permitidos; os demais não têm nome aqui de propósito. */
    public static String nameOf(int code) {
        switch (code) {
            case TX_ADD_CAR_INFO_CALLBACK: return "addCarInfoCallBack";
            case TX_REMOVE_CAR_INFO_CALLBACK: return "removeCarInfoCallBack";
            case TX_ADD_CAN_CAR_INFO_CALLBACK: return "addCanCarInfoCallBack";
            case TX_REMOVE_CAN_CAR_INFO_CALLBACK: return "removeCanCarInfoCallBack";
            default: return "recusado(" + code + ")";
        }
    }
}
