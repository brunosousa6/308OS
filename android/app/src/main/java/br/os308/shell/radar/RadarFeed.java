package br.os308.shell.radar;

import java.util.Locale;

/**
 * C23 (D3): parte PURA do aviso de radar (sem Android, testável em JVM). Junta a chave {@code radar_enabled}, a base do cartão
 * e o fix de GPS à {@link RadarAlertPolicy} da referência. Qualquer dúvida (chave desligada, sem base, fix velho, sem rumo,
 * sem velocidade) devolve {@link RadarAlertPolicy#NONE}: silêncio, nunca um aviso inventado.
 */
public final class RadarFeed {
    /** Fix mais velho que isto não é "posição agora": sem aviso. */
    public static final long FIX_MAX_AGE_MS = 3000;
    /** Velocidade do CAN em ou abaixo disto = carro parado confirmado: o GPS não precisa ficar ligado. */
    public static final float STOPPED_KMH = 3f;

    private final RadarAlertPolicy policy = new RadarAlertPolicy();

    /**
     * @param courseDeg rumo do GPS em graus, ou &lt; 0 sem rumo
     * @param kmh       velocidade do GPS em km/h, ou NaN sem velocidade
     * @param fixAgeMs  idade do fix; &lt; 0 = desconhecida (tratada como velha)
     */
    public RadarAlertPolicy.Alert onFix(boolean enabled, RadarStore.Base base, double lat, double lng,
                                        double courseDeg, double kmh, double accuracyM, long fixAgeMs) {
        if (!enabled || base == null || !base.usable()) return expire();
        if (fixAgeMs < 0 || fixAgeMs > FIX_MAX_AGE_MS) return expire();
        if (Double.isNaN(lat) || Double.isNaN(lng) || Double.isInfinite(lat) || Double.isInfinite(lng)) return expire();
        return policy.update(base.index, lat, lng, courseDeg, kmh, accuracyM);
    }

    /** Sem fix, GPS parado ou função desligada: zera o estado da política (próximo radar bipa de novo) e silencia. */
    public RadarAlertPolicy.Alert expire() { return policy.update(null, 0, 0, -1, Double.NaN, 999); }

    /**
     * GPS só roda com a função ligada, base utilizável, Shell visível e carro não confirmado parado. Velocidade do CAN
     * desconhecida (null) NÃO prova parada: mantém o GPS e a política filtra por velocidade do próprio GPS (&lt; 20 km/h = silêncio).
     */
    public static boolean gpsWanted(boolean enabled, boolean baseUsable, boolean shellVisible, Float canKmh) {
        if (!enabled || !baseUsable || !shellVisible) return false;
        return canKmh == null || canKmh > STOPPED_KMH;
    }

    /** Uma linha: tipo + limite + distância. Limite desconhecido não aparece (nunca inventa). Vazio = sem aviso. */
    public static String chipText(RadarAlertPolicy.Alert a) {
        if (a == null || a.level == RadarAlertPolicy.Level.NONE || a.radar == null) return "";
        StringBuilder b = new StringBuilder(32);
        if (a.level == RadarAlertPolicy.Level.SLOW_DOWN) b.append("REDUZA \u00B7 ");
        b.append(kindLabel(a.radar.kind));
        if (a.radar.limitKmh > 0) b.append(' ').append(a.radar.limitKmh).append(" km/h");
        b.append(" \u00B7 ").append(distanceText(a.meters));
        return b.toString();
    }

    static String distanceText(int meters) {
        if (meters >= 1000) return String.format(Locale.US, "%.1f km", meters / 1000.0).replace('.', ',');
        int m = Math.max(10, Math.round(meters / 10f) * 10);   // de 10 em 10: leitura rápida, sem falsa precisão
        return m + " m";
    }

    /** Rótulo curto do tipo da base. Tipo não reconhecido = "Radar" (nunca chuta). */
    static String kindLabel(String kind) {
        String k = kind == null ? "" : kind.toUpperCase(Locale.ROOT);
        if (k.contains("MOBILE") || k.contains("MOVEL") || k.contains("PORTATIL")) return "Radar m\u00F3vel";
        if (k.contains("SEMAF") || k.contains("RED_LIGHT") || k.contains("LIGHT")) return "Radar sem\u00E1foro";
        return "Radar";
    }
}
