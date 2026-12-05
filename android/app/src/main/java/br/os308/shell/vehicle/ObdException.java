package br.os308.shell.vehicle;

/** Erros do provider OBD-II (paridade com toolkit/obd_elm.py: ObdError e subclasses). */
public class ObdException extends RuntimeException {
    public ObdException(String m) { super(m); }
    public ObdException(String m, Throwable c) { super(m, c); }

    /** Comando fora da lista fechada (somente leitura, modo 01). Levantado antes de qualquer E/S. */
    public static final class Blocked extends ObdException {
        public Blocked(String m) { super(m); }
    }

    public static final class Transport extends ObdException {
        private final ObdCause cause;
        private boolean abandoned;

        public Transport(String m) { super(m); this.cause = ObdCause.classify(m); }
        public Transport(String m, Throwable c) { super(m, c); this.cause = causeOf(m, c); }
        public Transport(String m, ObdCause cause) { super(m); this.cause = cause == null ? ObdCause.classify(m) : cause; }
        public Transport(String m, Throwable c, ObdCause cause) { super(m, c); this.cause = cause == null ? causeOf(m, c) : cause; }

        /**
         * Marca: um prazo esgotou e deixou a operação de socket VIVA (thread abandonada). Diferente de recusar uma operação
         * nova por já haver uma pendente. O enlace só sai de BLOCKED com a pendente de volta E a quarentena vencida (ou nova geração de ACC/GOC como atalho).
         */
        public Transport abandoned() {
            this.abandoned = true;
            return this;
        }

        public boolean isAbandoned() { return abandoned; }

        /** Causa tipada (nunca null). */
        public ObdCause obdCause() { return cause; }

        private static ObdCause causeOf(String m, Throwable c) {
            ObdCause k = ObdCause.classify(m);
            if (k == ObdCause.UNKNOWN && c instanceof TimedConnect.Failure) return ((TimedConnect.Failure) c).cause;
            return k;
        }
    }

    public static final class Timeout extends ObdException {
        private final boolean nothingSent;

        public Timeout(String m) { super(m); this.nothingSent = false; }

        /** {@code nothingSent}: nenhum byte do comando foi escrito (adaptador sem '>' da anterior): não é falha do PID. */
        public Timeout(String m, boolean nothingSent) { super(m); this.nothingSent = nothingSent; }

        public boolean isNothingSent() { return nothingSent; }
    }

    public static final class Replay extends ObdException {
        public Replay(String m) { super(m); }
        public Replay(String m, Throwable c) { super(m, c); }
    }
}
