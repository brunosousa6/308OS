package com.andrerinas.openheadunit.decoder.audio

import br.os308.audiodsp.DspConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** 308 OS Audio DSP no mixer do AA: só mídia, antes da soma, solo e misturado. Mixer real, sem saída de áudio (não inicia thread). */
class MediaDspTest {
    private val frames = 480
    private val shorts = frames * 2

    /** Estéreo intercalado, valor constante por canal (DC passa pela cadeia só com ganho; sem HPF). */
    private fun dc(value: Int, nFrames: Int): ByteArray {
        val b = ByteArray(nFrames * 4)
        for (i in 0 until nFrames * 2) {
            b[i * 2] = (value and 0xFF).toByte()
            b[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return b
    }

    private fun sine(amp: Int, nFrames: Int, hz: Double = 1000.0): ByteArray {
        val b = ByteArray(nFrames * 4)
        for (n in 0 until nFrames) {
            val v = Math.round(amp * Math.sin(2 * Math.PI * hz * n / 48000.0)).toInt()
            for (c in 0..1) {
                val o = (n * 2 + c) * 2
                b[o] = (v and 0xFF).toByte()
                b[o + 1] = ((v shr 8) and 0xFF).toByte()
            }
        }
        return b
    }

    private fun gainConfig(db: Double): DspConfig =
        DspConfig.defaults().toBuilder().setBypass(false).setAutoPreamp(false).setPreampDb(db).setLimiter(false, -1.0).build()

    private class Rig(val mixer: AudioMixer, val ch: AudioMixer.Channel) {
        var t = 100_000L
        /** Renderiza n ciclos de 10 ms e devolve cópia do último bloco. */
        fun render(n: Int, others: Array<AudioMixer.Channel> = emptyArray()): ShortArray {
            var out = ShortArray(0)
            repeat(n) { out = mixer.renderCycle(t, 480, arrayOf(ch) + others).copyOf(); t += 10 }
            return out
        }
    }

    private fun rig(hub: MediaDsp, media: Boolean, id: Int = if (media) 6 else 3, mixer: AudioMixer = AudioMixer(mediaDsp = hub)): Rig {
        val ch = mixer.registerChannel(id, 48000, 2, isMediaSink = media)
        return Rig(mixer, ch)
    }

    private fun feed(r: Rig, pcm: ByteArray) = r.mixer.feed(r.ch, pcm, 0, pcm.size)

    private fun steady(block: ShortArray) = block.copyOfRange(shorts / 2, shorts) // metade final do bloco (já sem transição)

    @Test fun semConfigEhBypassEPcmIdentico() {
        val hub = MediaDsp()
        val media = rig(hub, media = true)
        val guide = rig(MediaDsp(), media = false)
        val pcm = sine(12000, 48000)
        feed(media, pcm); feed(guide, pcm)
        assertEquals(1, hub.stageCount())
        // Mídia (DSP em bypass) e guia (sem DSP) alimentados igual: mesma saída, bit a bit, a cada ciclo.
        repeat(40) {
            val a = media.render(1); val b = guide.render(1)
            assertArrayEquals("ciclo $it", b, a)
        }
        assertTrue(hub.statsJson().contains("\"cfg\":false"))
        assertTrue(hub.statsJson().contains("\"bypass\":true"))
    }

    @Test fun midiaSoloPassaPeloDsp() {
        val hub = MediaDsp()
        hub.setConfig(gainConfig(-12.0))
        val r = rig(hub, media = true)
        feed(r, dc(10000, 24000))
        val out = steady(r.render(40))
        val expected = 10000 * Math.pow(10.0, -12.0 / 20)
        for (v in out) assertEquals(expected, v.toDouble(), 60.0)
    }

    @Test fun guiaSoloNaoPassaPeloDsp() {
        val hub = MediaDsp()
        hub.setConfig(gainConfig(-12.0))
        val r = rig(hub, media = false)
        assertEquals(0, hub.stageCount())
        assertNull(r.ch.dsp)
        feed(r, dc(10000, 24000))
        for (v in steady(r.render(40))) assertEquals(10000, v.toInt())
    }

    @Test fun midiaEGuiaMisturadosSoMidiaProcessada() {
        val hub = MediaDsp()
        hub.setConfig(gainConfig(-12.0))
        val mixer = AudioMixer(mediaDsp = hub)
        val media = rig(hub, media = true, mixer = mixer)
        val guide = rig(hub, media = false, id = 3, mixer = mixer)
        assertNotNull(media.ch.dsp); assertNull(guide.ch.dsp)
        feed(media, dc(10000, 40000)); feed(guide, dc(4000, 40000))
        val out = steady(media.render(60, arrayOf(guide.ch)))
        // 4000 (guia, intacto) + 10000 * 0,251 (mídia com -12 dB); soma abaixo do joelho do soft clipper (20480).
        val expected = 4000 + 10000 * Math.pow(10.0, -12.0 / 20)
        for (v in out) assertEquals(expected, v.toDouble(), 80.0)
        assertEquals(1, hub.stageCount())
    }

    @Test fun trocaDeConfigEmExecucaoEVoltaAoBypassExato() {
        val hub = MediaDsp()
        val r = rig(hub, media = true)
        feed(r, dc(10000, 48000))
        for (v in steady(r.render(10))) assertEquals(10000, v.toInt())            // bypass inicial
        assertTrue(hub.setConfigJson(gainConfig(-6.0).toJson()))
        val low = steady(r.render(30))                                              // suavização ~20 ms
        for (v in low) assertEquals(10000 * Math.pow(10.0, -6.0 / 20), v.toDouble(), 60.0)
        hub.setConfig(DspConfig.defaults().toBuilder().setBypass(true).build())
        val back = steady(r.render(10))
        for (v in back) assertEquals(10000, v.toInt())                              // crossfade de 10 ms terminou: idêntico
        assertTrue(hub.statsJson().contains("\"cfg\":true"))
    }

    @Test fun jsonInvalidoMantemConfigAtual() {
        val hub = MediaDsp()
        assertFalse(hub.setConfigJson(null))
        assertFalse(hub.setConfigJson(""))
        assertFalse(hub.setConfigJson("{não é json"))
        assertFalse(hub.setConfigJson("{}"))   // JSON válido sem versão: DspConfig.fromJson devolveria defaults() (não bypass)
        assertTrue(hub.currentConfig().bypass())
        assertTrue(hub.statsJson().contains("\"cfg\":false"))
    }

    @Test fun estagioNasceComAConfigVigenteEEhLiberadoNoUnregister() {
        val hub = MediaDsp()
        hub.setConfig(gainConfig(-12.0))
        val mixer = AudioMixer(mediaDsp = hub)
        val r = rig(hub, media = true, mixer = mixer)
        assertEquals(1, hub.stageCount())
        assertEquals(-12.0, r.ch.dsp!!.chain.getConfig().preampDb(), 1e-9)
        mixer.unregisterChannel(6, r.ch)
        assertEquals(0, hub.stageCount())
        // registrar de novo o mesmo id substitui o estágio antigo sem vazar
        val a = mixer.registerChannel(6, 48000, 2, isMediaSink = true)
        mixer.registerChannel(6, 48000, 2, isMediaSink = true)
        assertEquals(1, hub.stageCount())
        assertNull(a.dsp)
    }

    @Test fun formatoDaCadeiaEhoDeSaidaDoMixer() {
        val hub = MediaDsp()
        // stream de mídia 44,1 kHz mono: a cadeia continua em 48 kHz estéreo (o PcmConverter normaliza antes)
        val ch = AudioMixer(mediaDsp = hub).registerChannel(6, 44100, 1, isMediaSink = true)
        assertEquals(48000, ch.dsp!!.chain.sampleRate())
        assertEquals(2, ch.dsp!!.chain.channels())
    }

    @Test fun estatisticasPicoEClipping() {
        val hub = MediaDsp()
        hub.setConfig(DspConfig.defaults().toBuilder().setBypass(false).setAutoPreamp(false).setPreampDb(6.0).setLimiter(true, -1.0).build())
        val stage = hub.newStage(48000, 2)
        val buf = ShortArray(shorts)
        for (round in 0 until 20) {
            val pcm = sine(30000, frames)
            for (i in 0 until shorts) buf[i] = ((pcm[i * 2].toInt() and 0xFF) or (pcm[i * 2 + 1].toInt() shl 8)).toShort()
            stage.process(buf, frames, true)
        }
        val json = hub.statsJson()
        assertTrue(json, json.contains("\"bypass\":false"))
        assertTrue(json, stage.chain.clipCount() > 0)              // 30000/32768 * 2 passa de 0 dBFS antes do limitador
        assertTrue(json, stage.chain.peak() <= 0.8913f + 0.01f)    // limitador em -1 dBFS
        hub.resetMeters()
        stage.process(buf, frames, true)                           // o reset é executado no próximo bloco
        assertTrue(stage.chain.clipCount() <= 960)
    }

    /** Bytes alocados pelo thread atual (HotSpot). Via reflexão: o android.jar do compile não tem java.lang.management. */
    private fun allocatedBytesOrNull(): (() -> Long)? = try {
        val factory = Class.forName("java.lang.management.ManagementFactory")
        val bean = factory.getMethod("getThreadMXBean").invoke(null)
        val api = Class.forName("com.sun.management.ThreadMXBean")
        if (!api.isInstance(bean)) null
        else {
            api.getMethod("setThreadAllocatedMemoryEnabled", Boolean::class.javaPrimitiveType).invoke(bean, true)
            val get = api.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
            val tid = Thread.currentThread().id
            ({ get.invoke(bean, tid) as Long })
        }
    } catch (_: Exception) { null }

    @Test fun semAlocacaoPorBloco() {
        val allocated = allocatedBytesOrNull()
        assumeTrue("JVM sem contador de alocação por thread", allocated != null)
        val hub = MediaDsp()
        hub.setConfig(DspConfig.defaults().toBuilder().setBypass(false).setPreampDb(-3.0).setGraphicDb(5, 4.0).setBassBoost(80.0, 4.0)
            .setHighPass(30.0, 2).setLimiter(true, -1.0).build())
        val stage = hub.newStage(48000, 2)
        val buf = ShortArray(shorts) { ((it * 37) % 20000 - 10000).toShort() }
        repeat(500) { stage.process(buf, frames, true) }          // aquecimento (JIT, adoção da config)
        allocated!!()
        val before = allocated()
        repeat(2000) { stage.process(buf, frames, true) }
        val after = allocated()
        assertTrue("alocou ${after - before} bytes em 2000 blocos", after - before < 4096)
    }

    @Test fun canalInativoDrenaEstadoPorTempoLimitadoEPara() {
        val hub = MediaDsp()
        hub.setConfig(gainConfig(-6.0))
        val stage = hub.newStage(48000, 2)
        val buf = ShortArray(shorts)
        stage.process(buf, frames, true)
        val ativo = stage.processedBlocks
        repeat(MediaDspStage.FLUSH_CYCLES + 50) { stage.process(buf, frames, false) }
        assertEquals(ativo + MediaDspStage.FLUSH_CYCLES, stage.processedBlocks)
    }

    // AUDIO-01: "processador preparado" (estágio alocado) não é "áudio processado recentemente"
    private fun field(json: String, key: String): Long = Regex("\"" + key + "\":(-?[0-9]+)").find(json)!!.groupValues[1].toLong()

    @Test fun estagioAlocadoSemPcmNaoContaComoAtividade() {
        val hub = MediaDsp()
        var now = 5_000_000_000L
        hub.nanoClock = NanoClock { now }
        val media = rig(hub, media = true)
        val j = hub.statsJson()
        assertEquals("estágio alocado", 1, field(j, "streams"))
        assertEquals("nenhum bloco ativo", 0, field(j, "blocks"))
        assertEquals("nunca processou", -1, field(j, "ageMs"))
        media.render(30)                                   // ciclos sem PCM: o canal está inativo
        now += 500_000_000L
        assertEquals(-1, field(hub.statsJson(), "ageMs"))
        assertEquals(0, field(hub.statsJson(), "blocks"))
    }

    @Test fun pcmFluindoGeraBlocosEIdadeBaixa_eDepoisEnvelhece() {
        val hub = MediaDsp()
        var now = 5_000_000_000L
        hub.nanoClock = NanoClock { now }
        val media = rig(hub, media = true)
        feed(media, sine(12000, 48000))
        media.render(10)
        now += 20_000_000L
        val j = hub.statsJson()
        assertTrue("blocos ativos > 0: " + j, field(j, "blocks") > 0)
        assertTrue("idade baixa: " + j, field(j, "ageMs") in 0..40)
        now += 3_000_000_000L                              // 3 s sem PCM novo
        val k = hub.statsJson()
        assertTrue("envelheceu: " + k, field(k, "ageMs") >= 3000)
        assertEquals(field(j, "blocks"), field(k, "blocks"))   // sem novos blocos ativos (o esvaziamento de silêncio não conta)
    }
}
