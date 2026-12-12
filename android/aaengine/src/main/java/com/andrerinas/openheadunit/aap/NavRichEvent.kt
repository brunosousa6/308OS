package com.andrerinas.openheadunit.aap

import br.os308.aaengine.EngineState
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus

/** 308 OS (v7): tradução pura do que o motor já decodificou para os códigos estáveis do AIDL. Sem lado conhecido = NAV_UNKNOWN. */
internal object NavRichEvent {
    fun maneuverCode(icon: NightOverlayState.NavigationIcon?): Int = when (icon) {
        NightOverlayState.NavigationIcon.STRAIGHT -> EngineState.NAV_STRAIGHT
        NightOverlayState.NavigationIcon.TURN_LEFT -> EngineState.NAV_LEFT
        NightOverlayState.NavigationIcon.TURN_RIGHT -> EngineState.NAV_RIGHT
        NightOverlayState.NavigationIcon.TURN_SLIGHT_LEFT,
        NightOverlayState.NavigationIcon.FORK_LEFT -> EngineState.NAV_SLIGHT_LEFT
        NightOverlayState.NavigationIcon.TURN_SLIGHT_RIGHT,
        NightOverlayState.NavigationIcon.FORK_RIGHT -> EngineState.NAV_SLIGHT_RIGHT
        NightOverlayState.NavigationIcon.TURN_SHARP_LEFT -> EngineState.NAV_SHARP_LEFT
        NightOverlayState.NavigationIcon.TURN_SHARP_RIGHT -> EngineState.NAV_SHARP_RIGHT
        NightOverlayState.NavigationIcon.U_TURN_LEFT -> EngineState.NAV_UTURN_LEFT
        NightOverlayState.NavigationIcon.U_TURN_RIGHT -> EngineState.NAV_UTURN_RIGHT
        NightOverlayState.NavigationIcon.RAMP_LEFT -> EngineState.NAV_EXIT_LEFT
        NightOverlayState.NavigationIcon.RAMP_RIGHT -> EngineState.NAV_EXIT_RIGHT
        NightOverlayState.NavigationIcon.ROUNDABOUT -> EngineState.NAV_ROUNDABOUT
        NightOverlayState.NavigationIcon.DEPART,
        NightOverlayState.NavigationIcon.MERGE,
        NightOverlayState.NavigationIcon.FERRY_BOAT,
        NightOverlayState.NavigationIcon.FERRY_TRAIN,
        NightOverlayState.NavigationIcon.DESTINATION,
        null -> EngineState.NAV_UNKNOWN
    }

    /** [hasGuidance]: chegou manobra ou rua. Sem status do telefone e sem dados = encerrada. */
    fun status(cluster: NavigationStatus.NavigationClusterStatus.NavigationStatusEnum?, hasGuidance: Boolean): Int = when (cluster) {
        NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.ACTIVE -> EngineState.NAV_STATUS_CONFIRMED
        NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.REROUTING -> EngineState.NAV_STATUS_REROUTING
        NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.INACTIVE,
        NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.UNAVAILABLE -> EngineState.NAV_STATUS_ENDED
        null -> if (hasGuidance) EngineState.NAV_STATUS_ACTIVE else EngineState.NAV_STATUS_ENDED
    }
}

/**
 * 308 OS: instante em que a manobra atual começou. Manobra e distância chegam em mensagens separadas: logo após um giro, a última
 * distância recebida ainda é a da manobra anterior ("Em 5 m" sobre um giro a 800 m). Uma thread só (a do leitor).
 */
internal class NavManeuverClock {
    private var key: Any? = null
    var sinceMs = 0L
        private set

    fun onManeuver(k: Any, nowMs: Long) {
        if (k == key) return
        // a primeira manobra da rota não invalida nada: a distância pode ter chegado um instante antes
        if (key != null) sinceMs = nowMs
        key = k
    }

    fun reset() { key = null; sinceMs = 0L }

    companion object {
        @Suppress("DEPRECATION")
        fun keyOf(d: NavigationStatus.NextTurnDetail): Any = listOf(d.road, d.nextTurn, d.side, d.turnNumber)

        /** Só manobra e via: faixas mudam durante a aproximação sem mudar de manobra. */
        fun keyOf(s: NavigationStatus.NavigationState): Any = s.stepsList.firstOrNull()
            ?.let { listOf(it.maneuver, NavigationRoadPolicy.maneuverRoad(s, null)) } ?: Unit
    }
}
