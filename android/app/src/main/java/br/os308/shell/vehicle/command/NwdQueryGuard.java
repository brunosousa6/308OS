package br.os308.shell.vehicle.command;

/**
 * Guarda própria das consultas Raise (padrão = recusar). Aceita UMA transação (tx 5) e somente com o payload EXATO de uma das
 * 3 consultas ({@link RaiseTripQueryFrames}). Complementar e independente de NwdTxGuard, que NÃO é alterado e continua
 * recusando a transação 5. Classe pura, só do pacote.
 */
final class NwdQueryGuard {
    private NwdQueryGuard() {}

    /** Transação do ICanRemote4OuterFeature (escrita com soma de verificação). Só esta guarda a conhece. */
    static final int TX_WRITE_CHECKSUM_DATA = 5;

    enum Reason {
        OK, TABLE_INVALID, NOT_TX5, NULL_PAYLOAD, ALL_ZEROS, CONCATENATED, LENGTH, BAD_PREFIX, FORBIDDEN_TYPE, UNKNOWN_QUERY,
        LAST_BYTE_NOT_RESERVED, MISMATCH
    }

    static final class Verdict {
        final boolean allowed;
        final Reason reason;
        final RaiseTripQuery query;

        Verdict(Reason reason, RaiseTripQuery query) {
            this.allowed = reason == Reason.OK;
            this.reason = reason;
            this.query = query;
        }
    }

    private static Verdict no(Reason r) { return new Verdict(r, null); }

    static Verdict check(int code, byte[] p) {
        if (!RaiseTripQueryFrames.TABLE_OK) return no(Reason.TABLE_INVALID);
        if (code != TX_WRITE_CHECKSUM_DATA) return no(Reason.NOT_TX5);
        if (p == null) return no(Reason.NULL_PAYLOAD);
        boolean zeros = p.length > 0;
        for (byte x : p) if (x != 0) { zeros = false; break; }
        if (zeros) return no(Reason.ALL_ZEROS);
        if (p.length > RaiseTripQueryFrames.SIZE && p.length % RaiseTripQueryFrames.SIZE == 0 && (p[0] & 0xFF) == RaiseTripQueryFrames.FD) {
            return no(Reason.CONCATENATED);
        }
        if (p.length != RaiseTripQueryFrames.SIZE) return no(Reason.LENGTH);
        if ((p[0] & 0xFF) != RaiseTripQueryFrames.FD || (p[1] & 0xFF) != RaiseTripQueryFrames.LEN
                || (p[2] & 0xFF) != RaiseTripQueryFrames.KIND) {
            return no(Reason.BAD_PREFIX);           // inclui 0x8E e qualquer outro tipo/tamanho de quadro
        }
        int t = p[3] & 0xFF;
        if (t == 0x38 || t == 0x7D) return no(Reason.FORBIDDEN_TYPE);   // 0x38 = portas; 0x7D = fim de resposta, nunca pedido
        RaiseTripQuery found = null;
        for (RaiseTripQuery q : RaiseTripQuery.trio()) if (q.type() == t) found = q;
        if (found == null) return no(Reason.UNKNOWN_QUERY);
        if ((p[4] & 0xFF) != RaiseTripQueryFrames.RESERVED) return no(Reason.LAST_BYTE_NOT_RESERVED);
        if (!java.util.Arrays.equals(p, RaiseTripQueryFrames.binderPayload(found))) return no(Reason.MISMATCH);
        return new Verdict(Reason.OK, found);
    }
}
