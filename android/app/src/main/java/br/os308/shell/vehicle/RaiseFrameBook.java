package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Livro de cartões dos quadros FD da caixa CAN Raise (C39): um cartão por TIPO de quadro — nome, valor (decodificado quando o
 * app sabe ler, hexadecimal quando não), idade, quantas vezes mudou e grau de certeza. Só OBSERVAÇÃO: nada daqui vai para o
 * cockpit, BoardModel, Trip A/B ou VehicleApi (aceite do C39); a única consumidora é a tela CanBoxScreen. A entrada é o
 * hexadecimal que JÁ chegou pelo leitor existente ({@link NwdTripLog.FrameTap}, via {@link RaiseObservation}) ou pelo replay de
 * laboratório: esta classe não abre logcat, UART nem ttyS4 e não transmite nada.
 *
 * <p>Catálogo fixo da tabela "Caixa CAN" do doc 06 da esteira 1.1.0 REV02
 * (docs/esteira/308OS_ROM_1_1_0_CONECTADA_REV02_20261217/308OS_ROM_1_1_0_CONECTADA/06_TANQUE_E_CAIXA_CAN.md): 0x33/0x34/0x35
 * decodificados ({@link NwdTripFrame} + {@link RaiseConfidence}); 0x36 e 0x7D parcialmente usados pelo app; 0x37 (avisos do
 * painel), 0x38 (ajustes do carro), 0x3A (diagnóstico PSA) e 0x3B/0x3D/0x3F (piloto e limitador) são tipos que a NWD RECEBE e o
 * app ignorava: entram como cartões nomeados, grau desconhecido. Tipo fora do catálogo vira cartão "não catalogado" com o
 * quadro em hexadecimal (a tela destaca quando muda).
 *
 * <p>Moldura FD confirmada em campo 2026-12-06 ({@link NwdTripFrame}) e idêntica no 0x7D ({@link RaiseSpeedFrame}): FD len
 * tipo payload ck, ck = soma(len..payload) &amp; 0xFF. Regras de ingestão: quadro com soma errada é CONTADO por tipo e NUNCA
 * exibido como valor (aceite do C39); hex/moldura errada é contada como malformada; repetido renova a chegada; diferente conta
 * uma mudança. Formato 2E legado só entra se o decodificador o aceitar (grau fica "desconhecido", unidade sem confirmar).
 * O instante "agora" sempre entra por parâmetro, na base monotônica do chamador: classe pura, sem Android, testável na JVM.
 */
public final class RaiseFrameBook {

    /** O que o app sabe fazer com o tipo de quadro (um cartão por tipo). */
    public enum Kind { DECODED, NAMED, UNKNOWN }

    /** Uma linha de valor de um quadro decodificado (ordem fixa de {@link #fieldLabels(int)}). */
    public static final class Field {
        public final String label;
        /** Valor decodificado; null = sem dado (sentinela, fora da faixa ou layout não reconhecido). */
        public final Float value;
        /** Unidade declarada; vazia quando não confirmada (formato 2E legado). */
        public final String unit;
        public final RaiseConfidence.Grade grade;
        /** Amostras de painel distintas que sustentam o grau ({@link RaiseConfidence#samples}). */
        public final int samples;

        Field(String label, Float value, String unit, RaiseConfidence.Grade grade, int samples) {
            this.label = label;
            this.value = value;
            this.unit = unit;
            this.grade = grade;
            this.samples = samples;
        }
    }

