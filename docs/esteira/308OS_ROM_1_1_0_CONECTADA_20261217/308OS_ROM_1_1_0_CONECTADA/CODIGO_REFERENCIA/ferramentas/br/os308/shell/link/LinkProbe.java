package br.os308.shell.link;

import java.io.File;
import java.net.InetAddress;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.UUID;

/**
 * Sonda de mesa (PC): prova a ponte com o celular ANTES de mexer no app. Uso: LinkProbe &lt;IP do celular&gt; [--mostrar] [--responder "texto"]
 * Sem --mostrar imprime só tamanhos, nunca o conteúdo das mensagens. Estado em ./link_probe (chave privada: não publicar).
 */
public final class LinkProbe {
    public static void main(String[] a) throws Exception {
        if (a.length < 1) { System.out.println("uso: LinkProbe <IP do celular> [--mostrar] [--responder \"texto\"] [--lab-v7]"); return; }
        boolean show = false, lab = false;
        String answer = null;
        for (int i = 1; i < a.length; i++) {
            if ("--mostrar".equals(a[i])) show = true;
            else if ("--lab-v7".equals(a[i])) lab = true;
            else if ("--responder".equals(a[i]) && i + 1 < a.length) answer = a[++i];
        }
        File dir = new File("link_probe");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("sem pasta");
        LinkIdentity me = load(dir);
        final File pins = dir;
        PhoneLink.PinStore store = new PhoneLink.PinStore() {
            private File f(String id) { return new File(pins, id.replaceAll("[^a-zA-Z0-9_-]", "") + ".pin"); }
            @Override public byte[] pinned(String id) { try { return f(id).exists() ? Files.readAllBytes(f(id).toPath()) : null; } catch (Exception e) { throw new IllegalStateException(e); } }
            @Override public void pin(String id, byte[] der) { try { Files.write(f(id).toPath(), der); } catch (Exception e) { throw new IllegalStateException(e); } }
            @Override public void forget(String id) { f(id).delete(); }
        };
        final MessageInbox inbox = new MessageInbox();
        final boolean full = show;
        final String reply = answer;
        final PhoneLink link = new PhoneLink(me, "308 OS (sonda)", store, lab ? 7 : 8);
        link.run(InetAddress.getByName(a[0]), 60_000, true, new PhoneLink.Listener() {
            private boolean replied;
            @Override public void onPairCode(String code) { System.out.println("CODIGO " + code + " - confira no celular e aceite la"); }
            @Override public void onPaired(String n) { System.out.println("PAREADO com " + n); }
            @Override public void onPacket(KdePacket p) {
                long now = System.nanoTime() / 1_000_000;
                MessageInbox.Chat c = inbox.accept(p, now);
                System.out.println("PACOTE " + p.type + (KdePacket.NOTIFICATION.equals(p.type) ? " app=" + MessageInbox.packageOf(p.text("id")) : "")
                        + (c == null ? "" : " WHATSAPP conversa nova: linhas=" + c.lines.size() + " grupo=" + c.group + " respondivel=" + (c.replyId != null)
                        + (full ? " | " + MessageCardPolicy.spoken(c) : "")));
                if (c != null && reply != null && !replied) { replied = true; System.out.println("RESPOSTA entregue ao celular=" + link.reply(inbox.takeReplyId(c.id), reply)); }
            }
        });
    }

    private static LinkIdentity load(File dir) throws Exception {
        File k = new File(dir, "key.der"), c = new File(dir, "cert.der"), i = new File(dir, "id.txt");
        if (!k.exists() || !c.exists() || !i.exists()) {
            LinkIdentity n = LinkIdentity.create(UUID.randomUUID().toString().replace("-", ""), System.currentTimeMillis());
            Files.write(k.toPath(), n.key.getEncoded());
            Files.write(c.toPath(), n.certificate.getEncoded());
            Files.write(i.toPath(), n.deviceId.getBytes("UTF-8"));
            return n;
        }
        return new LinkIdentity(new String(Files.readAllBytes(i.toPath()), "UTF-8"),
                KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(k.toPath()))),
                (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(Files.newInputStream(c.toPath())));
    }
}
