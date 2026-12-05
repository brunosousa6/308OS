package br.os308.shell.player;

/** Foto imutável da telemetria do player (criada fora da thread de áudio, sob demanda da UI). */
public final class PlayerTelemetry {
    public static final PlayerTelemetry NONE = new PlayerTelemetry(PlayerStateMachine.Engine.NONE, false, null, null, 0f, 0, 0, 0f, 0, 0);

    public final PlayerStateMachine.Engine engine;
    /** DSP efetivamente no caminho (motor DSP + faixa pronta). */
    public final boolean dspActive;
    public final String dspNote;
    public final PcmFormat format;
    /** Pico linear (0..~1) da saída da cadeia desde o início da faixa. */
    public final float peak;
    public final long clipCount, overCeilingCount;
    public final float maxGainReductionDb;
    /** AudioTrack underruns acumulados nesta execução do app (getUnderrunCount, API 24+). */
    public final long underruns;
    public final int bufferFrames;

    public PlayerTelemetry(PlayerStateMachine.Engine engine, boolean dspActive, String dspNote, PcmFormat format, float peak,
                           long clipCount, long overCeilingCount, float maxGainReductionDb, long underruns, int bufferFrames) {
        this.engine = engine;
        this.dspActive = dspActive;
        this.dspNote = dspNote;
        this.format = format;
        this.peak = peak;
        this.clipCount = clipCount;
        this.overCeilingCount = overCeilingCount;
        this.maxGainReductionDb = maxGainReductionDb;
        this.underruns = underruns;
        this.bufferFrames = bufferFrames;
    }

    public double peakDbfs() { return peak <= 1e-6f ? -120.0 : 20.0 * Math.log10(peak); }
}