    /** Fotografia imutável de um cartão para a tela (cópia defensiva do estado interno). */
    public static final class Entry {
        public final int type;
        public final String name;
        public final Kind kind;
        /** Situação do tipo no app hoje (fonte: doc 06, tabela "Caixa CAN"). */
        public final String appNote;
        /** Algum quadro íntegro deste tipo chegou. */
        public final boolean seen;
        /** Último quadro ÍNTEGRO em hexadecimal; null = nenhum (soma errada nunca chega aqui). */
        public final String hex;
        /** Instante monotônico estimado da publicação do último quadro; {@link Long#MIN_VALUE} sem quadro. */
        public final long atMono;
        /** Hora civil da linha do log (só para exibir/registro). */
        public final long wallMs;
        public final boolean simulated;
        /** Quantas vezes o hexadecimal mudou desde o primeiro quadro (repetido não conta). */
        public final int changes;
        /** Instante monotônico da última mudança; {@link Long#MIN_VALUE} = nenhuma. */
        public final long changedAtMono;
        /** Quadros deste tipo recusados por soma errada: contados, nunca exibidos como valor. */
        public final int refused;
        /** Linhas de valor (só {@link Kind#DECODED}); vazia nos demais. */
        public final List<Field> fields;

        Entry(int type, String name, Kind kind, String appNote, boolean seen, String hex, long atMono, long wallMs,
              boolean simulated, int changes, long changedAtMono, int refused, List<Field> fields) {
            this.type = type;
            this.name = name;
            this.kind = kind;
            this.appNote = appNote;
            this.seen = seen;
            this.hex = hex;
            this.atMono = atMono;
            this.wallMs = wallMs;
            this.simulated = simulated;
            this.changes = changes;
            this.changedAtMono = changedAtMono;
            this.refused = refused;
            this.fields = Collections.unmodifiableList(fields);
        }

        /** Idade do último quadro (ms) na base do chamador; -1 sem quadro. */
        public long ageMs(long nowMono) { return seen ? Math.max(0L, nowMono - atMono) : -1L; }

        /** Mudou dentro da janela (a tela usa para destacar); nunca sem mudança. */
        public boolean changedRecently(long nowMono, long windowMs) {
            if (changedAtMono == Long.MIN_VALUE) return false;
            long d = nowMono - changedAtMono;
            return d >= 0 && d <= windowMs;
        }
    }

    // ------------------------------------------------------------------ catálogo fixo (doc 06, tabela "Caixa CAN")

    private static final class Row {
        final int type;
        final String name;
        final Kind kind;
        final String appNote;

        Row(int type, String name, Kind kind, String appNote) {
            this.type = type;
            this.name = name;
            this.kind = kind;
            this.appNote = appNote;
        }
    }

    private static final Row[] CATALOG = {
            new Row(0x33, "Instantâneo (consumo e autonomia)", Kind.DECODED, "app lê: histórico e Trip A/B"),
            new Row(0x34, "Trip A", Kind.DECODED, "app lê: histórico e Trip A/B"),
            new Row(0x35, "Trip B", Kind.DECODED, "app lê: histórico e Trip A/B"),
            new Row(0x36, "Temperatura externa, portas, capô", Kind.NAMED, "parcial no app (CarInfo da NWD)"),
            new Row(0x37, "Avisos do painel (talvez a reserva)", Kind.NAMED, "a NWD recebe; o app não lê"),
            new Row(0x38, "Ajustes do carro", Kind.NAMED, "a NWD recebe; o app não lê (capturar: C40)"),
            new Row(0x3A, "Diagnóstico PSA", Kind.NAMED, "a NWD recebe; o app não lê"),
            new Row(0x3B, "Piloto e limitador", Kind.NAMED, "a NWD recebe; o app não lê"),
            new Row(0x3D, "Piloto e limitador", Kind.NAMED, "a NWD recebe; o app não lê"),
            new Row(0x3F, "Piloto e limitador", Kind.NAMED, "a NWD recebe; o app não lê"),
            new Row(0x7D, "Comum (velocidade, setas, cintos)", Kind.NAMED, "parcial no app (árbitro de velocidade)"),
    };

