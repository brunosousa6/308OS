package br.os308.shell.widget;

/**
 * Relógio de progresso do mini-player do AA (puro, sem Android). O :aa entrega a posição real a ~1 Hz, em segundos inteiros; entre
 * duas atualizações a barra avança extrapolando a partir dela, só enquanto PLAYING. Pausado/parado: exatamente a posição real.
 * Sem atualização por mais de {@link #MAX_EXTRAP_MS} a extrapolação congela (o telefone parou de reportar: não inventa progresso).
 * A posição exibida nunca recua mais que a folga de arredondamento (a nova leitura inteira costuma cair até 1 s atrás da extrapolada).
 */
public final class AaProgressClock {
    public static final long MAX_EXTRAP_MS = 3000;
    /** Recuos menores que isto (arredondamento da leitura inteira) são segurados; maiores = busca (seek) real. */
    public static final long BACK_HOLD_MS = 1500;

    private String key = "";
    private int pos = -1, dur = -1;
    private boolean playing;
    private long anchorMs;
    private long floorMs;
    private long shownMs = -1;

    /** Chamar a cada atualização do estado (qualquer frequência): só reancora se posição, duração, estado ou faixa mudaram. */
    public void sync(String trackKey, int posSec, int durSec, boolean isPlaying, long nowMs) {
        String k = trackKey == null ? "" : trackKey;
        if (!k.equals(key)) {   // faixa nova: recomeça do zero, sem herdar piso da anterior
            key = k;
            pos = Integer.MIN_VALUE;
            shownMs = -1;
            floorMs = 0;
        }
        if (posSec == pos && durSec == dur && isPlaying == playing) return;
        long real = posSec < 0 ? -1 : posSec * 1000L;
        floorMs = isPlaying && playing && real >= 0 && shownMs > real && shownMs - real < BACK_HOLD_MS ? shownMs : 0;
        pos = posSec;
        dur = durSec;
        playing = isPlaying;
        anchorMs = nowMs;
    }

    /** Posição atual em ms, ou -1 se desconhecida. */
    public long positionMs(long nowMs) {
        if (pos < 0) { shownMs = -1; return -1; }
        long v = pos * 1000L;
        if (playing) {
            v += Math.min(Math.max(0L, nowMs - anchorMs), MAX_EXTRAP_MS);
            if (dur > 0) v = Math.min(v, dur * 1000L);
            if (v < floorMs) v = floorMs;
        }
        shownMs = v;
        return v;
    }

    /** Fração 0..1 ou -1 se posição/duração desconhecidas. */
    public float fraction(long nowMs) {
        long p = positionMs(nowMs);
        if (p < 0 || dur <= 0) return -1f;
        return Math.min(1f, p / (dur * 1000f));
    }

    /** Segundo inteiro exibido ou -1. */
    public int seconds(long nowMs) {
        long p = positionMs(nowMs);
        return p < 0 ? -1 : (int) (p / 1000L);
    }

    /** "m:ss" (ou "h:mm:ss"); "--:--" se desconhecido. */
    public static String timeText(int sec) {
        if (sec < 0) return "--:--";
        int h = sec / 3600, m = sec / 60 % 60, s = sec % 60;
        StringBuilder b = new StringBuilder(8);
        if (h > 0) b.append(h).append(':').append(m < 10 ? "0" : "");
        b.append(m).append(':').append(s < 10 ? "0" : "").append(s);
        return b.toString();
    }

    /** Layout do cartão por altura disponível: 0 = completo, 1 = compacto (sem rótulos de tempo), 2 = mínimo (sem capa). */
    public static int layoutBucket(float heightDp) {
        return heightDp >= 205f ? 0 : heightDp >= 150f ? 1 : 2;
    }
}
