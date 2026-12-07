package com.andrerinas.openheadunit.decoder.audio

import br.os308.audiodsp.DspChain
import br.os308.audiodsp.DspConfig
import org.json.JSONObject
import java.util.Arrays
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Ponte entre a configuração do 308 OS Audio DSP (vinda do Shell por Binder, JSON de [DspConfig.toJson]) e as cadeias que
 * processam SÓ o PCM do canal de mídia do Android Auto (canal ID_AUD = 6, `isMediaSink`).
 *
 * Decisões (docs/research/AUDIO_DSP.md, seção AA):
 *  - Ponto de inserção: [AudioMixer.renderChannel], logo depois de o banco de PCM do canal produzir o bloco de 10 ms e ANTES
 *    de qualquer soma/ducking/limitador do mixer. Vale para o caminho "solo" (que pula a soma) e para o caminho misturado.
 *    Guia/navegação, sistema, chamadas e microfone nunca criam estágio.
 *  - Uma [DspChain] por canal de mídia registrado, criada no formato de SAÍDA do mixer (48 kHz, estéreo, PCM16): a
 *    conversão do formato do stream (taxa/canais da fonte) para esse formato acontece antes, no PcmConverter. O formato do
 *    mixer é constante, então a cadeia nunca precisa ser recriada por mudança de formato; se o canal for registrado de novo
 *    (novo stream), nasce um estágio novo.
 *  - Sem configuração recebida do Shell = BYPASS (saída bit-exata igual à entrada): nenhuma mudança audível até o usuário
 *    configurar. [DspConfig.defaults] NÃO é bypass (liga o limitador em -1 dBFS), por isso o padrão aqui é
 *    `defaults().bypass = true`.
 *  - Limitadores: o limitador do DSP (config.limiterOn) é o único que age sobre a mídia isolada. O [MixerSoftClipper] já só liga
 *    com mais de um canal ativo (mídia + guia/voz) ou ganho > 1, onde protege a SOMA FINAL (e a mídia já está com ducking);
 *    não foi alterado nem empilhado sobre a mídia sozinha.
 */
/** Relógio monotônico em ns SEM boxing (um `() -> Long` alocaria um Long a cada bloco de 10 ms). */
internal fun interface NanoClock { fun nanos(): Long }

class MediaDsp {
    companion object {
        /** Instância do processo :aa (um único Binder de configuração). */
        @JvmField val shared = MediaDsp()

        /** Bypass: padrão até o Shell enviar uma configuração. */
        fun bypassConfig(): DspConfig = DspConfig.defaults().toBuilder().setBypass(true).build()
    }

    private val lock = Any()
    private var config: DspConfig = bypassConfig()
    @Volatile private var configReceived = false
    private val stages = CopyOnWriteArrayList<MediaDspStage>()

    /** Relógio monotônico (ns) das medições de atividade; injetável nos testes. */
    @Volatile internal var nanoClock: NanoClock = NanoClock { System.nanoTime() }

    /** Aplica o JSON do Shell. JSON inválido/vazio é ignorado (mantém a config atual) e devolve false. */
    fun setConfigJson(json: String?): Boolean {
        if (json.isNullOrEmpty()) return false
        // DspConfig.fromJson é tolerante demais para este uso: lixo ou "{}" viram defaults() (limitador ligado, NÃO bypass).
        // Só aceitamos um objeto JSON com a chave de versão "v" que toJson() sempre escreve.
        val valid = try { JSONObject(json).has("v") } catch (_: Exception) { false }
        if (!valid) return false
        val cfg = try { DspConfig.fromJson(json) } catch (_: Exception) { return false }
        setConfig(cfg)
        return true
    }

    /** Qualquer thread (Binder). DspChain.setConfig só publica uma referência volátil; o thread de áudio a adota no próximo bloco. */
    fun setConfig(cfg: DspConfig) {
        synchronized(lock) {
            config = cfg
            configReceived = true
            for (s in stages) s.chain.setConfig(cfg)
        }
    }

    fun currentConfig(): DspConfig = synchronized(lock) { config }