    private static final String[] LABELS_33 = {"Consumo instantâneo", "Autonomia", "Distância"};
    private static final String[] LABELS_34 = {"Consumo médio A", "Velocidade média A", "Distância A"};
    private static final String[] LABELS_35 = {"Consumo médio B", "Velocidade média B", "Distância B"};
    private static final String[] UNITS_33 = {"L/100 km", "km", "km"};
    private static final String[] UNITS_34 = {"L/100 km", "km/h", "km"};
    private static final String[] UNITS_35 = UNITS_34;

    /** Rótulos das linhas de valor do tipo (DECODED); vazio nos demais. */
    public static List<String> fieldLabels(int type) {
        if (type == NwdTripFrame.INSTANT) return Arrays.asList(LABELS_33);
        if (type == NwdTripFrame.TRIP_A) return Arrays.asList(LABELS_34);
        if (type == NwdTripFrame.TRIP_B) return Arrays.asList(LABELS_35);
        return Collections.emptyList();
    }

    static String unitOf(int type, int slot) {
        String[] u = type == NwdTripFrame.INSTANT ? UNITS_33 : type == NwdTripFrame.TRIP_A ? UNITS_34 : UNITS_35;
        return slot >= 0 && slot < u.length ? u[slot] : "";
    }

    /** Rótulo do grau de certeza para a tela (C39: confirmado, a confirmar, desconhecido). */
    public static String gradeText(RaiseConfidence.Grade g) {
        return g == RaiseConfidence.Grade.CONFIRMED ? "confirmado" : g == RaiseConfidence.Grade.PROBABLE ? "a confirmar"
                : "desconhecido";
    }

    /** Tamanho do catálogo fixo (a tela monta os cartões na mesma ordem e conta a partir daqui os não catalogados). */
    public static int catalogSize() { return CATALOG.length; }

    // ------------------------------------------------------------------ estado

    private static final class State {
        final int type;
        final String name;
        final Kind kind;
        final String appNote;
        String hex;
        long atMono = Long.MIN_VALUE, wallMs, changedAtMono = Long.MIN_VALUE;
        boolean simulated;
        int changes, refused;

        State(Row r) {
            type = r.type;
            name = r.name;
            kind = r.kind;
            appNote = r.appNote;
        }

        State(int type) {
            this.type = type;
            this.name = "Não catalogado";
            this.kind = Kind.UNKNOWN;
            this.appNote = "tipo fora do catálogo do doc 06";
        }
    }

    private final List<State> fixed = new ArrayList<>();
    private final Map<Integer, State> unknown = new LinkedHashMap<>();
    private final Map<Integer, State> byType = new HashMap<>();
    private int malformed;
    private String downReason;

    public RaiseFrameBook() {
        for (Row r : CATALOG) {
            State s = new State(r);
            fixed.add(s);
            byType.put(s.type, s);
        }
    }

    // ------------------------------------------------------------------ entrada (hex que já chegou; nada é lido aqui)

    /**
     * Quadro FD (ou 2E legado aceito pelo decodificador) chegando AGORA. {@code pubMono} = instante monotônico estimado da
     * publicação; {@code nowMono} = agora na MESMA base (o chamador passa o relógio: classe pura). Soma errada: contada por
     * tipo, nunca exibida. Moldura/hex errado: contado como malformado. Quadro novo limpa o motivo de fonte parada.
     */
    public synchronized void onHex(String hex, long pubMono, long wallMs, long nowMono, boolean simulated) {
        int[] b = bytes(hex);
        if (b == null) {
            malformed++;
            return;
        }
        int type;
        if (b[0] == 0x2E) {   // formato 2E legado (log antigo): só entra se o decodificador aceitar
            NwdTripFrame f = NwdTripFrame.parse(hex);
            if (f == null) {
                malformed++;
                return;
            }
            type = f.type;
        } else {
            if (b.length < 5 || b[0] != 0xFD || b[1] != b.length - 1) {
                malformed++;
                return;
            }
            type = b[2];
            if (!checksumOk(b)) {
                state(type).refused++;   // aceite do C39: contado, nunca exibido como valor
                return;
            }
        }
        State s = state(type);
        String up = hex.trim().toUpperCase(Locale.ROOT);
        if (s.hex != null && !s.hex.equals(up)) {
            s.changes++;
            s.changedAtMono = nowMono;
        }
        s.hex = up;
        s.atMono = pubMono;
        s.wallMs = wallMs;
        s.simulated = simulated;
        downReason = null;   // quadro chegou: a fonte está viva (mesma regra da ponte)
    }

