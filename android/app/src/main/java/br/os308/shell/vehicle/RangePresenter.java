package br.os308.shell.vehicle;

/**
 * Apresentador PURO da autonomia da Início (sem Android): transforma a leitura do {@link BoardModel} em número, unidade, origem,
 * frescor, idade e uma explicação curta em pt-BR. Entrada recomendada: {@code model.readingAt(Metric.RANGE, monoAgora)} (inclui o
 * tempo desde o último {@code update}). Regras (plano VC41 A3/A4):
 * <ul>
 *   <li>AO VIVO = "Carro ao vivo"; vencida com valor válido dentro da retenção = "Última leitura do carro há 8 min"
 *       (retida, com a idade); restaurada (idade {@link BoardModel#AGE_NONE}, ou item Raise RESTORED) = "Restaurado, sem dado novo";
 *       sem valor, valor inválido ou idade acima do limite = "—" + "Sem leitura".</li>
 *   <li>Simulado SEMPRE rotulado "Simulado", nunca "Carro ao vivo".</li>
 *   <li>Estimativa (nível × média) só entra se a original não tiver leitura utilizável e só com valor válido; rotulada "Estimada".
 *       Original e estimada nunca se misturam em silêncio: a origem acompanha o número.</li>
 * </ul>
 * Só apresenta: não valida o carro, não inventa valor e não altera o modelo. O log fica na camada Android; aqui só
 * {@link #transitionNote()}.
 */
public final class RangePresenter {
    /** Frescor da autonomia como mostrada (mais fino que {@link BoardModel.State}). */
    public enum Freshness { LIVE, RETIDA, RESTAURADA, SEM_LEITURA }

    /** Retenção máxima de um quadro Raise FD (TTL + 24 h); acima disso a autonomia some. */
    public static final long MAX_RETAIN_RAISE_MS = NwdTripStore.TTL_MS + RaiseTrip.HOLD_FD_MS;
    /** Retenção máxima das demais origens (TTL do OBD + retenção do modelo). */
    public static final long MAX_RETAIN_OTHER_MS = BoardModel.OBD_SNAPSHOT_MAX_AGE_MS + BoardModel.HOLD_MS;

    public static final String DASH = "—";
    public static final String UNIT = "km";

    /** "115" ou "—". */
    public final String number;
    /** Sempre "km". */
    public final String unit = UNIT;
    /** "Carro", "Carro (CAN)", "OBD-II", "Estimada", "Simulado" ou "—". */
    public final String origin;
    public final Freshness freshness;
    /** Idade em ms; {@link BoardModel#AGE_NONE} = sem amostra nesta sessão (restaurada); 0 sem leitura. */
    public final long ageMs;
    /** "Carro ao vivo" / "Última leitura do carro há 8 min" / "Restaurado, sem dado novo" / "Sem leitura". */
    public final String explanation;
    /** Motivo do descarte quando SEM_LEITURA; null nos demais. */
    public final String discardReason;
    /** Valor bruto recebido do modelo (diagnóstico); null = nenhum. */
    private final Double rawValue;
    private final boolean simulated, estimated;

    private RangePresenter(String number, String origin, Freshness freshness, long ageMs, String explanation, String discardReason,
                           Double rawValue, boolean simulated, boolean estimated) {
        this.number = number;
        this.origin = origin;
        this.freshness = freshness;
        this.ageMs = ageMs;
        this.explanation = explanation;
        this.discardReason = discardReason;
        this.rawValue = rawValue;
        this.simulated = simulated;
        this.estimated = estimated;
    }

    /** Há número para mostrar (ao vivo, retido ou restaurado). */
    public boolean hasValue() { return freshness != Freshness.SEM_LEITURA; }

    public boolean isSimulated() { return simulated; }

    public boolean isEstimated() { return estimated; }

    /** Só a autonomia original (painel/Raise/CAN/OBD) do modelo. */
    public static RangePresenter of(BoardModel.Reading original) { return of(original, null, null); }

    /** Original e, na falta dela, a estimada (ver {@link #of(BoardModel.Reading, BoardModel.Reading, RaiseTrip.Item)}). */
    public static RangePresenter of(BoardModel.Reading original, BoardModel.Reading estimated) { return of(original, estimated, null); }

    /**
     * Escolha explícita (nada de mistura silenciosa): original AO VIVO &gt; estimada AO VIVO &gt; original retida &gt; estimada
     * retida &gt; sem leitura. A estimada só existe com nível de combustível válido (o modelo devolve MISSING sem ele).
     * {@code raiseRange} (opcional) = {@code model.raise().range}: diferencia "restaurado" (execução anterior) de "retido".
     */
    public static RangePresenter of(BoardModel.Reading original, BoardModel.Reading estimated, RaiseTrip.Item raiseRange) {
        RangePresenter o = one(original, raiseRange);
        RangePresenter e = one(estimated, null);
        if (o.freshness == Freshness.LIVE) return o;
        if (e.freshness == Freshness.LIVE) return e;
        if (o.hasValue()) return o;
        if (e.hasValue()) return e;
        // sem nada utilizável: o motivo vem da original, salvo se só a estimada tinha leitura (descartada por valor/idade)
        boolean oReal = original != null && original.state != BoardModel.State.MISSING;
        boolean eReal = estimated != null && estimated.state != BoardModel.State.MISSING;
        return oReal || !eReal ? o : e;
    }

