package br.os308.shell.vehicle;

import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Arrays;

/**
 * Transporte ELM327 Wi-Fi (TCP). NÃO VERIFICADO em hardware (padrão típico 192.168.0.10:35000).
 * NUNCA na UI thread: open/E-S lançam {@link ObdException.Transport} se chamados nela. Nada conecta na construção.
 * Atenção: abrir sockets exige a permissão INTERNET, ainda ausente do manifest (decisão do arquiteto).
 */
public final class TcpTransport extends ElmTransport {
    public static final String DEFAULT_HOST = "192.168.0.10";
    public static final int DEFAULT_PORT = 35000;

    private final String host;
    private final int port;
    private final int connectTimeoutMs;
    private volatile Socket sock, opening;

    public TcpTransport(String host, int port, int connectTimeoutMs) {
        this.host = host;
        this.port = port;
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public TcpTransport(String host, int port) { this(host, port, 5000); }

    @Override public boolean isSimulated() { return false; }
    @Override public String kind() { return "tcp"; }
    /** Sem o endereço: este texto vai para o log e para a tela. */
    @Override public String describe() { return "tcp:" + port; }
    public boolean isConnected() { return sock != null; }

    private static void assertBackground() {
        Looper main = Looper.getMainLooper();
        if (main != null && Looper.myLooper() == main)
            throw new ObdException.Transport("TcpTransport nao pode ser usado na UI thread");
    }

    @Override public void open() {
        assertBackground();
        if (sock != null) return;
        Socket s = opening = new Socket();   // visível ao close(): sem isto o socket conectado depois ficava aberto
        try {
            s.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            sock = s;
            if (s.isClosed()) { sock = null; throw new IOException("fechado durante a conexao"); }
        } catch (IOException | RuntimeException ex) { // RuntimeException cobre SecurityException (sem INTERNET)
            try { s.close(); } catch (IOException ignored) { /* nada */ }
            // a mensagem de ex traz o IP: fica a causa classificada, sem o texto e sem a exceção original
            ObdCause why = new ObdException.Transport("nao foi possivel conectar: " + ex, ex).obdCause();
            throw new ObdException.Transport("nao foi possivel conectar pelo TCP na porta " + port + " (" + ex.getClass().getSimpleName() + ")", why);
        }
    }

    @Override public void close() {
        Socket o = opening, s = sock;   // nesta ordem: quem sai de "opening" já está em "sock"
        opening = null;
        sock = null;
        if (o != null && o != s) try { o.close(); } catch (IOException ignored) { /* nada */ }
        if (s != null) try { s.close(); } catch (IOException ignored) { /* nada */ }
    }

    private Socket need() {
        Socket s = sock;
        if (s == null) throw new ObdException.Transport("transporte TCP fechado");
        return s;
    }

    @Override protected void writeRaw(byte[] data) {
        assertBackground();
        Socket s = need();
        try {
            s.getOutputStream().write(data);
            s.getOutputStream().flush();
        } catch (IOException ex) {
            throw new ObdException.Transport("falha de escrita: " + ex, ex);
        }
    }

    @Override protected byte[] readRaw(long timeoutMs) {
        assertBackground();
        Socket s = need();
        try {
            s.setSoTimeout((int) Math.max(timeoutMs, 1L));
            byte[] buf = new byte[512];
            int n = s.getInputStream().read(buf);
            if (n < 0) throw new ObdException.Transport("conexao encerrada pelo adaptador");
            return Arrays.copyOf(buf, n);
        } catch (SocketTimeoutException ex) {
            return new byte[0];
        } catch (IOException ex) {
            throw new ObdException.Transport("falha de leitura: " + ex, ex);
        }
    }

    @Override protected void drain() {
        Socket s = sock;
        if (s == null) return;
        try {
            InputStream in = s.getInputStream();
            byte[] buf = new byte[512];
            while (in.available() > 0 && in.read(buf) > 0) { /* descarta */ }
        } catch (IOException ignored) { /* nada */ }
    }
}
