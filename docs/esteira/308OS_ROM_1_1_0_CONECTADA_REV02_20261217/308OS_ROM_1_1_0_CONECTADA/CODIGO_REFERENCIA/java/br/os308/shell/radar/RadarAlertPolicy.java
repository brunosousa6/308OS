package br.os308.shell.radar;

/** Escolhe o radar à frente e o nível do aviso. Uma instância por viagem; chamar a cada fix de GPS (~1 Hz). */
public final class RadarAlertPolicy {
    public enum Level { NONE, INFO, SLOW_DOWN }

    public static final class Alert {
        public final Level level;
        public final RadarIndex.Radar radar;
        public final int meters;
        public final boolean beep;   // só na entrada do aviso ou ao piorar
        Alert(Level level, RadarIndex.Radar radar, int meters, boolean beep) { this.level = level; this.radar = radar; this.meters = meters; this.beep = beep; }
    }

    public static final Alert NONE = new Alert(Level.NONE, null, -1, false);
    static final double MIN_KMH = 20, MAX_ACC_M = 40, CONE_DEG = 25, DIR_DEG = 60;
    private RadarIndex.Radar current;
    private Level announced = Level.NONE;

    /** Distância do aviso: 10 s de antecedência, entre 200 e 600 m. */
    static double reach(double kmh) { return Math.max(200, Math.min(600, kmh / 3.6 * 10)); }

    /** courseDeg &lt; 0 = sem rumo. Sem GPS bom, sem rumo ou devagar = nenhum aviso (nunca inventa). */
    public Alert update(RadarIndex index, double lat, double lng, double courseDeg, double kmh, double accuracyM) {
        if (index == null || courseDeg < 0 || Double.isNaN(kmh) || kmh < MIN_KMH || accuracyM > MAX_ACC_M) return none();
        RadarIndex.Radar best = null;
        double bd = reach(kmh);
        for (RadarIndex.Radar r : index.near(lat, lng)) {
            double d = RadarIndex.meters(lat, lng, r.lat, r.lng);
            if (d > bd) continue;
            if (d > 30 && RadarIndex.angle(courseDeg, RadarIndex.bearing(lat, lng, r.lat, r.lng)) > CONE_DEG) continue;
            if (r.directionDeg >= 0 && RadarIndex.angle(courseDeg, r.directionDeg) > DIR_DEG) continue;
            best = r; bd = d;
        }
        if (best == null) return none();
        Level level = best.limitKmh > 0 && kmh > best.limitKmh ? Level.SLOW_DOWN : Level.INFO;
        boolean beep = best != current || (level == Level.SLOW_DOWN && announced != Level.SLOW_DOWN);
        current = best;
        if (beep) announced = level;
        return new Alert(level, best, (int) Math.round(bd), beep);
    }

    private Alert none() { current = null; announced = Level.NONE; return NONE; }
}
