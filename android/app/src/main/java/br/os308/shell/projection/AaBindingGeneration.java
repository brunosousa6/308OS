package br.os308.shell.projection;

/**
 * Geração do vínculo Binder com o :aa (P2-12). Cada ligação (onServiceConnected) abre uma geração nova e cada desligação/morte a
 * invalida: callbacks e mortes que já estavam na fila da main quando o vínculo A caiu e o B nasceu carregam a geração de A e são
 * recusados. Sem isto, um onState/onDied atrasado de A alterava ou derrubava B (o filtro {@code live != null} só distingue "há
 * vínculo", não "qual"). Puro (sem android.*): testável em JVM; o Binder real é verificado só por leitura de código.
 */
public final class AaBindingGeneration {
    private int current;
    private boolean live;

    /** Abre o vínculo novo e devolve sua geração. */
    public synchronized int begin() { live = true; return ++current; }

    /** O vínculo atual acabou (unbind/morte): nenhuma geração é mais aceita até o próximo begin(). */
    public synchronized void end() { if (live) { live = false; current++; } }

    /** Geração vigente (0 se nunca houve); capturada na hora de uma chamada para validar a resposta/morte depois. */
    public synchronized int current() { return current; }

    /** O evento carimbado com {@code gen} pertence ao vínculo vivo agora. */
    public synchronized boolean accepts(int gen) { return live && gen == current; }
}
