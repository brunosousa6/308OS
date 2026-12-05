package br.os308.shell.player;

/**
 * Interfaces do laço decodificar -> DSP -> escrever (puras, sem android.*): o Android entra só nas implementações
 * ({@link CodecPcmSource}, {@link AudioTrackSink}, {@link ChainDspStage}); os testes JVM usam fakes.
 */
public final class PcmIo {
    private PcmIo() { }

    /** Fonte de PCM 16 bits intercalado já decodificado. */
    public interface Source {
        int EOS = -1, FORMAT_CHANGED = -2;

        /** Formato atual da saída (muda só depois de {@link #FORMAT_CHANGED}). */
        PcmFormat format();

        /** Duração em ms, ou -1 se desconhecida. */
        int durationMs();

        /**
         * Preenche {@code dst} (até dst.length shorts, sempre quadros inteiros). Devolve quantos shorts (>0), 0 se ainda
         * não há saída (a implementação espera pouco antes), {@link #EOS} ou {@link #FORMAT_CHANGED}.
         */
        int read(short[] dst) throws Exception;

        void seekToMs(long ms) throws Exception;

        void release();
    }

    /** Destino do PCM (AudioTrack em MODE_STREAM). */
    public interface Sink {
        /** Bloqueante: shorts escritos, ou < 0 em erro. */
        int write(short[] b, int off, int shorts);

        void play();

        void pause();

        /**
         * Descarta o que está no buffer e zera a cabeça de reprodução (headFrames() volta a ~0). A implementação Android
         * RECRIA o AudioTrack (mesma sessão): AudioTrack.flush() em AOSP antigo zera a cabeça de forma assíncrona/inconsistente.
         */
        void flush();

        /** Em stream: toca o que falta e para. */
        void stop();

        void release();

        /** Quadros já tocados desde o último flush (32 bits sem sinal em long). */
        long headFrames();

        int bufferFrames();

        int underruns();

        void setGain(float g);
    }

    /** Cadeia de DSP (processa in-place; reset descarta o estado dos filtros). */
    public interface Dsp {
        void process(short[] b, int off, int frames);

        void reset();

        float peak();

        long clipCount();

        long overCeilingCount();

        float maxGainReductionDb();

        void release();
    }

    public interface SourceFactory { Source open(String path) throws Exception; }

    public interface SinkFactory { Sink create(PcmFormat f) throws Exception; }

    public interface DspFactory { Dsp create(PcmFormat f) throws Exception; }

    /** Chamado da thread de reprodução (quem implementa posta na main). */
    public interface Events {
        void onPrepared(int durationMs, PcmFormat f);

        void onEnded();

        /** DSP indisponível para esta faixa: o chamador cai no MediaPlayer a partir de posMs. */
        void onFallback(String reason, int posMs);
    }
}
