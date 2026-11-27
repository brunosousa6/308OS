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
        public Transport(String m) { super(m); }
        public Transport(String m, Throwable c) { super(m, c); }
    }

    public static final class Timeout extends ObdException {
        public Timeout(String m) { super(m); }
    }

    public static final class Replay extends ObdException {
        public Replay(String m) { super(m); }
        public Replay(String m, Throwable c) { super(m, c); }
    }
}
