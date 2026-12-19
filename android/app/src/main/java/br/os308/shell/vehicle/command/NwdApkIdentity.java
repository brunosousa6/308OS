package br.os308.shell.vehicle.command;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Identidade SOMENTE LEITURA do APK da NWD (pacote {@code com.nwd.can.setting}), usada como pré-condição NWD_IDENTITY_VERIFIED do
 * envio real do trio (C41/D6). Falha FECHADA: só devolve {@link Tri#TRUE} se o pacote existe, o versionCode é um dos analisados e
 * TODOS os certificados do assinante têm o SHA-256 esperado. Qualquer erro de leitura, pacote ausente ou valor diferente nunca é TRUE.
 *
 * <ul>
 *   <li>versionCode 26103024 = {@code v.26.10.30A_3.0[2400]}, a versão instalada no carro em 2026-12-17
 *       (docs/field/CANALLINONE_26_10_30A_20261218.md, dumpsys_package.txt:203-225) [confirmado].</li>
 *   <li>versionCode 26012726 = {@code v.26.01.27A}, APK SHA-256 351d63fc..., a versão em uso quando o trio foi capturado em
 *       2026-12-06 (docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md §2; docs/research/P2_14_PAINEL_VOLANTE.md:9) [confirmado
 *       pelo APK em uso; versionCode vem de docs/research/nwd_catalog_summary.json].</li>
 *   <li>Certificado: SHA-256 {@code 715eb4d7...0590}, idêntico nos dois APKs (apksigner verify --print-certs, local, 2026-12-19).
 *       ATENÇÃO: é o certificado de teste PÚBLICO da plataforma AOSP (android@android.com), logo prova só "assinante de plataforma
 *       comum", não autoria da NWD. Por isso é só mais uma trava, não a única.</li>
 * </ul>
 */
public final class NwdApkIdentity {
    private NwdApkIdentity() {}

    public static final String PACKAGE = "com.nwd.can.setting";
    public static final int VERSION_CODE_26_10_30A = 26103024;
    public static final int VERSION_CODE_26_01_27A = 26012726;
    /** SHA-256 completo do certificado (hex minúsculo). */
    public static final String CERT_SHA256 = "715eb4d74f69a426a5cc8e57c6d8b528cc4967d0b3502005aaaf23aaeb507590";

    /**
     * O que o PackageManager devolveu (ou null = pacote ausente). {@code certSha256} são os SHA-256 (hex minúsculo) de cada assinante.
     * Sem byte[] na API (guarda tests/test_rom06_commands.py): construtor do pacote, com cópia defensiva.
     */
    public static final class Info {
        final int versionCode;
        private final String[] certSha256;

        Info(int versionCode, String[] certSha256) {
            this.versionCode = versionCode;
            this.certSha256 = certSha256 == null ? null : certSha256.clone();
        }

        String[] certSha256() { return certSha256 == null ? null : certSha256.clone(); }
    }

    /** Fronteira testável: devolve null se o pacote não existe; pode lançar RuntimeException (vira UNKNOWN). */
    public interface Probe {
        Info probe() throws Exception;
    }

    static boolean knownVersion(int versionCode) {
        return versionCode == VERSION_CODE_26_10_30A || versionCode == VERSION_CODE_26_01_27A;
    }

    /** TRUE só com pacote presente + versionCode analisado + todos os certificados com o SHA-256 esperado. */
    public static Tri verify(Probe p) { return verify(p, CERT_SHA256); }

    /** Só testes: mesmo critério com outro hash esperado (não há como fabricar bytes de certificado com o hash real). */
    static Tri verify(Probe p, String expectedCertSha256) {
        if (p == null) return Tri.UNKNOWN;
        Info i;
        try {
            i = p.probe();
        } catch (Exception | LinkageError e) {
            return Tri.UNKNOWN;                       // não leu: nunca presume
        }
        if (i == null) return Tri.UNKNOWN;            // pacote ausente
        if (!knownVersion(i.versionCode)) return Tri.FALSE;
        String[] certs = i.certSha256();
        if (certs == null || certs.length == 0) return Tri.FALSE;
        for (String c : certs) {
            if (c == null || !expectedCertSha256.equals(c)) return Tri.FALSE;
        }
        return Tri.TRUE;
    }

    static String sha256Hex(InputStream data) throws IOException, NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        DigestInputStream in = new DigestInputStream(data, md);
        while (in.read() >= 0) { /* só alimenta o digest (certificados têm ~1 KB) */ }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        return s.toString();
    }

    /** Sonda real: só {@code getPackageInfo(GET_SIGNATURES)} (leitura; sem efeito colateral). */
    public static Probe androidProbe(final Context ctx) {
        return new Probe() {
            @SuppressWarnings("deprecation")
            @Override public Info probe() throws Exception {
                PackageInfo pi;
                try {
                    pi = ctx.getPackageManager().getPackageInfo(PACKAGE, PackageManager.GET_SIGNATURES);
                } catch (PackageManager.NameNotFoundException e) {
                    return null;
                }
                Signature[] sigs = pi.signatures;
                String[] certs = new String[sigs == null ? 0 : sigs.length];
                for (int k = 0; k < certs.length; k++) certs[k] = sha256Hex(new ByteArrayInputStream(sigs[k].toByteArray()));
                return new Info(pi.versionCode, certs);
            }
        };
    }
}
