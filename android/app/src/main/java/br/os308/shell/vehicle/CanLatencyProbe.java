package br.os308.shell.vehicle;

import android.util.Log;

import java.io.File;
import java.util.Arrays;

/**
 * CAN-01: instrumentação de latência (somente medição; não altera dados nem o tick da VehicleApi).
 * Carimbos: T0-A (onTransact do NwdCanBinderLink), T1-A (NwdCarMerger.onCarInfo), T2-A (NwdCanProvider.read),
 * T3 (BoardFeed.onVehicle, ENTRADA do feed: antes do fim do model.update), MODELO (fim do update), LAYOUT e PIXEL (APIs sem
 * chamador: reportadas "não medido" até alguém ligá-las). Canais: 0 = velocidade (renovação com evidência), 1 = campo lento
 * (temperatura externa) e 2/3/4 = TripInfo 0x33/0x34/0x35 (leitura do log -> store -> board -> modelo). Cada amostra armada tem
 * um ID de sequência por canal; amostra superada antes da entrada no board é DESCARTE (overrun), nunca pareada com tempos de outra.
 *
 * <p>Ativação: arquivo-flag {@code <getExternalFilesDir>/canlat.on} (campo: {@code adb shell touch
 * /sdcard/Android/data/br.os308.shell/files/canlat.on}; desligar com {@code rm}; no flavor eval o pacote é
 * {@code br.os308.shell.eval}). Sem pref, sem permissão, sem setprop. O flag é conferido no máximo a cada 10 s, só pelo
 * tick (nunca por quadro nem na thread do Binder); o estado é um {@code volatile boolean}: desligada, cada gancho custa
 * uma leitura de boolean.
 *
 * <p>Relógios (contrato C1): TODOS os carimbos dos ganchos são ELAPSED (conta o sono); {@code clk=elapsed} no resumo. O T0 dos
 * canais TripInfo é a publicação do log convertida para ELAPSED (hora civil da linha; não é a hora do barramento). O resumo traz
 * também civil e ELAPSED para correlacionar com o logcat. Resumo a cada 30 s na tag {@code 308os.canlat}, em {@code key=value},
 * formato {@code fmt=v2}: {@code nome=nN/p50/p90/p95/max/totalT} (N = janela do anel, T = total desde o início).
 *
 * <p>Custo desligada: cada gancho lê um {@code volatile boolean}; o arquivo-flag só é tocado por {@link #poll} (a cada 10 s).
 */
public final class CanLatencyProbe {
    public static final String TAG = "308os.canlat";
    public static final String FLAG_NAME = "canlat.on";
    static final int CAP = 256;
    static final long POLL_MS = 10_000L, SUMMARY_MS = 30_000L;

    /** Fonte do flag (injetável em teste). */
    public interface FlagSource { boolean isOn(); }

    public static final int CB_GAP = 0, SPEED_RENEW_GAP = 1, T0_T1 = 2, T0_T2_SPEED = 3, T0_T3_SPEED = 4, T2_T3 = 5,
            READ_GAP = 6, T0_T2_SLOW = 7, T0_T3_SLOW = 8;
    /** Canais e estágios (cadeia: publicação/chegada -> leitura -> entrada no board -> fim do modelo -> layout -> pixel). */
    public static final int CH_SPEED = 0, CH_SLOW = 1, CH_T33 = 2, CH_T34 = 3, CH_T35 = 4, CHANNELS = 5;
    public static final int ST_READ = 0, ST_BOARD = 1, ST_MODEL = 2, ST_LAYOUT = 3, ST_PIXEL = 4, STAGES = 5;
    static final String[] NAMES = {"cb_gap", "speed_renew_gap", "t0_t1", "t0_t2_speed", "t0_t3_speed", "t2_t3", "read_gap_t2b",
            "t0_t2_slow", "t0_t3_slow",
            "t0_model_speed", "t0_layout_speed", "t0_pixel_speed",
            "t0_model_slow", "t0_layout_slow", "t0_pixel_slow",
            "trip33_pub_read", "trip33_t0_board", "trip33_t0_model", "trip33_t0_layout", "trip33_t0_pixel",
            "trip34_pub_read", "trip34_t0_board", "trip34_t0_model", "trip34_t0_layout", "trip34_t0_pixel",
            "trip35_pub_read", "trip35_t0_board", "trip35_t0_model", "trip35_t0_layout", "trip35_t0_pixel"};
    static final String[] CH_NAMES = {"speed", "slow", "trip33", "trip34", "trip35"};

