package br.os308.shell.vehicle;

import br.os308.shell.vehicle.BoardModel.State;

/**
 * Computador de bordo ORIGINAL da caixa CAN Raise (quadros 2E 0x33/0x34/0x35, {@link NwdTripFrame}) como leitura da Vehicle
 * API. Lógica pura: a partir do {@link NwdTripStore} e da configuração do perfil ({@code signals.raise_trip.*}) produz
 * {@link Item}s com origem "Original (Raise)", estado (ao vivo / vencido / sem dado) e a marca EXPERIMENTAL enquanto
 * {@code signals.raise_trip.validated} for false (padrão: nenhum quadro foi validado no carro).
 *
 * <p>Regras: (1) a UNIDADE do consumo não está no quadro: com {@code consumption_unit} = unknown o consumo aparece como
 * valor BRUTO ("bruto 4,5 (unidade a confirmar)") e nunca vira km/L; (2) distância, autonomia e velocidade média são tratadas
 * como km e km/h (provável, não validado: por isso EXPERIMENTAL); (3) dado velho não aparece como atual: até
 * {@link NwdTripStore#TTL_MS} é "ao vivo", depois "vencido há N" por até {@link #HOLD_MS} (nunca o consumo instantâneo) e depois
 * some; relógio andando para trás = sem dado; (4) quadro de fonte simulada (emulador) fica SIMULADO; (5) ausência não é zero:
 * campo inválido no quadro ou consumo 0 = sem valor.
 */
public final class RaiseTrip {
    /** Por quanto tempo (além do TTL) distância/autonomia/consumo médio continuam visíveis, marcados "vencido". */
    public static final long HOLD_MS = 600_000;
    /** Quadros FD (confirmados): o 0x33/0x35 só chega quando a tela da NWD abre, então o último valor fica visível, com a idade, por até 24 h. */
    public static final long HOLD_FD_MS = 24L * 3_600_000;
    public static final String ORIGIN = NwdTripFrame.SOURCE;

    public enum Unit { UNKNOWN, L100, KMPL }

    /** Configuração do perfil. */
    public static final class Cfg {
        public final boolean validated;
        public final Unit unit;

        public Cfg(boolean validated, Unit unit) {
            this.validated = validated;
            this.unit = unit == null ? Unit.UNKNOWN : unit;
        }

        public static Cfg fromProfile(VehicleProfile p) {
            String u = p.str("signals.raise_trip.consumption_unit", "unknown").trim().toLowerCase(java.util.Locale.ROOT);
            return new Cfg(p.bool("signals.raise_trip.validated", false), "l100".equals(u) ? Unit.L100 : "kmpl".equals(u) ? Unit.KMPL : Unit.UNKNOWN);
        }
    }

    /** Uma leitura do computador de bordo original. */
    public static final class Item {
        public final String name;
        /** Unidade de exibição quando há valor físico ("km/L", "km", "km/h"). */
        public final String unit;
        /** Valor físico na unidade de exibição; null quando ausente ou quando a unidade é desconhecida (consumo). */
        public final Double value;
        /** Valor bruto do quadro (consumo: número do quadro /10); null = campo inválido/ausente. */
        public final Float raw;
        public final State state;
        public final long ageMs;
        /** true enquanto o sinal não foi validado no carro (perfil: signals.raise_trip.validated=false). */
        public final boolean experimental;
        public final boolean simulated;
        /** A unidade deste valor é conhecida (consumo: declarada no perfil; km e km/h: assumidas, prováveis). */
        public final boolean unitKnown;
        public final String why;
        private final int decimals;

        Item(String name, String unit, int decimals, Double value, Float raw, State state, long ageMs, boolean experimental,
             boolean simulated, boolean unitKnown, String why) {
            this.name = name;
            this.unit = unit;
            this.decimals = decimals;
            this.value = value;
            this.raw = raw;
            this.state = state;
            this.ageMs = ageMs;
            this.experimental = experimental;
            this.simulated = simulated;
            this.unitKnown = unitKnown;
            this.why = why;
        }

        /** Há valor físico ATUAL (ao vivo). Só isto pode alimentar o computador de bordo. */
        public boolean live() { return value != null && state == State.LIVE; }

