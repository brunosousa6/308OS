package br.os308.shell.vehicle;

import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/**
 * Decodificador PURO do quadro de portas do CanService da NWD (DoorInfo), SOMENTE LEITURA (ADR-007).
 *
 * Formato (CONFIRMADO no jadx de com.nwd.can.setting, não validado em hardware): 5 bytes montados por
 * RemoteProtocal.generateNullProtocal(1, 3) (RemoteProtocal.java:46-53) e preenchidos em RemoteProtocalPack.java:459-463:
 * {@code [0]=0x6E, [1]=0x03 (tipo porta), [2]=0x01 (tamanho), [3]=dados, [4]=0xFF}; dados =
 * FL<<7 | FR<<6 | BL<<5 | BR<<4 | porta-malas<<3 | capô<<2 (bits 1..0 não usados). Bit 1 = aberta, 0 = fechada.
 *
 * Regras de honestidade: só um quadro com prefixo/tamanho/terminador EXATOS é decodificado; null, tamanho errado, outro
 * prefixo ou terminador => TODAS as aberturas UNKNOWN. Não há estado aqui (sem "fechado" por omissão).
 * Mapeamento FL=motorista, FR=passageiro, BL/BR=traseiras esquerda/direita: Peugeot 308 brasileiro é LHD. A origem pode
 * inverter esquerda/direita ou zerar as traseiras por configuração do carro (AbsSender.java:118-128; não coletada):
 * BL/BR/porta-malas ficam PROVÁVEL, NÃO VERIFICADO; FL/FR vistos em log (confirmado).
 */
public final class NwdDoorDecode {
    private NwdDoorDecode() {}

    public static final int FRAME_LEN = 5;
    public static final int B0 = 0x6E, B1 = 0x03, B2 = 0x01, TRAILER = 0xFF;

    /**
     * O capô NÃO é lido: a caixa Peugeot provável (HiWorld) não preenche mFrontCover
     * (NWD_REVERSE_ENGINEERING.md §12.3; ADR-007). Mesmo com o bit 2 ligado o capô fica UNKNOWN. Só mudar para true
     * depois de confirmar o analisador ativo em hardware.
     */
    public static final boolean HOOD_PROVIDED = false;

    /** Máscaras dos bits do byte de dados. */
    public static final int BIT_FL = 1 << 7, BIT_FR = 1 << 6, BIT_BL = 1 << 5, BIT_BR = 1 << 4, BIT_TRUNK = 1 << 3,
            BIT_HOOD = 1 << 2;

    /** O quadro tem a forma exata de um quadro de portas? (não olha os bits de dados) */
    public static boolean isDoorFrame(byte[] f) {
        return f != null && f.length == FRAME_LEN && (f[0] & 0xFF) == B0 && (f[1] & 0xFF) == B1 && (f[2] & 0xFF) == B2
                && (f[4] & 0xFF) == TRAILER;
    }

    /**
     * Decodifica para um vetor indexado por {@link Opening#ordinal()} (FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT,
     * TRUNK, HOOD). Quadro inválido => todos UNKNOWN. Sempre devolve um vetor novo de tamanho {@link VehicleBodyState#N_OPEN}.
     */
    public static Status[] decode(byte[] f) {
        Status[] out = new Status[VehicleBodyState.N_OPEN];
        java.util.Arrays.fill(out, Status.UNKNOWN);
        if (!isDoorFrame(f)) return out;
        int d = f[3] & 0xFF;                                   // sem extensão de sinal: FL é o bit 7
        out[Opening.FRONT_LEFT.ordinal()] = bit(d, BIT_FL);
        out[Opening.FRONT_RIGHT.ordinal()] = bit(d, BIT_FR);
        out[Opening.REAR_LEFT.ordinal()] = bit(d, BIT_BL);
        out[Opening.REAR_RIGHT.ordinal()] = bit(d, BIT_BR);
        out[Opening.TRUNK.ordinal()] = bit(d, BIT_TRUNK);
        if (HOOD_PROVIDED) out[Opening.HOOD.ordinal()] = bit(d, BIT_HOOD);
        return out;
    }

    private static Status bit(int d, int mask) { return (d & mask) != 0 ? Status.OPEN : Status.CLOSED; }

    /** Texto curto para o Diagnóstico: "FL=A FR=F ..." (A aberta, F fechada, ? desconhecida). */
    public static String describe(Status[] s) {
        String[] n = {"FL", "FR", "BL", "BR", "mala", "capô"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length && i < s.length; i++) {
            if (i > 0) b.append(' ');
            b.append(n[i]).append('=').append(s[i] == Status.OPEN ? 'A' : s[i] == Status.CLOSED ? 'F' : '?');
        }
        return b.toString();
    }
}
