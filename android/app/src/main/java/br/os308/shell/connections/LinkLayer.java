package br.os308.shell.connections;

/**
 * Camada observada de uma conexão. "Pareado", "ACL conectado", "SPP ligado", "socket local aberto" e "PID respondendo" são
 * camadas diferentes e nunca se confundem (05_TELA_CONEXOES.md).
 */
public enum LinkLayer {
    ACL,
    HFP,
    A2DP,
    /** Enlace RFCOMM do SPP. */
    SPP_RFCOMM,
    /** Instância SPP da GOC ({@code spp_num}). */
    SPP_INSTANCE,
    /** Socket local entre o app e o nwdbt/GOC. */
    LOCAL_SOCKET,
    /** PIDs OBD respondendo. */
    OBD_DATA,
    USB_PROJECTION
}
