package br.os308.shell.link;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Enlace com o celular (KDE Connect) pela rede local. Uma conexão por vez, bloqueante: chamar SEMPRE em thread própria.
 *
 * <p>Sequência: a central abre TCP em 1716..1764, manda a identidade por UDP direto ao IP do celular (no hotspot, o gateway), o celular
 * conecta de volta, envia a identidade em claro, e o TLS 1.2 começa com a central como CLIENTE (quem recebeu o TCP é cliente TLS).
 * No protocolo v8 as identidades são repetidas dentro do TLS, e só essas valem.
 *
 * <p>Segurança: certificado fixado (pinning) depois de pareado; troca de certificado derruba o enlace e NÃO refaz o par sozinha.
 * Antes do par, nenhum pacote além de identity/pair é entregue.
 */
public final class PhoneLink implements Closeable {
    public static final int UDP_PORT = 1716, PORT_MIN = 1716, PORT_MAX = 1764, PROTOCOL = 8;
    static final int MAX_IDENTITY = 8 * 1024, MAX_PACKET = 512 * 1024, PAIR_TIMEOUT_MS = 30_000;
    static final List<String> IN = Arrays.asList(KdePacket.NOTIFICATION, KdePacket.BATTERY);
    static final List<String> OUT = Arrays.asList(KdePacket.NOTIFICATION_REQUEST, KdePacket.NOTIFICATION_REPLY,
            KdePacket.NOTIFICATION_ACTION, KdePacket.FIND_PHONE);

    /** Certificado já pareado (DER) ou null. */
    public interface PinStore { byte[] pinned(String deviceId); void pin(String deviceId, byte[] der); void forget(String deviceId); }

    public interface Listener {
        /** Código a comparar nos dois aparelhos; o usuário confirma NO CELULAR. */
        void onPairCode(String code);
        void onPaired(String phoneName);
        void onPacket(KdePacket p);
    }

    private final LinkIdentity me;
    private final String name;
    private final PinStore pins;
    private final int minProtocol;
    private volatile Socket raw;
    private SSLSocket ssl;
    private OutputStream out;
    private volatile boolean paired, closed;
    private ServerSocket server;
    private String phoneId = "", phoneName = "";

    public PhoneLink(LinkIdentity me, String name, PinStore pins) { this(me, name, pins, PROTOCOL); }

    /** minProtocol &lt; 8 só em laboratório: em produção a versão antiga é recusada (evita rebaixamento). */
    PhoneLink(LinkIdentity me, String name, PinStore pins, int minProtocol) {
        this.me = me; this.name = name; this.pins = pins; this.minProtocol = minProtocol;
    }

    public boolean paired() { return paired && !closed; }
    public String phoneName() { return phoneName; }

    private KdePacket identity(int tcpPort) {
        KdePacket p = new KdePacket(KdePacket.IDENTITY).put("deviceId", me.deviceId).put("deviceName", name).put("deviceType", "tv")
                .put("protocolVersion", minProtocol < PROTOCOL ? minProtocol : PROTOCOL)
                .put("incomingCapabilities", IN).put("outgoingCapabilities", OUT);
        return tcpPort > 0 ? p.put("tcpPort", tcpPort) : p;
    }

    /** Conecta e lê até cair. Retorna só por erro/fechamento (IOException). allowPairing=false: celular não pareado é recusado. */
    public void run(InetAddress phone, int waitMs, boolean allowPairing, Listener l) throws IOException, GeneralSecurityException {
        try { session(phone, waitMs, allowPairing, l); } finally { close(); }   // toda saída, inclusive recusa, solta o socket
    }

    private void session(InetAddress phone, int waitMs, boolean allowPairing, Listener l) throws IOException, GeneralSecurityException {
        raw = waitPhone(phone, waitMs);
        raw.setSoTimeout(10_000);
        raw.setTcpNoDelay(true);
        raw.setKeepAlive(true);
        KdePacket id = KdePacket.parse(readLine(raw.getInputStream(), MAX_IDENTITY));
        phoneId = checkIdentity(id);
        long version = id.number("protocolVersion", 0);
        byte[] pin = pins.pinned(phoneId);
        if (pin == null && !allowPairing) { raw.close(); throw new IOException("celular não pareado"); }

        ssl = (SSLSocket) context().getSocketFactory().createSocket(raw, phone.getHostAddress(), raw.getPort(), true);
        ssl.setUseClientMode(true);
        ssl.setEnabledProtocols(new String[] {"TLSv1.2"});
        ssl.startHandshake();
        X509Certificate peer = (X509Certificate) ssl.getSession().getPeerCertificates()[0];
        if (pin != null && !Arrays.equals(pin, peer.getEncoded())) { close(); throw new IOException("certificado do celular mudou: parear de novo"); }
        out = ssl.getOutputStream();
        InputStream in = ssl.getInputStream();
        if (version >= 8) {
            send(identity(0));
            KdePacket secure = KdePacket.parse(readLine(in, MAX_IDENTITY));
            if (!phoneId.equals(checkIdentity(secure)) || secure.number("protocolVersion", 0) != version) { close(); throw new IOException("identidade mudou no TLS"); }
            id = secure;
        }
        String n = id.text("deviceName");
        phoneName = n == null ? "Celular" : n.length() > 32 ? n.substring(0, 32) : n;

        if (pin != null) { paired = true; l.onPaired(phoneName); send(new KdePacket(KdePacket.NOTIFICATION_REQUEST).put("request", true)); }
        else {
            long ts = System.currentTimeMillis() / 1000;
            KdePacket ask = new KdePacket(KdePacket.PAIR).put("pair", true);
            if (version >= 8) ask.put("timestamp", ts);
            l.onPairCode(LinkIdentity.verificationKey(me.certificate, peer, version >= 8 ? ts : -1));
            send(ask);
        }
        ssl.setSoTimeout(pin != null ? 0 : PAIR_TIMEOUT_MS);
        while (!closed) {
            KdePacket p;
            String line = readLine(in, MAX_PACKET);
            try { p = KdePacket.parse(line); } catch (RuntimeException bad) { continue; }   // pacote inválido não derruba o enlace
            if (KdePacket.PAIR.equals(p.type)) {
                if (p.flag("pair")) {
                    if (paired) continue;
                    pins.pin(phoneId, peer.getEncoded());
                    paired = true;
                    ssl.setSoTimeout(0);
                    l.onPaired(phoneName);
                    send(new KdePacket(KdePacket.NOTIFICATION_REQUEST).put("request", true));
                } else {
                    pins.forget(phoneId);
                    close();
                    throw new IOException("pareamento recusado ou desfeito no celular");
                }
            } else if (paired) l.onPacket(p);
        }
        throw new IOException("enlace fechado");
    }

