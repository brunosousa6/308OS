package br.os308.shell.link;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.MonoClock;

/**
 * Peças de teste da ponte (todas SIMULADAS): relógio falso, repositório de preferências em mapa e um celular simulado com o
 * protocolo v8 (papéis do LanLinkProvider). O celular simulado NÃO prova o celular real: ver TESTES/PROVA_DE_MESA.md (F05).
 * Textos de mensagem aqui são fictícios.
 */
final class LinkTestKit {
    private LinkTestKit() { }

    static final class FakeClock implements MonoClock {
        long now = 1_000_000;
        @Override public long nowMs() { return now; }
        void advance(long ms) { now += ms; }
    }

    static final class MapStore implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { Object v = m.get(k); return v instanceof String ? (String) v : d; }
        @Override public int getInt(String k, int d) { Object v = m.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public boolean getBool(String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    static final String SIM_TITLE = "Contato SIMULADO", SIM_TEXT = "Mensagem SIMULADA de teste";

    /** Celular simulado em 127.0.0.1:1716 (UDP). Atende uma sessão por vez, em loop, até {@link #close()}. */
    static final class SimPhone implements Closeable {
        final LinkIdentity who;
        final LinkIdentity central;
        final BlockingQueue<String> log = new LinkedBlockingQueue<>();
        final AtomicInteger hellos = new AtomicInteger(), sessions = new AtomicInteger(), pairRequests = new AtomicInteger();
        volatile CountDownLatch pairGate = new CountDownLatch(0);   // test segura o aceite do par para ler o código
        volatile boolean acceptPair = true;
        volatile int dropSession = -1;   // número da sessão (1..) que o celular derruba logo depois da notificação
        volatile String lastCode = "";
        private volatile boolean paired;
        private volatile boolean closed;
        private final DatagramSocket udp;
        private final Thread thread;

        SimPhone(LinkIdentity who, LinkIdentity central) throws Exception {
            this.who = who;
            this.central = central;
            udp = new DatagramSocket(PhoneLink.UDP_PORT, InetAddress.getByName("127.0.0.1"));
            udp.setSoTimeout(100);
            thread = new Thread(this::loop, "sim-phone");
            thread.setDaemon(true);
            thread.start();
        }

        private void loop() {
            while (!closed) {
                try {
                    DatagramPacket d = new DatagramPacket(new byte[8192], 8192);
                    try { udp.receive(d); } catch (SocketTimeoutException again) { continue; }
                    hellos.incrementAndGet();
                    KdePacket hello = KdePacket.parse(new String(d.getData(), 0, d.getLength(), "UTF-8"));
                    session(d.getAddress(), (int) hello.number("tcpPort", 0));
                } catch (Exception e) { if (!closed) log.add("ERRO " + e.getClass().getSimpleName()); }
            }
        }

        private static KdePacket ident(LinkIdentity i) {
            return new KdePacket(KdePacket.IDENTITY).put("deviceId", i.deviceId).put("deviceName", "Celular SIM").put("protocolVersion", 8);
        }

        private void session(InetAddress to, int port) throws Exception {
            Socket s;
            try { s = new Socket(to, port); } catch (IOException staleHello) { return; }   // repetição de um hello já atendido
            int no = sessions.incrementAndGet();
            try {
                s.getOutputStream().write(ident(who).line(1).getBytes("UTF-8"));
                KeyStore ks = KeyStore.getInstance("PKCS12");
                ks.load(null, null);
                ks.setKeyEntry("k", who.key, new char[0], new Certificate[] {who.certificate});
                KeyManagerFactory k = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                k.init(ks, new char[0]);
                SSLContext c = SSLContext.getInstance("TLSv1.2");
                c.init(k.getKeyManagers(), new TrustManager[] {new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] a, String b) { }
                    @Override public void checkServerTrusted(X509Certificate[] a, String b) { }
                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }}, null);
                SSLSocket x = (SSLSocket) c.getSocketFactory().createSocket(s, "central", s.getPort(), true);
                x.setUseClientMode(false);
                x.setNeedClientAuth(true);
                x.startHandshake();
                X509Certificate hu = (X509Certificate) x.getSession().getPeerCertificates()[0];
                InputStream in = x.getInputStream();
                OutputStream o = x.getOutputStream();
                o.write(ident(who).line(1).getBytes("UTF-8"));
                log.add("S" + no + " " + KdePacket.parse(PhoneLink.readLine(in, 9999)).type);   // identidade da central dentro do TLS
                if (!paired) {
                    KdePacket pair = KdePacket.parse(PhoneLink.readLine(in, 9999));
                    pairRequests.incrementAndGet();
                    lastCode = LinkIdentity.verificationKey(who.certificate, hu, pair.number("timestamp", -1));
                    pairGate.await();
                    o.write(new KdePacket(KdePacket.PAIR).put("pair", acceptPair).line(1).getBytes("UTF-8"));
                    if (!acceptPair) { x.close(); return; }
                    paired = true;
                }
                log.add("S" + no + " " + KdePacket.parse(PhoneLink.readLine(in, 9999)).type);   // notification.request
                o.write(("{\"type\":\"kdeconnect.notification\",\"body\":{\"id\":\"0|com.whatsapp|1|sim|1\",\"title\":\"" + SIM_TITLE
                        + "\",\"text\":\"" + SIM_TEXT + "\",\"requestReplyId\":\"rid-sim\"}}\n").getBytes("UTF-8"));
                if (dropSession == no) { x.close(); return; }
                while (!closed) {   // atende o que a central mandar até ela fechar
                    KdePacket p = KdePacket.parse(PhoneLink.readLine(in, 9999));
                    log.add("S" + no + " " + p.type + (p.type.equals(KdePacket.PAIR) ? " " + p.flag("pair") : ""));
                    if (LinkDriver.BATTERY_REQUEST.equals(p.type)) {
                        o.write("{\"type\":\"kdeconnect.battery\",\"body\":{\"currentCharge\":80,\"isCharging\":false,\"thresholdEvent\":0}}\n".getBytes("UTF-8"));
                    }
                    if (KdePacket.PAIR.equals(p.type) && !p.flag("pair")) { paired = false; }
                }
            } catch (IOException endOfLink) { /* a central fechou: fim normal da sessão */ } finally { s.close(); }
        }

        @Override public void close() {
            closed = true;
            udp.close();
            try { thread.join(3000); } catch (InterruptedException ignored) { }
        }
    }
}
