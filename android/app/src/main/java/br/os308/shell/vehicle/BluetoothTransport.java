package br.os308.shell.vehicle;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothSocket;
import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Transporte ELM327 por Bluetooth clássico (SPP/RFCOMM, UUID 00001101-...). NÃO VERIFICADO em hardware.
 * Usa SOMENTE dispositivos JÁ PAREADOS: não pareia, não faz discovery (cancela se houver), não liga/desliga o
 * Bluetooth do sistema. NUNCA na UI thread. O MAC completo não aparece em describe() nem em mensagens de erro.
 * Toda escrita continua passando por {@link ElmTransport#sendLine} / {@link ObdGuard} (somente leitura, ADR-004).
 */
public final class BluetoothTransport extends ElmTransport {
    public static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 10000;
    private static final Pattern MAC = Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");
    private static final long POLL_MS = 15;

    /** Uma conexão aberta (socket RFCOMM ou fake de teste). */
    public interface Link {
        InputStream in() throws IOException;

        OutputStream out() throws IOException;

        void close();
    }

    /** Abre uma conexão; secure=false usa o registro de serviço "inseguro" (fallback). */
    public interface Connector {
        Link open(String address, boolean secure, int timeoutMs) throws IOException;
    }

    private final String address;
    private final Connector connector;
    private final int connectTimeoutMs;
    private final TimedConnect flight;
    private volatile Link link;
    /** Geração do enlace: cresce a cada ciclo de ACC/reinício da GOC; resultado de geração antiga é descartado. */
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();

    /** Conector do sistema (BluetoothAdapter). Nada conecta na construção. */
    public BluetoothTransport(String address) {
        this(address, DEFAULT_CONNECT_TIMEOUT_MS, TimedConnect.forKey(String.valueOf(address).toUpperCase(Locale.ROOT)));
    }

    private BluetoothTransport(String address, int connectTimeoutMs, TimedConnect flight) {
        this(address, new SystemConnector(flight), connectTimeoutMs, flight);
    }

    public BluetoothTransport(String address, Connector connector, int connectTimeoutMs) {
        this(address, connector, connectTimeoutMs, new TimedConnect());
    }

    /** {@code flight}: operações de socket com prazo e single-flight (compartilhada com o conector, se ele usar uma). */
    public BluetoothTransport(String address, Connector connector, int connectTimeoutMs, TimedConnect flight) {
        if (!isValidAddress(address)) throw new IllegalArgumentException("endereco Bluetooth invalido");
        this.address = address.toUpperCase(Locale.ROOT);
        this.connector = connector;
        this.connectTimeoutMs = connectTimeoutMs;
        this.flight = flight;
    }

    /** Nova geração (ACC/reinício da GOC): resultados pendentes de gerações antigas serão descartados. */
    public long newGeneration() { return generation.incrementAndGet(); }

    public long generation() { return generation.get(); }

    /** Uma operação de socket abandonada ainda não voltou: nada novo é iniciado (estado BLOCKED do enlace). */
    public boolean isBlocked() { return flight.isBlocked(); }

    public TimedConnect flight() { return flight; }

    /**
     * Chamada telefônica começou (qualquer thread): ARMA o aborto pegajoso (rápido, sem I/O de socket): nenhum connect/escrita novo
     * nasce, nem o que já passou do preflight e ainda não tem Flight; a geração nova descarta um connect que volte tarde. Devolve
     * o socket do connect pendente para quem chama fechar em thread própria (null = nada pendente). Depois chame {@link #close()}.
     */
    public java.io.Closeable armAbortForCall() {
        generation.incrementAndGet();
        return flight.armAbort();
    }

    /** {@link #armAbortForCall()} + fecha tudo na thread atual (pode bloquear na GOC). */
    public void abortForCall() {
        java.io.Closeable c = armAbortForCall();
        if (c != null) TimedConnect.quietClose(c);
        close();
    }

    /** Fim do assentamento: connects voltam a ser permitidos (só o provedor, depois de conferir que não há chamada). */
    public void rearmAfterCall() { flight.rearm(); }

    /** Validação própria (BluetoothAdapter.checkBluetoothAddress devolve false na JVM de teste). */
    public static boolean isValidAddress(String a) { return a != null && MAC.matcher(a).matches(); }

    /** "AA:BB:CC:DD:EE:FF" -> "**:**:**:**:EE:FF" (só os 2 últimos octetos). */
    public static String maskAddress(String a) {
        if (!isValidAddress(a)) return "**:**:**:**:**:**";
        String u = a.toUpperCase(Locale.ROOT);
        return "**:**:**:**:" + u.substring(12);
    }

    @Override public boolean isSimulated() { return false; }
    @Override public String kind() { return "bt"; }
    @Override public String describe() { return "bt:" + maskAddress(address); }
    public boolean isConnected() { return link != null; }

    private String clean(Throwable t) {
        String m = String.valueOf(t);
        return m.replace(address, maskAddress(address)).replace(address.toLowerCase(Locale.ROOT), maskAddress(address));
    }

    private static void assertBackground() {
        Looper main = Looper.getMainLooper();
        if (main != null && Looper.myLooper() == main)
            throw new ObdException.Transport("BluetoothTransport nao pode ser usado na UI thread");
    }

    @Override public void open() {
        assertBackground();
        if (link != null) return;
        if (flight.isAborted()) throw new ObdException.Transport("chamada ativa: connect cancelado", ObdCause.CANCELLED);
        if (flight.isBlocked())   // nada de connect por cima de uma operação abandonada ainda viva
            throw new ObdException.Transport("operacao anterior ainda pendente (" + flight.pendingWhat() + ") em "
                    + maskAddress(address), ObdCause.PENDING_BLOCKED);
        final long gen = generation.get();
        Link l;
        try {
            l = connector.open(address, true, connectTimeoutMs);
        } catch (ObdException.Transport ex) {
            throw ex; // Bluetooth desligado/ausente/nao pareado: nao adianta tentar o registro inseguro
        } catch (IOException | RuntimeException ex1) {
            ObdCause k1 = failureCause(ex1);
            if (k1 == ObdCause.CANCELLED)
                throw new ObdException.Transport("conexao cancelada para " + maskAddress(address), ex1, ObdCause.CANCELLED);
            if (flight.isBlocked() || (ex1 instanceof TimedConnect.Failure && ((TimedConnect.Failure) ex1).blocked)) {
                ObdException.Transport bt = new ObdException.Transport("nao foi possivel conectar a " + maskAddress(address)
                        + " (seguro: " + clean(ex1) + "; inseguro: nao tentado, operacao pendente)", ex1, ObdCause.PENDING_BLOCKED);
                if (leftPending(ex1)) bt.abandoned();      // este prazo deixou a thread viva (não é só recusa de entrada)
                throw bt;
            }
            // O registro inseguro só é tentado depois de uma RECUSA IMEDIATA do seguro (comportamento original). Depois de
            // prazo estourado, EOF ou fechamento pela central o socket seguro acabou de ser fechado e a GOC ainda não devolveu
            // a vaga SPP: um segundo connect agora a prenderia ("all clients are connected").
            if (ex1 instanceof TimedConnect.Failure || k1 == ObdCause.EOF || k1 == ObdCause.PEER_CLOSED) {
                throw new ObdException.Transport("nao foi possivel conectar a " + maskAddress(address) + " (seguro: " + clean(ex1)
                        + "; inseguro: nao tentado, o seguro nao foi recusado de imediato)", ex1, k1);
            }
            try {
                l = connector.open(address, false, connectTimeoutMs);
            } catch (IOException | RuntimeException ex2) {
                ObdException.Transport bt = new ObdException.Transport("nao foi possivel conectar a " + maskAddress(address)
                        + " (seguro: " + clean(ex1) + "; inseguro: " + clean(ex2) + ")", ex2, causeOf(ex1, ex2));
                if (leftPending(ex2)) bt.abandoned();      // o segundo connect também pode ter deixado a thread viva
                throw bt;
            }
        }
        if (gen != generation.get()) {   // callback tardio de geração antiga: não adota o socket
            closeLink(l);
            throw new ObdException.Transport("resultado de geracao antiga descartado", ObdCause.STALE_GENERATION);
        }
        link = l;
    }

    /** O prazo desta falha esgotou e a thread abandonada continua viva (≠ recusa por já haver uma pendente). */
    private static boolean leftPending(Throwable t) {
        return t instanceof TimedConnect.Failure && ((TimedConnect.Failure) t).blocked
                && ((TimedConnect.Failure) t).cause != ObdCause.PENDING_BLOCKED
                && ((TimedConnect.Failure) t).cause != ObdCause.CANCELLED;
    }

    /** Causa tipada primeiro (Failure); só sem ela, o texto. */
    private static ObdCause failureCause(Throwable t) {
        if (t instanceof TimedConnect.Failure) return ((TimedConnect.Failure) t).cause;
        return ObdCause.classify(String.valueOf(t));
    }

    private static ObdCause causeOf(Throwable a, Throwable b) {
        if (b instanceof TimedConnect.Failure) return ((TimedConnect.Failure) b).cause;
        ObdCause k = ObdCause.classify(String.valueOf(b));
        if (k == ObdCause.UNKNOWN) k = failureCause(a);
        return k;
    }

    @Override public void close() {
        Link l = link;
        link = null;
        if (l != null) closeLink(l);
    }

    /**
     * close() do enlace fora da thread chamadora (na GOC pode bloquear): o fechador da instância executa; aqui só se espera
     * {@link TimedConnect#CLOSE_WAIT_MS}. Se não retornar, a instância fica BLOCKED (nada abre por cima) até retornar.
     */
    private void closeLink(final Link l) {
        flight.closeDetached(new java.io.Closeable() {
            @Override public void close() { l.close(); }
        }, TimedConnect.CLOSE_WAIT_MS);
    }

    private Link need() {
        Link l = link;
        if (l == null) throw new ObdException.Transport("transporte Bluetooth fechado");
        return l;
    }

    private void fail(String what, IOException ex) {
        close(); // força nova conexão na próxima coleta
        ObdCause k = failureCause(ex);          // causa tipada antes do texto
        ObdException.Transport t = new ObdException.Transport(what + ": " + clean(ex), ex, k == ObdCause.UNKNOWN ? null : k);
        if (leftPending(ex)) t.abandoned();
        throw t;
    }

    @Override protected void writeRaw(byte[] data) {
        assertBackground();
        final Link l = need();
        final long gen = generation.get();
        try {
            final OutputStream o = l.out();
            // K2001N: depois de um connect que o adaptador não confirma, write() na GOC trava ~23 s (campo 2026-12-01).
            // Prazo real: esgotado, o socket é fechado e a próxima coleta reconecta. Single-flight: se uma escrita
            // abandonada ainda não voltou, nenhuma outra é iniciada.
            flight.call(new TimedConnect.Action() {
                @Override public void run() throws IOException {
                    o.write(data);
                    o.flush();
                }
            }, new java.io.Closeable() {
                @Override public void close() { l.close(); }
            }, WRITE_TIMEOUT_MS, "escrever", ObdCause.WRITE_TIMEOUT);
        } catch (IOException ex) {
            fail("falha de escrita", ex);
        } catch (ObdException.Transport ex) {   // não foi possível nem iniciar a escrita: o enlace não é confiável
            close();
            throw ex;
        }
        if (gen != generation.get()) {
            close();
            throw new ObdException.Transport("resultado de geracao antiga descartado", ObdCause.STALE_GENERATION);
        }
    }

    static final long WRITE_TIMEOUT_MS = 3000;

    /** O stream do BluetoothSocket não tem timeout: sondagem por available() até o prazo. */
    @Override protected byte[] readRaw(long timeoutMs) {
        assertBackground();
        Link l = need();
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        try {
            InputStream in = l.in();
            while (true) {
                int av = in.available();
                if (av > 0) {
                    byte[] buf = new byte[Math.min(av, 512)];
                    int n = in.read(buf);
                    if (n < 0) {
                        close();
                        throw new ObdException.Transport("conexao encerrada pelo adaptador", ObdCause.EOF);
                    }
                    return n == buf.length ? buf : Arrays.copyOf(buf, n);
                }
                long remMs = (deadline - System.nanoTime()) / 1_000_000L;
                if (remMs <= 0) return new byte[0];
                try {
                    Thread.sleep(Math.min(POLL_MS, Math.max(remMs, 1L)));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new ObdException.Transport("leitura interrompida", ObdCause.CANCELLED);
                }
            }
        } catch (IOException ex) {
            fail("falha de leitura", ex);
            return new byte[0]; // inalcançável: fail() lança
        }
    }

    @Override protected void drain() {
        Link l = link;
        if (l == null) return;
        try {
            InputStream in = l.in();
            byte[] buf = new byte[512];
            while (in.available() > 0 && in.read(buf) > 0) { /* descarta */ }
        } catch (IOException ignored) { /* nada */ }
    }

    /** Conector real: BluetoothAdapter do sistema. Nunca liga o Bluetooth nem pareia. */
    static final class SystemConnector implements Connector {
        private final TimedConnect flight;

        SystemConnector(TimedConnect flight) { this.flight = flight; }

        // API 25: BLUETOOTH/BLUETOOTH_ADMIN bastam; BLUETOOTH_CONNECT/SCAN só existem no 12+ (SecurityException é tratada)
        @SuppressLint("MissingPermission")
        @Override public Link open(String address, boolean secure, int timeoutMs) throws IOException {
            if (flight.isAborted())   // chamada ativa: nem o preflight binder (getRemoteDevice/getBondedDevices/createRfcomm)
                throw new TimedConnect.Failure("conexao cancelada: chamada ativa", ObdCause.CANCELLED, false);
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            BtPreflight.Result pre;
            BluetoothSocket s;
            try {
                // K2001N: o RFCOMM é encaminhado à pilha GOC; isEnabled()/getBondState() podem discordar dela.
                // Só "sem adaptador" bloqueia; o resto vira aviso na mensagem se o connect() falhar.
                BluetoothDevice dev = ad == null ? null : ad.getRemoteDevice(address);
                pre = BtPreflight.evaluate(ad != null, ad != null && ad.isEnabled(),
                        dev != null && dev.getBondState() == BluetoothDevice.BOND_BONDED, ad != null && listed(ad, address));
                if (pre.fatal != null) throw new ObdException.Transport(pre.fatal);
                if (flight.isBlocked())   // não cria nem conecta outro socket por cima de uma operação pendente
                    throw new TimedConnect.Failure("operacao anterior ainda pendente (" + flight.pendingWhat() + ")",
                            ObdCause.PENDING_BLOCKED, true);
                if (flight.isAborted())   // a chamada chegou durante o preflight: nenhum socket é criado nem conectado
                    throw new TimedConnect.Failure("conexao cancelada: chamada ativa", ObdCause.CANCELLED, false);
                if (ad.isDiscovering()) ad.cancelDiscovery(); // discovery atrapalha o connect()
                s = secure ? dev.createRfcommSocketToServiceRecord(SPP_UUID)
                        : dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            } catch (SecurityException ex) {
                throw new ObdException.Transport("sem permissao Bluetooth", ex);
            } catch (IOException | RuntimeException ex) {
                if (ex instanceof ObdException.Transport) throw (ObdException.Transport) ex;
                if (ex instanceof TimedConnect.Failure) throw (TimedConnect.Failure) ex;
                throw new IOException("falha ao criar socket RFCOMM: " + ex, ex);
            }
            final BluetoothSocket sock = s;
            // close() não aborta um connect() preso na GOC: prazo real com thread própria e single-flight (TimedConnect)
            return SppConnector.connect(new SppConnector.RawSocket() {
                @Override public void connect() throws IOException { sock.connect(); }
                @Override public InputStream in() throws IOException { return sock.getInputStream(); }
                @Override public OutputStream out() throws IOException { return sock.getOutputStream(); }
                @Override public void close() { try { sock.close(); } catch (IOException ignored) { /* nada */ } }
            }, flight, timeoutMsSafe(timeoutMs), pre.summary());
        }

        @SuppressLint("MissingPermission")
        private static boolean listed(BluetoothAdapter ad, String address) {
            try {
                java.util.Set<BluetoothDevice> set = ad.getBondedDevices();
                if (set == null) return false;
                for (BluetoothDevice d : set) if (address.equalsIgnoreCase(d.getAddress())) return true;
            } catch (RuntimeException ignored) { /* camada GOC: tratar como não listado */ }
            return false;
        }

        private static long timeoutMsSafe(int t) { return t > 0 ? t : DEFAULT_CONNECT_TIMEOUT_MS; }
    }
}
