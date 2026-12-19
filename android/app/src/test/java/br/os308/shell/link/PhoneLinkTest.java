package br.os308.shell.link;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import org.junit.BeforeClass;
import org.junit.Test;

/** Celular SIMULADO (protocolo v8, papéis iguais aos do LanLinkProvider.kt). Não prova o celular real: ver ferramentas/LinkProbe. */
public class PhoneLinkTest {
    private static LinkIdentity central, phone, impostor;

    @BeforeClass public static void ids() throws Exception {
        long now = System.currentTimeMillis();
        central = LinkIdentity.create("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", now);
        phone = LinkIdentity.create("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", now);
        impostor = LinkIdentity.create("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", now);
    }

    static final class Pins implements PhoneLink.PinStore {
        final Map<String, byte[]> m = new HashMap<>();
        @Override public byte[] pinned(String id) { return m.get(id); }
        @Override public void pin(String id, byte[] der) { m.put(id, der); }
        @Override public void forget(String id) { m.remove(id); }
    }

    static KdePacket ident(LinkIdentity i, int v) {
        return new KdePacket(KdePacket.IDENTITY).put("deviceId", i.deviceId).put("deviceName", "Celular SIM").put("protocolVersion", v);
    }

    /** Roda o celular: aceita o par (ou recusa) e devolve o que recebeu da central. */
    private static Thread phone(final LinkIdentity who, final int version, final boolean accept, final boolean alreadyPaired,
                                final BlockingQueue<String> log) throws Exception {
        final DatagramSocket udp = new DatagramSocket(PhoneLink.UDP_PORT, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try (DatagramSocket u = udp) {
                DatagramPacket d = new DatagramPacket(new byte[8192], 8192);
                u.receive(d);
                KdePacket hello = KdePacket.parse(new String(d.getData(), 0, d.getLength(), "UTF-8"));
                Socket s = new Socket(d.getAddress(), (int) hello.number("tcpPort", 0));
                s.getOutputStream().write(ident(who, version).line(1).getBytes("UTF-8"));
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
                log.add("CN " + hu.getSubjectX500Principal().getName().contains("CN=" + central.deviceId));
                InputStream in = x.getInputStream();
                OutputStream o = x.getOutputStream();
                o.write(ident(who, version).line(1).getBytes("UTF-8"));
                log.add(KdePacket.parse(PhoneLink.readLine(in, 9999)).type);
                o.write("{\"type\":\"kdeconnect.notification\",\"body\":{\"id\":\"0|com.whatsapp|1|antes|1\",\"title\":\"X\",\"text\":\"antes do par\"}}\n".getBytes("UTF-8"));
                if (!alreadyPaired) {
                    KdePacket pair = KdePacket.parse(PhoneLink.readLine(in, 9999));
                    log.add("CODE " + LinkIdentity.verificationKey(who.certificate, hu, pair.number("timestamp", -1)));
                    o.write(new KdePacket(KdePacket.PAIR).put("pair", accept).line(1).getBytes("UTF-8"));
                }
                if (!accept) return;
                log.add(KdePacket.parse(PhoneLink.readLine(in, 9999)).type);
                o.write("isto nao e json\n".getBytes("UTF-8"));
                o.write(("{\"type\":\"kdeconnect.notification\",\"body\":{\"id\":\"0|com.whatsapp|1|t|1\",\"title\":\"Ana\",\"text\":\"Tá chegando?\","
                        + "\"requestReplyId\":\"rid-9\"}}\n").getBytes("UTF-8"));
                KdePacket r = KdePacket.parse(PhoneLink.readLine(in, 9999));
                log.add(r.type + " " + r.text("requestReplyId") + " " + r.text("message"));
                x.close();
            } catch (Exception e) { log.add("ERRO " + e); }
        });
        t.start();
        return t;
    }

    private static String session(LinkIdentity who, int version, boolean accept, Pins pins, boolean allowPair, BlockingQueue<String> log, StringBuilder seen) throws Exception {
        Thread t = phone(who, version, accept, pins.m.containsKey(who.deviceId), log);
        final MessageInbox box = new MessageInbox();
        final PhoneLink link = new PhoneLink(central, "308 OS", pins);
        String end;
        try {
            link.run(InetAddress.getByName("127.0.0.1"), 5000, allowPair, new PhoneLink.Listener() {
                @Override public void onPairCode(String c) { seen.append("code:").append(c).append(';'); }
                @Override public void onPaired(String n) { seen.append("paired;"); }
                @Override public void onPacket(KdePacket p) {
                    MessageInbox.Chat c = box.accept(p, 1);
                    if (c == null) return;
                    seen.append(c.title).append(':').append(c.last().text).append(';');
                    if (c.replyId != null) link.reply(box.takeReplyId(c.id), "Chego em 10 min");
                }
            });
            end = "?";
        } catch (java.io.IOException e) { end = String.valueOf(e.getMessage()); } finally { link.close(); }
        t.join(5000);
        return end;
    }

    @Test(timeout = 20000) public void pareiaRecebeERespondeEReconectaSemParear() throws Exception {
        Pins pins = new Pins();
        BlockingQueue<String> log = new LinkedBlockingQueue<>();
        StringBuilder seen = new StringBuilder();
        session(phone, 8, true, pins, true, log, seen);
        assertEquals("CN true", log.poll(1, TimeUnit.SECONDS));
        assertEquals("kdeconnect.identity", log.poll());
        String code = log.poll();
        assertTrue(seen.toString(), seen.toString().startsWith("code:" + code.substring(5) + ";paired;"));
        assertFalse("nada antes do par", seen.toString().contains("antes do par"));
        assertTrue(seen.toString().contains("Ana:Tá chegando?"));
        assertEquals("kdeconnect.notification.request", log.poll());
        assertEquals("kdeconnect.notification.reply rid-9 Chego em 10 min", log.poll());
        StringBuilder again = new StringBuilder();
        session(phone, 8, true, pins, false, log, again);
        assertTrue(again.toString(), again.toString().startsWith("paired;"));
    }

    @Test(timeout = 20000) public void recusas() throws Exception {
        Pins pins = new Pins();
        assertEquals("pareamento recusado ou desfeito no celular", session(phone, 8, false, pins, true, new LinkedBlockingQueue<String>(), new StringBuilder()));
        assertTrue(pins.m.isEmpty());
        assertEquals("celular não pareado", session(phone, 8, true, pins, false, new LinkedBlockingQueue<String>(), new StringBuilder()));
        assertTrue(session(phone, 7, true, pins, true, new LinkedBlockingQueue<String>(), new StringBuilder()).startsWith("KDE Connect antigo"));
        pins.pin(phone.deviceId, phone.certificate.getEncoded());
        StringBuilder seen = new StringBuilder();
        assertTrue(session(impostor, 8, true, pins, true, new LinkedBlockingQueue<String>(), seen).startsWith("certificado do celular mudou"));
        assertEquals("", seen.toString());
        assertArrayEquals(phone.certificate.getEncoded(), pins.pinned(phone.deviceId));
    }

    @Test(expected = IllegalStateException.class) public void relogioInvalidoNaoGeraCertificado() throws Exception {
        LinkIdentity.create("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 1_262_304_000_000L);
    }
}
