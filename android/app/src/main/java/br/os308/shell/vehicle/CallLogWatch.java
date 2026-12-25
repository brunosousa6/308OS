package br.os308.shell.vehicle;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Aviso antecipado de chamada para o OBD Bluetooth, lido do logcat do daemon da NWD (tag {@code nwdbt}, somente leitura).
 *
 * <p>Motivo: com o daemon em chamada (estado 1 ou 2), a primeira escrita no SPP o derruba, por um formato inválido no próprio log dele
 * ({@code "talking(%), skip obd data %s"}; docs/research/BT_CHAMADA_OBD_20261225.md). Na chamada FEITA, {@code key_bt_state} só muda
 * 126 a 315 ms depois disso (3 chamadas, 2026-12-05), e o OBD escreve antes. A linha {@code callsetup} sai no mesmo ms.
 *
 * <p>Só ANTECIPA a pausa: quem confirma, mantém e encerra continua sendo {@code key_bt_state} ({@link CallMonitor}). Se a leitura
 * seguinte ainda disser "sem chamada", o assentamento de 10 s do {@link CallGuard} segura o OBD até a chave mudar.
 *
 * <p>Privacidade: a mesma tag traz número e nome. A linha é comparada e descartada; nenhum texto dela é guardado nem registrado.
 */
final class CallLogWatch implements Runnable {
    static final String[] CMD = {"logcat", "-v", "brief", "-T", "1", "-s", "nwdbt:E"};
    static final long IDLE_MS = 5000, MIN_BACKOFF_MS = 1000, MAX_BACKOFF_MS = 30_000;
    private static Thread thread;

    private final NwdTripLog.Source src;
    private final CallGuard guard;
    private final MonoClock clock;
    private final CallMonitor.Needed needed;

    CallLogWatch(NwdTripLog.Source src, CallGuard guard, MonoClock clock, CallMonitor.Needed needed) {
        this.src = src;
        this.guard = guard;
        this.clock = clock;
        this.needed = needed;
    }

    /** Liga uma vez por processo. Sem READ_LOGS nada inicia: vale só o {@link CallMonitor}, como antes. */
    static synchronized void start(Context c, CallMonitor.Needed needed) {
        if (thread != null || !NwdTripLog.granted(c)) return;
        thread = new Thread(new CallLogWatch(new NwdTripLog.LogcatSource(CMD, new NwdTripLog.ProcessSlot()), CallGuard.shared(),
                MonoClock.SYSTEM, needed), "obd-call-log");
        thread.setDaemon(true);
        thread.start();
    }

    /** Estado anunciado pela linha, ou null. Só os textos exatos vistos em campo; o resto (inclusive {@code +CLCC}) não casa. */
    static CallState parse(String line) {
        if (line == null) return null;
        if (line.contains("CIEV----callsetup = 2 ")) return CallState.DIALING;
        if (line.contains("CIEV----callsetup = 1 ")) return CallState.RINGING;
        if (line.contains("hfp_query_clcc_delay") && (line.contains("talking[1]") || line.contains("talking[2]"))) return CallState.ACTIVE;
        return null;
    }

    /** Lê até o fim do fluxo. Devolve quantas linhas chegaram. */
    int read(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 1024);
        int n = 0;
        for (String l; (l = r.readLine()) != null; n++) {
            CallState s = parse(l);
            if (s == null || !needed.needed()) continue;
            int before = guard.episodes();
            guard.onState(s, clock.nowMs());
            if (guard.episodes() != before) android.util.Log.i("308os.obd", "chamada avisada pelo registro da NWD: " + s);
        }
        return n;
    }

    /** Sessão que durou zera a espera; a que cai logo dobra, mesmo tendo entregado linhas. */
    static long nextBackoff(long backoff, long livedMs) {
        return livedMs >= MAX_BACKOFF_MS ? MIN_BACKOFF_MS : Math.min(MAX_BACKOFF_MS, backoff * 2);
    }

    @Override public void run() {
        long backoff = MIN_BACKOFF_MS;
        while (!Thread.currentThread().isInterrupted()) {
            long wait = IDLE_MS;
            if (needed.needed()) {
                long from = clock.nowMs();
                try {
                    read(src.open());
                } catch (IOException | RuntimeException e) {
                    // só o tipo: a mensagem poderia trazer texto da linha
                    android.util.Log.w("308os.obd", "aviso de chamada pelo registro parou: " + e.getClass().getSimpleName());
                } finally {
                    src.close();
                }
                backoff = nextBackoff(backoff, clock.nowMs() - from);
                wait = backoff;
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}
