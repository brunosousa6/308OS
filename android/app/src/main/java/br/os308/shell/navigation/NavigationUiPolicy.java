package br.os308.shell.navigation;

import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationSnapshot.Status;

/**
 * O que a Home mostra da navegação (puro, sem android.*). Falha fechada: sem sessão viva, com ré ou chamada, rota encerrada, evento de
 * outra sessão ou velho demais = nada. Manobra desconhecida = texto neutro, nunca uma direção inventada.
 */
public final class NavigationUiPolicy {
    /** Idade máxima da orientação. Depois disso a seta e a distância somem (não se congela um giro antigo). */
    public static final long MAX_AGE_MS = 60_000L;
    private static final int MAX_DISTANCE_M = 100_000;

    public enum Visibility {
        HIDDEN,
        /** Seta + distância + rua. */
        GUIDANCE,
        /** Rota ativa sem manobra utilizável: só texto neutro. */
        ACTIVE_NO_TURN
    }

    public static final class Model {
        public static final Model HIDDEN = new Model(Visibility.HIDDEN, Maneuver.UNKNOWN, "", "", "", 0, false, false);

        public final Visibility visibility;
        public final Maneuver maneuver;
        /** "Em 320 m", "Em 1,2 km", "Agora" ou "" (desconhecida). */
        public final String distanceText;
        /** "Vire à esquerda", "Rotatória · 2ª saída", "Navegação ativa". Nunca vazio quando visível. */
        public final String title;
        public final String road;
        public final int roundaboutExit;
        /** A última manobra venceu e só a rota ativa continua confirmada. */
        public final boolean stale;
        public final boolean simulated;

        Model(Visibility visibility, Maneuver maneuver, String distanceText, String title, String road, int roundaboutExit,
              boolean stale, boolean simulated) {
            this.visibility = visibility;
            this.maneuver = maneuver;
            this.distanceText = distanceText;
            this.title = title;
            this.road = road;
            this.roundaboutExit = roundaboutExit;
            this.stale = stale;
            this.simulated = simulated;
        }

        public boolean visible() { return visibility != Visibility.HIDDEN; }

        public boolean showArrow() { return visibility == Visibility.GUIDANCE; }

        /** Identifica a manobra (sem a distância): só a mudança dela anima. */
        public String eventKey() { return visibility + "|" + maneuver + "|" + roundaboutExit + "|" + road; }

        public String contentDescription() {
            if (!visible()) return "";
            StringBuilder b = new StringBuilder(simulated ? "Simulado. " : "");
            if (!distanceText.isEmpty()) b.append(distanceText).append(", ");
            b.append(title);
            if (!road.isEmpty()) b.append(", ").append(road);
            return b.toString();
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Model)) return false;
            Model m = (Model) o;
            return visibility == m.visibility && maneuver == m.maneuver && roundaboutExit == m.roundaboutExit && stale == m.stale
                    && simulated == m.simulated && distanceText.equals(m.distanceText) && title.equals(m.title) && road.equals(m.road);
        }

        @Override public int hashCode() { return eventKey().hashCode() * 31 + distanceText.hashCode(); }
    }

    private NavigationUiPolicy() { }

    /**
     * @param session     sessão viva do AA (compara com a do evento)
     * @param sessionLive sessão conectada agora
     * @param suspended   ré, chamada ou suspensão informada pelo motor
     */
    public static Model render(NavigationSnapshot s, long nowElapsedMs, long session, boolean sessionLive, boolean suspended) {
        if (s == null || !sessionLive || suspended) return Model.HIDDEN;
        if (s.source == NavigationSnapshot.Source.NONE || s.status == Status.ENDED || s.session != session) return Model.HIDDEN;
        long age = nowElapsedMs - s.receivedElapsedMs;
        if (age < 0) return Model.HIDDEN;
        if (age > MAX_AGE_MS) {
            // só a rota que o telefone confirmou como ativa sobrevive, sem seta, distância nem rua antigas
            return s.status == Status.CONFIRMED ? neutral("Navegação ativa", "", "", true, s.simulated) : Model.HIDDEN;
        }
        if (s.status == Status.REROUTING) return neutral("Recalculando rota", "", "", false, s.simulated);
        String dist = distanceText(s.distanceMeters);
        if (s.maneuver == Maneuver.UNKNOWN) {
            return neutral(s.actionText.isEmpty() ? "Navegação ativa" : s.actionText, dist, s.road, false, s.simulated);
        }
        int exit = s.maneuver == Maneuver.ROUNDABOUT ? s.roundaboutExit : 0;
        return new Model(Visibility.GUIDANCE, s.maneuver, dist, title(s.maneuver, exit), s.road, exit, false, s.simulated);
    }

    private static Model neutral(String title, String dist, String road, boolean stale, boolean simulated) {
        return new Model(Visibility.ACTIVE_NO_TURN, Maneuver.UNKNOWN, dist, title, road, 0, stale, simulated);
    }

    static String distanceText(int m) {
        if (m < 0 || m > MAX_DISTANCE_M) return "";
        if (m == 0) return "Agora";
        if (m < 1_000) return "Em " + m + " m";
        if (m >= 10_000) return "Em " + (m + 500) / 1_000 + " km";
        int tenths = (m + 50) / 100;
        return "Em " + tenths / 10 + "," + tenths % 10 + " km";
    }

    static String title(Maneuver m, int roundaboutExit) {
        switch (m) {
            case STRAIGHT: return "Siga em frente";
            case LEFT: return "Vire à esquerda";
            case RIGHT: return "Vire à direita";
            case SLIGHT_LEFT: return "Levemente à esquerda";
            case SLIGHT_RIGHT: return "Levemente à direita";
            case SHARP_LEFT: return "Curva fechada à esquerda";
            case SHARP_RIGHT: return "Curva fechada à direita";
            case UTURN_LEFT: return "Retorno à esquerda";
            case UTURN_RIGHT: return "Retorno à direita";
            case EXIT_LEFT: return "Acesso à esquerda";
            case EXIT_RIGHT: return "Acesso à direita";
            case ROUNDABOUT: return roundaboutExit > 0 ? "Rotatória · " + roundaboutExit + "ª saída" : "Rotatória";
            default: return "Navegação ativa";
        }
    }
}
