package br.os308.shell.kit;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * Conversa UDP com o kit. A central CHAMA ("ola") a cada 3 s e o módulo responde direto para ela: assim não é preciso
 * MulticastLock nem permissão nova, e o emulador funciona. Só pergunta e escuta: não existe comando para o carro aqui.
 * Roda em thread própria; {@link #close()} encerra de qualquer thread. Sem Android: testável na JVM.
 */
public final class KitLink implements Runnable {
    public static final int PORT = 30812;
    static final String HELLO = "{\"v\":4,\"ola\":\"308os\"}";
    static final long HELLO_MS = 3000;

    public interface Sink { void onPacket(String text, String address, long nowMs); }

    public interface Clock { long nowMs(); }

    private final String host;
    private final int port;
    private final Sink sink;
    private final Clock clock;
    private volatile DatagramSocket socket;
    private volatile boolean closed;
    private volatile String lastError = "";

    /** @param host vazio ou null = procurar na rede (255.255.255.255); preenchido = só esse endereço (emulador: 10.0.2.2). */
    public KitLink(String host, int port, Sink sink, Clock clock) {
        this.host = host == null || host.trim().isEmpty() ? "255.255.255.255" : host.trim();
        this.port = port;
        this.sink = sink;
        this.clock = clock;
    }

    @Override public void run() {
        byte[] buf = new byte[KitPacket.MAX_BYTES + 1], hello = HELLO.getBytes(StandardCharsets.UTF_8);
        while (!closed) {
            try (DatagramSocket s = new DatagramSocket()) {
                socket = s;
                s.setBroadcast(true);
                s.setSoTimeout(500);
                InetAddress to = InetAddress.getByName(host);
                long next = Long.MIN_VALUE;
                while (!closed) {
                    long now = clock.nowMs();
                    if (now >= next) { s.send(new DatagramPacket(hello, hello.length, to, port)); next = now + HELLO_MS; }
                    DatagramPacket in = new DatagramPacket(buf, buf.length);
                    try { s.receive(in); } catch (SocketTimeoutException quiet) { continue; }
                    if (in.getLength() > KitPacket.MAX_BYTES) continue;
                    lastError = "";
                    sink.onPacket(new String(buf, 0, in.getLength(), StandardCharsets.UTF_8), in.getAddress().getHostAddress(), clock.nowMs());
                }
            } catch (IOException | RuntimeException e) {     // Wi-Fi caiu, rede inalcançável: tenta de novo, sem girar em falso
                if (closed) return;
                lastError = e.getClass().getSimpleName();
                pause(HELLO_MS);
            }
        }
    }

    private void pause(long ms) {
        long end = System.nanoTime() + ms * 1_000_000L;
        while (!closed && System.nanoTime() < end) try { Thread.sleep(100); } catch (InterruptedException e) { closed = true; }
    }

    /** Motivo curto da última falha de rede; vazio = sem falha. */
    public String lastError() { return lastError; }

    public void close() {
        closed = true;
        DatagramSocket s = socket;
        if (s != null) s.close();
    }
}
