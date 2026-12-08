package br.os308.shell.vehicle;

/**
 * Proveniência (fonte + estado) por métrica do hero da Início. Reaproveita {@link BoardModel.Reading} (mesma base do
 * Carro/Painel); métricas fora do modelo (nível, bateria, hodômetro, média da viagem local) usam o snapshot. Sem Android.
 * Regras: simulado SEMPRE vira SIMULADO; Raise/NWD segue o grau por variável (RaiseConfidence), igual ao Carro/Painel; sem grau conhecido = "PROVÁVEL"; sem leitura = "sem dados".
 */
public final class HeroProvenance {
    private HeroProvenance() {}

    public static final String NONE = "sem dados";
    public static final String STATE_STALE = "vencido · ";
    public static final String STATE_HELD = "retido · ";
    /** Limite de caracteres da etiqueta (2 linhas de ~25 a 10 sp em ~150 dp); testado para todas as combinações. */
    public static final int MAX_CHARS = 50;

    /** Valor mantido pela histerese da Início: o estado "retido" vem antes de tudo. */
    public static String held(String tag) { return STATE_HELD + tag; }
    public static final String RAISE_PROBABLE = RaiseTrip.ORIGIN + " — PROVÁVEL";

    /** Etiqueta curta (cabe em ~150 dp a 10 sp) de uma leitura do modelo. */
    public static String ofReading(BoardModel.Reading r) { return ofReading(r, null); }

    /**
     * Com {@code rt} o grau do Raise é o POR VARIÁVEL de {@link RaiseConfidence} (mesma regra de RaiseNote no Carro/Painel:
     * confirmado sem ressalva; provável/não verificado marcados). Sem o item (rt nulo) assume o lado conservador: PROVÁVEL.
     */
    public static String ofReading(BoardModel.Reading r, RaiseTrip rt) {
        if (r == null || r.state == BoardModel.State.MISSING || r.origin == BoardModel.Origin.NONE) return NONE;
        String o = r.origin == BoardModel.Origin.RAISE ? raiseTag(r.metric, rt) : originTag(r);
        return r.state == BoardModel.State.STALE ? STATE_STALE + o : o;   // estado PRIMEIRO: um corte no fim nunca o esconde
    }

    static String raiseTag(BoardModel.Metric m, RaiseTrip rt) {
        RaiseTrip.Item it = null;
        if (rt != null && m != null) {
            switch (m) {
                case INST: it = rt.inst; break;
                case AVG: it = rt.aAvg; break;
                case RANGE: it = rt.range; break;
                case TRIP: it = rt.aKm; break;
                default: break;
            }
        }
        if (it == null) return RAISE_PROBABLE;
        switch (it.grade) {
            case CONFIRMED: return RaiseTrip.ORIGIN;   // = BoardModel.Origin.RAISE.label, o mesmo texto do Painel/Carro
            case UNVERIFIED: return RaiseTrip.ORIGIN + " — NÃO VERIF.";
            default: return RAISE_PROBABLE;
        }
    }

    private static String originTag(BoardModel.Reading r) {
        switch (r.origin) {
            case SIMULATED: return r.originText();                  // "SIMULADO CAN" etc.
            case RAISE: return RAISE_PROBABLE;
            case OBD: return "OBD";
            case CAN: return "CAN";
            case ESTIMATED: return "Estimado";
            default: return NONE;
        }
    }

    /** Fonte de um snapshot: SIMULADO > OBD > CAN; fonte real desconhecida = "fonte n/d" (não inventa origem). */
    static String ofSnapshot(VehicleSnapshot s) {
        if (s == null) return NONE;
        if (s.simulated) return "SIMULADO";
        BoardModel.Kind k = BoardModel.kindOf(s);
        return k == BoardModel.Kind.OBD ? "OBD" : k == BoardModel.Kind.CAN ? "CAN" : "fonte n/d";
    }

    /**
     * Etiqueta do item {@code id} do hero. {@code shown} = texto exibido pelo hero ("—" = sem valor). Itens do modelo usam a
     * leitura (inclui vencido); os demais seguem o mesmo critério de escolha de {@link HeroMetrics#value}: CAN primeiro, OBD se o CAN não tem.
     */
    public static String tag(String id, BoardModel model, VehicleSnapshot bs, VehicleSnapshot obd, String shown) {
        BoardModel.Metric m = HeroMetrics.metricOf(id);
        if (model != null && m != null) return ofReading(model.reading(m), model.raise());
        boolean has = shown != null && !"—".equals(shown);
        if (!has) return NONE;
        if ("mytrip_avg".equals(id)) return "Estimado";             // média da viagem local (km ÷ L), nunca leitura do painel
        if (bs != null && !"—".equals(HeroMetrics.value(id, bs))) return ofSnapshot(bs);
        return ofSnapshot(obd != null ? obd : bs);
    }
}
