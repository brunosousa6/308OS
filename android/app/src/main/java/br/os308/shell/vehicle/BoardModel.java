package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Seleção de fonte POR MÉTRICA do computador de bordo (CAN primeiro). Lógica pura, sem Android; a UI só chama
 * {@link #update} (a ~1 Hz) e lê {@link #reading}. Regras (vehicle-api/vehicle_api.json, metric_selection):
 * <ol>
 *   <li>Por métrica: CAN (NWD) quando válido e atual; senão OBD-II (se houver snapshot do provider OBD); senão
 *       "Estimado" (só onde a regra permite: consumo instantâneo por MAF+velocidade, média e distância pela viagem local
 *       {@link TripEstimator}); senão "—".</li>
 *   <li>Todo valor carrega a origem (CAN / OBD-II / Estimado / SIMULADO) e o estado (ao vivo / vencido). Fonte simulada
 *       SEMPRE vira SIMULADO, mesmo quando o transporte seria CAN ou OBD (regra 3 do projeto).</li>
 *   <li>Consumo SEMPRE em km/L, convertido só de L/100 km positivo e válido. Parado (&lt;= 3 km/h), dado vencido ou cálculo
 *       inválido => "—" (o consumo instantâneo nunca segura valor antigo).</li>
 *   <li>Valores BRUTOS da NWD (board.*, unidade não declarada) NUNCA viram km/L, km ou autonomia: aparecem apenas como
 *       nota "bruto N (unidade n/d)" quando a métrica fica sem valor.</li>
 *   <li>Autonomia não tem estimativa: sem base validada (tanque e nível de combustível não verificados) fica "—".</li>
 * </ol>
 * Frescor: um snapshot só vale se tiver até {@link #SNAPSHOT_MAX_AGE_MS} (rules.staleness_ms); o CAN já entrega null +
 * id em {@code stale} quando seu dado passou de 30 s (NwdCanProvider). Perdendo todas as fontes, o último valor continua
 * visível por até {@link #HOLD_MS}, marcado "vencido há N s" (exceto consumo instantâneo).
 */
public final class BoardModel {
    /** Idade máxima do snapshot de uma fonte (contrato rules.staleness_ms). */
    public static final long SNAPSHOT_MAX_AGE_MS = 3000;
    /** Por quanto tempo o último valor continua visível, marcado como vencido. */
    public static final long HOLD_MS = 30_000;

    /** Ordem dos cartões 2x4 (PDF pág. 4). */
    public enum Metric {
        AVG("Consumo médio", "km/L", 1, 0, 200, true, "avg_consumption_l100", true),
        INST("Consumo instantâneo", "km/L", 1, 0, 200, false, "instant_consumption_l100", false),
        RANGE("Autonomia", "km", 0, 0, 2000, true, "range_km", true),
        TRIP("Distância da viagem", "km", -1, 0, 99999, true, "trip_km", true),
        SPEED("Velocidade", "km/h", 0, 0, 250, true, "speed_kmh", false),
        RPM("Rotação", "rpm", 0, 0, 7000, true, "rpm", false),
        COOLANT("Temp. do motor", "°C", 0, -40, 150, true, "coolant_temp_c", false),
        OUTSIDE("Temp. externa", "°C", 0, -40, 60, true, "outside_temp_c", false);

        public final String label, unit, signalId;
        /** Casas decimais (-1 = adaptativo: 0 a partir de 100). */
        public final int decimals;
        public final double min, max;
        /** Pode mostrar o último valor "vencido" por até HOLD_MS. */
        public final boolean hold;
        /** Valor que, vindo do CAN, é calculado pelo painel da NWD (rótulo "painel"). */
        public final boolean panel;

        Metric(String label, String unit, int decimals, double min, double max, boolean hold, String signalId, boolean panel) {
            this.label = label;
            this.unit = unit;
            this.decimals = decimals;
            this.min = min;
            this.max = max;
            this.hold = hold;
            this.signalId = signalId;
            this.panel = panel;
        }
    }

    public enum Origin {
        CAN("CAN"), OBD("OBD-II"), ESTIMATED("Estimado"), SIMULATED("SIMULADO"), NONE("—");
        public final String label;
        Origin(String label) { this.label = label; }
    }

    public enum State { LIVE, STALE, MISSING }

    /** Transporte de onde o dado veio (só para o texto do rótulo e a escolha da fonte). */
    public enum Kind { CAN, OBD, SIM, OTHER }

    /** Resultado imutável para um cartão. */
    public static final class Reading {
        public final Metric metric;
        /** Valor numérico (null = "—"). Para STALE é o último valor válido. */
        public final Double value;
        public final Origin origin;
        public final Kind kind;
        public final boolean estimated;
        public final State state;
        /** Idade do dado (ms): snapshot (LIVE) ou desde o último valor bom (STALE). */
        public final long ageMs;
        /** Só quando MISSING e a NWD tem valor BRUTO sem unidade: "bruto 6,4 (unidade n/d)". */
        public final String rawNote;
        /** Motivo curto quando MISSING e sem nota bruta. */
        public final String why;

        Reading(Metric metric, Double value, Origin origin, Kind kind, boolean estimated, State state, long ageMs,
                String rawNote, String why) {
            this.metric = metric;
            this.value = value;
            this.origin = origin;
            this.kind = kind;
            this.estimated = estimated;
            this.state = state;
            this.ageMs = ageMs;
            this.rawNote = rawNote;
            this.why = why;
        }

        public boolean isSimulated() { return origin == Origin.SIMULATED; }

        /** "11,8" ou "—" (sem unidade; nunca mostra km/L sem valor). */
        public String display() { return value == null ? "—" : format(metric, value); }

        /** Unidade, vazia quando o valor é "—". */
        public String unit() { return value == null ? "" : metric.unit; }

        /** Texto da origem: "CAN", "OBD-II", "Estimado", "SIMULADO CAN", "SIMULADO Estimado" ou "—". */
        public String originText() {
            if (origin == Origin.SIMULATED) {
                String suffix = estimated ? " Estimado" : kind == Kind.CAN ? " CAN" : kind == Kind.OBD ? " OBD-II" : "";
                return "SIMULADO" + suffix;
            }
            return origin.label;
        }

        /** Linha de rodapé do cartão: "CAN • ao vivo", "OBD-II • vencido há 12 s", "bruto 6,4 (unidade n/d)"... */
        public String label() {
            switch (state) {
                case LIVE:
                    return originText() + " • " + (estimated ? estimateDetail(metric) : (metric.panel && origin == Origin.CAN) ? "painel" : "ao vivo");
                case STALE:
                    return originText() + " • vencido há " + ageText(ageMs);
                default:
                    return rawNote != null ? rawNote : (why == null ? "sem leitura" : why);
            }
        }
    }

    /** Complemento do rótulo de uma estimativa (o que a sustenta). */
    static String estimateDetail(Metric m) {
        switch (m) {
            case INST: return "calculado do motor";
            case AVG: return "viagem local";
            case TRIP: return "trip local";
            default: return "calculado";
        }
    }

    /** Fonte já classificada (um snapshot). */
    private static final class Src {
        final VehicleSnapshot s;
        final Kind kind;
        final boolean fresh;
        final boolean simulated;

        Src(VehicleSnapshot s, Kind kind, boolean fresh) {
            this.s = s;
            this.kind = kind;
            this.fresh = fresh;
            this.simulated = s.simulated;
        }
    }

    private static final class Held {
        final double value;
        final Origin origin;
        final Kind kind;
        final boolean estimated;
        final long atMs;

        Held(double value, Origin origin, Kind kind, boolean estimated, long atMs) {
            this.value = value;
            this.origin = origin;
            this.kind = kind;
            this.estimated = estimated;
            this.atMs = atMs;
        }
    }

    private final TripEstimator trip = new TripEstimator();
    private final Held[] held = new Held[Metric.values().length];
    private final Reading[] out = new Reading[Metric.values().length];
    private boolean anySource;

    public BoardModel() {
        for (Metric m : Metric.values()) out[m.ordinal()] = missing(m, null, "sem fonte");
    }

    /** Viagem local (estimativa) — para zerar ou inspecionar. */
    public TripEstimator localTrip() { return trip; }

    /** true se o último update recebeu algum snapshot utilizável (senão a UI diz "sem fonte"). */
    public boolean hasSource() { return anySource; }

    public Reading reading(Metric m) { return out[m.ordinal()]; }

    /** Classifica pelo campo source do snapshot (contrato: nwd_can, obd2_*; o resto só vale se simulado). */
    static Kind kindOf(VehicleSnapshot s) {
        String src = s.source == null ? "" : s.source;
        if (src.startsWith("nwd_can")) return Kind.CAN;
        if (src.startsWith("obd2")) return Kind.OBD;
        return s.simulated ? Kind.SIM : Kind.OTHER;
    }

    /**
     * Recalcula todas as métricas. {@code snaps}: snapshots atuais das fontes disponíveis, em qualquer ordem (null é
     * ignorado). Fontes reais desconhecidas ("none", legado) são ignoradas; simuladas valem, rotuladas SIMULADO.
     */
    public void update(long nowMs, VehicleSnapshot... snaps) {
        List<Src> primary = new ArrayList<>(), secondary = new ArrayList<>();
        if (snaps != null) {
            for (VehicleSnapshot s : snaps) {
                if (s == null) continue;
                Kind k = kindOf(s);
                if (k == Kind.OTHER) continue;
                long age = nowMs - s.timestampMs;
                boolean fresh = s.timestampMs > 0 && age <= SNAPSHOT_MAX_AGE_MS;
                Src src = new Src(s, k, fresh);
                (k == Kind.OBD ? secondary : primary).add(src);
            }
        }
        List<Src> srcs = new ArrayList<>(primary);
        srcs.addAll(secondary);
        anySource = !srcs.isEmpty();

        // 1) sinais diretos (velocidade primeiro: o consumo instantâneo depende dela)
        Reading speed = direct(Metric.SPEED, nowMs, srcs, null);
        Double speedLive = speed.state == State.LIVE ? speed.value : null;
        Reading[] r = new Reading[Metric.values().length];
        r[Metric.SPEED.ordinal()] = speed;
        for (Metric m : Metric.values()) {
            if (m == Metric.SPEED) continue;
            r[m.ordinal()] = direct(m, nowMs, srcs, speedLive);
        }

        // 2) viagem local: velocidade atual (de qualquer fonte) e MAF atual do OBD
        Double maf = null;
        boolean mafSim = false;
        for (Src s : srcs) {
            Double air = s.kind == Kind.OBD && s.fresh ? airGs(s.s) : null;
            if (TripEstimator.litersPerHour(air) != null) {
                maf = air;
                mafSim = s.simulated;
                trip.setEthanolPct(ethanol(s.s));   // flex: mistura real (PID 52) quando lida
                break;
            }
        }
        trip.feed(nowMs, speedLive, maf, speed.state == State.LIVE && (speed.isSimulated() || (maf != null && mafSim)));

        // 3) estimativas onde a regra permite, só para o que ficou sem leitura direta
        r[Metric.INST.ordinal()] = estimateInst(r[Metric.INST.ordinal()], srcs, speedLive, nowMs);
        r[Metric.AVG.ordinal()] = estimateAvg(r[Metric.AVG.ordinal()], nowMs);
        r[Metric.TRIP.ordinal()] = estimateTrip(r[Metric.TRIP.ordinal()], nowMs);

        // 4) memória do último valor bom e "vencido"
        for (Metric m : Metric.values()) {
            Reading x = r[m.ordinal()];
            int i = m.ordinal();
            if (x.state == State.LIVE) {
                held[i] = new Held(x.value, x.origin, x.kind, x.estimated, nowMs);
                out[i] = x;
            } else if (m.hold && held[i] != null && nowMs - held[i].atMs <= HOLD_MS && nowMs >= held[i].atMs) {
                Held h = held[i];
                out[i] = new Reading(m, h.value, h.origin, h.kind, h.estimated, State.STALE, nowMs - h.atMs, null, null);
            } else {
                if (!m.hold || held[i] == null || nowMs - held[i].atMs > HOLD_MS) held[i] = null;
                out[i] = x;
            }
        }
    }

    /** Cilindrada (L) informada pelo usuário; null = não informada (sem estimativa por MAP). */
    private Double displacementL;

    public void setDisplacementL(Double liters) { displacementL = liters; }

    /** MAF lido; só quando o carro não o entrega (null), a estimativa por MAP. MAF inválido não é mascarado. */
    private Double airGs(VehicleSnapshot v) {
        if (v.mafGs != null) return Consumption.d(v.mafGs);
        return SpeedDensity.airGs(Consumption.d(v.mapKpa), Consumption.d(v.rpm), Consumption.d(v.intakeTempC), displacementL);
    }

    private static Reading missing(Metric m, String raw, String why) {
        return new Reading(m, null, Origin.NONE, Kind.OTHER, false, State.MISSING, 0, raw, why);
    }

    private static Reading live(Metric m, Src s, double v, boolean estimated, long nowMs) {
        Origin o = s.simulated ? Origin.SIMULATED : estimated ? Origin.ESTIMATED : s.kind == Kind.OBD ? Origin.OBD : Origin.CAN;
        return new Reading(m, v, o, s.kind, estimated, State.LIVE, Math.max(0, nowMs - s.s.timestampMs), null, null);
    }

    private static boolean inRange(Metric m, Double v) {
        return v != null && !v.isNaN() && !v.isInfinite() && v >= m.min && v <= m.max;
    }

    /** Valor direto do snapshot (já em km/L quando consumo). null = sem valor válido. */
    private static Double directValue(Metric m, Src s, Double speedLive) {
        VehicleSnapshot v = s.s;
        Double x;
        switch (m) {
            case SPEED: x = Consumption.d(v.speedKmh); break;
            case RPM: x = Consumption.d(v.rpm); break;
            case COOLANT: x = Consumption.d(v.coolantTempC); break;
            case OUTSIDE: x = Consumption.d(v.outsideTempC); break;
            case RANGE: x = Consumption.d(v.rangeKm); break;
            case TRIP: x = Consumption.d(v.tripKm); break;
            case AVG: x = v.avgKmPerL(); break;
            case INST: {
                // precisa de velocidade válida e acima do limiar de "parado": a da própria fonte ou a velocidade atual escolhida
                Double sp = Consumption.d(v.speedKmh);
                if (sp == null || !inRange(Metric.SPEED, sp)) sp = speedLive;
                if (sp == null) return null;
                x = Consumption.kmPerL(Consumption.d(v.instantConsumptionL100), sp);
                break;
            }
            default: return null;
        }
        return inRange(m, x) ? x : null;
    }

    private Reading direct(Metric m, long nowMs, List<Src> srcs, Double speedLive) {
        boolean sawStale = false;
        for (Src s : srcs) {
            if (!s.fresh) { sawStale = true; continue; }
            Double v = directValue(m, s, speedLive);
            if (v != null) return live(m, s, v, false, nowMs);
            if (s.s.stale.contains(m.signalId)) sawStale = true;
        }
        String why = sawStale ? "vencido" : srcs.isEmpty() ? "sem fonte" : "sem leitura";
        if (m == Metric.INST && speedLive != null && speedLive <= Consumption.STOPPED_KMH) why = "parado";
        return missing(m, rawNote(m, srcs), why);
    }

    /** Nota "bruto N (unidade n/d)" do computador de bordo da NWD; nunca convertida. */
    private static String rawNote(Metric m, List<Src> srcs) {
        for (Src s : srcs) {
            if (s.kind != Kind.CAN && !(s.kind == Kind.SIM)) continue;
            if (!s.fresh) continue;
            Float raw;
            switch (m) {
                case INST: raw = s.s.board.instantOilRaw; break;
                case AVG: raw = s.s.board.avgOilRaw; break;
                case RANGE: raw = s.s.board.rangeRaw; break;
                case TRIP: raw = s.s.board.tripARaw; break;
                default: return null;
            }
            if (raw != null && !raw.isNaN() && !raw.isInfinite()) {
                return (s.simulated ? "SIMULADO CAN • " : "CAN • ") + "bruto " + formatDec(raw, 1) + " (unidade n/d)";
            }
        }
        return null;
    }

    /** Consumo instantâneo estimado: só OBD com velocidade E MAF válidas, atuais, no mesmo snapshot. */
    private Reading estimateInst(Reading cur, List<Src> srcs, Double speedLive, long nowMs) {
        if (cur.state == State.LIVE) return cur;
        for (Src s : srcs) {
            if (s.kind != Kind.OBD || !s.fresh) continue;
            Double sp = Consumption.d(s.s.speedKmh);
            Double maf = airGs(s.s);
            if (!inRange(Metric.SPEED, sp) || maf == null) continue;
            Double l100 = TripEstimator.estimateL100(maf, sp, ethanol(s.s));
            Double kmpl = l100 == null ? null : Consumption.kmPerL(l100, sp);
            if (kmpl != null && inRange(Metric.INST, kmpl)) return live(Metric.INST, s, kmpl, true, nowMs);
        }
        return cur;
    }

    private Reading estimateAvg(Reading cur, long nowMs) {
        if (cur.state == State.LIVE) return cur;
        Double v = trip.avgKmPerL();
        if (!inRange(Metric.AVG, v)) return cur;
        Origin o = trip.isSimulated() ? Origin.SIMULATED : Origin.ESTIMATED;
        return localReading(Metric.AVG, v, o, Kind.OBD, nowMs);
    }

    private Reading estimateTrip(Reading cur, long nowMs) {
        if (cur.state == State.LIVE) return cur;
        Double v = trip.tripKm();
        if (!inRange(Metric.TRIP, v)) return cur;
        Origin o = trip.isSimulated() ? Origin.SIMULATED : Origin.ESTIMATED;
        return localReading(Metric.TRIP, v, o, Kind.OTHER, nowMs);
    }

    /**
     * Leitura vinda da viagem local: "ao vivo" só se a velocidade válida foi integrada há até SNAPSHOT_MAX_AGE_MS; sem dado
     * novo o acumulado continua visível, mas marcado "vencido há N s" (não congela como se fosse atual).
     */
    private Reading localReading(Metric m, double v, Origin o, Kind k, long nowMs) {
        long last = trip.lastSpeedMs();
        long age = last < 0 ? Long.MAX_VALUE : Math.max(0, nowMs - last);
        if (age <= SNAPSHOT_MAX_AGE_MS) return new Reading(m, v, o, k, true, State.LIVE, age, null, null);
        return new Reading(m, v, o, k, true, State.STALE, age == Long.MAX_VALUE ? 0 : age, null, null);
    }

    // ---- formatação (pt-BR, sem Locale: vírgula decimal e ponto de milhar)

    public static String formatDec(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "—";
        boolean neg = v < 0;
        double a = Math.abs(v);
        long scale = decimals <= 0 ? 1 : decimals == 1 ? 10 : 100;
        long q = Math.round(a * scale);
        long ip = q / scale;
        String is = Long.toString(ip);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < is.length(); i++) {
            if (i > 0 && (is.length() - i) % 3 == 0) sb.append('.');
            sb.append(is.charAt(i));
        }
        if (decimals > 0) {
            String fs = Long.toString(q % scale);
            while (fs.length() < decimals) fs = "0" + fs;
            sb.append(',').append(fs);
        }
        return (neg && q != 0 ? "-" : "") + sb;
    }

    public static String format(Metric m, double v) {
        int d = m.decimals < 0 ? (Math.abs(v) >= 100 ? 0 : 1) : m.decimals;
        return formatDec(v, d);
    }

    /** "12 s" / "3 min" / "2 h". */
    public static String ageText(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h";
    }

    /** Zera a viagem local (identidade própria; não mexe no Trip A/B do painel). */
    private Double fuelEthanolPct;

    /** Etanol (%) do combustível informado em Ajustes; só vale sem leitura do PID 52. null = premissa de gasolina pura. */
    public void setFuelEthanolPct(Double pct) { fuelEthanolPct = pct; }

    private Double ethanol(VehicleSnapshot s) {
        Double read = Consumption.d(s.ethanolPct);
        return read != null && !read.isNaN() && read >= 0 ? read : fuelEthanolPct;
    }

    public void resetLocalTrip() { trip.reset(); }
}
