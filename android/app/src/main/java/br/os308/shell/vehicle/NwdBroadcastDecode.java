package br.os308.shell.vehicle;

/**
 * Decodificação PURA (sem android.*) dos broadcasts de estado da NWD usados pelo provider {@code nwd_can}:
 * ré, iluminação (faróis) e aviso de portas. Somente leitura (ADR-004/ADR-006): o app nunca envia estes broadcasts.
 *
 * Regra de honestidade: só o formato CONFIRMADO é aceito. Os três extras são {@code byte} (as consumidoras da NWD leem
 * com {@code getByteExtra}, que devolve o padrão 0 se o tipo for outro; aceitar int/boolean aqui divergiria do que a
 * própria NWD enxerga). Extra ausente, de outro tipo ou fora de {0,1} => null (UNKNOWN): nunca "desligado" por chute.
 *
 * Classificação de cada mapeamento (evidência em diagnostics/session_20261127_182421 e jadx da sessão 121524):
 * <ul>
 * <li>Ré — CONFIRMADO. {@code com.android.action.ACTION_BACKCAR_STATE_CHANGE}, extra {@code extra_back_state} (byte 1/0):
 *     logcat_182555_re_engatada.txt:53161-53164 (18:25:15) mostra {@code NwdKeyManager: send:<ação>, extra = 1} e o KernelService reage ({@code old mbackcarState = 0,
 *     new backcarState = 1}); o código lê {@code getByteExtra(EXTRA_BACKCAR_STATE)} (KernelService, KernelConstant:101).
 *     {@code extra_check_from == 2} é o watchdog do BackcarManager forçando a saída da câmera (BackcarManager:546-556,
 *     estático): NÃO é leitura do sensor, então o estado de ré vira UNKNOWN (PROVÁVEL; não observado em campo).
 *     Estado inicial: {@code Settings.System mcu_backcar_state} (chave e valor 0 CONFIRMADOS; valor 1 só por código).</li>
 * <li>Iluminação — CONFIRMADO o evento. {@code com.nwd.ACTION_ILL_STATE_CHANGE}, extra {@code extra_ill_state} (byte 1/0):
 *     o widget do launcher registra {@code ILL_STATE_CHANGE 1} logo após o uevent {@code ill_det_switch state: 1}
 *     (logcat_183139_farois.txt:54593-54609, 18:31:06) e {@code 0} em 18:31:11 (:54657-54671); leitura por {@code getByteExtra}
 *     (CanSpeadWidget:137). O que o sinal É fisicamente (lanterna, farol baixo ou alto) NÃO está verificado: o framework
 *     o rotula "high beam", mas o widget o trata como "ILL". Por isso {@code lights.illumination} é CONFIRMADO e
 *     {@code lights.headlights} é PROVÁVEL. Estado inicial: bit 2 de {@code Settings.System mcu_no_source_device_state}
 *     (NO_SOURCE_DEVICE_TYPE_LIGHT=2, DeviceState:46; o widget calcula {@code isOn} assim e bateu com o extra nos 4
 *     eventos do logcat).</li>
 * <li>Portas — SÓ o aviso. {@code com.nwd.ACTION_CAN_DOOR_STATE_CHANGE}, extra {@code extra_can_door_state} (byte):
 *     é enviado por {@code CarDoorView.notifyCarDoorState} junto com {@code can_door_show_state} (CONFIRMADO no logcat:
 *     value = 1 ao exibir o aviso, 0 ao ocultar ~4-5 s depois). 1 = a NWD mostrou o aviso de porta (alguma abertura
 *     mudou; qual NÃO é identificada, inclusive traseiras e porta-malas); 0 NÃO significa fechada (o aviso some por tempo
 *     com a porta aberta). Por isso as seis aberturas permanecem UNKNOWN. {@code com.nwd.can.action_show_car_door}
 *     NÃO é usada: seu extra é um Parcelable {@code com.nwd.can.sdk.data.DoorInfo} (classe da NWD), indecodificável aqui
 *     sem copiar a classe. Os {@code cardoor.FL/FR} do logcat vêm do callback Binder {@code registerDoor}, não de broadcast.</li>
 * </ul>
 */
