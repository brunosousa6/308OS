package br.os308.shell.vehicle;

/**
 * Fornecedor do Settings.System {@code mcu_state} (0 = central em espera, 1 = ativa; confirmado no logcat de 2026-12-05)
 * e do uptime do aparelho. Chamado só em thread de fundo (laço do OBD), nunca na main.
 */
public interface McuStateSource {
    /** null = ausente/ilegível (desconhecido). */
    Integer mcuState();

    /** ms desde o boot (SystemClock.elapsedRealtime em produção). */
    long uptimeMs();
}