        /** "4,5" / "bruto 4,5" (unidade a confirmar) / "—". */
        public String display() {
            if (value != null) return BoardModel.formatDec(value, decimals);
            if (raw != null && !unitKnown) return "bruto " + BoardModel.formatDec(raw, 1);
            return "—";
        }

        /** Unidade para o rótulo, vazia sem valor físico. */
        public String unitText() { return value == null ? "" : unit; }

        public String originText() { return simulated ? "SIMULADO " + ORIGIN : ORIGIN; }

        /** "Original (Raise) • experimental • ao vivo" / "... • vencido há 3 min" / motivo. */
        public String label() {
            if (state == State.MISSING) return why == null ? "sem quadro Raise" : why;
            String st = state == State.LIVE ? "ao vivo" : "vencido há " + BoardModel.ageText(ageMs);
            return originText() + (experimental ? " • experimental" : "") + " • " + st + (value == null && raw != null ? " • unidade a confirmar" : "");
        }
    }

    public final Cfg cfg;
    /** Consumo instantâneo (0x33), autonomia (0x33), Trip A e B: consumo médio, velocidade média e distância (0x34/0x35). */
    public final Item inst, range, aAvg, aSpeed, aKm, bAvg, bSpeed, bKm;
    /** Algum quadro chegou desde o início do processo (distingue "log desligado" de "só ficou velho"). */
    public final boolean everReceived;

    private RaiseTrip(Cfg cfg, Item[] it, boolean ever) {
        this.cfg = cfg;
        this.inst = it[0];
        this.range = it[1];
        this.aAvg = it[2];
        this.aSpeed = it[3];
        this.aKm = it[4];
        this.bAvg = it[5];
        this.bSpeed = it[6];
        this.bKm = it[7];
        this.everReceived = ever;
    }

    /** Sem fonte Raise (store null ou vazio): tudo "sem quadro". */
    public static RaiseTrip compute(NwdTripStore store, Cfg cfg, long nowMs) {
        Item[] it = new Item[8];
        boolean ever = store != null && store.count() > 0;
        NwdTripStore.Stamped f = store == null ? null : store.latest(NwdTripFrame.INSTANT);
        NwdTripStore.Stamped a = store == null ? null : store.latest(NwdTripFrame.TRIP_A);
        NwdTripStore.Stamped b = store == null ? null : store.latest(NwdTripFrame.TRIP_B);
        it[0] = cons("Consumo instantâneo", f, f == null ? null : f.frame.oil, false, cfg, nowMs);
        it[1] = phys("Autonomia", "km", 0, f, f == null ? null : f.frame.second, true, cfg, nowMs);
        it[2] = cons("Consumo médio A", a, a == null ? null : a.frame.oil, true, cfg, nowMs);
        it[3] = phys("Velocidade média A", "km/h", 0, a, a == null ? null : a.frame.second, true, cfg, nowMs);
        it[4] = phys("Distância A", "km", 0, a, a == null ? null : a.frame.third, true, cfg, nowMs);
        it[5] = cons("Consumo médio B", b, b == null ? null : b.frame.oil, true, cfg, nowMs);
        it[6] = phys("Velocidade média B", "km/h", 0, b, b == null ? null : b.frame.second, true, cfg, nowMs);
        it[7] = phys("Distância B", "km", 0, b, b == null ? null : b.frame.third, true, cfg, nowMs);
        return new RaiseTrip(cfg, it, ever);
    }

    /** Estado pela idade: LIVE até o TTL; STALE até TTL+HOLD (só se {@code hold}); senão MISSING (relógio para trás também). */
    private static State stateOf(long age, boolean hold, boolean fd) {
        if (age < 0) return State.MISSING;
        if (age <= NwdTripStore.TTL_MS) return State.LIVE;
        return hold && age <= NwdTripStore.TTL_MS + (fd ? HOLD_FD_MS : HOLD_MS) ? State.STALE : State.MISSING;
    }

    private static Item missing(String name, String unit, int dec, String why, boolean exp, boolean sim) {
        return new Item(name, unit, dec, null, null, State.MISSING, 0, exp, sim, true, why);
    }

