package br.os308.shell.map;

/**
 * Posição do veículo para o mapa (lógica pura, sem Android). Sem fix válido e atual, o mapa fica no centro de Curitiba
 * e a tela mostra o aviso "sem posição" (nunca finge uma posição). Só o GPS entra aqui; fix antigo vira "desatualizado".
 * Os prazos são do PROJETO, não medidos na central (NÃO VERIFICADO: tempo até o 1º fix e cadência do GPS da NWD).
 */
public final class PositionTracker {
    /** Centro de Curitiba (Praça Tiradentes, ~-25,4284 / -49,2733): posição de repouso do mapa. */
    public static final double DEFAULT_LAT = -25.4284;
    public static final double DEFAULT_LON = -49.2733;
    public static final int DEFAULT_ZOOM = 14;
    /** Um fix mais velho que isto não é mais a posição atual. */
    public static final long STALE_MS = 15_000;

    public enum State { NO_FIX, OK, STALE }

    private boolean has;
    private double lat, lon;
    private float accuracyM;
    private long atMs;

    /** Coordenadas finitas, dentro da faixa e diferentes de (0,0) (valor típico de "sem posição" em drivers). */
    public static boolean validCoordinates(double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || Double.isInfinite(lat) || Double.isInfinite(lon)) return false;
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return false;
        return !(lat == 0.0 && lon == 0.0);
    }

    /** Registra um fix; devolve false (e ignora) se as coordenadas forem inválidas. */
    public boolean onFix(double lat, double lon, float accuracyM, long nowMs) {
        if (!validCoordinates(lat, lon)) return false;
        this.has = true;
        this.lat = lat;
        this.lon = lon;
        this.accuracyM = accuracyM;
        this.atMs = nowMs;
        return true;
    }

    public void clear() { has = false; }

    public State state(long nowMs) {
        if (!has) return State.NO_FIX;
        return nowMs - atMs > STALE_MS ? State.STALE : State.OK;
    }

    /** true somente com fix atual. */
    public boolean hasFix(long nowMs) { return state(nowMs) == State.OK; }

    /** Latitude para centralizar: o fix (mesmo desatualizado) ou Curitiba. */
    public double lat() { return has ? lat : DEFAULT_LAT; }

    public double lon() { return has ? lon : DEFAULT_LON; }

    public float accuracyM() { return has ? accuracyM : 0f; }

    public long ageMs(long nowMs) { return has ? Math.max(0, nowMs - atMs) : -1; }

    /** Texto do aviso do mapa ("" quando há fix atual). */
    public String warning(long nowMs) {
        switch (state(nowMs)) {
            case NO_FIX: return "Sem posição (GPS sem fix): mapa em Curitiba";
            case STALE: return "Posição desatualizada há " + (ageMs(nowMs) / 1000) + " s";
            default: return "";
        }
    }
}
