package br.os308.shell.media;

/**
 * Recuo exponencial da reconexão automática do Bluetooth (puro, onda 4a): 5 s, 10 s, 20 s ... teto de 5 min; depois de
 * {@link #maxFailures} tentativas ENVIADAS sem conectar, desiste até {@link #reset()} (início do Shell, toque manual do
 * usuário ou aparelho novo). Recusa da guarda (em chamada, ré, MCU desligado, rápido demais) não conta como falha:
 * só adia ({@link #deferred()}), sem avançar o recuo.
 */
public final class ReconnectBackoff {
    public static final long BASE_MS = 5000, CAP_MS = 5 * 60 * 1000;
    public static final int DEFAULT_MAX_FAILURES = 8;

    private final int maxFailures;
    private int failures;

    public ReconnectBackoff() { this(DEFAULT_MAX_FAILURES); }

    public ReconnectBackoff(int maxFailures) { this.maxFailures = Math.max(1, maxFailures); }

    public int failures() { return failures; }

    public boolean exhausted() { return failures >= maxFailures; }

    /** Espera antes da próxima tentativa, dado o número de falhas já contadas. */
    public long delayMs() {
        long d = BASE_MS;
        for (int i = 0; i < failures && d < CAP_MS; i++) d *= 2;
        return Math.min(d, CAP_MS);
    }

    /** Uma tentativa enviada não conectou. Devolve a espera até a próxima, ou -1 se esgotou. */
    public long failed() {
        if (failures < Integer.MAX_VALUE) failures++;
        return exhausted() ? -1 : delayMs();
    }

    /** Recusada pela guarda: não conta; repete com a espera atual (nunca menor que a base). */
    public long deferred() { return exhausted() ? -1 : Math.max(BASE_MS, delayMs()); }

    public void reset() { failures = 0; }
}
