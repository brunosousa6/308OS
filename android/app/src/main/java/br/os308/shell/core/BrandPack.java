package br.os308.shell.core;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Pacote de marca LOCAL (marca registrada: fora do Git, não distribuir o APK com ele sem aprovação).
 * Ordem de busca por arquivo: (1) assets do APK, subpasta {@code marca/} (empacotados pelo build a partir de
 * assets_local/marca/derivados, quando a pasta existir; sem caminho Windows em runtime); (2) getExternalFilesDir/marca
 * e /sdcard/308os/marca; (3) nada: desenho neutro vetorial e sem logo.
 *
 * Arquivos: carro_home.png (foto decorativa da Home), carro_card.png (cartões pequenos), logo_leao.png (leão do topo),
 * logo_claro.png (para fundo escuro / tema noite), logo_escuro.png (para fundo claro / tema dia); logo.png é o
 * fallback legado. Decodificados UMA vez, em segundo plano, em ARGB_8888 (os PNG têm transparência real; RGB_565
 * perderia o alfa) com inSampleSize e compartilhados por todas as telas. Nenhuma foto é animada ou usada como dado.
 */
public final class BrandPack {
    private static final int PHOTO_W = 640, PHOTO_H = 360, LOGO_MAX = 256;
    private static final String ASSET_DIR = "marca";
    private static BrandPack instance;

    public interface Listener { void onBrandLoaded(); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private volatile Bitmap home, card, threeQ, lion, logoLight, logoDark, logoLegacy;
    private volatile boolean loaded;
    private volatile String source = "nenhuma";
    private String signature = "";
    private long bytes;

    private BrandPack() {}

    public static synchronized BrandPack get() {
        if (instance == null) instance = new BrandPack();
        return instance;
    }

    /** Potência de 2 mais alta que ainda deixa a imagem >= alvo (nunca reduz abaixo do necessário). */
    public static int sampleSize(int srcW, int srcH, int maxW, int maxH) {
        int s = 1;
        while (srcW / (s * 2) >= maxW && srcH / (s * 2) >= maxH) s *= 2;
        return s;
    }

    public static List<File> dirs(Context c) {
        List<File> l = new ArrayList<>();
        File app = c.getExternalFilesDir(null);
        if (app != null) l.add(new File(app, "marca"));
        l.add(new File(new File(android.os.Environment.getExternalStorageDirectory(), "308os"), "marca"));
        return l;
    }

    private static String signatureOf(List<File> dirs) {
        StringBuilder b = new StringBuilder();
        for (File d : dirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) b.append(f.getName()).append(f.length()).append(f.lastModified()).append(';');
        }
        return b.toString();
    }

    /** (Re)carrega em segundo plano se os arquivos mudaram. Chamado no onCreate; barato quando nada mudou. */
    public synchronized void refresh(Context c) {
        final List<File> dirs = dirs(c);
        final AssetManager am = c.getApplicationContext().getAssets();
        final String sig = signatureOf(dirs);
        if (loaded && sig.equals(signature)) return;
        signature = sig;
        new Thread(() -> {
            boolean[] fromAsset = new boolean[1];
            boolean[] fromFile = new boolean[1];
            Bitmap h = find(am, dirs, "carro_home.png", PHOTO_W, PHOTO_H, fromAsset, fromFile);
            Bitmap cd = find(am, dirs, "carro_card.png", PHOTO_W, PHOTO_H, fromAsset, fromFile);
            Bitmap tq = find(am, dirs, "carro_3q.png", PHOTO_W, PHOTO_H, fromAsset, fromFile);   // foto animada (PhotoCarView)
            if (h == null) h = find(am, dirs, "carro_fechado.png", PHOTO_W, PHOTO_H, fromAsset, fromFile);   // legado
            Bitmap ln = find(am, dirs, "logo_leao.png", LOGO_MAX, LOGO_MAX, fromAsset, fromFile);
            Bitmap lc = find(am, dirs, "logo_claro.png", LOGO_MAX, LOGO_MAX, fromAsset, fromFile);
            Bitmap le = find(am, dirs, "logo_escuro.png", LOGO_MAX, LOGO_MAX, fromAsset, fromFile);
            Bitmap lg = find(am, dirs, "logo.png", LOGO_MAX, LOGO_MAX, fromAsset, fromFile);
            long total = size(h) + size(cd) + size(tq) + size(ln) + size(lc) + size(le) + size(lg);
            synchronized (BrandPack.this) {
                home = h;
                card = cd;
                threeQ = tq;
                lion = ln;
                logoLight = lc;
                logoDark = le;
                logoLegacy = lg;
                bytes = total;
                source = fromAsset[0] ? (fromFile[0] ? "assets+externo" : "assets") : fromFile[0] ? "externo" : "nenhuma";
                loaded = true;
            }
            main.post(() -> {
                List<Listener> l;
                synchronized (BrandPack.this) { l = new ArrayList<>(listeners); }
                for (Listener x : l) x.onBrandLoaded();
            });
        }, "brandpack").start();
    }

