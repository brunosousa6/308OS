package br.os308.nwdsim.sim;

/**
 * Player Bluetooth SINTÉTICO. Faixas fictícias (nenhum título/artista real). Controle tx 23 do BTFeature: 0 alternar,
 * 1 pausar, 2 próxima, 3 anterior (2/3 PROVÁVEIS na NWD; aqui só simulados). A2DP: 0 liberado, 1 conectando, 2 conectado/
 * pausado, 3 tocando (chave key_bt_a2dp_state).
 */
public final class BtModel {
    public static final String[][] TRACKS = {
        {"Faixa de Teste 1", "Artista Sintético A"},
        {"Faixa de Teste 2", "Artista Sintético B"},
        {"Faixa de Teste 3", "Artista Sintético C"},
        {"Faixa de Teste 4", "Artista Sintético D"},
        {"Faixa de Teste 5", "Artista Sintético E"},
    };

    private int index;
    private int a2dp = 2;
    private String customTitle, customArtist;

    public synchronized int a2dp() { return a2dp; }

    public synchronized int index() { return index; }

    /** Estado A2DP vindo do painel/replay (0..3). */
    public synchronized void setA2dp(int v) { a2dp = Math.max(0, Math.min(3, v)); }

    public synchronized boolean connected() { return a2dp >= 2; }

    public synchronized boolean playing() { return a2dp == 3; }

    /** Seleciona a faixa e descarta texto personalizado. */
    public synchronized void setTrack(int i) {
        index = ((i % TRACKS.length) + TRACKS.length) % TRACKS.length;
        customTitle = null;
        customArtist = null;
    }

    public synchronized void setText(String title, String artist) {
        customTitle = title;
        customArtist = artist;
    }

    public synchronized String title() { return customTitle != null ? customTitle : TRACKS[index][0]; }

    public synchronized String artist() { return customArtist != null ? customArtist : TRACKS[index][1]; }

    /**
     * Aplica um playControl. Devolve false (a NWD devolveria false) se o argumento for inválido ou o A2DP não estiver
     * conectado. Alterar: A2DP 2 &lt;-&gt; 3. Próxima/anterior trocam a faixa e não mudam play/pausa.
     */
    public synchronized boolean playControl(int arg) {
        if (arg < 0 || arg > 3 || a2dp < 2) return false;
        switch (arg) {
            case 0: a2dp = a2dp == 3 ? 2 : 3; break;
            case 1: a2dp = 2; break;
            case 2: setTrack(index + 1); break;
            default: setTrack(index - 1);
        }
        return true;
    }
}
