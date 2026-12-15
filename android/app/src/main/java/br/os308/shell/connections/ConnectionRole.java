package br.os308.shell.connections;

/** Papel de um dispositivo na tela Conexões. O mesmo celular pode ter dois papéis (PHONE e MEDIA), cada um com estado próprio. */
public enum ConnectionRole {
    /** Telefone HFP. */
    PHONE,
    /** Música Bluetooth A2DP/AVRCP. */
    MEDIA,
    /** Adaptador ELM327 por SPP (ou TCP). */
    OBD,
    /** Android Auto por USB. */
    AA
}
