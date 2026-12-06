package br.os308.shell.vehicle;

/**
 * Relógio MONOTÔNICO (ms) para validade de leitura. Só diferenças têm sentido (origem arbitrária). Injetável nos testes:
 * em JVM com returnDefaultValues o SystemClock.elapsedRealtime() devolveria 0 e esconderia erros de validade.
 * Padrão: System.nanoTime() (CLOCK_MONOTONIC no Android; não volta com ajuste de hora do rádio/GPS). Relógio de parede
 * (System.currentTimeMillis) só serve para exibir e registrar.
 */
public interface MonoClock {
    long nowMs();

    MonoClock SYSTEM = new MonoClock() {
        @Override public long nowMs() { return System.nanoTime() / 1_000_000L; }
    };

    /**
     * Tempo desde o boot INCLUINDO suspensão profunda (SystemClock.elapsedRealtime). Para validade de dado que não pode
     * "rejuvenescer" depois de a central dormir (o nanoTime não conta o sono). Se o SystemClock devolver 0 (JVM de teste com
     * returnDefaultValues) cai no nanoTime. Não misturar com prazos já armados em {@link #SYSTEM}.
     */
    MonoClock ELAPSED = new MonoClock() {
        @Override public long nowMs() {
            long t = android.os.SystemClock.elapsedRealtime();
            return t > 0 ? t : System.nanoTime() / 1_000_000L;
        }
    };
}
