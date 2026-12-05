package br.os308.aaengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Preparação para atualização (308 OS): ordem das ações, prazo limitado e relatório honesto. Tempo e ações falsos. */
class UpdatePrepareTest {

    private class Fake(var active: Boolean, val endsIn: Long, val finalDisconnected: Boolean = true) {
        var t = 0L
        val calls = ArrayList<String>()
        var lastAwait = -1L
        fun run(timeout: Long) = UpdatePrepare.prepare(
            timeoutMs = timeout,
            now = { t },
            wasActive = { active },
            holdAutoConnect = { calls += "hold"; t += 10 },
            endSession = { calls += "end"; t += 20 },
            awaitEnded = { ms -> calls += "await"; lastAwait = ms; if (endsIn <= ms) { t += endsIn; true } else { t += ms; false } },
            isDisconnected = { calls += "check"; finalDisconnected },
            stateName = { "Disconnected/IDLE" },
        )
    }

    @Test fun ordemRetencaoEncerraEspera() {
        val f = Fake(active = true, endsIn = 300)
        val r = f.run(4000)
        assertEquals(listOf("hold", "end", "await", "check"), f.calls)
        assertEquals(UpdatePrepare.Session.ENDED, r.session)
        assertTrue(r.confirmed)
        assertEquals("aa=prepared;hold=on;session=ended;was_active=true;state=Disconnected/IDLE;usb=released;audio=released;ms=330", r.line())
    }

    @Test fun semSessaoConfirmaSessaoNenhuma() {
        val r = Fake(active = false, endsIn = 0).run(4000)
        assertEquals(UpdatePrepare.Session.NONE, r.session)
        assertTrue(r.line().contains("session=none"))
        assertTrue(r.line().contains("usb=released"))
    }

    @Test fun timeoutNaoAfirmaLiberado() {
        val f = Fake(active = true, endsIn = 60_000)
        val r = f.run(4000)
        assertEquals(UpdatePrepare.Session.TIMEOUT, r.session)
        assertFalse(r.confirmed)
        assertTrue(r.line().startsWith("aa=timeout;"))
        assertTrue(r.line().contains("usb=unconfirmed"))
        assertTrue(r.line().contains("audio=unconfirmed"))
        // o prazo é o limite do pedido menos o que as etapas anteriores já gastaram; nunca estoura
        assertEquals(4000L - 30L, f.lastAwait)
        assertTrue(f.t <= 4000L + 5)
    }

    @Test fun conexaoEmAndamentoDepoisDoDisconnectNaoViraLiberado() {
        // o disconnect() foi no-op (estado ainda Disconnected) e a conexão abriu depois: estado final NÃO desconectado
        val f = Fake(active = false, endsIn = 0, finalDisconnected = false)
        val r = f.run(4000)
        assertEquals(UpdatePrepare.Session.TIMEOUT, r.session)
        assertTrue(r.line().contains("usb=unconfirmed"))
    }

    @Test fun prazoSempreLimitado() {
        assertEquals(UpdatePrepare.DEFAULT_TIMEOUT_MS, UpdatePrepare.clamp(0))
        assertEquals(UpdatePrepare.DEFAULT_TIMEOUT_MS, UpdatePrepare.clamp(-5))
        assertEquals(UpdatePrepare.MIN_TIMEOUT_MS, UpdatePrepare.clamp(1))
        assertEquals(UpdatePrepare.MAX_TIMEOUT_MS, UpdatePrepare.clamp(10_000_000))
        assertEquals(2500L, UpdatePrepare.clamp(2500))
    }

    @Test fun retencaoExpiraSozinha() {
        val h = UpdateHold(ttlMs = 1000)
        assertFalse(h.isHeld(5))
        h.hold(100)
        assertTrue(h.isHeld(100))
        assertTrue(h.isHeld(1099))
        assertFalse("expira para não bloquear o AA se a atualização for cancelada", h.isHeld(1100))
        h.hold(2000)
        h.release()
        assertFalse(h.isHeld(2001))
    }
}