    /** Segmento (índice em NAMES) de um canal/estágio. */
    public static int seg(int ch, int stage) {
        if (ch == CH_SPEED) return stage == ST_READ ? T0_T2_SPEED : stage == ST_BOARD ? T0_T3_SPEED : 9 + (stage - ST_MODEL);
        if (ch == CH_SLOW) return stage == ST_READ ? T0_T2_SLOW : stage == ST_BOARD ? T0_T3_SLOW : 12 + (stage - ST_MODEL);
        return 15 + 5 * (ch - CH_T33) + stage;
    }

    private static final CanLatencyProbe INSTANCE = new CanLatencyProbe(true);
    /** Único campo lido nos ganchos quando desligada. */
    public static volatile boolean on;

    public static CanLatencyProbe get() { return INSTANCE; }

    /** Chamado uma vez (VehicleApi.attach). Dir nulo = sem flag. */
    public static void init(File dir) {
        if (dir == null) { INSTANCE.setSource(null); return; }
        final File f = new File(dir, FLAG_NAME);
        INSTANCE.setSource(new FlagSource() { @Override public boolean isOn() { return f.exists(); } });
    }

    private final boolean isStatic;
    private boolean selfOn;
    private FlagSource source;
    private long nextPoll = Long.MIN_VALUE, nextSummary;
    private final long[][] ring = new long[NAMES.length][CAP];
    private final int[] count = new int[NAMES.length];
    private long lastCb = -1, lastRenew = -1, lastRead = -1;
    /** Por canal: T0 da amostra armada (-1 = nenhuma) e carimbos por estágio (-1 = não alcançado). */
    private final long[] t0 = new long[CHANNELS];
    private final long[][] st = new long[CHANNELS][STAGES];
    private final long[] seq = new long[CHANNELS], drop = new long[CHANNELS], mismatch = new long[CHANNELS];
    private long overrun, callbacks, renewals, tripLines, tripRefused;

    private CanLatencyProbe(boolean isStatic) {
        this.isStatic = isStatic;
        clearSlots();
    }

    /** Instância independente do static (testes). */
    static CanLatencyProbe forTest(FlagSource s) {
        CanLatencyProbe p = new CanLatencyProbe(false);
        p.source = s;
        return p;
    }

    synchronized void setSource(FlagSource s) { source = s; }

    boolean enabled() { return isStatic ? on : selfOn; }

    private void setEnabled(boolean v) { if (isStatic) on = v; else selfOn = v; }

    /** Tick (VehicleApi.step, ~1 Hz): reavalia o flag a cada 10 s e emite o resumo a cada 30 s. */
    public void poll(long monoMs, long wallMs, long elapsedMs) {
        FlagSource s = null;
        boolean due;
        synchronized (this) {
            due = monoMs >= nextPoll;
            if (due) { nextPoll = monoMs + POLL_MS; s = source; }
        }
        String out = null;
        if (due) {
            boolean want = false;
            if (s != null) {
                try { want = s.isOn(); } catch (RuntimeException e) { want = false; }
            }
            synchronized (this) {
                if (want != enabled()) {
                    setEnabled(want);
                    if (want) { reset(); nextSummary = monoMs + SUMMARY_MS; }
                    out = want ? "start clocks=mono(elapsedRealtime),civil(currentTimeMillis),elapsed fmt=v2" : "stop";
                }
            }
        }
        if (out == null) {
            synchronized (this) {
                if (enabled() && monoMs >= nextSummary) { nextSummary = monoMs + SUMMARY_MS; out = summary(wallMs, elapsedMs); }
            }
        }
        if (out != null) Log.i(TAG, "canlat " + out);
    }