    private static RangePresenter one(BoardModel.Reading r, RaiseTrip.Item raiseRange) {
        if (r == null) return none("sem leitura", null, false, false);
        boolean sim = r.origin == BoardModel.Origin.SIMULATED || r.kind == BoardModel.Kind.SIM;
        boolean est = r.estimated || r.origin == BoardModel.Origin.ESTIMATED;
        if (r.state == BoardModel.State.MISSING) return none(r.why != null ? r.why : r.rawNote != null ? "valor bruto sem unidade" : "sem leitura", r.value, sim, est);
        Double v = r.value;
        if (v == null) return none("valor nulo", null, sim, est);
        if (v.isNaN() || v.isInfinite() || v < BoardModel.Metric.RANGE.min || v > BoardModel.Metric.RANGE.max)
            return none("valor fora da faixa", v, sim, est);
        String org = originLabel(r, sim, est);
        String num = String.valueOf(Math.round(v));
        if (r.state == BoardModel.State.LIVE) {
            String ex = sim ? "Simulado" : est ? "Estimada (nível × média)" : "Carro ao vivo";
            return new RangePresenter(num, org, Freshness.LIVE, Math.max(0, r.ageMs), ex, null, v, sim, est);
        }
        // STALE: restaurada (sem amostra nesta sessão, ou item Raise de execução anterior) ou retida com idade
        boolean restoredRaise = r.origin == BoardModel.Origin.RAISE && raiseRange != null
                && raiseRange.freshness == RaiseTrip.Freshness.RESTORED;
        if (r.ageMs == BoardModel.AGE_NONE) {
            String ex = sim ? "Simulado, restaurado sem dado novo" : "Restaurado, sem dado novo";
            return new RangePresenter(num, org, Freshness.RESTAURADA, BoardModel.AGE_NONE, ex, null, v, sim, est);
        }
        // simulado pode ser quadro Raise simulado (origem vira SIMULATED): usa o limite largo; o modelo já impõe o curto às demais fontes
        long limit = r.origin == BoardModel.Origin.RAISE || sim ? MAX_RETAIN_RAISE_MS : MAX_RETAIN_OTHER_MS;
        if (r.ageMs < 0) return none("idade inválida (relógio inconsistente)", v, sim, est);
        if (r.ageMs > BoardModel.MAX_PLAUSIBLE_AGE_MS) return none("idade implausível", v, sim, est);
        if (r.ageMs > limit) return none("idade acima do limite de retenção", v, sim, est);
        String age = BoardModel.ageText(r.ageMs);
        if (restoredRaise) {
            String ex = (sim ? "Simulado, restaurado" : "Restaurado") + ", sem dado novo (há ~" + age + ")";
            return new RangePresenter(num, org, Freshness.RESTAURADA, r.ageMs, ex, null, v, sim, est);
        }
        String ex = sim ? "Simulado, última leitura há " + age
                : est ? "Estimada, última leitura há " + age
                : "Última leitura do carro há " + age;
        return new RangePresenter(num, org, Freshness.RETIDA, r.ageMs, ex, null, v, sim, est);
    }

    private static String originLabel(BoardModel.Reading r, boolean sim, boolean est) {
        if (sim) return "Simulado";
        if (est) return "Estimada";
        switch (r.origin) {
            case RAISE: return "Carro";
            case CAN: return "Carro (CAN)";
            case OBD: return "OBD-II";
            default: return DASH;
        }
    }

    private static RangePresenter none(String why, Double raw, boolean sim, boolean est) {
        return new RangePresenter(DASH, DASH, Freshness.SEM_LEITURA, 0, "Sem leitura", why, raw, sim, est);
    }

    /** Versão curta da explicação para legendas de 1 linha (≈ 25 caracteres): "Última leitura há 8 min". */
    public String shortText() {
        switch (freshness) {
            case LIVE: return simulated ? "Simulado" : estimated ? "Estimada" : "Carro ao vivo";
            case RETIDA: {
                String t = "Última leitura há " + BoardModel.ageText(ageMs);
                return simulated ? "Simulado · " + t : estimated ? "Estimada · " + t : t;
            }
            case RESTAURADA: return simulated ? "Simulado · restaurado" : "Restaurado, sem dado novo";
            default: return "Sem leitura";
        }
    }

    /**
     * Linha de diagnóstico da transição (A1), SEM VIN/identificadores: origem, estado, idade, valor bruto e motivo do descarte.
     * Quem tem Android a registra (ex.: Log.i) quando o estado ou a origem mudam; este módulo não loga.
     */
    public String transitionNote() {
        return "autonomia origem=" + origin + " estado=" + freshness + " idade_ms=" + ageMs
                + " bruto=" + (rawValue == null ? "-" : String.valueOf(rawValue)) + " motivo=" + (discardReason == null ? "-" : discardReason);
    }
}
