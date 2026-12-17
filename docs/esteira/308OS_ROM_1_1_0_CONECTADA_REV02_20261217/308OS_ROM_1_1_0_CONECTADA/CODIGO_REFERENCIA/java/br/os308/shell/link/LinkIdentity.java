package br.os308.shell.link;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Identidade da central na ponte: deviceId (32 hex), chave RSA 2048 e certificado autoassinado (CN=deviceId, OU=KDE Connect, O=KDE).
 * O DER é montado à mão para não trazer biblioteca. A chave fica em arquivo privado do app; nunca em log, export ou Git.
 */
public final class LinkIdentity {
    public final String deviceId;
    public final PrivateKey key;
    public final X509Certificate certificate;

    public LinkIdentity(String deviceId, PrivateKey key, X509Certificate certificate) {
        if (!deviceId.matches("[a-zA-Z0-9_-]{32,38}")) throw new IllegalArgumentException("deviceId");
        this.deviceId = deviceId;
        this.key = key;
        this.certificate = certificate;
    }

    /** nowMs precisa ser plausível: a central pode ligar com relógio em 1970/2010, e o certificado nasceria vencido. */
    public static LinkIdentity create(String deviceId, long nowMs) throws GeneralSecurityException {
        if (nowMs < 1_750_000_000_000L) throw new IllegalStateException("relógio da central sem hora válida");
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        byte[] name = seq(rdn(new int[] {0x55, 0x04, 0x03}, deviceId), rdn(new int[] {0x55, 0x04, 0x0b}, "KDE Connect"),
                rdn(new int[] {0x55, 0x04, 0x0a}, "KDE"));
        byte[] alg = seq(new byte[] {0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b}, new byte[] {0x05, 0x00});
        long year = 365L * 86_400_000L;
        byte[] tbs = seq(tlv(0xa0, tlv(0x02, new byte[] {2})), tlv(0x02, BigInteger.valueOf(nowMs).toByteArray()), alg, name,
                seq(time(nowMs - year), time(nowMs + 10 * year)), name, kp.getPublic().getEncoded());
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(tbs);
        byte[] der = seq(tbs, alg, tlv(0x03, cat(new byte[] {0}, sig.sign())));
        X509Certificate c = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        c.verify(kp.getPublic());
        return new LinkIdentity(deviceId, kp.getPrivate(), c);
    }

    /**
     * Código de 8 caracteres mostrado nos dois aparelhos (protocolo v8): SHA-256(maior chave + menor chave + timestamp em segundos).
     * timestamp &lt; 0 = fórmula antiga (v7, só para teste de laboratório).
     */
    public static String verificationKey(X509Certificate a, X509Certificate b, long timestampS) {
        byte[] x = a.getPublicKey().getEncoded(), y = b.getPublicKey().getEncoded();
        byte[] data = compareUnsigned(x, y) < 0 ? cat(y, x) : cat(x, y);
        if (timestampS >= 0) data = cat(data, Long.toString(timestampS).getBytes(StandardCharsets.UTF_8));
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder s = new StringBuilder();
            for (int k = 0; k < 4; k++) s.append(String.format(Locale.ROOT, "%02X", h[k] & 0xff));
            return s.toString();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    static int compareUnsigned(byte[] a, byte[] b) {
        for (int k = 0; k < Math.min(a.length, b.length); k++) {
            int d = (a[k] & 0xff) - (b[k] & 0xff);
            if (d != 0) return d;
        }
        return a.length - b.length;
    }

    private static byte[] time(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return tlv(0x18, f.format(new Date(ms)).getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] rdn(int[] oid, String v) {
        byte[] o = new byte[oid.length];
        for (int k = 0; k < o.length; k++) o[k] = (byte) oid[k];
        return tlv(0x31, seq(tlv(0x06, o), tlv(0x0c, v.getBytes(StandardCharsets.UTF_8))));
    }

    private static byte[] seq(byte[]... parts) { return tlv(0x30, cat(parts)); }

    private static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    private static byte[] tlv(int tag, byte[] v) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        if (v.length < 128) o.write(v.length);
        else if (v.length < 256) { o.write(0x81); o.write(v.length); }
        else { o.write(0x82); o.write(v.length >> 8); o.write(v.length); }
        o.write(v, 0, v.length);
        return o.toByteArray();
    }
}
