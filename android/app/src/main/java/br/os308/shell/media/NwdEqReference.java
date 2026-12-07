package br.os308.shell.media;

import java.util.List;

/**
 * Referência do EQ da central ("como estava") PERSISTIDA antes do primeiro ajuste (AUDIO-01). Substitui a base só em memória, que
 * se perdia com o processo e, depois de um reinício, seria recapturada JÁ alterada.
 * <ul>
 *   <li>{@link #captureIfAbsent}: só captura se NÃO há referência (nem em memória nem salva); depois do primeiro ajuste nenhum
 *       outro a sobrescreve. A gravação é síncrona e ocorre antes de o primeiro comando sair.</li>
 *   <li>Identificação: versão do formato, compilação da central ({@code build}) e instante. Referência de outra versão/compilação
 *       é ignorada (não é reaplicada a um firmware diferente).</li>
 *   <li>Restauração é SEMPRE explícita (botão): este objeto nunca reaplica nada. Só é limpa se TODOS os comandos do plano foram
 *       aceitos; aplicação parcial mantém a referência e informa N de M.</li>
 * </ul>
 * Sem android.* (o armazenamento é injetado): testável em JVM.
 */
public final class NwdEqReference {
    private final NwdEqBaselineStore store;
    private final String build;
    private NwdEqBaseline baseline;
    private long savedAtMs;
    private boolean persisted;

    public NwdEqReference(NwdEqBaselineStore store, String build) {
        this.store = store;
        this.build = build == null ? "" : build;
        NwdEqBaseline.Saved s = NwdEqBaseline.parse(store.load(), this.build);
        if (s != null) {
            baseline = s.baseline;
            savedAtMs = s.savedAtMs;
            persisted = true;
        }
    }

    public synchronized boolean has() { return baseline != null; }

    public synchronized NwdEqBaseline get() { return baseline; }

    /** Instante da captura (ms de relógio de parede); 0 = nenhuma. */
    public synchronized long savedAtMs() { return baseline == null ? 0 : savedAtMs; }

    /** A referência está também no armazenamento (sobrevive ao processo). */
    public synchronized boolean persisted() { return baseline != null && persisted; }

    /**
     * Captura {@code current} como referência se ainda não há uma. Vazio (nenhuma chave publicada) não é referência.
     * @return true se capturou agora.
     */
    public synchronized boolean captureIfAbsent(NwdEqBaseline current, long nowMs) {
        if (baseline != null || current == null || current.isEmpty()) return false;
        baseline = current;
        savedAtMs = nowMs;
        persisted = store.save(current.serialize(build, nowMs));
        return true;
    }

    /**
     * Resultado de uma restauração: limpa a referência só se {@code applied == total}. Devolve o texto para a UI (aplicação parcial
     * informa quantos comandos foram aceitos e o motivo da primeira falha).
     */
    public synchronized String onRestore(int total, int applied, String firstFailure) {
        if (applied >= total) {
            baseline = null;
            savedAtMs = 0;
            persisted = false;
            store.clear();
            return "restaurar EQ";
        }
        return "restauração parcial: " + applied + " de " + total + " aplicados"
                + (firstFailure == null || firstFailure.isEmpty() ? "" : " (" + firstFailure + ")") + "; referência mantida";
    }

    /** Chaves do plano que a NWD ainda publica diferentes da referência (leitura de volta; vazio = coincide). */
    public synchronized List<String> mismatches(NwdEqBaseline published) {
        return baseline == null ? java.util.Collections.<String>emptyList() : NwdEqBaseline.mismatches(baseline, published);
    }
}
