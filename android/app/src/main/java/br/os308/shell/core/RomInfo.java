package br.os308.shell.core;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

import br.os308.shell.BuildConfig;

/**
 * O que a ROM em execução diz de si mesma: rótulo, flags, hash do arquivo de flags e DE ONDE o app está rodando. Só leitura.
 * A origem do app importa no carro: uma atualização em /data esconde a cópia que veio na imagem.
 */
public final class RomInfo {
    public enum AppSource { SYSTEM_IMAGE, DATA_OVER_SYSTEM, DATA_ONLY }

    private static RomInfo cached;

    public final String propRom;
    public final RomFeatures features;
    /** SHA-256 do arquivo de flags (null = ausente/ilegível). */
    public final String flagsSha256;
    public final AppSource appSource;

    RomInfo(String propRom, RomFeatures features, String flagsSha256, AppSource appSource) {
        this.propRom = propRom;
        this.features = features;
        this.flagsSha256 = flagsSha256;
        this.appSource = appSource;
    }

    /** Lido uma vez por processo: /system não muda com o app vivo. */
    public static synchronized RomInfo get(Context c) {
        if (cached == null) cached = load(new File(RomFeatures.PATH), prop("ro.308os.rom"), c.getApplicationInfo().flags);
        return cached;
    }

    static RomInfo load(File f, String propRom, int appFlags) {
        byte[] raw = read(f);
        return new RomInfo(propRom, RomFeatures.parse(raw), raw == null ? null : sha256(raw), sourceOf(appFlags));
    }

    static AppSource sourceOf(int flags) {
        if ((flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return AppSource.DATA_OVER_SYSTEM;
        return (flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? AppSource.SYSTEM_IMAGE : AppSource.DATA_ONLY;
    }

    /** null = ausente ou ilegível. Para em MAX+1 bytes (o parser recusa o excesso). */
    private static byte[] read(File f) {
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while (out.size() <= RomFeatures.MAX_BYTES && (n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toByteArray();
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    private static String sha256(byte[] raw) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(raw)) s.append(String.format(Locale.ROOT, "%02x", x));
            return s.toString();
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    /** SystemProperties é API oculta, estável no 7.1; qualquer falha vira "" (desconhecido). */
    private static String prop(String key) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, key);
            return v instanceof String ? (String) v : "";
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    public String text() {
        StringBuilder b = new StringBuilder();
        b.append("ROM 308 OS: ").append(propRom == null || propRom.isEmpty() ? "não declarada (ro.308os.rom ausente)" : propRom).append('\n');
        b.append("App: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(") · ").append(BuildConfig.GIT_SHA).append(" · ");
        switch (appSource) {
            case SYSTEM_IMAGE: b.append("rodando da imagem (/system)"); break;
            case DATA_OVER_SYSTEM: b.append("ATUALIZAÇÃO em /data escondendo a cópia da imagem"); break;
            default: b.append("instalado só em /data (fora da imagem)"); break;
        }
        b.append('\n');
        if (flagsSha256 != null) b.append("Arquivo de flags SHA-256: ").append(flagsSha256, 0, 16).append("…\n");
        String m = features.mismatch(propRom);
        if (m != null) b.append("DIVERGÊNCIA: ").append(m).append('\n');
        return b.append(features.text()).toString();
    }
}
