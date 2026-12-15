package br.os308.shell.screens;

import br.os308.shell.connections.ConnectionRole;
import br.os308.shell.connections.ConnectionsViewModel;
import br.os308.shell.connections.ConnectionsViewModel.Card;

/**
 * Medidas (dp) da coluna central da tela Conexões e a estimativa de altura que o teste de encaixe usa. A tela usa as mesmas
 * constantes, então o teste de JVM acompanha o layout. Estimativa de modelo (não substitui a captura no AVD/central).
 */
final class ConnectionsMetrics {
    /** Alvo de toque mínimo (UiTokens.TOUCH_MIN). */
    static final int BUTTON_DP = 48;
    /** Altura útil do miolo entre o cabeçalho de 60 dp do shell e o dock a 1024x600 (CockpitV3Layout: ~458 dp). */
    static final int AVAILABLE_DP = 458;
    static final int CARD_PAD_V_DP = 4;
    static final int CARD_GAP_DP = 5;
    /** Linha título + chip de estado (chip 13 sp com 4 dp de padding em cima e embaixo). */
    static final int HEAD_DP = 26;
    /** Uma linha de texto secundário (14 sp). */
    static final int LINE_DP = 17;
    /** Padding vertical do cartão central (6+6) + título "CONEXÕES ATIVAS" com folga. */
    static final int CENTER_CHROME_DP = 12 + 18;
    /** Caracteres por linha de 14 sp na largura útil de um cartão (~386 dp), com folga. */
    static final int CHARS_PER_LINE = 48;
    static final int OBD_MAX_LINES = 2, OTHER_MAX_LINES = 1;

    private ConnectionsMetrics() { }

    static boolean singleButton(ConnectionRole r) { return r == ConnectionRole.MEDIA || r == ConnectionRole.AA; }

    static int lines(String s, int maxLines) {
        if (s == null || s.isEmpty()) return 0;
        return Math.min(maxLines, (s.length() + CHARS_PER_LINE - 1) / CHARS_PER_LINE);
    }

    /** Altura estimada de um cartão; {@code fontScale} escala só o que é texto (alvos de 48 dp não mudam). */
    static int cardHeight(Card c, float fontScale) {
        int sec = Math.round(lines(c.secondary, c.role == ConnectionRole.OBD ? OBD_MAX_LINES : OTHER_MAX_LINES) * LINE_DP * fontScale);
        int head = Math.round(HEAD_DP * fontScale);
        int text = 2 * CARD_PAD_V_DP + head + (sec > 0 ? sec + 2 : 0);
        if (singleButton(c.role)) return Math.max(text, 2 * CARD_PAD_V_DP + BUTTON_DP);
        return text + 3 + BUTTON_DP;
    }

    static int centerHeight(ConnectionsViewModel vm, float fontScale) {
        int h = CENTER_CHROME_DP;
        for (ConnectionRole r : ConnectionRole.values()) h += cardHeight(vm.card(r), fontScale);
        return h + 3 * CARD_GAP_DP;
    }
}