    private static Item phys(String name, String unit, int dec, NwdTripStore.Stamped s, Float raw, boolean hold, Cfg cfg, long now) {
        boolean exp = s == null ? !cfg.validated : !cfg.validated && !s.frame.fd;
        if (s == null) return missing(name, unit, dec, "sem quadro Raise", exp, false);
        long age = now - s.atMs;
        State st = stateOf(age, hold, s.frame.fd);
        if (st == State.MISSING) return missing(name, unit, dec, age < 0 ? "relógio inconsistente" : "vencido", exp, s.simulated);
        if (raw == null || raw.isNaN() || raw.isInfinite()) return missing(name, unit, dec, "valor inválido no quadro", exp, s.simulated);
        return new Item(name, unit, dec, Double.valueOf(raw), raw, st, age, exp, s.simulated, true, null);
    }

    private static Item cons(String name, NwdTripStore.Stamped s, Float raw, boolean hold, Cfg cfg, long now) {
        boolean exp = s == null ? !cfg.validated : !cfg.validated && !s.frame.fd;
        if (s == null) return missing(name, "km/L", 1, "sem quadro Raise", exp, false);
        long age = now - s.atMs;
        State st = stateOf(age, hold, s.frame.fd);
        Unit unit = s.frame.fd ? Unit.L100 : cfg.unit;   // FD: L/100 km confirmado em campo; 2E: o perfil declara
        if (st == State.MISSING) return missing(name, "km/L", 1, age < 0 ? "relógio inconsistente" : "vencido", exp, s.simulated);
        if (raw == null || raw.isNaN() || raw.isInfinite()) return missing(name, "km/L", 1, "valor inválido no quadro", exp, s.simulated);
        if (raw <= 0f) return missing(name, "km/L", 1, "zero no quadro (sem consumo válido)", exp, s.simulated);
        Double v = null;
        if (unit == Unit.L100) v = Consumption.kmPerL(Double.valueOf(raw));
        else if (unit == Unit.KMPL) v = Double.valueOf(raw);
        return new Item(name, "km/L", 1, v, raw, st, age, exp, s.simulated, unit != Unit.UNKNOWN, null);
    }

    /** O sinal foi marcado como validado no perfil. */
    public boolean validated() { return cfg.validated; }

    /** Algum valor deste conjunto vem de quadro FD (confirmado em campo). */
    public boolean anyFd() {
        for (Item i : new Item[] {inst, range, aAvg, aSpeed, aKm, bAvg, bSpeed, bKm}) if (i.state != State.MISSING && !i.experimental) return true;
        return false;
    }

    /** Nenhum quadro Raise utilizável (nem vencido). */
    public boolean empty() {
        for (Item i : new Item[] {inst, range, aAvg, aSpeed, aKm, bAvg, bSpeed, bKm}) if (i.state != State.MISSING) return false;
        return true;
    }

    /** Uma linha para a aba Bordo: "Carro (original): autonomia 140 km · A 10,3 km/L 50 km/h 61 km · B ... · há 2 min"; null sem nenhum valor. */
    public String summaryLine() {
        if (empty()) return null;
        StringBuilder b = new StringBuilder(simulatedAny() ? "SIMULADO " : "").append(ORIGIN).append(':');
        if (range.value != null) b.append(" autonomia ").append(range.display()).append(" km");
        if (inst.value != null) b.append(" · agora ").append(inst.display()).append(" km/L");
        trip(b, "A", aAvg, aSpeed, aKm);
        trip(b, "B", bAvg, bSpeed, bKm);
        long age = -1;
        for (Item i : new Item[] {range, aAvg, bAvg}) if (i.state != State.MISSING) age = age < 0 ? i.ageMs : Math.min(age, i.ageMs);
        if (age > NwdTripStore.TTL_MS) b.append(" · vencido há ").append(BoardModel.ageText(age));
        return b.toString();
    }

    private boolean simulatedAny() {
        for (Item i : new Item[] {inst, range, aAvg, aSpeed, aKm, bAvg, bSpeed, bKm}) if (i.simulated && i.state != State.MISSING) return true;
        return false;
    }

    private static void trip(StringBuilder b, String n, Item avg, Item speed, Item km) {
        if (avg.value == null && speed.value == null && km.value == null) return;
        b.append(" · ").append(n);
        if (avg.value != null) b.append(' ').append(avg.display()).append(" km/L");
        if (speed.value != null) b.append(' ').append(speed.display()).append(" km/h");
        if (km.value != null) b.append(' ').append(km.display()).append(" km");
    }
}
