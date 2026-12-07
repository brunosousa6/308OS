package br.os308.shell.widget;

import br.os308.shell.projection.AaMode;

/**
 * Decisão pura (AA-01) de "mudar o modo do Android Auto AGORA": o pedido é bloqueado (com motivo visível) em ré ou com o motor
 * suspenso (chamada). Minimizar nunca é bloqueado (só recua a interface; a sessão continua). A PREFERÊNCIA da próxima conexão
 * ({@code AaModeController.pref()}) é outra coisa: não passa por aqui e nunca altera o modo atual.
 */
public final class AaModeGate {
    private AaModeGate() { }

    /** Resultado: {@code reason == null} = permitido. */
    public static final class Decision {
        public final boolean allowed;
        public final String reason;
        Decision(boolean allowed, String reason) { this.allowed = allowed; this.reason = reason; }
    }

    public static Decision check(AaMode requested, boolean reverse, boolean suspended) {
        if (requested == null || requested == AaMode.MINIMIZED) return new Decision(true, null);
        if (reverse) return new Decision(false, "Bloqueado: ré engatada (a câmera tem prioridade). Modo atual mantido.");
        if (suspended) return new Decision(false, "Bloqueado: projeção suspensa (chamada em curso). Modo atual mantido.");
        return new Decision(true, null);
    }

    /** O motivo mostrado ainda vale? Some quando a ré/suspensão acaba (o pedido NÃO é reaplicado sozinho). */
    public static boolean stillBlocked(boolean reverse, boolean suspended) { return reverse || suspended; }

    /** "Modo agora: dividido · próxima conexão: minimizado". */
    public static String modeLine(AaMode now, AaMode pref) {
        return "Modo agora: " + now.label() + " · próxima conexão: " + pref.label();
    }
}
