package br.os308.shell.projection;

/**
 * Retenção da autoconexão do Android Auto no processo do Shell durante a preparação para atualização (308 OS). Espelha, em Java
 * puro (o Shell não carrega Kotlin do motor), a retenção do :aa ({@code br.os308.aaengine.UpdateHold}). Expira sozinha para que uma
 * atualização cancelada sem o comando de retomada não bloqueie o AA até reiniciar o app. Tempo injetado: testável na JVM.
 */
public final class AaUpdateHold {
    public static final long TTL_MS = 10L * 60_000L;

    private static volatile long until;

    private AaUpdateHold() { }

    public static void hold(long nowMs) { until = nowMs + TTL_MS; }

    public static void release() { until = 0L; }

    public static boolean isHeld(long nowMs) { long u = until; return u != 0L && nowMs < u; }
}
