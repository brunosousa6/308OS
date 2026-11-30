package br.os308.nwdsim.sim;

/**
 * Quadro de portas da NWD (formato CONFIRMADO no jadx, ver NwdDoorDecode do Shell): {@code 6E 03 01 <bits> FF}, com
 * bits = FL&lt;&lt;7 | FR&lt;&lt;6 | BL&lt;&lt;5 | BR&lt;&lt;4 | mala&lt;&lt;3 | capô&lt;&lt;2. Bit 1 = aberta.
 * Este codificador é a contraparte SINTÉTICA do decodificador do Shell; a conformidade é testada na JVM.
 */
public final class DoorFrame {
    private DoorFrame() {}

    public static byte[] encode(boolean fl, boolean fr, boolean bl, boolean br, boolean trunk, boolean hood) {
        int d = (fl ? 1 << 7 : 0) | (fr ? 1 << 6 : 0) | (bl ? 1 << 5 : 0) | (br ? 1 << 4 : 0) | (trunk ? 1 << 3 : 0)
                | (hood ? 1 << 2 : 0);
        return new byte[] {(byte) 0x6E, 0x03, 0x01, (byte) d, (byte) 0xFF};
    }

    public static byte[] encode(SimState s) {
        return encode(s.bool("door_fl"), s.bool("door_fr"), s.bool("door_bl"), s.bool("door_br"), s.bool("trunk"), s.bool("hood"));
    }

    /** Quadro INVÁLIDO de propósito (terminador errado): o Shell deve mostrar portas desconhecidas, nunca "fechadas". */
    public static byte[] encodeInvalid() {
        return new byte[] {(byte) 0x6E, 0x03, 0x01, 0x00, 0x00};
    }
}
