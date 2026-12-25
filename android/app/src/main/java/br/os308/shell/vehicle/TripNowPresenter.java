package br.os308.shell.vehicle;

/**
 * Apresentador PURO (sem Android) de "Minha viagem agora" (Cockpit V3): é o formatador ÚNICO de km/L, km, litros, duração, custo e ECO curto.
 * Entradas: {@link TripStats.Current} (MyTripRecorder + CalibrationLedger), o {@link EcoWeekly.Result} da Home (mesma referência semanal) e,
 * opcionalmente, o {@link RangePresenter}. Sem estado: duas chamadas com a mesma entrada dão o mesmo modelo (reconexão não duplica nada).
 * Regras: sem dado = "—" (nunca 0 inventado); custo só com preço conhecido (null sem preço; parcial marcado); litros estimados levam a flag
 * (a UI mostra "~"); simulado nunca é apresentado como real. Os primitivos públicos também servem o {@code SinceStartPresenter}.
 */
public final class TripNowPresenter {
    public static final String NONE = "—";

    private TripNowPresenter() { }

    public static TripNowUiModel of(TripStats.Current c, EcoWeekly.Result eco, RangePresenter range, boolean simulated) {
        String rangeText = rangeText(range);
        if (c == null || !c.available) {
            return new TripNowUiModel(false, NONE, NONE, NONE, false, NONE, null, "Sem viagem", rangeText, simulated ? "SIMULADO" : NONE, simulated,
                    "km/L", false, false, false, "neutral");
        }
        boolean estimated = c.basis == MyTrip.FuelBasis.ESTIMATED || c.basis == MyTrip.FuelBasis.MIXED;
        String cost = c.costBrl != null ? money(c.costBrl) : c.costCoveredBrl != null ? money(c.costCoveredBrl) : null;
        boolean partial = c.costBrl == null && c.costCoveredBrl != null;
        boolean low = c.confidence == TripStats.Confidence.LOW;
        return new TripNowUiModel(true, avg(c, false), num(c.km, 1), num(c.liters, 1), estimated && c.liters != null, clock(c.durationMs), cost,
                ecoText(eco), rangeText, simulated ? "SIMULADO" : source(c), simulated,
                c.idleOnly ? "L/h" : "km/L", c.idleOnly, c.stale, partial, ecoTone(eco, low));
    }

    // ---- primitivos (formatador único)

    /** Decimal pt-BR com {@code decimals} casas; null, NaN e infinito = "—". */
    public static String num(Double v, int decimals) {
        return v == null || v.isNaN() || v.isInfinite() ? NONE : BoardModel.formatDec(v, decimals);
    }

    /**
     * Consumo médio: km/L (ou L/100 km com {@code l100}); viagem só em marcha lenta mostra L/h (km/L não se aplica). Valor ausente ou não
     * positivo = "—".
     */
    public static String avg(TripStats.Current c, boolean l100) {
        if (c == null || !c.available) return NONE;
        Double v = c.idleOnly ? c.litersPerHour : l100 ? c.l100 : c.kmPerL;
        return v != null && !v.isNaN() && !v.isInfinite() && v > 0 ? BoardModel.formatDec(v, 1) : NONE;
    }

    /** "hh:mm" (00:42); horas podem passar de 99 sem cortar; duração inválida ou zero = "—". */
    public static String clock(long ms) {
        if (ms <= 0) return NONE;
        return clockZero(ms);
    }

    /** Igual a {@link #clock(long)}, mas 0 ms = "00:00" (relógio, não dado ausente). */
    public static String clockZero(long ms) {
        long m = Math.max(ms, 0L) / 60000L;
        return (m / 60 < 10 ? "0" : "") + (m / 60) + ":" + (m % 60 < 10 ? "0" : "") + (m % 60);
    }

    /** "R$ 21,50". */
    public static String money(double brl) { return "R$ " + BoardModel.formatDec(brl, 2); }

    /** Etiqueta da origem dos litros. ESTIMATED = vazão de ar do OBD; MEASURED = deltas do computador original. */
    public static String source(TripStats.Current c) {
        switch (c.basis) {
            case ESTIMATED: return "Estimado (OBD)";
            case MEASURED: return "Medido pelo carro";
            case MIXED: return "Estimado (OBD) + OEM";
            default: return "Sem dado de combustível";
        }
    }

    /**
     * ECO curto a partir do estado JÁ com histerese ({@link EcoWeekly.Display}); o texto segue {@code state}, nunca o sinal do delta.
     * "8,4% melhor" / "Na sua média" / "6,2% pior" / "Formando sua média" / motivo real ("Aguardando 2 km").
     */
    public static String ecoText(EcoWeekly.Result r) {
        if (r == null) return NONE;
        switch (r.state) {
            case MELHOR: return r.deltaPct == null ? "Melhor que sua média" : BoardModel.formatDec(Math.abs(r.deltaPct), 1) + "% melhor";
            case PIOR: return r.deltaPct == null ? "Pior que sua média" : BoardModel.formatDec(Math.abs(r.deltaPct), 1) + "% pior";
            case NA_REFERENCIA: return "Na sua média";
            case SEM_HISTORICO: return r.worldMismatch ? "Simulado: sem comparação" : "Formando sua média";
            default:
                if (r.idle) return r.idleLph == null ? "Parado, motor ligado" : "Parado: " + BoardModel.formatDec(r.idleLph, 1) + " L/h";
                if (r.tripMissingKm > 0) return "Aguardando " + km(r.tripMissingKm);
                return "Aguardando dados";
        }
    }

    /** Uma casa pt-BR, sem ",0": "2 km", "1,3 km". */
    static String km(double v) {
        String t = BoardModel.formatDec(v, 1);
        return (t.endsWith(",0") ? t.substring(0, t.length() - 2) : t) + " km";
    }

    /** Tom do ECO: confiança baixa nunca fica verde nem de alerta (mesma regra da Home). */
    static String ecoTone(EcoWeekly.Result r, boolean lowConfidence) {
        if (r == null || lowConfidence) return "neutral";
        switch (r.state) {
            case MELHOR: return "good";
            case PIOR: return "warn";
            case NA_REFERENCIA: return "normal";
            default: return "neutral";
        }
    }

    /** Autonomia secundária ("115 km · há 8 min"); null quando indisponível (nunca "0 km"). */
    static String rangeText(RangePresenter p) {
        if (p == null || !p.hasValue()) return null;
        String tag;
        switch (p.freshness) {
            case RETIDA: tag = " · há " + BoardModel.ageText(p.ageMs); break;
            case RESTAURADA: tag = " · restaurada"; break;
            default: tag = ""; break;
        }
        return p.number + " " + p.unit + tag + (p.isSimulated() ? " · simulado" : p.isEstimated() ? " · estimada" : "");
    }
}
