package br.os308.shell.projection;

/**
 * Regra de autoconexão do motor embutido (lógica pura, sem android.*). Conecta sozinho ao abrir o Shell e ao plugar um
 * telefone USB, só com o embutido selecionado e a preferência ligada. Um "Desconectar" manual vale até novo plug USB
 * (NONE -> presente) ou novo toque em Conectar.
 */
public final class AaAutoConnect {
    public static final String KEY = "aa_autoconnect";
    private static final AaAutoConnect INSTANCE = new AaAutoConnect();

    private boolean manualOff;
    private UsbPhone.Mode last = UsbPhone.Mode.NONE;

    public static AaAutoConnect get() { return INSTANCE; }

    /**
     * @param usbEvent true no plug USB: aí também repete o pedido em CONNECTING (o motor pode estar esperando o telefone).
     */
    public static boolean shouldConnect(boolean embeddedSelected, boolean prefOn, boolean manualOff,
                                        ProjectionBackend.State s, boolean usbEvent) {
        if (!embeddedSelected || !prefOn || manualOff) return false;
        switch (s) {
            case IDLE: case DISCONNECTED: case FAILED: return true;
            case CONNECTING: return usbEvent;
            default: return false;   // UNAVAILABLE, CONNECTED
        }
    }

    /**
     * A autoconexão que vai disparar abre uma sessão NOVA (e só então o modo volta ao escolhido)? Em CONNECTING (ex.: o USB
     * reenumera em AOA) a sessão já está em curso: o modo/estratégia dela, inclusive o de uma conexão manual em tela cheia, não mudam.
     */
    public static boolean startsNewSession(ProjectionBackend.State s) {
        return s == ProjectionBackend.State.IDLE || s == ProjectionBackend.State.DISCONNECTED || s == ProjectionBackend.State.FAILED;
    }

    /** O pedido do motor pode trazer a tela Auto à frente? Só se o usuário está na Home (ou já na Auto). */
    public static boolean shouldRaise(String currentKey) { return "home".equals(currentKey) || "auto".equals(currentKey); }

    public synchronized boolean manualOff() { return manualOff; }
    public synchronized void onManualDisconnect() { manualOff = true; }
    public synchronized void onManualConnect() { manualOff = false; }

    /** Registra o modo USB; true se foi um plug (NONE -> presente), o que também limpa o "desconectado manualmente". */
    public synchronized boolean onUsb(UsbPhone.Mode m) {
        boolean attached = last == UsbPhone.Mode.NONE && m != UsbPhone.Mode.NONE;
        last = m;
        if (attached) manualOff = false;
        return attached;
    }
}
