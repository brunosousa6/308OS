package br.os308.shell.vehicle;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * CSV das viagens: separador ';', decimal com vírgula, UTF-8, datas locais "aaaa-mm-dd hh:mm:ss" no fuso informado (sem sufixo),
 * campos com ';' '"' ou quebra de linha entre aspas; vazio = desconhecido (nunca 0).
 *
 * <p>Esquema 3 = esquema 2 + 15 colunas no fim (veja {@link #HEADER}).
 *
 * <p>Esquema 2: as 26 colunas antigas mantêm a ordem; MUDAM de significado só velocidade_media_kmh (agora distancia_km registrada /
 * duracao_s; antes somava a retida) e qualidade (novo valor "parcial"). Novas, no fim: retencao_km (estimada, fora de distancia_km),
 * total_estimado_km e velocidade_media_total_estimada_kmh (registrada + retida; só com retenção), movimento_retido_s, parado_retido_s
 * (vazios em registros com versao_calculo menor que 3: retenção desconhecida), cobertura_temporal_pct (vazio em legado/sem
 * combustível), lacuna_combustivel_km (efetiva; vazio = desconhecida), lacuna_raise_reconciliada_s, versao_calculo,
 * qualidade_registro, parametros_combustivel, base_media_velocidade ("distancia_registrada") e esquema_csv.
 */
public final class TripCsv {
    /** Cabeçalho do esquema 2 (39 colunas), prefixo exato de {@link #HEADER}. */
    public static final String HEADER_V2 = "id;inicio;fim;duracao_s;distancia_km;em_movimento_s;parado_s;sem_dado_s;consumo_km_l;litros;"
            + "litros_medidos_raise;litros_estimados_obd;cobertura_medida_pct;cobertura_estimada_pct;velocidade_media_kmh;"
            + "preco_litro;preco_origem;custo;motivo_fim;confianca_fim;qualidade;fonte_velocidade;fonte_combustivel;origem;"
            + "lacuna_combustivel_s;metodo_combustivel;"
            + "retencao_km;total_estimado_km;velocidade_media_total_estimada_kmh;movimento_retido_s;parado_retido_s;cobertura_temporal_pct;"
            + "lacuna_combustivel_km;lacuna_raise_reconciliada_s;versao_calculo;qualidade_registro;parametros_combustivel;"
            + "base_media_velocidade;esquema_csv";
    /**
     * Esquema 3 (aditivo): as 39 colunas do esquema 2 ({@link #HEADER_V2}) ficam intactas e na mesma ordem (esquema_csv agora vale 3);
     * as novas vão só no fim. Vazio = desconhecido/não aplicável. Linhas CALC 0-3 (sem contabilidade do motor CALC 4) saem com TODAS as
     * novas vazias: nada é recalculado nem inventado. eco_estado e eco_referencia_l100 ficam sempre vazias (não há baseline
     * armazenado por viagem; ECO retroativo seria inventado). Não há coluna confianca_preco: não existe campo verificável para ela.
     * custo_conhecido_parcial_brl = custo dos litros contabilizados (completo ou parcial); custo_parcial: sim = há custo/litros
     * precificados mas a viagem não tem custo completo; nao = custo completo; vazio = sem custo conhecido.
     * confianca_consumo = TripStats.Confidence (NONE/LOW/MEDIUM, nunca "alta"); vazio sem o livro de calibração e com estimativa.
     */
    public static final String HEADER = HEADER_V2
            + ";motor_ligado_s;inicio_base;litros_precificados;custo_precificado;custo_parcial;alteracoes_preco;confianca_consumo;"
            + "cobertura_distancia_pct;calibracao_versao;calibracao_validada;fonte_combustivel_detalhada;eco_estado;eco_referencia_l100;"
            + "custo_conhecido_parcial_brl;origem_preco";
    public static final int SCHEMA = 3;

    private TripCsv() { }

    /** Compatível com chamadores antigos: sem livro de calibração (confianca_consumo/calibracao_validada vazias quando dependem dele). */
    public static String build(List<MyTrip> trips, TimeZone tz) {
        return build(trips, tz, null);
    }

    /** @param ledger {@link CalibrationLedger#entries}; null = desconhecido. */
    public static String build(List<MyTrip> trips, TimeZone tz, List<CalibrationLedger.Entry> ledger) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        f.setTimeZone(tz);
        StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
        for (MyTrip t : trips) {
            sb.append(esc(t.id)).append(';').append(f.format(new Date(t.startMs))).append(';')
              .append(t.endMs > 0 ? f.format(new Date(t.endMs)) : "").append(';')
              .append(t.durationMs() / 1000).append(';').append(num(t.distKm, 2)).append(';')
              .append(t.movingMs < 0 ? "" : String.valueOf(t.movingMs / 1000)).append(';')
              .append(t.stoppedMs < 0 ? "" : String.valueOf(t.stoppedMs / 1000)).append(';')
              .append(t.movingMs < 0 ? "" : String.valueOf(Math.max(0, t.gapMs) / 1000)).append(';')
              .append(num(t.avgKmPerL(), 2)).append(';').append(t.hasFuel() ? num(t.fuelL(), 3) : "").append(';')
              .append(t.raiseL > 0 ? num(t.raiseL, 3) : "").append(';')
              .append(t.estimatedL() > 0 ? num(t.estimatedL(), 3) : "").append(';')
              .append(t.hasFuel() ? num(100 * t.coverageMeasured(), 0) : "").append(';')
              .append(t.hasFuel() ? num(100 * t.coverageEstimated(), 0) : "").append(';')
              .append(num(t.avgSpeedKmh(), 1)).append(';').append(num(t.pricePerL, 2)).append(';').append(esc(t.pricePerL == null ? "" : t.priceSrcText())).append(';').append(num(t.cost(), 2)).append(';')
              .append(esc(t.reasonText())).append(';').append(esc(t.confidenceText())).append(';')
              .append(qualityText(t)).append(';')
              .append(esc(t.speedSrc)).append(';').append(esc(t.fuelSourceText())).append(';').append(esc(t.origin)).append(';')
              .append(t.effectiveFuelGapMs() < 0 ? "" : String.valueOf(t.effectiveFuelGapMs() / 1000)).append(';')
              .append(esc(t.fuelMethod)).append(';');
            boolean rk = t.retentionKnown(), tot = rk && t.hasRetention();
            sb.append(rk ? num(t.retainedKm, 2) : "").append(';')
              .append(tot ? num(t.totalKm(), 2) : "").append(';')
              .append(tot ? num(t.totalAvgSpeedKmh(), 1) : "").append(';')
              .append(rk ? String.valueOf(t.retainedMs / 1000) : "").append(';')
              .append(rk ? String.valueOf(t.retainedStoppedMs / 1000) : "").append(';')
              .append(t.hasFuel() && !t.legacyFuel() ? num(100 * t.coverageTime(), 0) : "").append(';')
              .append(t.effectiveFuelGapKm() < 0 ? "" : num(t.effectiveFuelGapKm(), 2)).append(';')
              .append(t.legacyFuel() ? "" : String.valueOf(Math.min(t.fuelGapMs, t.raiseGapMs) / 1000)).append(';')
              .append(t.calcVersion).append(';').append(esc(t.quality)).append(';').append(esc(t.fuelParams)).append(';')
              .append("distancia_registrada;").append(SCHEMA).append(';');
            appendV3(sb, t, ledger);
            sb.append("\r\n");
        }
        return sb.toString();
    }

    /** Colunas novas do esquema 3 (15, sem separador final). */
    static void appendV3(StringBuilder sb, MyTrip t, List<CalibrationLedger.Entry> ledger) {
        boolean c4 = t.calcVersion >= MyTrip.CALC_VERSION, p4 = t.v4();
        Double cc = p4 ? t.costCovered() : null;
        String partial = "";
        if (p4) partial = t.cost() != null ? "nao" : (t.pricedL > 0 || cc != null) ? "sim" : "";
        MyTrip.FuelBasis b = t.fuelBasis();
        String conf = "", calV = "", calOk = "";
        if (c4) {
            if (!t.hasFuel() || b == MyTrip.FuelBasis.UNKNOWN) conf = TripStats.Confidence.NONE.name();
            else if (ledger != null) conf = TripStats.confidence(t, ledger).name();
            else if (b == MyTrip.FuelBasis.MEASURED) conf = TripStats.confidence(t, new java.util.ArrayList<CalibrationLedger.Entry>()).name();
            calV = calibVersions(t.fuelParams);
            if (ledger != null && (b == MyTrip.FuelBasis.ESTIMATED || b == MyTrip.FuelBasis.MIXED)) calOk = TripStats.isCalibrated(t, ledger) ? "sim" : "nao";
        }
        sb.append(c4 ? String.valueOf(t.engineMs / 1000) : "").append(';')
          .append(c4 ? esc(t.startBasis) : "").append(';')
          .append(p4 ? num(t.pricedL, 3) : "").append(';')
          .append(p4 ? num(t.pricedBrl, 2) : "").append(';')
          .append(partial).append(';')
          .append(p4 ? String.valueOf(t.priceChanges) : "").append(';')
          .append(conf).append(';')
          .append(c4 && t.hasFuel() ? num(100 * t.coverageTotal(), 0) : "").append(';')
          .append(esc(calV)).append(';')
          .append(calOk).append(';')
          .append(c4 ? fuelBasisText(b) : "").append(';')
          .append(';')   // eco_estado: sem baseline reproduzível por viagem
          .append(';')   // eco_referencia_l100: idem
          .append(cc == null ? "" : num(cc, 2)).append(';')
          .append(p4 ? esc(t.priceSrc) : "");
    }

    /** Versões distintas de "calib=N" em fuelParams, em ordem, separadas por "+"; vazio sem calibração. */
    static String calibVersions(String params) {
        if (params == null) return "";
        StringBuilder out = new StringBuilder();
        int i = 0;
        while ((i = params.indexOf("calib=", i)) >= 0) {
            int j = i + 6, e = j;
            while (e < params.length() && Character.isDigit(params.charAt(e))) e++;
            String v = params.substring(j, e);
            if (!v.isEmpty() && ("+" + out + "+").indexOf("+" + v + "+") < 0) out.append(out.length() > 0 ? "+" : "").append(v);
            i = Math.max(e, j);
        }
        return out.toString();
    }

    static String fuelBasisText(MyTrip.FuelBasis b) {
        switch (b) {
            case ESTIMATED: return "estimado_obd";
            case MEASURED: return "medido_raise";
            case MIXED: return "misto";
            default: return "";
        }
    }

    /** UI-01: legado nunca é "completa" (cobertura de combustível no tempo desconhecida). */
    static String qualityText(MyTrip t) {
        if (!t.hasFuel()) return "sem combustivel";
        if (!t.avgSufficient()) return "cobertura incompleta";
        if (t.legacyFuel()) return "legado (cobertura desconhecida)";
        return t.fuelComplete() ? "completa" : "parcial";
    }

    static String num(Double v, int dec) {
        if (v == null || v.isNaN() || v.isInfinite()) return "";
        return String.format(Locale.ROOT, "%." + dec + "f", v).replace('.', ',');
    }

    private static String esc(String s) {
        if (s == null) return "";
        if (s.indexOf(';') < 0 && s.indexOf('"') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0) return s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
