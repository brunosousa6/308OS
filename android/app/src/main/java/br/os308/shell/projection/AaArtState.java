package br.os308.shell.projection;

import java.io.File;
import java.io.IOException;

import br.os308.shell.widget.AaMediaUi;

/**
 * Capa atual do AA no Shell (Cockpit V3), pura e sem Android. Regra única: só se guarda um caminho cuja chave é a da faixa atual
 * ({@link AaMediaUi#trackKey}, a mesma que o :aa calcula). Mudou a faixa (qualquer campo da chave), a sessão acabou ou o :aa morreu:
 * caminho nulo na hora (placeholder), nunca a capa da faixa anterior. Callback de capa de faixa velha é ignorado.
 */
public final class AaArtState {
    private String key = "";
    private String path;

    /** Metadado de mídia recebido; devolve true se a faixa mudou (a capa foi descartada). */
    public synchronized boolean onMedia(String title, String artist, int durationSec) {
        String k = AaMediaUi.trackKey(title, artist, durationSec);
        if (k.equals(key)) return false;
        key = k;
        path = null;
        return true;
    }

    /** Capa recebida do :aa. true = aceita e mudou o estado. Chave diferente da atual (ou vazia) = descartada. path "" = sem capa. */
    public synchronized boolean onArt(String trackKey, String p) {
        if (trackKey == null || trackKey.isEmpty() || !trackKey.equals(key)) return false;
        String np = p == null || p.isEmpty() ? null : p;
        if (np == null ? path == null : np.equals(path)) return false;
        path = np;
        return true;
    }

    /** Fim de sessão, IDLE, desconexão, morte do :aa. */
    public synchronized void clear() {
        key = "";
        path = null;
    }

    public synchronized String key() { return key; }

    /** Miniatura da faixa {@link #key()}; null = sem capa. */
    public synchronized String path() { return path; }

    /** O caminho está dentro de {@code dir} (canônico, sem ".." nem links para fora)? O Shell só lê o cache privado aa_art. */
    public static boolean insideDir(String path, File dir) {
        if (path == null || path.isEmpty() || dir == null) return false;
        try {
            String root = dir.getCanonicalPath();
            String p = new File(path).getCanonicalPath();
            return p.length() > root.length() + 1 && p.startsWith(root + File.separator);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
