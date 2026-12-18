package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * C40 (campo F21) — aprender um comando OBSERVANDO o que a tela da NWD faz, sem enviar nada (Vehicle API
 * somente leitura, ADR-004). Roteiro guiado de {@link #REPETITIONS} repetições: 10 s de silêncio, o usuário muda
 * UM ajuste na tela da NWD, 10 s de silêncio, desfaz. Lógica PURA, sem Android: o tempo vem do relógio
 * {@link MonoClock} INJETADO e cada quadro entra com o instante monotônico da própria publicação
 * ({@code atMono}) — a fase é decidida por esse instante na linha do tempo da sessão, nunca pela hora em que a
 * tela olhou (o refresh é 1 Hz; um quadro visto tarde pertence à fase em que foi PUBLICADO).
 *
 * <p>Entrada: o que JÁ chega ao {@link RaiseFrameBook} (C39). Ao vivo o leitor da NWD entrega pela tag CAN o que
 * a caixa manda à NWD (caixa → NWD, RX do enlace serial — confirmado em campo); o quadro 0xA6 é o ÚNICO tipo com
 * direção NWD → caixa confirmada em campo (15/12/2026, docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md §D) e
 * é rotulado assim em {@link #directionOfKnown(int)}. O envio de OUTROS comandos pela NWD sai na tag
 * nwdapp_UartCommunication, que o leitor atual NÃO lê: nada além do 0xA6 é rotulado TX (não inventar) e a sessão
 * ao vivo enxerga o TX só quando vier por captura/replay — a separação de sentidos de verdade se faz na captura
 * do log no PC (docs/research/RAISE_COMANDOS_APRENDIDOS.md).
 *
 * <p>Candidato (regra do card C40): o MESMO quadro (hex) precisa aparecer nas 3 repetições, nas janelas ATIVAS
 * (mudança ou desfazer — o silêncio é o fundo), nos DOIS sentidos em cada repetição. Sem eco nos dois sentidos
 * nada é afirmado; o TX visto nas 3 sem eco fica como PISTA para conferir no PC, nunca como candidato. Ao fim,
 * sem NENHUM quadro NWD → caixa em janela ativa, o veredito é {@link Verdict#NOTHING_SENT} — o registro
 * "por esta caixa não dá" do aceite. Nada daqui sai da tela: sem log, caixa-preta, exportação ou fixture.
 */
public final class CanLearnSession {

    /** Silêncio antes e depois da mudança (card C40: "10 s de silêncio" dos dois lados). */
    public static final long SILENCE_MS = 10_000L;

    /** Repetições do roteiro (card C40: "Repetir 3 vezes"). */
    public static final int REPETITIONS = 3;

    /** Único tipo com direção NWD → caixa CONFIRMADA em campo (0xA6; docs/research, §D do C18). */
    public static final int TYPE_CONFIRMED_TX = 0xA6;

    /** Sentido do quadro no enlace NWD ↔ caixa. */
    public enum Direction {
        /** NWD → caixa (o envio da própria NWD; ao vivo só o 0xA6 tem esta direção confirmada). */
        NWD_TO_BOX,
        /** Caixa → NWD (o que a tag CAN entrega: RX do enlace serial da caixa). */
        BOX_TO_NWD
    }

    /** Fases do roteiro; os silêncios avançam sozinhos pelo relógio, mudar/desfazer esperam confirmação. */
    public enum Phase { IDLE, SILENCE_BEFORE, CHANGE, SILENCE_MID, UNDO, DONE }

    /** Veredito ao fim das 3 repetições (aceites do C40). */
    public enum Verdict {
        /** Roteiro ainda aberto: nada afirmado. */
        RUNNING,
        /** Nenhum quadro NWD → caixa em janela ativa: "por esta caixa não dá" (registro do aceite). */
        NOTHING_SENT,
        /** Houve TX em janela ativa mas nenhum candidato (sem eco nos dois sentidos nas 3): conferir no PC. */
        ONE_WAY_ONLY,
        /** Quadro presente nas 3 repetições e nos dois sentidos em cada uma (único caminho que afirma). */
        CANDIDATE_FOUND
    }

    // ------------------------------------------------------------------ estado interno (por repetição)

    /** Chegadas distintas (hex → contagem) por fase e sentido; a ordem é a de chegada. */
    private static final class Rep {
        final LinkedHashMap<String, Integer> changeTx = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> changeRx = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> undoTx = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> undoRx = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> silenceTx = new LinkedHashMap<>();
        final LinkedHashMap<String, Integer> silenceRx = new LinkedHashMap<>();
    }

    /** Uma transição de fase (a linha do tempo classifica quadros pelo instante da publicação). */
    private static final class Mark {
        final long at;
        final Phase phase;
        final int rep;

        Mark(long at, Phase phase, int rep) {
            this.at = at;
            this.phase = phase;
            this.rep = rep;
        }
    }

    // ------------------------------------------------------------------ fotografia (cópia defensiva; imutável)

    /** Registro de UMA repetição para a tela (hex distintos em ordem de chegada; fundo resumido). */
    public static final class RepView {
        /** Hex NWD → caixa vistos na janela "mudar". */
        public final List<String> changeTx;
        /** Hex caixa → NWD vistos na janela "mudar". */
        public final List<String> changeRx;
        public final List<String> undoTx, undoRx;
        /** Chegadas no silêncio (fundo, qualquer sentido) e quantos hex distintos. */
        public final int silenceArrivals, silenceDistinct;

        RepView(List<String> changeTx, List<String> changeRx, List<String> undoTx, List<String> undoRx,
                int silenceArrivals, int silenceDistinct) {
            this.changeTx = changeTx;
            this.changeRx = changeRx;
            this.undoTx = undoTx;
            this.undoRx = undoRx;
            this.silenceArrivals = silenceArrivals;
            this.silenceDistinct = silenceDistinct;
        }
    }

    /** Fotografia imutável da sessão (a tela pinta a partir daqui; nada disto vai para log ou caixa-preta). */
    public static final class Snapshot {
        public final Phase phase;
        /** Repetição corrente (1..REPETITIONS); 0 em IDLE. */
        public final int repetition;
        /** Silêncio que falta (ms): &gt;0 nos silêncios, 0 nas fases manuais/DONE, -1 em IDLE. */
        public final long silenceLeftMs;
        public final Verdict verdict;
        /** Quadros que passaram na regra (só quando DONE; antes, vazio). */
        public final List<String> candidates;
        /** TX nas 3 sem eco: PISTA para conferir na captura do PC, nunca candidato. */
        public final List<String> txAlwaysNoEcho;
        /** Registro por repetição (só as já iniciadas). */
        public final List<RepView> reps;
        /** Algum quadro simulado (replay/captura de laboratório) chegou: o aviso SIMULADO é obrigatório. */
        public final boolean simulated;
        /** Quadros fora do roteiro (antes do início, depois do fim, sem sessão): contados, nunca exibidos. */
        public final int outOfSession;

        Snapshot(Phase phase, int repetition, long silenceLeftMs, Verdict verdict, List<String> candidates,
                 List<String> txAlwaysNoEcho, List<RepView> reps, boolean simulated, int outOfSession) {
            this.phase = phase;
            this.repetition = repetition;
            this.silenceLeftMs = silenceLeftMs;
            this.verdict = verdict;
            this.candidates = candidates;
            this.txAlwaysNoEcho = txAlwaysNoEcho;
            this.reps = reps;
            this.simulated = simulated;
            this.outOfSession = outOfSession;
        }
    }

    private final MonoClock clock;
    /** Transições (≤ 13: 3 repetições × 4 fases + o DONE final) — a linha do tempo da classificação. */
    private final List<Mark> marks = new ArrayList<>();
    private final List<Rep> reps = new ArrayList<>();
    private Phase phase = Phase.IDLE;
    private int rep;   // corrente (1-based); 0 = IDLE
    private long phaseStart;   // instante da transição corrente
    private int outOfSession;
    private boolean simulatedAny;

    /** A tela injeta {@link MonoClock#ELAPSED}; os testes injetam o relógio falso — a lógica nunca lê o sistema direto. */
    public CanLearnSession(MonoClock clock) { this.clock = clock; }

    // ------------------------------------------------------------------ roteiro (o usuário conduz; nada é enviado)

    /** Começa (ou RECOMEÇA do zero) o roteiro na repetição 1. */
    public synchronized void start() {
        long now = clock.nowMs();
        marks.clear();
        reps.clear();
        outOfSession = 0;
        simulatedAny = false;
        rep = 1;
        phase = Phase.SILENCE_BEFORE;
        phaseStart = now;
        marks.add(new Mark(now, phase, rep));
        reps.add(new Rep());
    }

    /** Abandona o roteiro (volta a IDLE; quadros que chegarem depois ficam fora, contados). */
    public synchronized void cancel() {
        phase = Phase.IDLE;
        rep = 0;
    }

    /** O usuário mudou o ajuste na tela da NWD: fim da janela "mudar" → 10 s de silêncio. false fora da fase. */
    public synchronized boolean confirmChange() {
        advanceTo(clock.nowMs());
        if (phase != Phase.CHANGE) return false;
        long now = clock.nowMs();
        phase = Phase.SILENCE_MID;
        phaseStart = now;
        marks.add(new Mark(now, phase, rep));
        return true;
    }

    /** O usuário desfez o ajuste: fim da repetição (vai à seguinte ou encerra na 3ª). false fora da fase. */
    public synchronized boolean confirmUndo() {
        advanceTo(clock.nowMs());
        if (phase != Phase.UNDO) return false;
        long now = clock.nowMs();
        if (rep < REPETITIONS) {
            rep++;
            phase = Phase.SILENCE_BEFORE;
            reps.add(new Rep());
        } else {
            phase = Phase.DONE;
        }
        phaseStart = now;
        marks.add(new Mark(now, phase, rep));
        return true;
    }

    // ------------------------------------------------------------------ quadros (o que JÁ chegou; a direção é de quem chama)

    /**
     * Quadro chegando AGORA ao livro (C39): {@code atMono} = instante monotônico estimado da PUBLICAÇÃO na
     * MESMA base do relógio injetado. A fase é a daquele instante na linha do tempo — quadro publicado durante
     * o silêncio é fundo, publicado na janela ativa é observação, publicado fora do roteiro é contado fora.
     * Hex nulo/vazio é ignorado; a integridade é responsabilidade do livro (a sessão não revalida nada).
     */
    public synchronized void onFrame(String hex, Direction dir, long atMono, boolean simulated) {
        String h = hex == null ? "" : hex.trim().toUpperCase(Locale.ROOT);
        if (h.isEmpty()) return;
        if (phase == Phase.IDLE) {
            outOfSession++;   // sem roteiro: contado, nunca registrado
            return;
        }
        advanceTo(atMono);
        Mark m = markOf(atMono);
        if (m == null || m.phase == Phase.DONE) {
            outOfSession++;   // antes do início ou depois do fim: contado, nunca registrado
            return;
        }
        Rep r = reps.get(m.rep - 1);
        boolean tx = dir == Direction.NWD_TO_BOX;
        if (m.phase == Phase.SILENCE_BEFORE || m.phase == Phase.SILENCE_MID) bump(tx ? r.silenceTx : r.silenceRx, h);
        else if (m.phase == Phase.CHANGE) bump(tx ? r.changeTx : r.changeRx, h);
        else bump(tx ? r.undoTx : r.undoRx, h);
        if (simulated) simulatedAny = true;
    }

    /** Fotografia completa; também é o TICK das fases (os silêncios vencem pelo relógio injetado). */
    public synchronized Snapshot snap() {
        long now = clock.nowMs();
        advanceTo(now);
        List<RepView> views = new ArrayList<>(reps.size());
        for (Rep r : reps) views.add(view(r));
        List<String> candidates = Collections.emptyList();
        List<String> noEcho = Collections.emptyList();
        Verdict v = Verdict.RUNNING;
        if (phase == Phase.DONE) {
            List<String> txAlways = alwaysActive(true);
            List<String> rxAlways = alwaysActive(false);
            candidates = new ArrayList<>();
            noEcho = new ArrayList<>();
            for (String h : txAlways) (rxAlways.contains(h) ? candidates : noEcho).add(h);
            v = !candidates.isEmpty() ? Verdict.CANDIDATE_FOUND : hasActiveTx() ? Verdict.ONE_WAY_ONLY
                    : Verdict.NOTHING_SENT;
        }
        long left = phase == Phase.IDLE ? -1L
                : phase == Phase.SILENCE_BEFORE || phase == Phase.SILENCE_MID
                ? Math.max(0L, phaseStart + SILENCE_MS - now) : 0L;
        return new Snapshot(phase, phase == Phase.IDLE ? 0 : phase == Phase.DONE ? REPETITIONS : rep, left, v,
                candidates, noEcho, views, simulatedAny, outOfSession);
    }

    // ------------------------------------------------------------------ direção conhecida (a ponte da tela usa; nada é inventado)

    /**
     * Direção do tipo segundo o que JÁ está confirmado: 0xA6 = NWD → caixa (campo, 15/12/2026); TODO o resto
     * entra como caixa → NWD — é a verdade do leitor atual (a tag CAN entrega o RX do enlace da caixa). Sem
     * evidência do contrário nenhum outro tipo é rotulado TX: os demais envios da NWD saem na tag
     * nwdapp_UartCommunication e só aparecem em captura de log analisada no PC.
     */
    public static Direction directionOfKnown(int frameType) {
        return frameType == TYPE_CONFIRMED_TX ? Direction.NWD_TO_BOX : Direction.BOX_TO_NWD;
    }

    /** Tipo do quadro FD ({@code FD len tipo payload ck} → {@code tipo}); -1 quando não é FD legível. */
    public static int frameType(String hex) {
        if (hex == null) return -1;
        String h = hex.trim();
        if (h.length() < 6 || (h.length() & 1) != 0) return -1;
        int hi = Character.digit(h.charAt(0), 16), lo = Character.digit(h.charAt(1), 16);
        if (hi != 0xF || lo != 0xD) return -1;   // 2E legado e molduras estranhas: sem tipo confiável
        hi = Character.digit(h.charAt(4), 16);
        lo = Character.digit(h.charAt(5), 16);
        return hi < 0 || lo < 0 ? -1 : hi << 4 | lo;
    }

    // ------------------------------------------------------------------ interna

    /** Silêncio vencido avança a fase no INSTANTE exato do fim (não no instante da chamada). */
    private void advanceTo(long t) {
        if (phase == Phase.SILENCE_BEFORE && t >= phaseStart + SILENCE_MS) {
            phase = Phase.CHANGE;
            phaseStart += SILENCE_MS;
            marks.add(new Mark(phaseStart, phase, rep));
        } else if (phase == Phase.SILENCE_MID && t >= phaseStart + SILENCE_MS) {
            phase = Phase.UNDO;
            phaseStart += SILENCE_MS;
            marks.add(new Mark(phaseStart, phase, rep));
        }
    }

    /** Fase válida em {@code atMono}: a última transição que já aconteceu; null = antes do início. */
    private Mark markOf(long atMono) {
        for (int i = marks.size() - 1; i >= 0; i--) if (marks.get(i).at <= atMono) return marks.get(i);
        return null;
    }

    private static void bump(LinkedHashMap<String, Integer> m, String h) {
        Integer old = m.get(h);
        m.put(h, old == null ? 1 : old + 1);
    }

    private static int arrivals(LinkedHashMap<String, Integer> m) {
        int n = 0;
        for (int v : m.values()) n += v;
        return n;
    }

    private static List<String> keys(LinkedHashMap<String, Integer> m) {
        return new ArrayList<>(m.keySet());
    }

    /** Hex ativos (mudar + desfazer) de uma repetição num sentido, em ordem de primeira chegada. */
    private static List<String> activeKeys(Rep r, boolean tx) {
        List<String> out = keys(tx ? r.changeTx : r.changeRx);
        for (String h : keys(tx ? r.undoTx : r.undoRx)) if (!out.contains(h)) out.add(h);
        return out;
    }

    /** Hex ativos presentes em TODAS as repetições num sentido (ordem da primeira); vazio antes das 3. */
    private List<String> alwaysActive(boolean tx) {
        List<String> out = new ArrayList<>();
        if (reps.isEmpty()) return out;
        for (String h : activeKeys(reps.get(0), tx)) {
            boolean all = true;
            for (Rep r : reps) if (!activeKeys(r, tx).contains(h)) {
                all = false;
                break;
            }
            if (all) out.add(h);
        }
        return out;
    }

    /** Alguma repetição teve TX em janela ativa (o veredito ONE_WAY_ONLY depende disto). */
    private boolean hasActiveTx() {
        for (Rep r : reps) if (!r.changeTx.isEmpty() || !r.undoTx.isEmpty()) return true;
        return false;
    }

    private static RepView view(Rep r) {
        return new RepView(keys(r.changeTx), keys(r.changeRx), keys(r.undoTx), keys(r.undoRx),
                arrivals(r.silenceTx) + arrivals(r.silenceRx), r.silenceTx.size() + r.silenceRx.size());
    }
}
