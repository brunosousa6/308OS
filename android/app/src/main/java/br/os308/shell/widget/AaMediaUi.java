package br.os308.shell.widget;

/**
 * Contrato Cockpit V3 (etapa 1): o que o mini-player do Android Auto ({@link AaHomeCard}) desenha. Imutável e sem Android.
 * Alimentado pelo motor (:aa → EmbeddedAaProjection) ou, só no build eval, pelo menu de demonstração (sempre {@code simulated}).
 * Capa: {@code artKey} identifica a faixa; {@code artPath} é a miniatura (≤ 256 px) no cache privado do app, gravada pelo :aa.
 * Só se exibe a capa cujo {@code artKey} é o da faixa atual; {@code artPath == null} = placeholder (nunca a capa da faixa anterior).
 */
public final class AaMediaUi {
    public enum State { DISCONNECTED, CONNECTING, NO_MEDIA, PLAYING, PAUSED }

    public final State state;
    public final String title, artist;
    /** -1 = desconhecido. */
    public final int durationSec, positionSec;
    /** Chave da faixa atual (hash de título+artista+duração); "" sem faixa. */
    public final String artKey;
    /** Caminho da miniatura da faixa {@link #artKey}; null = sem capa. */
    public final String artPath;
    public final boolean simulated;

    public AaMediaUi(State state, String title, String artist, int durationSec, int positionSec, String artKey, String artPath,
                     boolean simulated) {
        this.state = state == null ? State.DISCONNECTED : state;
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.durationSec = durationSec;
        this.positionSec = positionSec;
        this.artKey = artKey == null ? "" : artKey;
        this.artPath = artPath == null || artPath.isEmpty() ? null : artPath;
        this.simulated = simulated;
    }

    public static final AaMediaUi DISCONNECTED = new AaMediaUi(State.DISCONNECTED, "", "", -1, -1, "", null, false);
    public static final AaMediaUi CONNECTING = new AaMediaUi(State.CONNECTING, "", "", -1, -1, "", null, false);
    public static final AaMediaUi NO_MEDIA = new AaMediaUi(State.NO_MEDIA, "", "", -1, -1, "", null, false);

    /** Há faixa para mostrar (título/artista/progresso/capa)? */
    public boolean hasTrack() { return state == State.PLAYING || state == State.PAUSED; }

    /** Chave estável da faixa (sem expor título em nome de arquivo: o :aa usa o hash desta chave). */
    public static String trackKey(String title, String artist, int durationSec) {
        String t = (title == null ? "" : title) + "\u0001" + (artist == null ? "" : artist) + "\u0001" + durationSec;
        return title == null || title.isEmpty() ? "" : Integer.toHexString(t.hashCode());
    }

    /** Fração 0..1 do progresso, ou -1 quando duração/posição são desconhecidas. */
    public float progress() {
        if (durationSec <= 0 || positionSec < 0) return -1f;
        return Math.min(1f, positionSec / (float) durationSec);
    }
}
