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

    @Test fun retencaoDoProcessoSobreviveARecriacaoDoServico() {
        try {
            UpdateHold.shared.hold(1_000)
            // "serviço novo" = outra leitura do mesmo objeto de processo: o estado não pode ser por instância de serviço
            assertTrue(UpdateHold.shared.isHeld(1_001))
            assertTrue(UpdateHold.shared === UpdateHold.shared)
        } finally {
            UpdateHold.shared.release()
        }
        assertFalse(UpdateHold.shared.isHeld(1_001))
    }

    /** Relógio falso: sleep avança o tempo; qualquer iteração sem sleep nem avanço de tempo seria um giro sem espera. */
    private class Clock {
        var t = 0L
        var sleeps = 0
        var calls = 0
        fun guard() { if (++calls > 10_000) error("giro sem espera") }
    }

    @Test fun teardownNaoGiraSemEsperaQuandoDisconnectEhNoOp() {
        val c = Clock()
        var ends = 0
        val ok = UpdatePrepare.awaitTeardown(
            ms = 1000, now = { c.t }, sleep = { c.t += it; c.sleeps++ },
            awaitJob = { c.guard(); true },            // retorna na hora: não há job
            isDisconnected = { false },                 // e o estado nunca vira Disconnected
            isPending = { false },
            endSession = { ends++ },
        )
        assertTrue(ok)
        assertEquals("o prazo total é respeitado", 1000L, c.t)
        assertTrue("dorme de 50 em 50 ms: ${c.sleeps}", c.sleeps in 19..21)
        assertTrue(ends <= c.sleeps + 1)
    }

    @Test fun teardownComConexaoPendenteEsperaEPassaQuandoAssenta() {
        val c = Clock()
        var pending = true
        var ends = 0
        val ok = UpdatePrepare.awaitTeardown(
            ms = 1000, now = { c.t }, sleep = { c.t += it; c.sleeps++; if (c.t >= 200) pending = false },
            awaitJob = { true }, isDisconnected = { !pending }, isPending = { pending }, endSession = { ends++ },
        )
        assertTrue(ok)
        assertEquals(4, c.sleeps)
        assertEquals("conexão assentou desconectada: não precisa encerrar de novo", 0, ends)
    }

    @Test fun teardownNuncaDormeAlemDoPrazo() {
        val c = Clock()
        var longest = 0L
        UpdatePrepare.awaitTeardown(
            ms = 120, now = { c.t }, sleep = { longest = maxOf(longest, it); c.t += it },
            awaitJob = { true }, isDisconnected = { false }, isPending = { true }, endSession = { },
        )
        assertEquals(120L, c.t)
        assertTrue(longest <= UpdatePrepare.POLL_MS)
    }

    @Test fun teardownDevolveFalseQuandoOJobEstoura() {
        val c = Clock()
        val ok = UpdatePrepare.awaitTeardown(
            ms = 500, now = { c.t }, sleep = { c.t += it },
            awaitJob = { c.t += it; false }, isDisconnected = { false }, isPending = { false }, endSession = { },
        )
        assertFalse(ok)
    }
}
