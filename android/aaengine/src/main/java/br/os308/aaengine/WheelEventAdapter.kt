package br.os308.aaengine

/**
 * Constantes do evento de volante tipado (WHEEL_EVENT_CONTRACT.md). Espelham o esquema wheel_event.schema.json;
 * os números cruzam o Binder, então NUNCA reordenar: só acrescentar.
 */
object WheelEventContract {
    const val SRC_NWD_BROADCAST = 0
    const val SRC_ANDROID_KEYEVENT = 1
    const val SRC_MCU_FRAME = 2
    const val SRC_SIMULATED = 3

    const val ROLE_AA = 0
    const val ROLE_FM = 1
    const val ROLE_BT_NATIVE = 2
    const val ROLE_LOCAL = 3
    const val ROLE_CALL = 4
    const val ROLE_UNKNOWN = 5

    const val PROV_FIELD = 0
    const val PROV_SYNTHETIC = 1
    const val PROV_REPLAY = 2
    const val PROV_UNKNOWN = 3

    const val PHASE_UNKNOWN = 0
    const val PHASE_DOWN = 1
    const val PHASE_UP = 2
    const val PHASE_LONG = 3

    const val DECISION_ACCEPTED = 0
    const val DECISION_REJECTED = 1
}

/**
 * Adaptador PURO: traduz o evento de volante tipado para a chamada que o motor já faz hoje (CommManager.sendKey →
 * MediaKeyRoutingPolicy → KeyDebouncePolicy). Não decide rota nem debounce: só (1) admite/rejeita por role/fase,
 * (2) força phase=UNKNOWN para NWD_BROADCAST (regra 1) e (3) escolhe a identidade do toque.
 *
 * Identidade (regra 2): chave DESLIGADA (padrão) => downTime=null => KeyDebouncePolicy usa a janela de tempo
 * (2 toques rápidos = 1 ação, comportamento atual). Chave LIGADA (WH-22, pendente de campo) => downTime=monoMs,
 * e a política passa a distinguir 2 toques distintos (2 ações); redelivery do MESMO monoMs continua descartado.
 */
object WheelEventAdapter {
    enum class Mode { CLICK, PRESS, RELEASE, REJECT }

    data class Plan(val mode: Mode, val keyCode: Int, val downTime: Long?, val effectivePhase: Int, val reason: String) {
        val accepted get() = mode != Mode.REJECT
    }

    private fun reject(code: Int, phase: Int, why: String) = Plan(Mode.REJECT, code, null, phase, why)

    fun plan(keyCode: Int, source: Int, role: Int, phase: Int, monoMs: Long, doubleTapAsTwo: Boolean): Plan {
        // Regra 1: o fluxo NWD não tem campo de fase; nada pode deduzir DOWN/UP/LONG dele.
        val eff = if (source == WheelEventContract.SRC_NWD_BROADCAST) WheelEventContract.PHASE_UNKNOWN else phase
        if (keyCode <= 0) return reject(keyCode, eff, "KEYCODE_INVALIDO")
        // Regra 4: um dono de rota. Só o papel AA entra na política do motor; FM/BT_NATIVE/LOCAL/CALL/UNKNOWN ficam fora.
        if (role != WheelEventContract.ROLE_AA) return reject(keyCode, eff, "ROLE_NAO_AA")
        val id = if (doubleTapAsTwo && monoMs > 0L) monoMs else null
        return when (eff) {
            WheelEventContract.PHASE_UNKNOWN -> Plan(Mode.CLICK, keyCode, id, eff, "CLICK")
            WheelEventContract.PHASE_DOWN -> Plan(Mode.PRESS, keyCode, id, eff, "DOWN")
            WheelEventContract.PHASE_UP -> Plan(Mode.RELEASE, keyCode, null, eff, "UP")
            else -> reject(keyCode, eff, "FASE_NAO_SUPORTADA")   // LONG: sem semântica confirmada
        }
    }
}
