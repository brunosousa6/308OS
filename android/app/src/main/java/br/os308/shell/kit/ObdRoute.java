package br.os308.shell.kit;

/**
 * Por onde ler o motor: pelo ELM327 Bluetooth ou pelo leitor (TCP 35000, que se comporta como um ELM). A chave 2 da caixa liga a
 * linha K a UM dos dois, então quem manda é o que o leitor diz da linha. Troca só depois de 10 s firmes. Para IR ao leitor
 * espera 2 minutos desde a última troca; para VOLTAR ao Bluetooth não espera, para não ficar sem motor.
 */
public final class ObdRoute {
    public enum Via { BLUETOOTH, READER }

    static final long STEADY_MS = 10_000, REST_MS = 120_000;
    private Via via = Via.BLUETOOTH;
    private long wantSince = Long.MIN_VALUE, changedAt = Long.MIN_VALUE;

    public Via via() { return via; }

    /**
     * @param enabled a chave "Usar o leitor como OBD" está ligada
     * @param lineK estado da linha K dito pelo leitor ("ok", "sem resposta", "sem eco", "parada"); null = leitor fora do ar
     * @return true se a rota mudou agora: quem chama grava obd_transport/obd_tcp_* e recarrega o OBD
     */
    public boolean tick(boolean enabled, String lineK, long nowMs) {
        Via want = enabled && "ok".equals(lineK) ? Via.READER : Via.BLUETOOTH;
        if (want == via) { wantSince = Long.MIN_VALUE; return false; }
        if (wantSince == Long.MIN_VALUE) wantSince = nowMs;
        boolean steady = nowMs - wantSince >= STEADY_MS || !enabled;
        boolean rested = want == Via.BLUETOOTH || changedAt == Long.MIN_VALUE || nowMs - changedAt >= REST_MS;
        if (!steady || !rested) return false;
        via = want;
        changedAt = nowMs;
        wantSince = Long.MIN_VALUE;
        return true;
    }
}
