package br.os308.shell.vehicle.command;

/**
 * Backend de transmissão de um comando do catálogo. Conjunto FECHADO: os métodos são do pacote, então ninguém fora daqui implementa
 * outro transporte nem chama {@code send}. Só recebe o enum de consulta, nunca bytes do chamador.
 */
public abstract class CommandTransport {
    public enum Kind { SIMULATOR, NWD_BINDER_TX5 }

    /** Resultado de UMA tentativa de envio. {@code binderReturned} = a chamada retornou sem exceção; NÃO prova escrita nem entrega. */
    public static final class SendResult {
        public final boolean binderReturned;
        public final String detail;

        SendResult(boolean binderReturned, String detail) {
            this.binderReturned = binderReturned;
            this.detail = detail;
        }
    }

    CommandTransport() {}

    abstract Kind kind();

    /** O canal está vivo agora (morte do serviço = false). */
    abstract boolean connected();

    /** Nunca lança. */
    abstract SendResult send(RaiseTripQuery q);

    /** Só o executor arma, e só com o modo real aberto. Transportes reais nascem desarmados. */
    abstract void arm(boolean on);
}
