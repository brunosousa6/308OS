package br.os308.shell.vehicle;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import br.os308.shell.core.KeyValueStore;

/**
 * Ligação do gravador de "Minha viagem" com o app: banco SQLite, migração do histórico antigo, recuperação de viagem órfã,
 * preço por litro/timeout (Prefs) e exportação CSV. Singleton leve; só funciona depois de {@link #attach}. Sem banco
 * (falha ao abrir) usa memória e {@link #persistent()} = false (a tela avisa). Chamado pelo {@link BoardFeed} a cada tick.
 */
public final class MyTripService {
    private static final String TAG = "308os.mytrip";
    public static final String KEY_PRICE = "mytrip_price_l", KEY_IDLE_MIN = "mytrip_idle_min";
    /** Preço padrão (R$/L): PREMISSA editável, não leitura; vale quando não há abastecimento com preço nem valor definido. */
    public static final double DEFAULT_PRICE = 6.00;
    public static final int[] IDLE_CHOICES_MIN = {15, 30, 60, 120, 240};

    private static final MyTripService I = new MyTripService();

    public static MyTripService get() { return I; }

    private TripRepository repo;
    private MyTripRecorder rec;
    private KeyValueStore.Writable prefs;
    private Context app;
    private boolean persistent;
    private int migrated;

    private MyTripService() { }

    /** Liga o banco (idempotente). Chamar com o Context da aplicação e as Prefs. */
    public synchronized void attach(Context ctx, KeyValueStore.Writable p) {
        if (rec != null || ctx == null || p == null) return;
        app = ctx.getApplicationContext();
        prefs = p;
        TripRepository r;
        try {
            SqliteTripRepository s = new SqliteTripRepository(app);
            migrated = TripMigration.migrate(p, s);   // síncrono
            s.setAsync(true);
            r = s;
            persistent = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "banco indisponível, usando memória: " + e);
            r = new MemoryTripRepository();
            persistent = false;
        }
        install(r);
    }

    /** Testes/fallback: instala um repositório já pronto. */
    synchronized void install(TripRepository r) {
        repo = r;
        rec = new MyTripRecorder(r);
        rec.setIdleTimeoutMs(idleMinutes() * 60_000L);
        try {
            rec.loadOrphans(r.listOpen());
        } catch (RuntimeException e) {
            Log.w(TAG, "órfãs não lidas: " + e);
        }
    }

    public boolean ready() { return rec != null; }

    public boolean persistent() { return persistent; }

    public int migratedCount() { return migrated; }

    public TripRepository repo() { return repo; }

    public MyTripRecorder recorder() { return rec; }

    // ---- configuração

    /** Preço por litro: valor definido > último abastecimento com preço > padrão. */
    public synchronized double pricePerL(Double lastFuelPrice) {
        double v = prefs == null ? 0 : parse(prefs.getString(KEY_PRICE, ""));
        if (v >= 0.5 && v <= 30) return v;
        return lastFuelPrice != null && lastFuelPrice >= 0.5 && lastFuelPrice <= 30 ? lastFuelPrice : DEFAULT_PRICE;
    }

    /** "usuario" | "abastecimento" | "padrao". */
    public synchronized String priceSource(Double lastFuelPrice) {
        double v = prefs == null ? 0 : parse(prefs.getString(KEY_PRICE, ""));
        if (v >= 0.5 && v <= 30) return "usuario";
        return lastFuelPrice != null && lastFuelPrice >= 0.5 && lastFuelPrice <= 30 ? "abastecimento" : "padrao";
    }

    /** Preço definido pelo usuário (0 = não definido). */
    public synchronized double userPrice() { return prefs == null ? 0 : Math.max(0, parse(prefs.getString(KEY_PRICE, ""))); }

    public synchronized void setUserPrice(double p) {
        if (prefs != null) prefs.putString(KEY_PRICE, p >= 0.5 && p <= 30 ? String.format(Locale.US, "%.2f", p) : "");
    }

    private static double parse(String s) {
        try {
            return s == null || s.isEmpty() ? 0 : Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public synchronized int idleMinutes() {
        int m = prefs == null ? 30 : prefs.getInt(KEY_IDLE_MIN, 30);
        return m < 5 || m > 24 * 60 ? 30 : m;
    }

    public synchronized void setIdleMinutes(int m) {
        if (prefs != null) prefs.putInt(KEY_IDLE_MIN, m);
        if (rec != null) rec.setIdleTimeoutMs(m * 60_000L);
    }

    // ---- tick

    /** Chamado pelo BoardFeed a cada atualização (thread principal). {@code sim}: algum dado deste instante é simulado. */
    public void onTick(long now, Double speed, boolean sim, Boolean acc, TripEstimator est, RaiseTrip raise, String speedSrc,
                       Double lastFuelPrice) {
        MyTripRecorder r = rec;
        if (r == null) return;
        r.setPrice(pricePerL(lastFuelPrice), priceSource(lastFuelPrice));
        r.feed(now, speed, sim, acc, est.distKm(), est.fuelL(), est.baseKm(), raise, speedSrc);
    }

    // ---- CSV

    /** Resultado da exportação: arquivo ou null + mensagem. */
    public static final class Export {
        public final File file;
        public final String message;

        Export(File f, String m) { file = f; message = m; }
    }

    /**
     * Grava o CSV de todas as viagens reais. Tenta /sdcard/308os/viagens (só se já gravável: o app NÃO pede permissão de
     * armazenamento) e cai para a pasta do app (getExternalFilesDir/viagens, legível por adb pull).
     */
    public Export exportCsv() {
        if (repo == null || app == null) return new Export(null, "Viagens indisponíveis");
        List<MyTrip> l = repo.listClosed();
        if (l.isEmpty()) return new Export(null, "Nenhuma viagem para exportar");
        String csv = TripCsv.build(l, TimeZone.getDefault());
        String name = "viagens_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".csv";
        File shared = new File(new File(android.os.Environment.getExternalStorageDirectory(), "308os"), "viagens");
        File own = app.getExternalFilesDir(null);
        File[] dirs = {shared, own == null ? null : new File(own, "viagens")};
        for (File d : dirs) {
            if (d == null) continue;
            try {
                if (!d.isDirectory() && !d.mkdirs()) continue;
                File f = new File(d, name);
                FileOutputStream o = new FileOutputStream(f);
                try {
                    o.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});   // BOM: o Excel abre em UTF-8
                    o.write(csv.getBytes(StandardCharsets.UTF_8));
                    o.getFD().sync();
                } finally {
                    o.close();
                }
                return new Export(f, l.size() + " viagem(ns) exportadas para " + f.getAbsolutePath());
            } catch (IOException | SecurityException e) {
                Log.w(TAG, "CSV em " + d + " falhou: " + e.getMessage());
            }
        }
        return new Export(null, "Não foi possível gravar o CSV");
    }
}