    internal fun newStage(sampleRate: Int, channels: Int): MediaDspStage = synchronized(lock) {
        val stage = MediaDspStage(DspChain(sampleRate, channels), nanoClock)
        stage.chain.setConfig(config)
        stages.add(stage)
        stage
    }

    internal fun release(stage: MediaDspStage?) {
        if (stage != null) synchronized(lock) { stages.remove(stage) }
    }

    internal fun stageCount(): Int = stages.size

    fun resetMeters() { for (s in stages) s.chain.resetMeters() }

    /**
     * JSON curto para a futura tela Audio Studio: `{"v":1,"cfg":true,"bypass":false,"streams":1,"peak":0.512,"clip":0,"gr":0.0}`.
     * peak = maior |amostra| (0..1) desde o último reset (no bypass, da entrada); clip = amostras que passariam de 0 dBFS
     * antes do limitador; gr = maior redução de ganho do limitador em dB; cfg = o Shell já enviou uma configuração.
     *
     * AUDIO-01: `streams` conta estágios ALOCADOS (processador preparado) e NÃO prova PCM fluindo. As chaves `blocks` (blocos de 10 ms
     * com canal ativo processados, acumulado) e `ageMs` (ms desde o último bloco ativo, calculado AQUI para não comparar relógios entre
     * processos; -1 = nunca houve) dizem se o áudio foi realmente processado há pouco. Os blocos de esvaziamento (silêncio) não contam.
     */
    fun statsJson(): String {
        var peak = 0f
        var gr = 0f
        var clip = 0L
        var n = 0
        var blocks = 0L
        var lastNs = 0L
        for (s in stages) {
            n++
            blocks += s.activeBlocks
            lastNs = maxOf(lastNs, s.lastActiveNs)
            peak = maxOf(peak, s.chain.peak())
            gr = maxOf(gr, s.chain.maxGainReductionDb())
            clip += s.chain.clipCount()
        }
        val bypass = synchronized(lock) { config.bypass() }
        val ageMs = if (lastNs == 0L) -1L else maxOf(0L, (nanoClock.nanos() - lastNs) / 1_000_000L)
        return String.format(Locale.US, "{\"v\":1,\"cfg\":%b,\"bypass\":%b,\"streams\":%d,\"peak\":%.3f,\"clip\":%d,\"gr\":%.1f,\"blocks\":%d,\"ageMs\":%d}",
            configReceived, bypass, n, peak, clip, gr, blocks, ageMs)
    }
}

/**
 * Estágio de um canal de mídia. [process] roda no thread do mixer (único), sem alocação: só delega à [DspChain], que tem os
 * buffers pré-alocados.
 *
 * Com o canal inativo o bloco é descartado pelo mixer; mesmo assim passamos silêncio pela cadeia durante [FLUSH_CYCLES]
 * ciclos de 10 ms para esvaziar o estado dos filtros, de modo que o primeiro bloco depois de uma pausa não comece com a
 * cauda velha (estalo). Depois disso o estágio fica parado (custo zero).
 */
internal class MediaDspStage(val chain: DspChain, private val clock: NanoClock = NanoClock { System.nanoTime() }) {
    companion object { const val FLUSH_CYCLES = 100 }

    private val channels = chain.channels()
    private var idleCycles = FLUSH_CYCLES
    var processedBlocks = 0L
        private set

    /** Blocos com canal ATIVO (PCM de verdade) e o instante do último; escritos só no thread do mixer, lidos pelo Binder. */
    @Volatile var activeBlocks = 0L
        private set
    @Volatile var lastActiveNs = 0L
        private set

    /** [buf] intercalado, [frames] quadros, in-place. */
    fun process(buf: ShortArray, frames: Int, active: Boolean) {
        if (active) {
            idleCycles = 0
            activeBlocks++
            val t = clock.nanos()   // interface própria: sem boxing de Long por bloco (thread do mixer não aloca)
            lastActiveNs = if (t == 0L) 1L else t   // 0 é "nunca"
        } else {
            if (idleCycles >= FLUSH_CYCLES) return
            idleCycles++
            Arrays.fill(buf, 0, frames * channels, 0.toShort())
        }
        chain.process(buf, 0, frames)
        processedBlocks++
    }
}
