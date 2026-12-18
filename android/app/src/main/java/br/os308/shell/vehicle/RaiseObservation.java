package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import br.os308.shell.vehicle.bridge.BridgeSignal;
import br.os308.shell.vehicle.bridge.VehicleBridge;

/**
 * Camada ADAPTADORA da Vehicle Bridge em MODO OBSERVAÇÃO (O-07 ligada só ao diagnóstico). Fica FORA do pacote
 * {@code vehicle.bridge} de propósito: aquele pacote não tem E/S (teste {@code VehicleBridgeNoTxTest}); aqui só se liga um observador
 * ({@link NwdTripLog.FrameTap}) ao fluxo de leitura que JÁ existe. Não abre logcat, UART nem ttyS4 e não transmite nada.
 *
 * <p>NÃO promove nada: nem BoardModel, nem cockpit, nem Trip A/B leem {@link VehicleBridge}/{@link BridgeSignal} (teste
 * {@code BridgeObservationIsolationTest} varre as fontes). Os sinais aparecem só na seção "Raise (observação)" do Diagnóstico,
 * rotulados {@value #LABEL}. Promover um sinal exige decisão explícita do arquiteto com evidência de painel.
 *
 * <p>C39: os MESMOS hex de quadro alimentam também o {@link RaiseFrameBook} (cartões da tela Caixa CAN) — ainda só
 * observação, sem nova leitura e sem promoção; o livro nunca sai da tela. Com a chave "Caixa CAN" desligada (padrão de
 * fábrica, contrato 1.1.0), o fluxo NÃO alimenta o livro: nada é gravado (nenhuma memória extra).
 *
 * <p>Replay (laboratório): {@link #replay(String)} alimenta a ponte com quadros SINTÉTICOS (sempre marcados simulados, instante =
 * agora, para não nascerem vencidos). Só o flavor eval declara o receiver que o aciona (src/eval); aqui há ainda a recusa em build
 * launcher ({@link #replayFor}).
 */
public final class RaiseObservation implements NwdTripLog.FrameTap {
    public static final String LABEL = "EXPERIMENTAL";

    private static final RaiseObservation I = new RaiseObservation(new VehicleBridge(MonoClock.ELAPSED));

    private final VehicleBridge bridge;
    /** C39: cartões da tela Caixa CAN (mesma observação; nada promovido). Instância própria, injetável nos testes. */
    private final RaiseFrameBook book;
    /** Chave "Caixa CAN" (Ajustes), desligada de fábrica: false = o fluxo NÃO alimenta o livro (nenhuma memória extra). */
    private volatile boolean bookEnabled;
    private int taps, tapErrors;

    public RaiseObservation(VehicleBridge bridge) { this(bridge, new RaiseFrameBook()); }

    RaiseObservation(VehicleBridge bridge, RaiseFrameBook book) {
        this.bridge = bridge;
        this.book = book;
    }

    public static RaiseObservation get() { return I; }

    /** Livro de cartões da tela Caixa CAN (C39): só leitura, cópia por chamada. */
    public RaiseFrameBook book() { return book; }

    /** Chave "Caixa CAN" (Ajustes): ligada, os quadros alimentam o livro da tela; desligada (padrão), nada é gravado. */
    public void setBookEnabled(boolean on) { bookEnabled = on; }
    public boolean bookEnabled() { return bookEnabled; }

    /** Liga a observação ao leitor NWD existente (idempotente). */
    public static void install() { NwdTripLog.setFrameTap(I); }

    public VehicleBridge bridge() { return bridge; }

    // ------------------------------------------------------------------ FrameTap (leitura existente -> ponte)

    @Override
    public void onFrame(String hex, long pubMono, long wallMs, boolean simulated) {
        synchronized (this) { taps++; }
        // sessão 0 = legado: a sessão do leitor (NwdTripStore) é outra numeração; o instante já é o monotônico estimado da publicação
        VehicleBridge.Result r = bridge.ingestHex(hex, pubMono, wallMs, 0L, simulated);
        if (r != VehicleBridge.Result.ACCEPTED && r != VehicleBridge.Result.DUPLICATE) synchronized (this) { tapErrors++; }
        if (bookEnabled) {   // C39 (chave em Ajustes): desligada, o leitor não grava nada no livro
            try {   // mesmo quadro, livro da Caixa CAN; falha dele nunca afeta a ponte nem o leitor
                book.onHex(hex, pubMono, wallMs, bridge.nowMs(), simulated);
            } catch (RuntimeException e) {
                android.util.Log.w("308os.nwdtrip", "livro de quadros: " + e);
            }
        }
    }

