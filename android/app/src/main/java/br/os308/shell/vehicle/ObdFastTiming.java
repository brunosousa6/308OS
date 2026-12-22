package br.os308.shell.vehicle;

import java.util.HashSet;
import java.util.Set;

/**
 * Espera curta do ELM (ATST19, ~100 ms) depois que a conexão já entregou dado. Ensaio de 22/12 no carro, 5 leituras de 010C por ajuste:
 * ATSTC8 410 a 627 ms; ATST19 197 a 227 ms; ATAT1 e ATAT2 sem ganho. Só muda o adaptador; o que vai ao carro é igual.
 * Se PIDs que já responderam começam a falhar, volta ao ATSTC8 e não tenta de novo nesta conexão. Puro (testável na JVM).
 */
final class ObdFastTiming {
    static final String FAST_CMD = "ATST19", NORMAL_CMD = "ATSTC8";
    /** {@link #MAX_MISSES} falhas de PIDs conhecidos dentro de {@link #WINDOW} leituras = curto demais para esta ECU. */
    static final int MAX_MISSES = 3, WINDOW = 100;

    private final Set<String> known = new HashSet<>();
    private boolean on, tripped;
    private int reads, misses;

    void newConnection() { known.clear(); on = tripped = false; reads = misses = 0; }

    /** O ELM foi reiniciado (ATZ + init): ele já voltou ao ATSTC8. */
    void adapterReset() { on = false; }

    boolean mayStart() { return !on && !tripped; }
    void started() { on = true; reads = misses = 0; }
    boolean on() { return on; }

    /** Resultado de uma leitura. true = voltar agora ao tempo normal. */
    boolean onResult(String cmd, boolean data) {
        if (data) known.add(cmd);
        if (!on) return false;
        if (++reads > WINDOW) { reads = 1; misses = 0; }
        if (data || !known.contains(cmd) || ++misses < MAX_MISSES) return false;
        on = false;
        tripped = true;
        return true;
    }
}
