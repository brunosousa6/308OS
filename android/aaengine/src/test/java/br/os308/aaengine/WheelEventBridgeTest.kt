package br.os308.aaengine

import com.andrerinas.openheadunit.connection.KeyDebouncePolicy
import com.andrerinas.openheadunit.input.MediaKeyRoutingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WheelEventBridgeTest {
    private val C = WheelEventContract
    private val NEXT = 87

    /** Reproduz o que CommManager.sendLogicalKey faz com um clique (rota + debounce), com relógio falso. */
    private class Sim(val mode: MediaKeyRoutingPolicy.Mode = MediaKeyRoutingPolicy.Mode.ALWAYS, val a2dp: Boolean? = null) {
        var state = KeyDebouncePolicy.KeyState()
        var actions = 0
        fun click(plan: WheelEventAdapter.Plan, now: Long) {
            if (!plan.accepted) return
            if (!MediaKeyRoutingPolicy.shouldForward(mode, true, a2dp)) return
            val p = KeyDebouncePolicy.decide(state, true, plan.downTime, true, now); state = p.state
            if (p.forward) actions++
            val r = KeyDebouncePolicy.decide(state, false, plan.downTime, true, now); state = r.state
        }
    }

    private fun nwd(mono: Long, on: Boolean, role: Int = C.ROLE_AA) =
        WheelEventAdapter.plan(NEXT, C.SRC_NWD_BROADCAST, role, C.PHASE_UNKNOWN, mono, on)

    @Test fun twoDistinctTapsKeyOffIsOneAction() {
        val s = Sim()
        s.click(nwd(1000, false), 1000); s.click(nwd(1200, false), 1200)
        assertEquals(1, s.actions)
    }

    @Test fun twoDistinctTapsKeyOnIsTwoActions() {
        val s = Sim()
        s.click(nwd(1000, true), 1000); s.click(nwd(1200, true), 1200)
        assertEquals(2, s.actions)
    }

    @Test fun redeliveryOfSameEventStillDroppedWithKeyOn() {
        val s = Sim()
        s.click(nwd(1000, true), 1000); s.click(nwd(1000, true), 1010)
        assertEquals(1, s.actions)
    }

    @Test fun a2dpLinkDoesNotDuplicateNext() {
        val s = Sim(MediaKeyRoutingPolicy.Mode.AUTO, a2dp = true)
        s.click(nwd(1000, true), 1000); s.click(nwd(2000, true), 2000)
        assertEquals(0, s.actions)   // A2DP vivo: o lado BT age, o AA não reenvia NEXT
        val t = Sim(MediaKeyRoutingPolicy.Mode.AUTO, a2dp = false)
        t.click(nwd(1000, true), 1000)
        assertEquals(1, t.actions)
    }

    @Test fun nwdPhaseIsAlwaysUnknown() {
        for (ph in intArrayOf(C.PHASE_DOWN, C.PHASE_UP, C.PHASE_LONG)) {
            val p = WheelEventAdapter.plan(NEXT, C.SRC_NWD_BROADCAST, C.ROLE_AA, ph, 5, false)
            assertEquals(C.PHASE_UNKNOWN, p.effectivePhase)
            assertEquals(WheelEventAdapter.Mode.CLICK, p.mode)
        }
        val k = WheelEventAdapter.plan(NEXT, C.SRC_ANDROID_KEYEVENT, C.ROLE_AA, C.PHASE_DOWN, 5, false)
        assertEquals(WheelEventAdapter.Mode.PRESS, k.mode)
    }

    @Test fun keyOffUsesNoIdentityAndNonAaRoleIsRejected() {
        assertNull(nwd(1000, false).downTime)
        assertEquals(1000L, nwd(1000, true).downTime)
        assertFalse(nwd(1000, true, C.ROLE_FM).accepted)
        assertFalse(nwd(1000, true, C.ROLE_UNKNOWN).accepted)
        assertFalse(WheelEventAdapter.plan(NEXT, C.SRC_ANDROID_KEYEVENT, C.ROLE_AA, C.PHASE_LONG, 5, true).accepted)
        assertFalse(WheelEventAdapter.plan(0, C.SRC_NWD_BROADCAST, C.ROLE_AA, 0, 5, true).accepted)
    }

    @Test fun aidlOldMethodsKeepOrderAsPrefix() {
        val engine = methods("src/main/aidl/br/os308/aaengine/IAaEngine.aidl")
        val oldEngine = listOf("protocolVersion", "registerCallback", "unregisterCallback", "attachSurface", "detachSurface", "sendTouch",
            "sendTouches", "sendKey", "setNightMode", "connectUsb", "disconnect", "suspendForReverse", "suspendForCall",
            "isMicPermissionMissing", "setDspConfig", "getDspStats", "resetDspStats", "prepareForUpdate", "setSurfaceless")
        assertEquals(oldEngine, engine.take(oldEngine.size))
        assertEquals("sendWheelEvent", engine[oldEngine.size])
        val cb = methods("src/main/aidl/br/os308/aaengine/IAaEngineCallback.aidl")
        val oldCb = listOf("onState", "onSuspended", "onProjectionRequested", "onHomeRequested", "onNavigation", "onNavigationEnded",
            "onMedia", "onAlbumArt", "onNavigationRich")
        assertEquals(oldCb, cb.take(oldCb.size))
        // C18: onPhoneStatus depois de onWheelEventResult; C20: onNavigationTrip DEPOIS de onPhoneStatus, ao fim
        // (versão 8 mantida; códigos dos métodos anteriores intactos).
        assertTrue(cb.drop(oldCb.size) == listOf("onWheelEventResult", "onPhoneStatus", "onNavigationTrip"))
    }

    private fun methods(path: String): List<String> {
        val f = listOf(File(path), File("android/aaengine/$path")).first { it.exists() }
        val txt = f.readText().replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("//[^\n]*"), "")
        return Regex("(?m)^\\s*(?:oneway\\s+)?[\\w.<>\\[\\]]+\\s+(\\w+)\\s*\\(").findAll(txt).map { it.groupValues[1] }.toList()
    }
}
