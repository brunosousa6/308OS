package br.os308.shell.vehicle.command;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import br.os308.shell.vehicle.NwdTxGuard;

/**
 * Transporte das 3 consultas Raise por Binder transação 5 do CanService da NWD (ADR-018 emenda; R03). É a ÚNICA classe do app
 * autorizada a emitir a transação 5; NwdTxGuard continua recusando 5 e esta classe NÃO o consulta (guarda própria:
 * {@link NwdQueryGuard}).
 *
 * <ul>
 *   <li>NÃO abre UART nem segunda conexão: usa o Binder que {@link BinderSource} entrega (a ligação ao CanService é feita fora,
 *       sem BIND_AUTO_CREATE; esta classe não liga nem inicia serviço).</li>
 *   <li>Nasce DESARMADA ({@code arm(false)}): enquanto o executor não abrir o modo real, {@code send} recusa sem tocar o Binder.</li>
 *   <li>Serialização: token da interface + {@code writeByteArray(5 bytes)} + {@code readException}. CONFIRMADO no código
 *       descompilado (stub faz createByteArray); NÃO testado em Parcel real (a JVM do projeto devolve Parcel nulo): validar em AVD.</li>
 *   <li>Retorno normal do Binder NÃO é sucesso: só prova que a chamada voltou. A prova de efeito é o RX válido no log.</li>
 *   <li>Morte do serviço: DeathRecipient marca o canal morto; o executor aborta a operação pendente.</li>
 * </ul>
 */
public final class NwdTripQueryTransport extends CommandTransport {
    /** Fornece o Binder ATUAL do CanService da NWD (null = sem conexão). Não é um canal de bytes. */
    public interface BinderSource {
        IBinder binder();
    }

    /** Fronteira testável na JVM: recebe os 5 bytes do payload do Binder; a implementação real é {@link ParcelPort}. */
    abstract static class Tx5Port {
        abstract void write(byte[] five) throws RemoteException;

        abstract boolean alive();
    }

    private final Tx5Port port;
    private volatile boolean armed;

    public NwdTripQueryTransport(BinderSource source) { this(new ParcelPort(source)); }

    NwdTripQueryTransport(Tx5Port port) { this.port = port; }

    @Override Kind kind() { return Kind.NWD_BINDER_TX5; }

    @Override void arm(boolean on) { armed = on; }

    @Override boolean connected() { return port.alive(); }

    @Override SendResult send(RaiseTripQuery q) {
        if (!armed) return new SendResult(false, "transporte desarmado (modo real fechado)");
        try {
            byte[] five = RaiseTripQueryFrames.binderPayload(q);
            NwdQueryGuard.Verdict v = NwdQueryGuard.check(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, five);
            if (!v.allowed) return new SendResult(false, "guarda recusou: " + v.reason);
            if (!port.alive()) return new SendResult(false, "serviço NWD sem Binder vivo");
            port.write(five);
            return new SendResult(true, "Binder retornou (não prova escrita)");
        } catch (RemoteException e) {
            return new SendResult(false, "RemoteException: " + e.getMessage());
        } catch (RuntimeException e) {
            return new SendResult(false, "falha: " + e);
        }
    }

    /** Implementação real. O único .transact do app que escreve; tx 5 e payload sempre conferidos pela guarda imediatamente antes. */
    private static final class ParcelPort extends Tx5Port {
        private final BinderSource source;
        private IBinder linked;
        private volatile boolean dead;
        private final IBinder.DeathRecipient recipient = new IBinder.DeathRecipient() {
            @Override public void binderDied() { dead = true; }
        };

        ParcelPort(BinderSource source) { this.source = source; }

        @Override synchronized boolean alive() {
            IBinder b = source == null ? null : source.binder();
            if (b == null) return false;
            if (b != linked) {
                if (linked != null) {
                    try { linked.unlinkToDeath(recipient, 0); } catch (RuntimeException ignored) { /* já desfeito */ }
                }
                dead = false;
                try {
                    b.linkToDeath(recipient, 0);
                    linked = b;
                } catch (RemoteException e) {
                    linked = null;
                    return false;
                }
            }
            return !dead && b.isBinderAlive();
        }

        @Override void write(byte[] five) throws RemoteException {
            NwdQueryGuard.Verdict v = NwdQueryGuard.check(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, five);
            if (!v.allowed) throw new SecurityException("NwdQueryGuard: " + v.reason);
            IBinder b = source == null ? null : source.binder();
            if (b == null) throw new RemoteException("sem Binder");
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(NwdTxGuard.DESCRIPTOR);
                data.writeByteArray(five);
                b.transact(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, data, reply, 0);
                reply.readException();
            } finally {
                reply.recycle();
                data.recycle();
            }
        }
    }
}
