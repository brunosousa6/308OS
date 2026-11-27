package br.os308.shell.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Pacote de marca LOCAL (não versionado: marca registrada). Procura em getExternalFilesDir(null)/marca/ e em
 * /sdcard/308os/marca/ (esta só se o sistema permitir a leitura): logo.png, carro_fechado.png,
 * carro_porta_aberta_{motorista,passageiro,traseira_esq,traseira_dir,porta_malas}.png e a sequência opcional
 * porta_motorista_00..NN.png. Sem arquivos = desenho vetorial neutro e sem logo.
 * Bitmaps são decodificados UMA vez (RGB_565 para fotos, inSampleSize) em segundo plano e compartilhados por todas
 * as telas, inclusive após recreate().
 */
public final class BrandPack {
    public static final String[] DOOR_FILES = {"motorista", "passageiro", "traseira_esq", "traseira_dir", "porta_malas", "capo"};
    private static final int PHOTO_W = 640, PHOTO_H = 360, LOGO_MAX = 256, MAX_SEQ = 24;
    private static BrandPack instance;

    public interface Listener { void onBrandLoaded(); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private volatile Bitmap closed, logo;
    private volatile Bitmap[] open = new Bitmap[ThemeSpec.DOORS.length];
    private volatile Bitmap[] seq = new Bitmap[0];
    private volatile boolean loaded;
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
        final String sig = signatureOf(dirs);
        if (loaded && sig.equals(signature)) return;
        signature = sig;
        new Thread(() -> {
            Bitmap cl = find(dirs, "carro_fechado.png", PHOTO_W, PHOTO_H, true);
            Bitmap[] op = new Bitmap[ThemeSpec.DOORS.length];
            for (int i = 0; i < op.length; i++) op[i] = find(dirs, "carro_porta_aberta_" + DOOR_FILES[i] + ".png", PHOTO_W, PHOTO_H, true);
            Bitmap lg = find(dirs, "logo.png", LOGO_MAX, LOGO_MAX, false);
            List<Bitmap> sq = new ArrayList<>();
            for (int i = 0; i < MAX_SEQ; i++) {
                Bitmap b = find(dirs, String.format(java.util.Locale.US, "porta_motorista_%02d.png", i), PHOTO_W, PHOTO_H, true);
                if (b == null) break;
                sq.add(b);
            }
            long total = size(cl) + size(lg);
            for (Bitmap b : op) total += size(b);
            for (Bitmap b : sq) total += size(b);
            synchronized (BrandPack.this) {
                closed = cl;
                open = op;
                logo = lg;
                seq = sq.toArray(new Bitmap[0]);
                bytes = total;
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

    private static Bitmap find(List<File> dirs, String name, int maxW, int maxH, boolean photo) {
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
                o.inPreferredConfig = photo ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
                Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                if (b != null) return b;
            } catch (RuntimeException | OutOfMemoryError e) {
                // arquivo ruim ou sem memória: cai no desenho neutro
            }
        }
        return null;
    }

    public synchronized void addListener(Listener l) { listeners.add(l); }

    public synchronized void removeListener(Listener l) { listeners.remove(l); }

    public boolean loaded() { return loaded; }
    public Bitmap closed() { return closed; }
    public Bitmap logo() { return logo; }
    public Bitmap[] sequence() { return seq; }

    /** Foto com a porta `doorIdx` (índice em ThemeSpec.DOORS) aberta, ou null. */
    public Bitmap open(int doorIdx) { return doorIdx >= 0 && doorIdx < open.length ? open[doorIdx] : null; }

    public boolean hasPhotos() { return closed != null; }

    /** Soma de getAllocationByteCount das imagens da marca (para medir memória). */
    public long bytes() { return bytes; }
}
