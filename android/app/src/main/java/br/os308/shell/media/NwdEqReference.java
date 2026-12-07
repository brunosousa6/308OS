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
 *   <li>Restauração é SEMPRE explícita (botão): este objeto nunca reaplica nada. Só é descartada quando a LEITURA DE VOLTA
 *       confere com ela ({@link #onRestoreVerified}); envio aceito, parcial ou readback ausente/divergente mantêm a referência.</li>
 *   <li>Se a gravação falhou, a mesma imagem é gravada de novo ({@link #ensurePersisted}) antes de qualquer ajuste sair.</li>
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
     * Se já há referência EM MEMÓRIA mas a gravação falhou antes, NÃO recaptura (o EQ lido agora pode já estar alterado): repete
     * a gravação do MESMO texto, com o instante original ({@link #ensurePersisted()}).
     * @return true se capturou agora.
     */
    public synchronized boolean captureIfAbsent(NwdEqBaseline current, long nowMs) {
        if (baseline != null) { ensurePersisted(); return false; }
        if (current == null || current.isEmpty()) return false;
        baseline = current;
        savedAtMs = nowMs;
        persisted = store.save(current.serialize(build, nowMs));
        return true;
    }

    /**
     * Garantia de recuperação: a referência existe E está gravada. Com a imagem original só em memória, tenta gravar de novo o mesmo
     * texto (mesmo instante), sem reler o EQ. false = sem referência ou ainda sem gravação (o 1º ajuste NÃO deve sair).
     */
    public synchronized boolean ensurePersisted() {
        if (baseline == null) return false;
        if (!persisted) persisted = store.save(baseline.serialize(build, savedAtMs));
        return persisted;
    }

    /**
     * Portão do 1º ajuste: captura se ausente e garante a gravação. false = sem referência (leitura vazia) ou só em memória
     * (gravação falhou, mesmo depois de repetir): o ajuste NÃO deve sair (V3-05 revoga a exceção de A5_NOTAS para leitura vazia).
     * Não verifica cobertura por comando: use {@link #gateBeforeAdjust}.
     */
    public synchronized boolean secureBeforeAdjust(NwdEqBaseline current, long nowMs) {
        captureIfAbsent(current, nowMs);
        return baseline != null && ensurePersisted();
    }

    /** Estado do portão de ajuste nativo (V3-05), para a UI. */
    public enum GateState { READY, NO_REFERENCE, NOT_PERSISTED, INCOMPLETE }

    /** Resultado do portão: {@code allowed} só com referência gravada que cobre o efeito do comando; {@code reason} em pt-BR. */
    public static final class Gate {
        public final boolean allowed;
        public final GateState state;
        public final String reason;
        /** Chaves de Settings que faltam na referência para desfazer o comando (vazio se não se aplica). */
        public final List<String> missing;

        Gate(boolean allowed, GateState state, String reason, List<String> missing) {
            this.allowed = allowed; this.state = state; this.reason = reason; this.missing = missing;
        }
    }

    /**
     * Chaves que a referência precisa ter para desfazer o comando de EQ {@code type} (tx 6). Os tipos 0/1/2/5 forçam/trocam o preset
     * e o preset 0 carrega a tabela padrão (McuAudioManager.java:369-398): preset salvo precisa existir; se é 0, os três tons são
     * necessários (conservador, sem presumir independência); se é 1..5, o preset salvo recarrega a tabela. null = tipo sem cobertura.
     */
    private List<String> requiredKeys(int type) {
        List<String> need = new java.util.ArrayList<>();
        switch (type) {
            case 0: case 1: case 2: case 5:
                need.add(NwdEqBaseline.K_EQ);
                if (baseline.eq == null || baseline.eq.intValue() == 0) {
                    need.add(NwdEqBaseline.K_TREBLE); need.add(NwdEqBaseline.K_TENOR); need.add(NwdEqBaseline.K_BASS);
                }
                return need;
            case 7: case 12: case 13: case 17:
                need.add(NwdEqBaseline.keyOfType(type));
                return need;
            default:
                return null;
        }
    }

    private static Integer valueOf(NwdEqBaseline b, String key) {
        switch (key) {
            case NwdEqBaseline.K_EQ: return b.eq;
            case NwdEqBaseline.K_TREBLE: return b.treble;
            case NwdEqBaseline.K_TENOR: return b.tenor;
            case NwdEqBaseline.K_BASS: return b.bass;
            case NwdEqBaseline.K_HEAVY: return b.heavy;
            case NwdEqBaseline.K_FADER: return b.fader;
            case NwdEqBaseline.K_BALANCE: return b.balance;
            case NwdEqBaseline.K_LOUDNESS: return b.loudness;
            default: return null;
        }
    }

    /** Portão sem capturar nem gravar (consulta para a UI; não envia nada). */
    public synchronized Gate gateOf(int type) {
        List<String> none = java.util.Collections.<String>emptyList();
        if (baseline == null) {
            return new Gate(false, GateState.NO_REFERENCE, "não foi possível guardar o ajuste atual (sem referência do EQ); use o painel nativo da central", none);
        }
        if (!persisted) {
            return new Gate(false, GateState.NOT_PERSISTED, "não foi possível guardar o ajuste atual (referência não gravada); use o painel nativo da central", none);
        }
        List<String> need = requiredKeys(type);
        if (need == null) {
            return new Gate(false, GateState.INCOMPLETE, "comando sem recuperação demonstrável (tipo " + type + "); use o painel nativo da central", none);
        }
        List<String> missing = new java.util.ArrayList<>();
        for (String k : need) if (valueOf(baseline, k) == null) missing.add(k);
        if (!missing.isEmpty()) {
            return new Gate(false, GateState.INCOMPLETE, "referência incompleta, não dá para desfazer este ajuste (falta " + missing + "); use o painel nativo da central", missing);
        }
        return new Gate(true, GateState.READY, "referência gravada cobre este ajuste", none);
    }

    /**
     * Portão do ajuste do comando {@code type} (V3-05): captura se ausente (leitura vazia não é referência), repete a gravação do
     * mesmo conteúdo se falhou, e só libera com referência GRAVADA que cobre o efeito do comando. Sem isso, zero envio.
     */
    public synchronized Gate gateBeforeAdjust(int type, NwdEqBaseline current, long nowMs) {
        captureIfAbsent(current, nowMs);
        if (baseline != null) ensurePersisted();
        return gateOf(type);
    }

    /**
     * Resultado do ENVIO de uma restauração. NÃO apaga nada: envio aceito não é efeito confirmado (a leitura de volta decide, em
     * {@link #onRestoreVerified}). Devolve o texto para a UI (aplicação parcial informa N de M e o motivo da primeira falha).
     */
    public synchronized String onRestore(int total, int applied, String firstFailure) {
        if (total > 0 && applied >= total) return "restaurar EQ (enviado; referência mantida até conferir a leitura)";
        return "restauração parcial: " + applied + " de " + total + " aplicados"
                + (firstFailure == null || firstFailure.isEmpty() ? "" : " (" + firstFailure + ")") + "; referência mantida";
    }

    /**
     * Leitura de volta da restauração. A referência só é descartada quando TODAS as chaves comparáveis coincidem
     * ({@code mismatches} vazio) e a leitura publicou algo; leitura vazia (readback ausente) ou divergente mantém a referência
     * (gravada) para repetir. Chamada com a mesma referência que foi restaurada: se outra foi capturada depois, não apaga.
     * @return true se descartou a referência.
     */
    public synchronized boolean onRestoreVerified(NwdEqBaseline restored, NwdEqBaseline published) {
        if (baseline == null || restored != baseline) return false;
        if (published == null || published.isEmpty() || !NwdEqBaseline.mismatches(restored, published).isEmpty()) return false;
        baseline = null;
        savedAtMs = 0;
        persisted = false;
        store.clear();
        return true;
    }

    /** Chaves do plano que a NWD ainda publica diferentes da referência (leitura de volta; vazio = coincide). */
    public synchronized List<String> mismatches(NwdEqBaseline published) {
        return baseline == null ? java.util.Collections.<String>emptyList() : NwdEqBaseline.mismatches(baseline, published);
    }
}