    private Socket waitPhone(InetAddress phone, int waitMs) throws IOException {
        server = new ServerSocket();
        IOException last = null;
        for (int port = PORT_MIN; port <= PORT_MAX && !server.isBound(); port++) {
            try { server.bind(new InetSocketAddress(port), 4); } catch (IOException e) { last = e; server.close(); server = new ServerSocket(); }
        }
        if (!server.isBound()) throw last == null ? new IOException("sem porta") : last;
        try (DatagramSocket udp = new DatagramSocket()) {
            byte[] hello = identity(server.getLocalPort()).line(System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8);
            long end = System.nanoTime() + waitMs * 1_000_000L;
            server.setSoTimeout(1500);   // o celular ignora repetições do mesmo IP em menos de 1 s
            while (!closed && System.nanoTime() < end) {
                udp.send(new DatagramPacket(hello, hello.length, phone, UDP_PORT));
                try {
                    Socket s = server.accept();
                    if (phone.equals(s.getInetAddress())) return s;
                    s.close();   // só o celular esperado
                } catch (java.net.SocketTimeoutException again) { /* manda de novo */ }
            }
            throw new IOException("celular não respondeu");
        } finally { server.close(); }
    }

    private static String checkIdentityOrNull(KdePacket p) {
        String id = p.text("deviceId");
        return KdePacket.IDENTITY.equals(p.type) && id != null && id.matches("[a-zA-Z0-9_{}-]{32,40}") ? id : null;
    }

    private String checkIdentity(KdePacket p) throws IOException {
        String id = checkIdentityOrNull(p);
        if (id == null || id.equals(me.deviceId)) throw new IOException("identidade inválida");
        if (p.number("protocolVersion", 0) < minProtocol) throw new IOException("KDE Connect antigo: atualizar o app do celular");
        return id;
    }

    public synchronized void send(KdePacket p) throws IOException {
        if (out == null || closed) throw new IOException("sem enlace");
        out.write(p.line(System.currentTimeMillis()).getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** true = pacote escrito no enlace. NÃO prova que o WhatsApp enviou: a UI diz "enviado ao celular". */
    public boolean reply(String replyId, String text) {
        if (!paired() || replyId == null || replyId.isEmpty() || text == null || text.trim().isEmpty()) return false;
        try { send(new KdePacket(KdePacket.NOTIFICATION_REPLY).put("requestReplyId", replyId).put("message", text)); return true; }
        catch (IOException e) { close(); return false; }
    }

    /** Faz o celular tocar ("esqueci o celular"). */
    public boolean ring() {
        if (!paired()) return false;
        try { send(new KdePacket(KdePacket.FIND_PHONE)); return true; } catch (IOException e) { close(); return false; }
    }

    static String readLine(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(256);
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0) throw new IOException("enlace caiu");
            if (b.size() >= max) throw new IOException("pacote grande demais");
            b.write(c);
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    /** A confiança não vem de CA: vem do código comparado no par e do certificado fixado, conferido logo após o handshake. */
    private SSLContext context() throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        ks.setKeyEntry("central", me.key, new char[0], new Certificate[] {me.certificate});
        KeyManagerFactory k = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        k.init(ks, new char[0]);
        SSLContext c = SSLContext.getInstance("TLSv1.2");
        c.init(k.getKeyManagers(), new TrustManager[] {new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] a, String t) { }
            @Override public void checkServerTrusted(X509Certificate[] a, String t) { }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }}, null);
        return c;
    }

    @Override public void close() {
        closed = true;
        paired = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        try { if (ssl != null) ssl.close(); } catch (IOException ignored) { }
        try { if (raw != null) raw.close(); } catch (IOException ignored) { }
    }
}
