package br.os308.shell.player;

import br.os308.audiodsp.DspChain;
import br.os308.audiodsp.DspConfig;
import br.os308.shell.audio.DspSettings;

/**
 * Liga o {@link DspChain} do 308 OS Audio DSP ao laço do player. O DspChain não tem reset público do estado dos filtros,
 * então {@link #reset()} cria uma cadeia nova (alocação só no seek/pausa, nunca por bloco) já com a última config; os
 * medidores acumulam entre cadeias. Mudanças de config chegam de qualquer thread ({@link DspSettings.Listener}).
 */
final class ChainDspStage implements PcmIo.Dsp, DspSettings.Listener {
    static final class Factory implements PcmIo.DspFactory {
        private final DspSettings settings;

        Factory(DspSettings settings) { this.settings = settings; }

        @Override public PcmIo.Dsp create(PcmFormat f) {
            ChainDspStage s = new ChainDspStage(f, settings.config());
            s.settings = settings;
            settings.addListener(s);
            return s;
        }
    }

    private final int rate, ch;
    private volatile DspChain chain;
    private volatile DspConfig latest;
    private volatile long clipBase, overBase;
    private volatile float peakBase, grBase;
    private DspSettings settings;

    ChainDspStage(PcmFormat f, DspConfig initial) {
        rate = f.sampleRate;
        ch = f.channels;
        latest = initial == null ? DspConfig.defaults() : initial;
        DspChain c = new DspChain(rate, ch);
        c.setConfig(latest);
        chain = c;
    }

    @Override public void process(short[] b, int off, int frames) { chain.process(b, off, frames); }

    @Override public void reset() {
        DspChain old = chain;
        clipBase += old.clipCount();
        overBase += old.overCeilingCount();
        peakBase = Math.max(peakBase, old.peak());
        grBase = Math.max(grBase, old.maxGainReductionDb());
        DspChain nc = new DspChain(rate, ch);
        nc.setConfig(latest);
        chain = nc;
        nc.setConfig(latest);     // fecha a corrida com onDspConfig concorrente (latest lido antes da troca)
    }

    @Override public void onDspConfig(DspConfig cfg) {
        if (cfg == null) return;
        latest = cfg;
        chain.setConfig(cfg);
    }

    /** Config em vigor (para testes e telemetria). */
    DspConfig config() { return latest; }

    @Override public float peak() { return Math.max(peakBase, chain.peak()); }

    @Override public long clipCount() { return clipBase + chain.clipCount(); }

    @Override public long overCeilingCount() { return overBase + chain.overCeilingCount(); }

    @Override public float maxGainReductionDb() { return Math.max(grBase, chain.maxGainReductionDb()); }

    @Override public void release() {
        DspSettings s = settings;
        if (s != null) s.removeListener(this);
    }
}
