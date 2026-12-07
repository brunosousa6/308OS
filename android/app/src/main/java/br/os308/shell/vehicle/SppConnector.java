package br.os308.shell.vehicle;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Abertura de um enlace SPP sobre um socket cru, com prazo e single-flight ({@link TimedConnect}). Sem Android: o socket
 * do sistema e os falsos dos testes implementam {@link RawSocket}.
 */
public final class SppConnector {
    private SppConnector() { }

    /** Socket RFCOMM (ou falso). close() pode ser chamado de qualquer thread e deve ser idempotente. */
    public interface RawSocket {
        void connect() throws IOException;

        InputStream in() throws IOException;

        OutputStream out() throws IOException;

        void close();
    }

    /**
     * connect() do socket com prazo; devolve o enlace. Falha: o socket é fechado e a IOException sobe tipada
     * ({@link TimedConnect.Failure} quando o prazo esgotou ou havia operação pendente). {@code warn}: aviso do preflight
     * anexado à mensagem (vazio = nada).
     */
    private static Closeable sockCloser(final RawSocket s) {
        return new Closeable() { @Override public void close() { s.close(); } };
    }

    public static BluetoothTransport.Link connect(final RawSocket s, TimedConnect flight, long timeoutMs, String warn)
            throws IOException {
        try {
            flight.call(new TimedConnect.Action() {
                @Override public void run() throws IOException { s.connect(); }
            }, new Closeable() {
                @Override public void close() { s.close(); }
            }, timeoutMs, "conectar");
        } catch (TimedConnect.Failure ex) {
            // prazo esgotado: o TimedConnect já fechou o socket; recusa por operação pendente ou aborto por chamada: nada foi
            // iniciado em s (close idempotente), fecha o novo para não segurar a vaga SPP
            // (o close vai para o fechador da instância: a thread de coleta não fica presa num close() bloqueante)
            if (ex.cause == ObdCause.PENDING_BLOCKED) flight.closeDetached(sockCloser(s), 0);
            else if (ex.cause == ObdCause.CANCELLED) flight.closeDetached(sockCloser(s), 0);   // idempotente com a liberação da Flight
            if (warn == null || warn.isEmpty()) throw ex;
            throw new TimedConnect.Failure(ex.getMessage() + " [" + warn + "]", ex.cause, ex.blocked);
        } catch (IOException ex) {
            flight.closeDetached(sockCloser(s), TimedConnect.CLOSE_WAIT_MS);
            if (warn == null || warn.isEmpty()) throw ex;
            throw new IOException(ex + " [" + warn + "]", ex);
        }
        return new BluetoothTransport.Link() {
            @Override public InputStream in() throws IOException { return s.in(); }
            @Override public OutputStream out() throws IOException { return s.out(); }
            @Override public void close() { s.close(); }
        };
    }
}
