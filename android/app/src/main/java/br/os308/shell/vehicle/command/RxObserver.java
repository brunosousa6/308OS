package br.os308.shell.vehicle.command;

/**
 * Lado de RECEPÇÃO observável da consulta. O 308 OS não lê a UART: a resposta da caixa só chega pelo log da NWD
 * (canapp_debug=1 + READ_LOGS), pelo caminho já existente (NwdTripLog -> NwdTripStore). Esta interface só LÊ esse caminho; nada aqui
 * grava dado no store. {@link #nowMs()} está na MESMA base monotônica dos carimbos das chegadas.
 */
public interface RxObserver {
    long nowMs();

    Health health();

    /** Última chegada do tipo, com os carimbos do store (null = nunca chegou). */
    Arrival latest(RaiseTripQuery q);

    /** Chegada de um quadro no log. */
    final class Arrival {
        public final String hex;
        /** Estimativa monotônica da publicação no log da NWD. */
        public final long publishedMs;
        /** Quando o app leu a linha. */
        public final long readMs;
        public final boolean simulated, restored;

        Arrival(String hex, long publishedMs, long readMs, boolean simulated, boolean restored) {
            this.hex = hex;
            this.publishedMs = publishedMs;
            this.readMs = readMs;
            this.simulated = simulated;
            this.restored = restored;
        }
    }

    /** Saúde do caminho de RX. Tudo que não for positivo e conhecido bloqueia. */
    final class Health {
        /** Idade máxima do último quadro Raise REAL visto nesta execução para aceitar o RX como funcional (ajustar em campo). */
        public static final long MAX_LIVE_FRAME_AGE_MS = 600_000L;

        public final Tri readerRunning, logcatAlive, readLogsGranted;
        /** Valor LITERAL de canapp_debug ("1", "0", "ausente", "não lido"...) ou null se não lido. */
        public final String canappDebug;
        /** Idade do último quadro real (não simulado, não restaurado) visto; -1 = nenhum nesta execução. */
        public final long liveFrameAgeMs;

        Health(Tri readerRunning, Tri logcatAlive, Tri readLogsGranted, String canappDebug, long liveFrameAgeMs) {
            this.readerRunning = readerRunning;
            this.logcatAlive = logcatAlive;
            this.readLogsGranted = readLogsGranted;
            this.canappDebug = canappDebug;
            this.liveFrameAgeMs = liveFrameAgeMs;
        }

        /** Motivo concreto de o RX não ser observável, ou null se funcional. */
        public String blocker() {
            if (readerRunning != Tri.TRUE) return "leitor do log da NWD " + (readerRunning == Tri.FALSE ? "parado" : "em estado desconhecido");
            if (logcatAlive != Tri.TRUE) return "processo logcat " + (logcatAlive == Tri.FALSE ? "inativo" : "em estado desconhecido");
            if (readLogsGranted != Tri.TRUE) return "READ_LOGS " + (readLogsGranted == Tri.FALSE ? "não concedida" : "desconhecida");
            if (!"1".equals(canappDebug)) return "canapp_debug = " + (canappDebug == null ? "não lido" : canappDebug) + " (precisa ser 1)";
            if (liveFrameAgeMs < 0) return "nenhum quadro Raise real observado nesta execução (log da NWD pode estar inativo)";
            if (liveFrameAgeMs > MAX_LIVE_FRAME_AGE_MS) return "último quadro Raise real há " + liveFrameAgeMs / 1000 + " s (log possivelmente parado)";
            return null;
        }
    }
}
