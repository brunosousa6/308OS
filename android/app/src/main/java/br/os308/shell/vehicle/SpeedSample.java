package br.os308.shell.vehicle;

/**
 * Contrato C1 da velocidade entregue ao scheduler OBD (A2): imutável, sem classes internas da NWD.
 * {@code state}: VALID = observada com evidência recente; RETAINED = valor guardado sem prova atual (vencido, ou 1ª entrega
 * após rebind ainda não confirmada); ABSENT = sem valor. Só VALID pode dispensar o fallback OBD ou integrar distância.
 * {@code ageMs} = idade da última OBSERVAÇÃO (não da última recepção) no relógio do produtor; {@code generation} sobe a cada
 * reinício do vínculo/sessão (amostra de geração antiga não vale). {@code simulated}: nunca tratar simulado como real.
 */
public final class SpeedSample {
    public enum State { VALID, RETAINED, ABSENT }

    public final Float value;
    public final boolean simulated;
    public final String origin;
    public final long ageMs;
    public final State state;
    public final int generation;
    /** Instante (base do relógio do produtor, ELAPSED) em que a amostra foi montada. */
    public final long atMs;

    public SpeedSample(Float value, boolean simulated, String origin, long ageMs, State state, int generation, long atMs) {
        this.value = value;
        this.simulated = simulated;
        this.origin = origin;
        this.ageMs = ageMs;
        this.state = state;
        this.generation = generation;
        this.atMs = atMs;
    }

    public boolean valid() { return state == State.VALID && value != null && !simulated; }
}
