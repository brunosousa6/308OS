package br.os308.shell.projection;

/**
 * Máquina de estados do modo de apresentação do AA (0.6.0), lógica pura (sem android.*): modo × sessão × Surface.
 * Separa a SESSÃO (USB/TLS/áudio/mídia/navegação, que vive no :aa) da INTERFACE (Surface/decoder): o modo só decide se a interface
 * existe e como é arranjada; nunca encerra a sessão.
 *
 * <p>O modo escolhido nas preferências é o INICIAL de cada sessão. Mudanças em tempo de execução (botões Dividir/Abrir/Minimizar)
 * valem até a sessão acabar: o replug/reconexão volta ao modo escolhido ({@link #onSessionEnded()}).
 */
public final class AaModeController {
    public static final String KEY_MODE = "aa_mode";
    public static final String KEY_SPLIT_INVERTED = "aa_split_inv";
    /** "release" (padrão: sem Surface, foco NATIVE após o setup) | "keep" (mantém o foco; o decoder descarta os quadros). */
    public static final String KEY_FOCUS = "aa_min_focus";
    /** "crop" (padrão: margens re-anunciadas, recorte 1:1) | "scale" (letterbox escalado, sem re-anúncio). */
    public static final String KEY_SPLIT_FIT = "aa_split_fit";
    /** Largura da projeção no modo dividido (65%); o restante é do computador de bordo. */
    public static final float SPLIT_RATIO = 0.65f;

    private static final AaModeController INSTANCE = new AaModeController();
    public static AaModeController get() { return INSTANCE; }

    private AaMode pref = AaMode.MINIMIZED;
    private AaMode mode = AaMode.MINIMIZED;
    private boolean inverted;
    private boolean keepFocus;
    private boolean scaleFit;

    /** Preferências lidas do armazenamento (chamar ao abrir o Shell e ao iniciar sessão). Não muda o modo de uma sessão em curso. */
    public synchronized void configure(String modeId, boolean inverted, String focusId, String fitId) {
        this.pref = AaMode.fromId(modeId);
        this.inverted = inverted;
        this.keepFocus = "keep".equals(focusId);
        this.scaleFit = "scale".equals(fitId);
    }

    public synchronized AaMode mode() { return mode; }
    public synchronized AaMode pref() { return pref; }
    public synchronized boolean inverted() { return inverted; }
    public synchronized boolean scaleFit() { return scaleFit; }
    public synchronized void setInverted(boolean v) { inverted = v; }

    /** Autoconexão (USB/abrir o Shell): a sessão nasce no modo escolhido. */
    public synchronized void onAutoSessionStart() { mode = pref; }

    /**
     * Conectar manual na tela Auto: o usuário pediu a projeção; com a preferência em minimizado ela abre em tela cheia (o
     * comportamento de sempre desse botão). Dividido/tela cheia escolhidos valem como estão.
     */
    public synchronized void onManualSessionStart() { mode = pref == AaMode.MINIMIZED ? AaMode.FULL : pref; }

    /** Sessão acabou (queda, replug, desconectar): a próxima volta ao modo escolhido. */
    public synchronized void onSessionEnded() { mode = pref; }

    public synchronized void setMode(AaMode m) { mode = m == null ? AaMode.MINIMIZED : m; }

    /** Estratégia a enviar ao :aa (EngineState.SURFACELESS_*): sem Surface só no minimizado; nos demais o handshake legado. */
    public synchronized int engineStrategy() {
        if (mode != AaMode.MINIMIZED) return 0;                 // SURFACELESS_OFF
        return keepFocus ? 2 : 1;                               // KEEP_FOCUS : RELEASE_FOCUS
    }

    /** A SurfaceView pode existir? Só com a sessão pedindo (wantsSurface), fora de ré/chamada e fora do minimizado. */
    public synchronized boolean surfaceAllowed(boolean sessionWantsSurface, boolean suspended) {
        return sessionWantsSurface && !suspended && mode != AaMode.MINIMIZED;
    }

    /**
     * O pedido do motor/telefone pode trazer a tela do AA à frente? Nunca no minimizado; nos outros modos vale a regra de sempre
     * (só a partir da Home).
     */
    public synchronized boolean mayRaise(String currentKey) {
        return mode != AaMode.MINIMIZED && AaAutoConnect.shouldRaise(currentKey);
    }

    /** Política de decodificação: decodifica só com Surface visível. Sem ela o motor descarta os quadros (sem MediaCodec). */
    public static boolean shouldDecode(boolean surfaceVisible) { return surfaceVisible; }

    /** Larguras do modo dividido em px: {projeção, computador de bordo}. */
    public static int[] splitWidths(int total) {
        int aa = Math.round(total * SPLIT_RATIO);
        return new int[] {aa, Math.max(total - aa, 0)};
    }
}
