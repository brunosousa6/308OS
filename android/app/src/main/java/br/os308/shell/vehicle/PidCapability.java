package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * DTO puro (sem Android, sem E/S, sem comandos novos) da capacidade de UM PID do modo 01 numa ECU: o que o bitmap real
 * (0100/0120/0140) anunciou, o que a última consulta devolveu e a conclusão ({@link Availability}) que se pode tirar disso.
 * Só LEITURA de evidência que o provedor já coleta (resposta dos bitmaps, {@link ObdPidMetrics}, {@link ObdScheduler}):
 * não há PID, comando nem consulta nova, e a whitelist da {@link ObdGuard} não muda.
 *
 * <p>Regras (fatos, nunca suposição sobre o que a ECU "deveria" suportar):
 * <ul>
 * <li>{@link Bitmap#NOT_ADVERTISED} só existe com a faixa realmente lida (41 xx + 4 bytes) e com a cadeia de continuação aberta
 * (a faixa anterior anunciou o PID base+0x20). Resposta ausente/truncada/NO DATA, faixa nunca lida ou continuação não anunciada
 * = {@link Bitmap#UNKNOWN} (nunca "não suportado").</li>
 * <li>{@link Availability#UNSUPPORTED_BY_ECU} = NOT_ADVERTISED com bitmap real lido, sem nenhum DATA observado. TIMEOUT e NO DATA
 * sozinhos nunca levam a ele.</li>
 * <li>{@link Availability#UNRESPONSIVE} = nunca houve DATA e o critério do {@link ObdScheduler} foi atingido (PID em
 * {@code unsupported()} ou {@link ObdScheduler#NEVER_MISSES} NO DATA seguidos), com a ECU tendo respondido a outro PID
 * (sem isso nada é aprendido, como no escalonador). TIMEOUT não conta.</li>
 * <li>Um DATA realmente observado vence um bitmap contrário (a evidência é a resposta; o conflito fica visível no campo
 * {@link #bitmap}).</li>
 * </ul>
 * Tudo é do canal {@link #SOURCE} (modo 01); outras fontes (NWD/CAN) ficam em canal separado.
 */
public final class PidCapability {
    public static final String SOURCE = "OBD_MODE01";

    public enum Bitmap { ADVERTISED, NOT_ADVERTISED, UNKNOWN }

    /**
     * Última evidência de consulta. {@code ADAPTER_ERROR} (erro/UNABLE TO CONNECT do ELM) não faz parte do contrato original:
     * é mantido à parte para não rotular falha de adaptador como NO DATA nem como erro de decoder.
     */
    public enum Query { DATA, NO_DATA, TIMEOUT, NOT_QUERIED, DECODER_ERROR, ADAPTER_ERROR }

    public enum Availability { AVAILABLE, UNSUPPORTED_BY_ECU, UNRESPONSIVE, NOT_TESTED, STALE, NO_DECODER }

    public final int pid;
    public final String cmd;
    public final String name;
    public final Bitmap bitmap;
    public final Query query;
    /** Instante monotônico (mesmo relógio das métricas) do último DATA válido; -1 se nunca. */
    public final long lastValidAt;
    public final Availability availability;
    public final String source = SOURCE;
    public final long attempts, data;

    PidCapability(int pid, Bitmap bitmap, Query query, long lastValidAt, Availability availability, long attempts, long data) {
        this.pid = pid;
        this.cmd = ObdGuard.cmdFor(pid);
        this.name = nameOf(pid);
        this.bitmap = bitmap;
        this.query = query;
        this.lastValidAt = lastValidAt;
        this.availability = availability;
        this.attempts = attempts;
        this.data = data;
    }

    // ------------------------------------------------------------------ evidência do bitmap (0100/0120/0140)

    /**
     * Respostas reais dos bitmaps de suporte por faixa (base 0x00/0x20/0x40). Thread-safe: o provedor grava na descoberta e a UI
     * lê. {@link #clear()} a cada nova conexão (a evidência de uma conexão anterior não vale para a atual).
     */
    public static final class Bitmaps {
        /** base -> PIDs anunciados (null = a faixa foi consultada mas a resposta não é um bitmap completo). */
        private final Map<Integer, Set<Integer>> ranges = new HashMap<>();

        /** Registra a resposta da faixa {@code base}; {@code response} null/inválida = faixa consultada sem bitmap válido. */
        public synchronized void put(int base, String response) {
            ranges.put(base, parse(base, response));
        }

        public synchronized void clear() { ranges.clear(); }

        /** A faixa foi lida com um bitmap completo e a cadeia de continuação até ela está aberta. */
        public synchronized boolean usable(int base) {
            if (ranges.get(base) == null) return false;
            if (base == 0) return true;
            Set<Integer> prev = ranges.get(base - 0x20);
            return prev != null && prev.contains(base) && usable(base - 0x20);   // cadeia transitiva desde a faixa 0x00
        }

        public synchronized Bitmap of(int pid) {
            if (pid <= 0 || pid > 0xFF) return Bitmap.UNKNOWN;
            int base = (pid - 1) / 0x20 * 0x20;
            if (!usable(base)) return Bitmap.UNKNOWN;
            return ranges.get(base).contains(pid) ? Bitmap.ADVERTISED : Bitmap.NOT_ADVERTISED;
        }

        /** PIDs anunciados pelas faixas utilizáveis (sem os marcadores de faixa 20/40/60). */
        public synchronized Set<Integer> advertised() {
            Set<Integer> out = new TreeSet<>();
            for (Map.Entry<Integer, Set<Integer>> e : ranges.entrySet()) {
                if (!usable(e.getKey())) continue;
                for (int p : e.getValue()) if (!isRangeMarker(p)) out.add(p);
            }
            return out;
        }

        /** Faixas já consultadas (válidas ou não), em ordem. */
        public synchronized List<Integer> queriedBases() {
            return new ArrayList<>(new TreeSet<>(ranges.keySet()));
        }

        /** Para Diagnóstico: faixas com bitmap completo. */
        public synchronized int validRanges() {
            int n = 0;
            for (Set<Integer> s : ranges.values()) if (s != null) n++;
            return n;
        }
    }

    static boolean isRangeMarker(int pid) { return pid == 0x00 || pid == 0x20 || pid == 0x40 || pid == 0x60; }

    /**
     * PIDs anunciados por {@code 41 <base> b0 b1 b2 b3}, ou null se a resposta não contém o bitmap completo (ausente, NO DATA,
     * truncada). Um bitmap válido todo zero devolve o conjunto vazio (≠ null). Reaproveita {@link Obd2Decoder#supported}.
     */
    public static Set<Integer> parse(int base, String response) {
        int[] b = Obd2Decoder.bytes(response);
        for (int i = 0; i + 6 <= b.length; i++) {
            if (b[i] == 0x41 && b[i + 1] == base) {
                return Collections.unmodifiableSet(Obd2Decoder.supported(base, response));
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ evidência de consulta

    /** Contagem de consultas de um PID, vinda de {@link ObdPidMetrics.Row} (ou construída direto em teste). */
    public static final class History {
        public final long attempts, data, noData, timeouts, errors;
        public final Query last;
        public final long lastValidAt;

        public History(long attempts, long data, long noData, long timeouts, long errors, Query last, long lastValidAt) {
            this.attempts = attempts;
            this.data = data;
            this.noData = noData;
            this.timeouts = timeouts;
            this.errors = errors;
            this.last = last;
            this.lastValidAt = lastValidAt;
        }

        /** Sem nenhuma consulta. */
        public static final History NONE = new History(0, 0, 0, 0, 0, Query.NOT_QUERIED, -1);

        public static History of(ObdPidMetrics.Row r, long now) {
            if (r == null || r.attempts <= 0) return NONE;
            return new History(r.attempts, r.data, r.noData, r.timeouts, r.errors, queryOf(r.last),
                    r.ageMs < 0 || r.data <= 0 ? -1 : now - r.ageMs);
        }

        /** Um DATA cujo decoder não aceitou o valor (entrada pura: o provedor ainda não o distingue nas métricas). */
        public History decoderFailed() {
            return new History(attempts, data, noData, timeouts, errors, Query.DECODER_ERROR, lastValidAt);
        }
    }

    static Query queryOf(ObdPidMetrics.Outcome o) {
        if (o == null) return Query.NOT_QUERIED;
        switch (o) {
            case DATA: return Query.DATA;
            case NO_DATA: return Query.NO_DATA;
            case TIMEOUT: return Query.TIMEOUT;
            case DECODER_ERROR: return Query.DECODER_ERROR;   // DATA do adaptador rejeitado pelo decoder local
            default: return Query.ADAPTER_ERROR;   // ERROR / UNABLE_TO_CONNECT: falha do adaptador/barramento, não da ECU
        }
    }

    // ------------------------------------------------------------------ classificação

    /**
     * Classifica um PID. {@code muted} = o escalonador o deu como "não suportado nesta sessão"; {@code ecuAlive} = algum PID
     * já teve DATA (sem isso nenhum PID é dado como sem resposta); {@code staleLimitMs} = limite de idade do nível do PID.
     */
    public static PidCapability classify(int pid, Bitmap bitmap, History h, boolean muted, boolean ecuAlive, long now,
                                         long staleLimitMs) {
        if (h == null) h = History.NONE;
        Availability a;
        if (h.lastValidAt >= 0) {                                   // DATA observado: a resposta é a evidência
            a = now - h.lastValidAt <= staleLimitMs ? Availability.AVAILABLE : Availability.STALE;
        } else if (bitmap == Bitmap.NOT_ADVERTISED) {
            a = Availability.UNSUPPORTED_BY_ECU;
        } else if (h.last == Query.DECODER_ERROR || (bitmap == Bitmap.ADVERTISED && Obd2Decoder.pidLen(pid) == 0)) {
            a = Availability.NO_DECODER;
        } else if (ecuAlive && (muted || h.noData >= ObdScheduler.NEVER_MISSES)) {
            a = Availability.UNRESPONSIVE;
        } else {
            a = Availability.NOT_TESTED;
        }
        return new PidCapability(pid, bitmap, h.last == null ? Query.NOT_QUERIED : h.last, h.lastValidAt, a, h.attempts, h.data);
    }

    /**
     * Matriz completa: PIDs com decoder (os únicos que o provedor pode consultar) + PIDs anunciados pela ECU (os sem decoder
     * saem como {@link Availability#NO_DECODER}). {@code scheduler} pode ser null.
     */
    public static List<PidCapability> build(Bitmaps bm, List<ObdPidMetrics.Row> rows, ObdScheduler scheduler, long now) {
        Map<String, ObdPidMetrics.Row> byCmd = new HashMap<>();
        boolean alive = false;
        if (rows != null) {
            for (ObdPidMetrics.Row r : rows) {
                if (r == null || r.cmd == null) continue;
                byCmd.put(r.cmd.toUpperCase(Locale.ROOT), r);
                if (r.cmd.length() == 4 && r.cmd.startsWith("01") && r.data > 0) alive = true;
            }
        }
        Set<Integer> pids = new TreeSet<>();
        for (int p = 1; p < 0x100; p++) if (Obd2Decoder.pidLen(p) > 0) pids.add(p);
        if (bm != null) pids.addAll(bm.advertised());
        Set<Integer> muted = scheduler == null ? Collections.<Integer>emptySet() : scheduler.unsupported(now);
        List<PidCapability> out = new ArrayList<>(pids.size());
        for (int p : pids) {
            Bitmap b = bm == null ? Bitmap.UNKNOWN : bm.of(p);
            long limit = (scheduler == null ? SignalBank.Level.SLOW : scheduler.levelOf(p)).limitMs;
            out.add(classify(p, b, History.of(byCmd.get(ObdGuard.cmdFor(p)), now), muted.contains(p), alive, now, limit));
        }
        return out;
    }

    // ------------------------------------------------------------------ texto (pt-BR, para a UI e o relatório)

    /** Motivo curto e distinto para cada situação (não anunciado ≠ sem resposta ≠ não consultado ≠ sem decoder). */
    public String reasonText() {
        switch (availability) {
            case AVAILABLE: return "respondendo";
            case STALE: return "respondeu antes (vencido)";
            case UNSUPPORTED_BY_ECU: return "não anunciado pela ECU";
            case UNRESPONSIVE: return "anunciado/consultado, sem resposta";
            case NO_DECODER: return bitmap == Bitmap.ADVERTISED ? "anunciado, sem decoder no app" : "resposta sem decoder válido";
            default: return query == Query.NOT_QUERIED ? "ainda não consultado" : "sem conclusão";
        }
    }

    /** SAE J1979 (nomenclatura pública); PIDs fora da tabela saem como "PID xx" (nome não inventado). */
    public static String nameOf(int pid) {
        switch (pid) {
            case 0x01: return "Monitor status since DTCs cleared";
            case 0x03: return "Fuel system status";
            case 0x04: return "Calculated engine load";
            case 0x05: return "Engine coolant temperature";
            case 0x06: return "Short term fuel trim - bank 1";
            case 0x07: return "Long term fuel trim - bank 1";
            case 0x0B: return "Intake manifold absolute pressure";
            case 0x0C: return "Engine speed";
            case 0x0D: return "Vehicle speed";
            case 0x0E: return "Timing advance";
            case 0x0F: return "Intake air temperature";
            case 0x10: return "MAF air flow rate";
            case 0x11: return "Throttle position";
            case 0x13: return "Oxygen sensors present";
            case 0x14: return "Oxygen sensor 1 (bank 1)";
            case 0x15: return "Oxygen sensor 2 (bank 1)";
            case 0x1C: return "OBD standards this vehicle conforms to";
            case 0x1F: return "Run time since engine start";
            case 0x21: return "Distance traveled with MIL on";
            case 0x2F: return "Fuel tank level input";
            case 0x31: return "Distance traveled since codes cleared";
            case 0x33: return "Absolute barometric pressure";
            case 0x42: return "Control module voltage";
            case 0x46: return "Ambient air temperature";
            case 0x47: return "Absolute throttle position B";
            case 0x52: return "Ethanol fuel %";
            case 0x56: return "Long term secondary O2 trim (banks 1 and 3)";
            case 0x5C: return "Engine oil temperature";
            case 0x5E: return "Engine fuel rate";
            default: return String.format(Locale.ROOT, "PID %02X", pid);
        }
    }
}