    private void clearSlots() {
        java.util.Arrays.fill(t0, -1);
        for (long[] r : st) java.util.Arrays.fill(r, -1);
    }

    private void reset() {
        for (long[] r : ring) Arrays.fill(r, 0);
        Arrays.fill(count, 0);
        lastCb = lastRenew = lastRead = -1;
        clearSlots();
        Arrays.fill(seq, 0);
        Arrays.fill(drop, 0);
        Arrays.fill(mismatch, 0);
        overrun = callbacks = renewals = tripLines = tripRefused = 0;
    }

    private void put(int seg, long v) {
        ring[seg][count[seg] % CAP] = v < 0 ? 0 : v;
        count[seg]++;
    }

    // ---- ganchos (chamadores testam CanLatencyProbe.on antes)

    /** T0-A: chegada do callback Binder. */
    public synchronized void onCallback(long monoMs) {
        if (!enabled()) return;
        callbacks++;
        if (lastCb >= 0) put(CB_GAP, monoMs - lastCb);
        lastCb = monoMs;
    }

    /** T1-A: entrada no merger; {@code t0Mono} = receivedAtMs (mono do T0). Renovação decidida pelo merger. */
    public synchronized void onMerge(long t0Mono, long t1Mono, boolean speedRenewed, boolean slowRenewed) {
        if (!enabled()) return;
        put(T0_T1, t1Mono - t0Mono);
        if (speedRenewed) {
            renewals++;
            if (lastRenew >= 0) put(SPEED_RENEW_GAP, t0Mono - lastRenew);
            lastRenew = t0Mono;
            arm(CH_SPEED, t0Mono);
        }
        if (slowRenewed) arm(CH_SLOW, t0Mono);
    }

    private void arm(int ch, long t) {
        if (t0[ch] >= 0 && st[ch][ST_BOARD] < 0) { drop[ch]++; overrun++; }   // amostra anterior superada sem chegar ao board
        seq[ch]++;
        t0[ch] = t;
        java.util.Arrays.fill(st[ch], -1);
    }

    /**
     * TripInfo: linha 0x33/0x34/0x35 ACEITA pelo leitor do log. {@code pubMono} = hora de publicação do log convertida para ELAPSED
     * (não é o instante do barramento); {@code readMono} = quando o app leu. Segmento tripNN_pub_read = atraso de leitura.
     */
    public synchronized void onTripLog(int type, long pubMono, long readMono) {
        if (!enabled()) return;
        int ch = CH_T33 + (type - 0x33);
        if (ch < CH_T33 || ch > CH_T35) return;
        tripLines++;
        arm(ch, pubMono);
        st[ch][ST_READ] = readMono;
        put(seg(ch, ST_READ), readMono - pubMono);
    }

    /** TripInfo: linha reconhecida mas recusada (pre_sessao, sem hora, futura, fora de ordem, sessão antiga). */
    public synchronized void onTripRefused() {
        if (enabled()) tripRefused++;
    }

    /** T2-A: leitura do provider (também cadência do passo, T2b). */
    public synchronized void onRead(long monoMs) {
        if (!enabled()) return;
        if (lastRead >= 0) put(READ_GAP, monoMs - lastRead);
        lastRead = monoMs;
        for (int ch = CH_SPEED; ch <= CH_SLOW; ch++) {
            if (t0[ch] >= 0 && st[ch][ST_READ] < 0) { st[ch][ST_READ] = monoMs; put(seg(ch, ST_READ), monoMs - t0[ch]); }
        }
    }

    /** T3: ENTRADA do BoardFeed.onVehicle (antes do fim do model.update; não é "modelo concluído"). */
    public synchronized void onBoard(long monoMs) {
        if (!enabled()) return;
        for (int ch = 0; ch < CHANNELS; ch++) advance(ch, ST_BOARD, -1, monoMs);
    }

