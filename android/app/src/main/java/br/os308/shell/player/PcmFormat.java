package br.os308.shell.player;

/**
 * Formato do PCM decodificado e cálculos de buffer (puro). As constantes de AudioFormat (API 25) são copiadas para a
 * classe ser testável na JVM. O DSP do 308 OS processa 16 bits, 1 ou 2 canais, 8 a 192 kHz; o resto vai ao fallback.
 */
public final class PcmFormat {
    public static final int ENC_16BIT = 2, ENC_8BIT = 3, ENC_FLOAT = 4;
    /** CHANNEL_OUT_MONO = 4; CHANNEL_OUT_STEREO = 12. */
    public static final int MASK_MONO = 4, MASK_STEREO = 12;
    public static final int MIN_RATE = 8000, MAX_RATE = 192000;
    /** Folga mínima de buffer do AudioTrack (ms): absorve jitter da decodificação com a CPU carregada. */
    public static final int MIN_BUFFER_MS = 200;

    public final int sampleRate, channels, encoding;

    public PcmFormat(int sampleRate, int channels, int encoding) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.encoding = encoding;
    }

    /** null se o DSP/AudioTrack sabem tratar; senão o motivo (vai para o estado "DSP indisponível"). */
    public String unsupportedReason() {
        if (channels < 1 || channels > 2) return channels + " canais (DSP processa só mono/estéreo)";
        if (encoding != ENC_16BIT) return "PCM " + (encoding == ENC_FLOAT ? "float" : "não 16 bits") + " (DSP processa 16 bits)";
        if (sampleRate < MIN_RATE || sampleRate > MAX_RATE) return sampleRate + " Hz fora de " + MIN_RATE + ".." + MAX_RATE;
        return null;
    }

    public boolean supported() { return unsupportedReason() == null; }

    public int channelMask() { return channels == 1 ? MASK_MONO : MASK_STEREO; }

    public int frameBytes() { return channels * 2; }

    /** Quadros por bloco de decodificação->DSP->escrita (~21 ms a 48 kHz). */
    public int blockFrames() { return sampleRate >= 88200 ? 2048 : 1024; }

    /** Buffer do AudioTrack em bytes: >= 2x o mínimo do sistema e >= {@link #MIN_BUFFER_MS}, alinhado a quadro e a bloco. */
    public int trackBufferBytes(int minBytes) {
        long byMs = (long) sampleRate * MIN_BUFFER_MS / 1000 * frameBytes();
        long want = Math.max(2L * Math.max(minBytes, 0), byMs);
        long block = (long) blockFrames() * frameBytes();
        long aligned = (want + block - 1) / block * block;
        return (int) Math.min(aligned, Integer.MAX_VALUE / 2);
    }

    /** Quadros a pré-encher antes do play(): metade do buffer. */
    public static int prefillFrames(int bufferFrames) { return Math.max(1, bufferFrames / 2); }

    /** Quadros a descartar do início de um buffer (pts) para chegar ao alvo de um seek impreciso; 0 se já está além. */
    public static long skipFrames(long targetUs, long ptsUs, int sampleRate) {
        if (targetUs <= ptsUs) return 0;
        return (targetUs - ptsUs) * sampleRate / 1000000L;
    }

    /** Cabeça de reprodução em ms a partir de quadros tocados. */
    public static long framesToMs(long frames, int sampleRate) { return frames * 1000L / Math.max(1, sampleRate); }

    @Override public boolean equals(Object o) {
        if (!(o instanceof PcmFormat)) return false;
        PcmFormat f = (PcmFormat) o;
        return f.sampleRate == sampleRate && f.channels == channels && f.encoding == encoding;
    }

    @Override public int hashCode() { return (sampleRate * 31 + channels) * 31 + encoding; }

    @Override public String toString() { return sampleRate + " Hz/" + channels + "ch/enc" + encoding; }
}
