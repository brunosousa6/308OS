package br.os308.shell.media;

/**
 * Qual botão de "Fontes" destacar (puro, sem android.*): chamada ou nada tocando = nenhum; rádio (mcu_current_source==4) =
 * pacote do rádio NWD; Bluetooth (A2DP tocando) = pacote do BT music NWD; sessão de mídia ativa = botão cujo pacote é o da
 * sessão. Devolve o índice em {@code buttonPackages} ou -1.
 */
public final class MediaSourceSelect {
    private MediaSourceSelect() {}

    public static int choose(NwdMediaDecode.Pick pick, String nwdPackage, String sessionPackage, String[] buttonPackages) {
        if (pick == null || buttonPackages == null) return -1;
        String want;
        switch (pick) {
            case RADIO:
            case BLUETOOTH:
                want = nwdPackage;
                break;
            case SESSION:
                want = sessionPackage;
                break;
            default:
                return -1;   // CALL, NONE
        }
        if (want == null) return -1;
        for (int i = 0; i < buttonPackages.length; i++) if (want.equals(buttonPackages[i])) return i;
        return -1;
    }
}
