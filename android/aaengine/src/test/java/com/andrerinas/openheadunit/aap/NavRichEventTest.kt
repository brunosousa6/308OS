package com.andrerinas.openheadunit.aap

import br.os308.aaengine.EngineState
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NavigationClusterStatus.NavigationStatusEnum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** vc48: códigos estáveis da manobra. O lado nunca se inverte e o que não tem lado fica neutro. */
class NavRichEventTest {
    private val left = setOf(EngineState.NAV_LEFT, EngineState.NAV_SLIGHT_LEFT, EngineState.NAV_SHARP_LEFT, EngineState.NAV_UTURN_LEFT, EngineState.NAV_EXIT_LEFT)
    private val right = setOf(EngineState.NAV_RIGHT, EngineState.NAV_SLIGHT_RIGHT, EngineState.NAV_SHARP_RIGHT, EngineState.NAV_UTURN_RIGHT, EngineState.NAV_EXIT_RIGHT)

    @Test fun ladoNuncaInverte() {
        for (i in NightOverlayState.NavigationIcon.values()) {
            val c = NavRichEvent.maneuverCode(i)
            when {
                i.name.endsWith("LEFT") -> assertTrue(i.name, c in left)
                i.name.endsWith("RIGHT") -> assertTrue(i.name, c in right)
                else -> assertTrue(i.name, c !in left && c !in right)
            }
        }
    }

    @Test fun semLadoFicaNeutro() {
        assertEquals(EngineState.NAV_UNKNOWN, NavRichEvent.maneuverCode(null))
        assertEquals(EngineState.NAV_UNKNOWN, NavRichEvent.maneuverCode(NightOverlayState.NavigationIcon.DESTINATION))
        assertEquals(EngineState.NAV_UNKNOWN, NavRichEvent.maneuverCode(NightOverlayState.NavigationIcon.MERGE))
    }

    @Test fun statusDaRota() {
        assertEquals(EngineState.NAV_STATUS_CONFIRMED, NavRichEvent.status(NavigationStatusEnum.ACTIVE, false))
        assertEquals(EngineState.NAV_STATUS_REROUTING, NavRichEvent.status(NavigationStatusEnum.REROUTING, true))
        assertEquals(EngineState.NAV_STATUS_ENDED, NavRichEvent.status(NavigationStatusEnum.INACTIVE, true))
        assertEquals(EngineState.NAV_STATUS_ACTIVE, NavRichEvent.status(null, true))
        assertEquals("STOP/close: instantâneo vazio", EngineState.NAV_STATUS_ENDED, NavRichEvent.status(null, false))
    }

    @Test fun distanciaDaManobraAnteriorNaoVale() {
        val c = NavManeuverClock()
        c.onManeuver("esquerda", 100)
        assertEquals("primeira manobra não invalida a distância já recebida", 0L, c.sinceMs)
        c.onManeuver("esquerda", 200)
        assertEquals("repetição não muda nada", 0L, c.sinceMs)
        c.onManeuver("direita", 300)
        assertEquals(300L, c.sinceMs)
        c.reset()
        assertEquals(0L, c.sinceMs)
    }
}
