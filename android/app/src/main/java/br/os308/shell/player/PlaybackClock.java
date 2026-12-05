package br.os308.shell.player;

/**
 * Posição da faixa = base do último seek/início + quadros tocados desde então (cabeça do AudioTrack, 32 bits sem sinal
 * com volta). Congelada enquanto pausado. Puro. Leitura da UI (main) e escrita da thread de áudio: campos voláteis
 * (valor lido pode ser de 1 atualização atrás; só alimenta a barra de progresso).
 */
final class PlaybackClock {
    private volatile long baseMs, baseHead;
    private volatile int rate = 44100;
    private volatile boolean frozen = true;
    private volatile long frozenMs;

    void rebase(long ms, long headFrames, int sampleRate) {
        baseMs = ms;
        baseHead = headFrames;
        rate = Math.max(1, sampleRate);
        frozen = false;
    }

    void freeze(long ms) { frozenMs = ms; frozen = true; }

    long positionMs(long headFrames) {
        if (frozen) return frozenMs;
        long d = (headFrames - baseHead) & 0xFFFFFFFFL;
        if (d > 0x7FFFFFFFL) d = 0;      // cabeça zerada por flush assíncrono: não anda para trás nem salta
        return baseMs + PcmFormat.framesToMs(d, rate);
    }
}