    private static long size(Bitmap b) { return b == null ? 0 : b.getAllocationByteCount(); }

    private static Bitmap find(AssetManager am, List<File> dirs, String name, int maxW, int maxH, boolean[] fromAsset, boolean[] fromFile) {
        try {
            Bitmap b = decodeAsset(am, ASSET_DIR + "/" + name, maxW, maxH);
            if (b != null) { fromAsset[0] = true; return b; }
        } catch (RuntimeException | OutOfMemoryError | IOException e) {
            // asset ausente ou ruim: tenta a pasta externa
        }
        for (File d : dirs) {
            File f = new File(d, name);
            if (!f.isFile() || !f.canRead()) continue;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > 16_000_000L) continue;   // inválido/enorme
                int w = o.outWidth, h = o.outHeight;
                o = new BitmapFactory.Options();
                o.inSampleSize = sampleSize(w, h, maxW, maxH);
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                if (b != null) { fromFile[0] = true; return b; }
            } catch (RuntimeException | OutOfMemoryError e) {
                // arquivo ruim ou sem memória: cai no desenho neutro
            }
        }
        return null;
    }

    private static Bitmap decodeAsset(AssetManager am, String path, int maxW, int maxH) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = am.open(path)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > 16_000_000L) return null;
        int w = o.outWidth, h = o.outHeight;
        o = new BitmapFactory.Options();
        o.inSampleSize = sampleSize(w, h, maxW, maxH);
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = am.open(path)) { return BitmapFactory.decodeStream(in, null, o); }
    }

    public synchronized void addListener(Listener l) { listeners.add(l); }

    public synchronized void removeListener(Listener l) { listeners.remove(l); }

    public boolean loaded() { return loaded; }

    /** Foto decorativa da Home (nunca animada, nunca dado). */
    public Bitmap home() { return home; }

    /** Foto 3/4 real recortada (fundo transparente) usada pela PhotoCarView; null se ausente. */
    public Bitmap threeQuarter() { return threeQ; }

    /** Foto para cartões pequenos (cai na foto da Home). */
    public Bitmap card() { return card != null ? card : home; }

    /** Leão pequeno (topo). */
    public Bitmap lion() { return lion; }

    /** Logo para o tema: claro no noite, escuro no dia; cai no outro/legado. */
    public Bitmap logo(boolean night) {
        Bitmap b = night ? logoLight : logoDark;
        if (b == null) b = logoLegacy;
        if (b == null) b = night ? logoDark : logoLight;
        return b;
    }

    /** Logo para fundo escuro (abertura). */
    public Bitmap logo() { return logo(true); }

    public boolean hasPhotos() { return home != null; }

    /** Origem dos arquivos carregados: assets, externo, assets+externo ou nenhuma. */
    public String source() { return source; }

    /** Soma de getAllocationByteCount das imagens da marca (para medir memória). */
    public long bytes() { return bytes; }
}
