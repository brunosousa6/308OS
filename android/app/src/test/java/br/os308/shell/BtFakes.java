package br.os308.shell;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.SppConnector;
import br.os308.shell.vehicle.TimedConnect;

/**
 * Fakes do enlace Bluetooth (SINTÉTICOS): relógio falso e execução controlada. Nenhum teste espera tempo real: uma operação
 * "presa" é uma operação ENFILEIRADA que só roda quando o teste manda; a espera do prazo avança o relógio falso.
 */
final class BtFakes {
    private BtFakes() { }

    /** {@link TimedConnect.Env} determinística: sem threads. */
    static class FakeEnv implements TimedConnect.Env {
        final FakeMono clk;
        /** true: a próxima operação fica presa (enfileirada) até {@link #runQueued()}. */
        boolean defer;
        final Deque<Runnable> queue = new ArrayDeque<>();
        int starts;

        FakeEnv(FakeMono clk) { this.clk = clk; }

        @Override public void start(Runnable r, String name) {
            starts++;
            if (defer) queue.add(r); else r.run();
        }

        @Override public boolean await(TimedConnect.Flight f, long ms) {
            if (f.isDone()) return true;
            clk.advance(ms);
            return f.isDone();
        }

        /** A operação presa "volta" (callback tardio). */
        void runQueued() { while (!queue.isEmpty()) queue.poll().run(); }
    }

    /** Socket RFCOMM falso. */
    static final class FakeRaw implements SppConnector.RawSocket {
        IOException connectErr;
        IOException writeErr;
        int connects, closes;
        boolean eof;
        final ByteArrayOutputStream written = new ByteArrayOutputStream();
        final ByteArrayOutputStream toRead = new ByteArrayOutputStream();
        private int readPos;

        @Override public void connect() throws IOException {
            connects++;
            if (connectErr != null) throw connectErr;
        }

        @Override public InputStream in() {
            return new InputStream() {
                @Override public int available() { return eof ? 1 : toRead.size() - readPos; }

                @Override public int read() {
                    if (eof) return -1;
                    return readPos < toRead.size() ? toRead.toByteArray()[readPos++] & 0xFF : -1;
                }

                @Override public int read(byte[] b) {
                    if (eof) return -1;
                    byte[] all = toRead.toByteArray();
                    int n = Math.min(b.length, all.length - readPos);
                    System.arraycopy(all, readPos, b, 0, n);
                    readPos += n;
                    return n;
                }
            };
        }

        @Override public OutputStream out() {
            return new OutputStream() {
                @Override public void write(int b) throws IOException {
                    if (writeErr != null) throw writeErr;
                    written.write(b);
                }
            };
        }

        @Override public void close() { closes++; }
    }

    /** Conector que passa pelo SppConnector (prazo + single-flight) com sockets falsos entregues em fila. */
    static final class FakeConnector implements BluetoothTransport.Connector {
        final TimedConnect flight;
        final List<FakeRaw> raws = new ArrayList<>();
        final List<Boolean> secureFlags = new ArrayList<>();
        /** Roda depois do connect e antes de devolver o enlace (ex.: nova geração no meio do open). */
        Runnable afterConnect;
        int opens;

        FakeConnector(TimedConnect flight) { this.flight = flight; }

        FakeRaw add(FakeRaw r) {
            raws.add(r);
            return r;
        }

        @Override public BluetoothTransport.Link open(String address, boolean secure, int timeoutMs) throws IOException {
            opens++;
            secureFlags.add(secure);
            FakeRaw raw = opens <= raws.size() ? raws.get(opens - 1) : new FakeRaw();
            if (opens > raws.size()) raws.add(raw);
            BluetoothTransport.Link l = SppConnector.connect(raw, flight, timeoutMs, "");
            if (afterConnect != null) afterConnect.run();
            return l;
        }
    }
}