public final class NwdBroadcastDecode {
    private NwdBroadcastDecode() {}

    public static final String ACTION_BACKCAR = "com.android.action.ACTION_BACKCAR_STATE_CHANGE";
    public static final String EXTRA_BACKCAR = "extra_back_state";
    public static final String EXTRA_CHECK_FROM = "extra_check_from";
    public static final String ACTION_ILL = "com.nwd.ACTION_ILL_STATE_CHANGE";
    public static final String EXTRA_ILL = "extra_ill_state";
    public static final String ACTION_DOOR_NOTICE = "com.nwd.ACTION_CAN_DOOR_STATE_CHANGE";
    public static final String EXTRA_DOOR_NOTICE = "extra_can_door_state";

    /** {@code Settings.System}: estado inicial (os broadcasts não são sticky). */
    public static final String SETTING_BACKCAR = "mcu_backcar_state";
    public static final String SETTING_NO_SOURCE = "mcu_no_source_device_state";
    public static final String SETTING_DOOR_NOTICE = "can_door_show_state";
    /** Bit de iluminação em {@code mcu_no_source_device_state} (DeviceState.NO_SOURCE_DEVICE_TYPE_LIGHT). */
    public static final int NO_SOURCE_LIGHT_BIT = 2;
    /** Valor de {@code extra_check_from} do watchdog do BackcarManager (saída forçada). */
    public static final int CHECK_FROM_FORCED_EXIT = 2;
    /** Sentinela de "chave ausente em Settings.System" (nenhum valor real a usa). */
    public static final int SETTING_MISSING = Integer.MIN_VALUE;

    public static final String[] ACTIONS = {ACTION_BACKCAR, ACTION_ILL, ACTION_DOOR_NOTICE};

    /** Chave do extra principal de cada ação; null se a ação não é conhecida. */
    public static String extraKey(String action) {
        if (ACTION_BACKCAR.equals(action)) return EXTRA_BACKCAR;
        if (ACTION_ILL.equals(action)) return EXTRA_ILL;
        if (ACTION_DOOR_NOTICE.equals(action)) return EXTRA_DOOR_NOTICE;
        return null;
    }

    /** Único formato confirmado: {@code Byte} 0 ou 1. Qualquer outra coisa (ausente, outro tipo, outro valor) => null. */
    public static Boolean binary(Object raw) {
        if (!(raw instanceof Byte)) return null;
        byte v = (Byte) raw;
        if (v == 1) return Boolean.TRUE;
        if (v == 0) return Boolean.FALSE;
        return null;
    }

    /** O broadcast de ré veio do watchdog de saída forçada do BackcarManager? (extra_check_from numérico == 2). */
    public static boolean isForcedExit(Object checkFrom) {
        return checkFrom instanceof Number && ((Number) checkFrom).intValue() == CHECK_FROM_FORCED_EXIT;
    }

    /** Ré a partir do broadcast: null se inválido ou se for a saída forçada (que não prova o sensor). */
    public static Boolean reverse(Object backState, Object checkFrom) {
        if (isForcedExit(checkFrom)) return null;
        return binary(backState);
    }

    /** Iluminação (ILL) a partir do broadcast. */
    public static Boolean illumination(Object illState) { return binary(illState); }

    /** Aviso de porta da NWD (exibido=true / oculto=false). Nunca significa porta aberta/fechada por abertura. */
    public static Boolean doorNotice(Object doorState) { return binary(doorState); }

    /** {@code mcu_backcar_state}: 1 = ré, 0 = sem ré; ausente ou outro valor => null. */
    public static Boolean reverseFromSetting(int v) {
        if (v == 1) return Boolean.TRUE;
        if (v == 0) return Boolean.FALSE;
        return null;
    }

    /** {@code mcu_no_source_device_state}: bit 2 = iluminação. Ausente ou negativo => null. */
    public static Boolean illuminationFromSetting(int v) {
        if (v == SETTING_MISSING || v < 0) return null;
        return (v & NO_SOURCE_LIGHT_BIT) != 0;
    }

    /** {@code can_door_show_state}: 1 = aviso exibido, 0 = oculto. */
    public static Boolean doorNoticeFromSetting(int v) { return reverseFromSetting(v); }
}
