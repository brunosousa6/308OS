package br.os308.shell.link;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Arquivos da ponte com o celular, numa pasta PRIVADA do app (o Shell passa {@code getFilesDir()/link}): identidade da central
 * (deviceId, chave RSA em PKCS8 e certificado), certificado fixado do celular pareado (o "pino") e o nome do aparelho dele, só
 * para a tela. Nada disto vai para SharedPreferences (a exportação das configurações leva as preferências), log ou Git.
 * Escrita por arquivo temporário + renomeação; só dono lê.
 *
 * <p>A identidade só é criada com relógio plausível ({@link LinkIdentity#create}): a central pode ligar em 2010 e o certificado
 * nasceria vencido.
 */
public final class FilePinStore implements PhoneLink.PinStore {
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_{}-]{1,64}");
    private static final int MAX_FILE = 16 * 1024;
    private static final String F_ID = "device_id", F_KEY = "key.pk8", F_CERT = "cert.der", F_NAME = "phone.name", PIN_PREFIX = "pin_",
            PIN_SUFFIX = ".der";

    private final File dir;
    private LinkIdentity identity;   // em memória depois do primeiro uso

    public FilePinStore(File dir) { this.dir = dir; }

    // ---- identidade da central ----

    /** Carrega a identidade gravada ou cria uma nova (chave RSA 2048: demora alguns segundos; chamar fora da thread da tela). */
    public synchronized LinkIdentity identity(long nowMs) throws GeneralSecurityException, IOException {
        if (identity != null) return identity;
        File fid = new File(dir, F_ID), fk = new File(dir, F_KEY), fc = new File(dir, F_CERT);
        if (fid.isFile() && fk.isFile() && fc.isFile()) {
            try {
                String id = new String(read(fid), StandardCharsets.UTF_8).trim();
                PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(read(fk)));
                X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(read(fc)));
                identity = new LinkIdentity(id, key, cert);
                return identity;
            } catch (GeneralSecurityException | IOException | IllegalArgumentException damaged) {
                // arquivo corrompido: cria outra identidade; o par antigo não vale mais (o celular fixou o certificado velho)
                forgetAll();
            }
        }
        byte[] r = new byte[16];
        new SecureRandom().nextBytes(r);
        StringBuilder id = new StringBuilder();
        for (byte b : r) id.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        LinkIdentity made = LinkIdentity.create(id.toString(), nowMs);   // IllegalStateException se o relógio não for plausível
        ensureDir();
        write(fk, made.key.getEncoded());
        write(fc, made.certificate.getEncoded());
        write(fid, made.deviceId.getBytes(StandardCharsets.UTF_8));
        identity = made;
        return made;
    }

    // ---- certificado fixado (PinStore) ----

    @Override public synchronized byte[] pinned(String deviceId) {
        if (!valid(deviceId)) return null;
        File f = pinFile(deviceId);
        if (!f.isFile()) return null;
        try { return read(f); } catch (IOException e) { return null; }
    }

    @Override public synchronized void pin(String deviceId, byte[] der) {
        if (!valid(deviceId) || der == null || der.length == 0 || der.length > MAX_FILE) return;
        try { ensureDir(); write(pinFile(deviceId), der); } catch (IOException ignored) { /* sem pino: o próximo pareamento repete */ }
    }

    @Override public synchronized void forget(String deviceId) {
        if (valid(deviceId)) pinFile(deviceId).delete();
    }

    /** Há algum celular pareado. */
    public synchronized boolean hasPaired() {
        String[] names = dir.list();
        if (names == null) return false;
        for (String n : names) if (n.startsWith(PIN_PREFIX) && n.endsWith(PIN_SUFFIX)) return true;
        return false;
    }

    // ---- nome do aparelho (só para a tela) ----

    public synchronized String phoneName() {
        File f = new File(dir, F_NAME);
        if (!f.isFile()) return "";
        try { return new String(read(f), StandardCharsets.UTF_8).trim(); } catch (IOException e) { return ""; }
    }

    public synchronized void setPhoneName(String name) {
        if (name == null || name.trim().isEmpty()) { new File(dir, F_NAME).delete(); return; }
        try { ensureDir(); write(new File(dir, F_NAME), name.trim().getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) { }
    }

    /** Esquecer o celular: apaga TODOS os pinos e o nome. A identidade da central fica (o mesmo deviceId serve ao próximo par). */
    public synchronized void forgetAll() {
        String[] names = dir.list();
        if (names != null) {
            for (String n : names) {
                if ((n.startsWith(PIN_PREFIX) && n.endsWith(PIN_SUFFIX)) || n.equals(F_NAME) || n.endsWith(".tmp")) new File(dir, n).delete();
            }
        }
    }

    // ---- arquivos ----

    private static boolean valid(String id) { return id != null && ID.matcher(id).matches(); }

    private File pinFile(String id) { return new File(dir, PIN_PREFIX + id + PIN_SUFFIX); }

    private void ensureDir() throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("sem pasta da ponte");
        dir.setReadable(false, false);
        dir.setReadable(true, true);
        dir.setWritable(false, false);
        dir.setWritable(true, true);
        dir.setExecutable(false, false);
        dir.setExecutable(true, true);
    }

    private static byte[] read(File f) throws IOException {
        if (f.length() > MAX_FILE) throw new IOException("arquivo grande demais");
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[2048];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    private static void write(File target, byte[] data) throws IOException {
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        }
        tmp.setReadable(false, false);
        tmp.setReadable(true, true);
        if (!tmp.renameTo(target)) {   // Windows (teste na JVM) não troca arquivo existente; no Android o rename já substitui
            target.delete();
            if (!tmp.renameTo(target)) throw new IOException("não foi possível gravar");
        }
    }
}
