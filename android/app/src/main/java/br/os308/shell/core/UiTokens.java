package br.os308.shell.core;

/** Constantes de layout (dp/sp) do shell; refletem os valores já usados em {@link Ui}. */
public final class UiTokens {
    private UiTokens() {}

    public static final int SPACE_XS = 4, SPACE_SM = 8, SPACE_MD = 12, SPACE_LG = 16, SPACE_XL = 24;
    public static final int TOUCH_MIN = 48, TOUCH_PRIMARY = 56, BUTTON = 64;
    public static final int FONT_NOTE = 14, FONT_SECONDARY = 14, FONT_BODY = 17, FONT_CARD_TITLE = 20, FONT_TITLE = 22, FONT_METRIC = 34, FONT_CLOCK = 28, FONT_HERO = 56;

    /** C32 (F18): mínimos onde se lê e se toca dirigindo (Início, Painel, Mapa, coluna do Android Auto):
     *  nota (rótulo, unidade, origem, legenda) >= 14 sp; texto lido >= 17 sp; botão >= 56 dp. */
    public static final int DRIVE_FONT_NOTE = 14, DRIVE_FONT_TEXT = 17, DRIVE_TOUCH = 56;
}