    /** O leitor parou: os cartões continuam (envelhecendo) e a tela mostra o motivo; quadro novo limpa. */
    public synchronized void readerStopped(String reason) {
        downReason = reason == null || reason.isEmpty() ? "fonte parada" : reason;
    }

    /** Motivo da fonte parada; null = viva (ou nunca declarada parada). */
    public synchronized String downReason() { return downReason; }

    /** Linhas que não eram moldura FD/2E válida (contadas; nunca viram cartão). */
    public synchronized int malformed() { return malformed; }

    // ------------------------------------------------------------------ saída (cópia defensiva; imutável)

    /** Cartões: catálogo fixo na ordem do doc 06 e, depois, os tipos não catalogados na ordem de chegada. */
    public synchronized List<Entry> entries() {
        List<Entry> out = new ArrayList<>(fixed.size() + unknown.size());
        for (State s : fixed) out.add(entry(s));
        for (State s : unknown.values()) out.add(entry(s));
        return out;
    }

    private static Entry entry(State s) {
        return new Entry(s.type, s.name, s.kind, s.appNote, s.hex != null, s.hex, s.atMono, s.wallMs, s.simulated,
                s.changes, s.changedAtMono, s.refused, fields(s));
    }

    /** Linhas de valor (DECODED): decodifica o último quadro ÍNTEGRO; sem quadro ou layout não reconhecido, linhas em "—". */
    private static List<Field> fields(State s) {
        List<String> labels = fieldLabels(s.type);
        if (labels.isEmpty()) return Collections.emptyList();
        if (s.hex == null) return emptyFields(labels);
        NwdTripFrame f = NwdTripFrame.parse(s.hex);
        if (f == null) return emptyFields(labels);   // íntegro na moldura, mas layout não reconhecido (não é valor)
        List<Field> out = new ArrayList<>(labels.size());
        for (int slot = 0; slot < labels.size(); slot++) {
            Float v = slot == 0 ? f.oil : slot == 1 ? f.second : f.third;
            RaiseConfidence.Field fld = RaiseConfidence.fieldOf(s.type, slot);
            out.add(new Field(labels.get(slot), v, f.fd ? unitOf(s.type, slot) : "", RaiseConfidence.grade(fld, f.fd),
                    RaiseConfidence.samples(fld, f.fd)));
        }
        return out;
    }

    private static List<Field> emptyFields(List<String> labels) {
        List<Field> out = new ArrayList<>(labels.size());
        for (String l : labels) out.add(new Field(l, null, "", RaiseConfidence.Grade.UNVERIFIED, 0));
        return out;
    }

    private State state(int type) {
        State s = byType.get(type);
        if (s == null) {
            s = new State(type);
            unknown.put(type, s);
            byType.put(type, s);
        }
        return s;
    }

    // ------------------------------------------------------------------ moldura FD (mesma regra confirmada do NwdTripFrame/RaiseSpeedFrame)

    private static int[] bytes(String hex) {
        if (hex == null) return null;
        String h = hex.trim();
        if ((h.length() & 1) != 0 || h.length() / 2 < 5) return null;
        int n = h.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(h.charAt(i * 2), 16), lo = Character.digit(h.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        return b;
    }

    /** ck = soma(len..payload) &amp; 0xFF (confirmado nos quadros de campo; idêntico no 0x7D). */
    private static boolean checksumOk(int[] b) {
        int sum = 0;
        for (int i = 1; i < b.length - 1; i++) sum += b[i];
        return (sum & 255) == b[b.length - 1];
    }
}