    /** Fim do model.update (depois da publicação no BoardModel). Chamador: BoardFeed (principal). */
    public synchronized void onModelEnd(long monoMs) {
        if (!enabled()) return;
        for (int ch = 0; ch < CHANNELS; ch++) advance(ch, ST_MODEL, -1, monoMs);
    }

    /** Texto/layout entregue à View (medido na UI; sem chamador hoje = "não medido"). {@code seq} = ID da amostra ou -1. */
    public synchronized void onLayout(int ch, long seq, long monoMs) {
        if (enabled() && ch >= 0 && ch < CHANNELS) advance(ch, ST_LAYOUT, seq, monoMs);
    }

    /** Pixel efetivamente exibido (ex.: depois do draw/vsync; sem chamador hoje = "não medido"). */
    public synchronized void onPixel(int ch, long seq, long monoMs) {
        if (enabled() && ch >= 0 && ch < CHANNELS) advance(ch, ST_PIXEL, seq, monoMs);
    }

    /** ID de sequência da amostra atual do canal (para os ganchos de UI ligarem ao mesmo evento). */
    public synchronized long currentSeq(int ch) { return seq[ch]; }

    private void advance(int ch, int stage, long wantSeq, long mono) {
        if (t0[ch] < 0 || st[ch][stage] >= 0 || st[ch][stage - 1] < 0) return;   // só o próximo estágio da cadeia
        if (wantSeq >= 0 && wantSeq != seq[ch]) { mismatch[ch]++; return; }
        st[ch][stage] = mono;
        put(seg(ch, stage), mono - t0[ch]);
        if (stage == ST_BOARD && ch == CH_SPEED) put(T2_T3, mono - st[ch][ST_READ]);
    }

    /** {n, p50, p90, p95, max, total} em ms (janela do anel de CAP amostras; total = desde o início). */
    synchronized long[] stats(int seg) {
        int n = Math.min(count[seg], CAP);
        if (n == 0) return new long[]{0, 0, 0, 0, 0, 0};
        long[] a = Arrays.copyOf(ring[seg], n);
        Arrays.sort(a);
        return new long[]{n, a[(n - 1) / 2], a[Math.min(n - 1, (int) Math.ceil(0.9 * n) - 1)],
                a[Math.min(n - 1, (int) Math.ceil(0.95 * n) - 1)], a[n - 1], count[seg]};
    }

    synchronized String summary(long wallMs, long elapsedMs) {
        StringBuilder sb = new StringBuilder(1200);
        sb.append("sum fmt=v2 clk=elapsed civil=").append(wallMs).append(" elapsed=").append(elapsedMs).append(" cb=").append(callbacks)
                .append(" speed_renew=").append(renewals).append(" overrun=").append(overrun)
                .append(" trip_lines=").append(tripLines).append(" trip_refused=").append(tripRefused);
        for (int ch = 0; ch < CHANNELS; ch++) {
            sb.append(" ch_").append(CH_NAMES[ch]).append('=').append(seq[ch]).append('/').append(drop[ch]).append('/').append(mismatch[ch]);
        }
        for (int i = 0; i < NAMES.length; i++) {
            long[] s = stats(i);
            sb.append(' ').append(NAMES[i]).append("=n").append(s[0]).append('/').append(s[1]).append('/').append(s[2])
                    .append('/').append(s[3]).append('/').append(s[4]).append("/t").append(s[5]);
        }
        sb.append(" fmt_seg=n/p50/p90/p95/max/total_ms");
        return sb.toString();
    }

    synchronized boolean anyRecorded() {
        for (int c : count) if (c > 0) return true;
        return callbacks > 0 || renewals > 0 || tripLines > 0 || tripRefused > 0;
    }

    synchronized int total(int seg) { return count[seg]; }

    synchronized long dropped(int ch) { return drop[ch]; }
}