    @Override
    public void onReaderStopped() {
        bridge.setSourceDown(BridgeSignal.Origin.RAISE_LOGCAT, "leitor NWD parado");
        if (bookEnabled) book.readerStopped("leitor NWD parado");
    }

    // ------------------------------------------------------------------ replay (laboratório; só eval o aciona)

    /** Resultado do replay: linhas lidas / aceitas / recusadas e um texto de uma linha para o log. */
    public static final class ReplayResult {
        public final int lines, accepted, rejected;
        public final boolean refused;
        public final String text;

        ReplayResult(int lines, int accepted, int rejected, boolean refused, String text) {
            this.lines = lines;
            this.accepted = accepted;
            this.rejected = rejected;
            this.refused = refused;
            this.text = text;
        }
    }

    /** Replay neste build (recusado se {@code BuildConfig.IS_LAUNCHER}). */
    public ReplayResult replay(String fixture) { return replayFor(fixture, br.os308.shell.BuildConfig.IS_LAUNCHER); }

    /**
     * Uma linha = um quadro FD em hexadecimal ({@code #} começa comentário; linha vazia ignorada). Todo quadro entra como SIMULADO com
     * instante = agora. {@code launcher} = true recusa tudo (o replay não existe no flavor launcher).
     */
    public ReplayResult replayFor(String fixture, boolean launcher) {
        if (launcher) return new ReplayResult(0, 0, 0, true, "replay recusado: build launcher");
        int lines = 0, ok = 0, bad = 0;
        if (fixture != null) {
            for (String raw : fixture.split("\\r?\\n")) {
                String l = raw.trim();
                int c = l.indexOf('#');
                if (c >= 0) l = l.substring(0, c).trim();
                if (l.isEmpty()) continue;
                lines++;
                long now = bridge.nowMs();
                VehicleBridge.Result r = bridge.ingestHex(l, now, System.currentTimeMillis(), 0L, true);
                if (r == VehicleBridge.Result.ACCEPTED || r == VehicleBridge.Result.DUPLICATE) ok++;
                else bad++;
                if (bookEnabled) {   // C39 (chave em Ajustes): desligada, nem o replay grava no livro
                    try {   // o replay também povoa o livro (tipos que a ponte recusa aparecem na tela)
                        book.onHex(l, now, System.currentTimeMillis(), now, true);
                    } catch (RuntimeException ignored) {
                        // o livro nunca derruba o replay
                    }
                }
            }
        }
        return new ReplayResult(lines, ok, bad, false, "replay: " + lines + " linhas, " + ok + " aceitas, " + bad + " recusadas (SIMULADO)");
    }

    // ------------------------------------------------------------------ diagnóstico

    /** Uma linha por sinal do catálogo (valor · unidade · origem · idade · validade · confiança), sem dado fictício. */
    public List<String> signalLines() {
        List<String> out = new ArrayList<>();
        Map<BridgeSignal.Id, BridgeSignal> m = bridge.snapshot();
        for (BridgeSignal s : m.values()) out.add(line(s));
        return out;
    }

    static String line(BridgeSignal s) {
        StringBuilder b = new StringBuilder(s.id.name()).append(": ");
        b.append(s.valido && s.valor != null ? String.format(Locale.ROOT, "%.1f %s", s.valor, s.unidade) : "—");
        b.append(" · ").append(s.origem);
        b.append(" · idade ").append(s.idadeMs < 0 ? "—" : String.format(Locale.ROOT, "%.1f s", s.idadeMs / 1000.0));
        b.append(" · ").append(s.valido ? "válido" : "inválido (" + s.motivo + ")");
        b.append(" · ").append(s.confianca);
        if (s.simulado) b.append(" · SIMULADO");
        return b.toString();
    }

    /** Seção completa do Diagnóstico. */
    public String diagText() {
        int t, e;
        synchronized (this) {
            t = taps;
            e = tapErrors;
        }
        StringBuilder b = new StringBuilder();
        b.append(LABEL).append(" · só observação: não alimenta cockpit, Trip A/B nem BoardModel · validade ")
                .append(br.os308.shell.vehicle.NwdTripStore.TTL_MS / 1000).append(" s\n");
        b.append("Quadros: aceitos ").append(bridge.countOf(VehicleBridge.Result.ACCEPTED))
                .append(" · duplicados ").append(bridge.countOf(VehicleBridge.Result.DUPLICATE))
                .append(" · recusados ").append(e)
                .append(" · recebidos do leitor ").append(t).append('\n');
        for (String l : signalLines()) b.append(l).append('\n');
        return b.toString().trim();
    }
}
