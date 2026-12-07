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
 * <p>Esquema 2: as 26 colunas antigas mantêm a ordem; MUDAM de significado só velocidade_media_kmh (agora distancia_km registrada /
 * duracao_s; antes somava a retida) e qualidade (novo valor "parcial"). Novas, no fim: retencao_km (estimada, fora de distancia_km),
 * total_estimado_km e velocidade_media_total_estimada_kmh (registrada + retida; só com retenção), movimento_retido_s, parado_retido_s
 * (vazios em registros com versao_calculo menor que 3: retenção desconhecida), cobertura_temporal_pct (vazio em legado/sem
 * combustível), lacuna_combustivel_km (efetiva; vazio = desconhecida), lacuna_raise_reconciliada_s, versao_calculo,
 * qualidade_registro, parametros_combustivel, base_media_velocidade ("distancia_registrada") e esquema_csv.
 */
public final class TripCsv {
    public static final String HEADER = "id;inicio;fim;duracao_s;distancia_km;em_movimento_s;parado_s;sem_dado_s;consumo_km_l;litros;"
            + "litros_medidos_raise;litros_estimados_obd;cobertura_medida_pct;cobertura_estimada_pct;velocidade_media_kmh;"
            + "preco_litro;preco_origem;custo;motivo_fim;confianca_fim;qualidade;fonte_velocidade;fonte_combustivel;origem;"
            + "lacuna_combustivel_s;metodo_combustivel;"
            + "retencao_km;total_estimado_km;velocidade_media_total_estimada_kmh;movimento_retido_s;parado_retido_s;cobertura_temporal_pct;"
            + "lacuna_combustivel_km;lacuna_raise_reconciliada_s;versao_calculo;qualidade_registro;parametros_combustivel;"
            + "base_media_velocidade;esquema_csv";
    public static final int SCHEMA = 2;

    private TripCsv() { }

    public static String build(List<MyTrip> trips, TimeZone tz) {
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
              .append("distancia_registrada;").append(SCHEMA).append("\r\n");
        }
        return sb.toString();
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
