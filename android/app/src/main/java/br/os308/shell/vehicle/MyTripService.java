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

    private volatile TripRepository repo;
    private volatile MyTripRecorder rec;
    /** Repositório real, sem o decorador de dono (backup/exportação precisam do tipo concreto). */
    private volatile TripRepository raw;
    /** Dono único entre processos (O-08); null = sem trava (testes que usam install direto). {@link #attach} liga a trava do processo. */
    private volatile ObdOwnership ownership;
    /** O gravador foi montado (ou ficou parado) sem ser dono: pode ter perdido viagens abertas por outro processo; remonta ao virar dono. */
    private volatile boolean stale;
    private boolean reloading;
    private volatile boolean plannedAtInstall;
    private volatile long installedAtMs;
    private KeyValueStore.Writable prefs;
    private Context app;
    private volatile boolean persistent;
    private volatile int migrated;
    private boolean attaching;

    private MyTripService() { }

    /** Abre o repositório de verdade; lança se o armazenamento estiver indisponível. */
    public interface RepoFactory { TripRepository open() throws Exception; }

    /** Resultado da escolha do repositório. */
    static final class Choice {
        final TripRepository repo;
        final boolean persistent;

        Choice(TripRepository r, boolean p) { repo = r; persistent = p; }
    }

    /** Camada pura (testável): usa o repositório aberto; se abrir falhar, cai para memória e marca NÃO persistente. */
    static Choice choose(RepoFactory f) {
        try {
            return new Choice(f.open(), true);
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "banco indisponível, usando memória: " + e);
            return new Choice(new MemoryTripRepository(), false);
        }
    }

    /** Liga o banco (idempotente, em thread de fundo: a thread principal não espera o disco). Ready só depois de pronto. */
    public synchronized void attach(Context ctx, KeyValueStore.Writable p) {
        if (rec != null || attaching || ctx == null || p == null) return;
        if (ownership == null) ownership = ObdOwnership.get();
        ownership.attachContext(ctx);   // detecção best-effort de processo legado (idempotente)
        attaching = true;
        app = ctx.getApplicationContext();
        prefs = p;
        final Context c = app;
        Thread t = new Thread(() -> {
            int[] mig = {0};
            Choice ch = choose(() -> {
                SqliteTripRepository s = new SqliteTripRepository(c);
                s.probe();   // força abrir/criar agora: se falhar, cai para memória
                // sem a trava de dono NENHUMA linha de viagem é escrita (a migração fica para um próximo início como dono)
                ObdOwnership own = ownership;
                mig[0] = own == null || own.mayRun() ? TripMigration.migrate(prefs, s) : 0;   // síncrono nesta thread
                s.setAsync(true);
                return s;
            });
            migrated = mig[0];
            persistent = ch.persistent;
            install(ch.repo);
        }, "mytrip-init");
        t.setDaemon(true);
        t.start();
    }

    // ---- reinício planejado (PREPARE_UPDATE): a viagem em andamento é retomada no processo novo, mesmo parado
    private static final String RESTART_PREFS = "308os_update", KEY_PREPARED = "prepared_elapsed", KEY_PREPARED_EPOCH = "prepared_boot_epoch";
    /** Tolerância da identidade de boot (ajuste civil acima disto = não planejado: divide a viagem, nunca funde). */
    static final long BOOT_EPOCH_TOL_MS = 10_000;

    /** Marca (síncrona: o processo morre logo depois) o PREPARE_UPDATE com o relógio desde o boot; um reboot de verdade a invalida. */
    public static void markPlannedRestart(Context c, boolean prepare) {
        if (c == null) return;
        android.content.SharedPreferences.Editor e = c.getSharedPreferences(RESTART_PREFS, Context.MODE_PRIVATE).edit();
        if (prepare) {
            long el = android.os.SystemClock.elapsedRealtime();
            e.putLong(KEY_PREPARED, el).putLong(KEY_PREPARED_EPOCH, bootEpoch(System.currentTimeMillis(), el));
        } else {
            e.remove(KEY_PREPARED).remove(KEY_PREPARED_EPOCH);
        }
        e.commit();
    }

    /** Lógica pura: marca deste boot e recente (até {@link MyTripRecorder#PLANNED_RESUME_MS}). */
    static boolean isPlannedRestart(long preparedElapsed, long nowElapsed) {
        return preparedElapsed > 0 && nowElapsed >= preparedElapsed && nowElapsed - preparedElapsed <= MyTripRecorder.PLANNED_RESUME_MS;
    }

    /** "Época do boot" = hora civil - elapsedRealtime: constante num boot (elapsed conta suspensão), muda num boot novo (PROVÁVEL; API 25). */
    static long bootEpoch(long wallMs, long elapsedMs) { return wallMs - elapsedMs; }

    /**
     * Mesmo boot E recente. elapsed sozinho não prova o mesmo boot (outro boot pode ter elapsed parecido): exige também a época do
     * boot igual (tolerância {@link #BOOT_EPOCH_TOL_MS}). Marca sem época (0) = NÃO planejada.
     */
    static boolean isPlannedRestart(long preparedElapsed, long preparedEpoch, long nowElapsed, long nowEpoch) {
        if (preparedEpoch == 0L || !isPlannedRestart(preparedElapsed, nowElapsed)) return false;
        return Math.abs(nowEpoch - preparedEpoch) <= BOOT_EPOCH_TOL_MS;
    }

    /** Lê e apaga a marca (vale uma vez). */
    private static boolean consumePlannedRestart(Context c) {
        if (c == null) return false;
        android.content.SharedPreferences sp = c.getSharedPreferences(RESTART_PREFS, Context.MODE_PRIVATE);
        long at = sp.getLong(KEY_PREPARED, 0L);
        if (at == 0L) return false;
        long ep = sp.getLong(KEY_PREPARED_EPOCH, 0L);
        sp.edit().remove(KEY_PREPARED).remove(KEY_PREPARED_EPOCH).apply();
        long el = android.os.SystemClock.elapsedRealtime();
        boolean planned = isPlannedRestart(at, ep, el, bootEpoch(System.currentTimeMillis(), el));
        Log.i(TAG, "reinício planejado: " + planned);
        return planned;
    }

    /** Testes/fallback: instala um repositório já pronto. */
    synchronized void install(TripRepository r) {
        ObdOwnership own = ownership;
        TripRepository g = own == null ? r : new OwnerGuardedTripRepository(r, own);
        MyTripRecorder nr = new MyTripRecorder(g);
        nr.setIdleTimeoutMs(idleMinutes() * 60_000L);
        try {
            boolean pl = consumePlannedRestart(app);
            nr.setPlannedRestart(pl);
            plannedAtInstall = pl;   // a marca é consumida uma vez; guardada para um gravador remontado logo depois (ver reloadRecorder)
        } catch (RuntimeException e) { Log.w(TAG, "marca de reinício: " + e); }
        installedAtMs = System.nanoTime() / 1_000_000L;
        stale = own != null && !own.mayRun();
        try {
            nr.loadOrphans(r.listOpen());
        } catch (RuntimeException e) {
            Log.w(TAG, "órfãs não lidas: " + e);
        }
        raw = r;
        repo = g;
        rec = nr;
        attaching = false;
    }

    public boolean ready() { return rec != null; }

    /** false se o banco não abriu OU alguma escrita falhou: o histórico não está sendo salvo. */
    public boolean persistent() {
        TripRepository r = repo;
        return persistent && r != null && r.healthy();
    }

    /** O histórico vive num banco em disco, mesmo que a última escrita tenha falhado. É isto que decide se apagar exige cópia. */
    public boolean onDisk() { return persistent; }

    public int migratedCount() { return migrated; }

    public TripRepository repo() { return repo; }

    private void reloadRecorderAsync() {
        synchronized (this) {
            if (reloading) return;
            reloading = true;
        }
        Thread t = new Thread(this::reloadRecorder, "mytrip-reload");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Remonta o gravador a partir das viagens ABERTAS do banco (fora da thread principal): quem virou dono agora herda a órfã do dono
     * anterior em vez de deixá-la aberta para sempre. A marca de reinício planejado já foi consumida na instalação: vale de novo só dentro
     * da janela dela.
     */
    void reloadRecorder() {
        try {
            TripRepository g = repo, rr = raw;
            if (g == null || rr == null) return;
            MyTripRecorder nr = new MyTripRecorder(g);
            nr.setIdleTimeoutMs(idleMinutes() * 60_000L);
            long age = System.nanoTime() / 1_000_000L - installedAtMs;
            nr.setPlannedRestart(plannedAtInstall && age >= 0 && age <= MyTripRecorder.PLANNED_RESUME_MS);
            nr.loadOrphans(rr.listOpen());
            synchronized (this) {
                rec = nr;
                stale = false;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "gravador não remontado: " + e);
        } finally {
            synchronized (this) { reloading = false; }
        }
    }

    /** Testes: remontagem assíncrona do gravador em andamento (reloadRecorderAsync). */
    synchronized boolean reloadingForTest() { return reloading; }

    /** Testes: trava de dono deste serviço (null = sem trava). */
    synchronized void setOwnership(ObdOwnership o) { ownership = o; }

    /** P2-10: exporta o banco para getExternalFilesDir/backup e devolve campos "trip_*" (linha k=v;k=v; ver TripBackup.REQUIRED). */
    public static String backupForUpdate(android.content.Context c, long timeoutMs) {
        MyTripService s = get();
        TripRepository r = s == null ? null : s.raw;
        java.util.Map<String, String> f;
        if (r instanceof SqliteTripRepository) {
            f = ((SqliteTripRepository) r).exportBackup(SqliteTripRepository.defaultBackupDir(c), timeoutMs);
        } else {
            f = new java.util.LinkedHashMap<>();
            f.put("trip_backup", "failed");
            f.put("trip_err", r == null ? "servico_ausente" : "repositorio_em_memoria");   // histórico não persistente: NÃO é backup
        }
        return TripBackup.line(f);
    }

    public MyTripRecorder recorder() { return rec; }

    // ---- configuração

    /** Preço por litro: valor definido > último abastecimento com preço > padrão. */
    public synchronized double pricePerL(Double lastFuelPrice) {
        double v = prefs == null ? 0 : parse(prefs.getString(KEY_PRICE, ""));
        if (v >= 0.5 && v <= 30) return v;
        return lastFuelPrice != null && lastFuelPrice >= 0.5 && lastFuelPrice <= 30 ? lastFuelPrice : DEFAULT_PRICE;
    }

    /**
     * Preço para viagens NOVAS (spec 14: padrão = "sem preço"): o definido pelo usuário, senão o do último abastecimento com preço,
     * senão null. NÃO existe preço padrão inventado aqui; {@link #pricePerL} (com o padrão editável) segue só para exibir em Configurações.
     */
    public synchronized Double tripPrice(Double lastFuelPrice) {
        double v = prefs == null ? 0 : parse(prefs.getString(KEY_PRICE, ""));
        if (v >= 0.5 && v <= 30) return v;
        return lastFuelPrice != null && lastFuelPrice >= 0.5 && lastFuelPrice <= 30 ? lastFuelPrice : null;
    }

    /** Origem de {@link #tripPrice}: "usuario", "abastecimento" ou "" (sem preço). */
    public synchronized String tripPriceSource(Double lastFuelPrice) {
        double v = prefs == null ? 0 : parse(prefs.getString(KEY_PRICE, ""));
        if (v >= 0.5 && v <= 30) return "usuario";
        return lastFuelPrice != null && lastFuelPrice >= 0.5 && lastFuelPrice <= 30 ? "abastecimento" : "";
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

    /**
     * Abastecimento lançado: com preço válido, ele passa a valer no lugar do preço digitado antes (o mais novo vence; um ajuste
     * manual posterior volta a valer). Sem preço no lançamento, nada muda.
     */
    public synchronized void onFueling(Double pricePerL) {
        if (pricePerL != null && pricePerL >= 0.5 && pricePerL <= 30) setUserPrice(0);
    }

    // ---- correção do custo de viagens encerradas (TripReprice). Tudo aqui lê/grava o banco: chamar fora da thread principal.

    public TripReprice.Plan repricePlan(long sinceMs, double newPrice) {
        TripRepository r = repo;
        return TripReprice.plan(r == null ? new java.util.ArrayList<MyTrip>() : r.listClosed(), sinceMs, newPrice);
    }

    public synchronized boolean canUndoReprice() { return prefs != null && !prefs.getString(TripReprice.KEY_UNDO, "").isEmpty(); }

    private synchronized void putUndo(String v) { if (prefs != null) prefs.putString(TripReprice.KEY_UNDO, v); }

    private synchronized String undoText() { return prefs == null ? "" : prefs.getString(TripReprice.KEY_UNDO, ""); }

    /** Cópia do banco, registro para desfazer e só então a correção. Sem cópia confirmada nada muda. @return texto para a tela. */
    public String applyReprice(Context c, long sinceMs, double newPrice) {
        TripRepository r = repo;
        if (r == null) return "Viagens indisponíveis. Nada foi alterado.";
        TripReprice.Plan p = repricePlan(sinceMs, newPrice);
        if (p.size() == 0) return "Nenhuma viagem para corrigir.";
        if (!(";" + backupForUpdate(c, 8000) + ";").contains(";trip_backup=ok;")) return "Cópia de segurança falhou. Nada foi alterado.";
        putUndo(TripReprice.encodeUndo(p, newPrice));
        int ok = TripReprice.commitAll(r, p.after);
        if (ok == 0) putUndo("");
        return ok == p.size() ? "Custo corrigido em " + ok + " viagem(ns)." : "Corrigidas " + ok + " de " + p.size() + ". Tente de novo.";
    }

    public String undoReprice() {
        TripRepository r = repo;
        if (r == null) return "Viagens indisponíveis. Nada foi alterado.";
        List<MyTrip> back = TripReprice.planUndo(undoText(), r);
        int ok = TripReprice.commitAll(r, back);
        if (ok == back.size()) putUndo("");
        return ok == back.size() ? "Custo anterior de volta em " + ok + " viagem(ns)." : "Desfeitas " + ok + " de " + back.size() + ". Tente de novo.";
    }

    /** Testes: troca o armazenamento; devolve o anterior para restaurar. */
    synchronized KeyValueStore.Writable swapPrefs(KeyValueStore.Writable p) {
        KeyValueStore.Writable old = prefs;
        prefs = p;
        return old;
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
        onTick(now, now, speed, sim, acc, est, raise, speedSrc, lastFuelPrice, null, null);
    }

    /**
     * Forma completa: {@code now} = horário civil (só registro), {@code mono} = monotônico (durações; DATA-01/TRIP-01),
     * {@code fuelMethod}/{@code fuelParams} = método e parâmetros da estimativa em vigor (null = sem estimativa neste tick).
     * Desconexão do OBD ou do Android Auto NÃO é entrada do gravador: só a ACC real, a velocidade e o timeout abrem/fecham viagem.
     */
    public void onTick(long now, long mono, Double speed, boolean sim, Boolean acc, TripEstimator est, RaiseTrip raise, String speedSrc,
                       Double lastFuelPrice, String fuelMethod, String fuelParams) {
        MyTripRecorder r = rec;
        if (r == null) return;
        ObdOwnership own = ownership;
        if (own != null) {
            if (!own.mayRun()) {   // sem a trava de dono (outra instância / liberado para atualização): gravador parado
                stale = true;
                return;
            }
            if (stale) {   // acabou de virar dono: o outro dono pode ter aberto/gravado viagens desde que este gravador foi montado
                if (r.active()) stale = false;   // este gravador está no meio de uma viagem própria: segue
                else {
                    reloadRecorderAsync();
                    return;
                }
            }
        }
        r.setPrice(tripPrice(lastFuelPrice), tripPriceSource(lastFuelPrice));   // CALC 4: sem preço do usuário/abastecimento = sem preço (custo "—")
        r.setFuelModel(fuelMethod, fuelParams);
        r.setEngineRpm(est.engineRpm());       // RPM real do tick (null = sem leitura viva): início/retomada por motor ligado
        r.setRetainedKmh(est.retainedKmh());   // velocidade CAN retida do tick (contabilidade separada; null = nenhuma)
        r.feed(now, mono, speed, sim, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(), raise, speedSrc);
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
