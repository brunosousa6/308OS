package br.os308.shell.vehicle;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** CSV das viagens: separador ';', decimal com vírgula, UTF-8, datas locais "aaaa-mm-dd hh:mm:ss"; vazio = sem dado (nunca 0). */
public final class TripCsv {
    public static final String HEADER = "id;inicio;fim;duracao_s;distancia_km;em_movimento_s;parado_s;sem_dado_s;consumo_km_l;litros;"
            + "litros_medidos_raise;litros_estimados_obd;cobertura_medida_pct;cobertura_estimada_pct;velocidade_media_kmh;"
            + "preco_litro;preco_origem;custo;motivo_fim;confianca_fim;qualidade;fonte_velocidade;fonte_combustivel;origem;"
            + "lacuna_combustivel_s;metodo_combustivel";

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
              .append(esc(t.fuelMethod)).append("\r\n");
        }
        return sb.toString();
    }

    /** UI-01: legado nunca é "completa" (cobertura de combustível no tempo desconhecida). */
    static String qualityText(MyTrip t) {
        if (!t.hasFuel()) return "sem combustivel";
        if (t.incomplete()) return "cobertura incompleta";
        return t.legacyFuel() ? "legado (cobertura desconhecida)" : "completa";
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
