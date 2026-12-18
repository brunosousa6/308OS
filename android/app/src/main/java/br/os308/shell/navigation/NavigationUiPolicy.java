package br.os308.shell.navigation;

import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationSnapshot.Status;

/**
 * O que a Home mostra da navegação (puro, sem android.*). Falha fechada: sem sessão viva, com ré ou chamada, rota encerrada, evento de
 * outra sessão ou velho demais = nada. Manobra desconhecida = texto neutro, nunca uma direção inventada.
 *
 * <p>C20: o {@link #render(NavigationSnapshot, NavigationSnapshot.Trip, long, long, boolean, boolean) render} com
 * {@link NavigationSnapshot.Trip} acrescenta a linha de cima (chegada + distância total) e as faixas da manobra
 * ({@link LaneStripModel}), sempre do evento do telefone — sem dado, nada aparece.
 */
public final class NavigationUiPolicy {
    /** Idade máxima da orientação. Depois disso a seta e a distância somem (não se congela um giro antigo). */
    public static final long MAX_AGE_MS = 60_000L;
    private static final int MAX_DISTANCE_M = 100_000;
    /** C20: teto da distância TOTAL restante (rotas maiores que isso são dado ruim, não viagem de verdade). */
    private static final int MAX_TOTAL_DISTANCE_M = 9_999_000;

    public enum Visibility {
        HIDDEN,
        /** Seta + distância + rua. */
        GUIDANCE,
        /** Rota ativa sem manobra utilizável: só texto neutro. */
        ACTIVE_NO_TURN
    }

    public static final class Model {
        public static final Model HIDDEN = new Model(Visibility.HIDDEN, Maneuver.UNKNOWN, "", "", "", 0, false, false, "", LaneStripModel.HIDDEN);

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
        /** C20: "Chegada 14:32 · 128 km" (linha de cima); "" = o telefone não informou (nada é deduzido). */
        public final String tripText;
        /** C20: faixas da manobra corrente; {@link LaneStripModel#HIDDEN} sem faixas ou longe do giro. */
        public final LaneStripModel lanes;

        Model(Visibility visibility, Maneuver maneuver, String distanceText, String title, String road, int roundaboutExit,
              boolean stale, boolean simulated, String tripText, LaneStripModel lanes) {
            this.visibility = visibility;
            this.maneuver = maneuver;
            this.distanceText = distanceText;
            this.title = title;
            this.road = road;
            this.roundaboutExit = roundaboutExit;
            this.stale = stale;
            this.simulated = simulated;
            this.tripText = tripText;
            this.lanes = lanes;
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
                    && simulated == m.simulated && distanceText.equals(m.distanceText) && title.equals(m.title) && road.equals(m.road)
                    && tripText.equals(m.tripText) && lanes.equals(m.lanes);
        }

        @Override public int hashCode() {
            return (eventKey().hashCode() * 31 + distanceText.hashCode()) * 31 + tripText.hashCode() * 31 + lanes.hashCode();
        }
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
        return new Model(Visibility.GUIDANCE, s.maneuver, dist, title(s.maneuver, exit), s.road, exit, false, s.simulated, "", LaneStripModel.HIDDEN);
    }

    /**
     * C20: render com a viagem (chegada/distância total) e as faixas da manobra, do evento onNavigationTrip do motor
     * (chega logo após o onNavigationRich do mesmo snapshot). O evento só vale para a manobra em que chegou (chave) e para
     * a sessão viva, e envelhece como a própria orientação: manobra trocada, sessão caída, ré, chamada ou evento velho =
     * nada de chegada nem faixa (mesma falha fechada do render de cima; nada é deduzido).
     */
    public static Model render(NavigationSnapshot s, NavigationSnapshot.Trip trip, long nowElapsedMs, long session,
                               boolean sessionLive, boolean suspended) {
        Model base = render(s, nowElapsedMs, session, sessionLive, suspended);
        if (trip == null || trip == NavigationSnapshot.Trip.NONE) return base;
        // oculto, vencido ou recalculando: a viagem/faixa pertence à manobra de antes e não pode ficar na tela
        if (!base.visible() || base.stale || s.status == Status.REROUTING) return base;
        if (trip.session != session || !trip.maneuverKey.equals(s.maneuverKey())) return base;   // de outra sessão ou de outra manobra
        long age = nowElapsedMs - trip.receivedElapsedMs;
        if (age < 0 || age > MAX_AGE_MS) return base;   // relógio voltou ou evento velho
        return new Model(base.visibility, base.maneuver, base.distanceText, base.title, base.road, base.roundaboutExit,
                base.stale, base.simulated, tripText(trip), LaneStripModel.of(trip.lanes, s.distanceMeters));
    }

    private static Model neutral(String title, String dist, String road, boolean stale, boolean simulated) {
        return new Model(Visibility.ACTIVE_NO_TURN, Maneuver.UNKNOWN, dist, title, road, 0, stale, simulated, "", LaneStripModel.HIDDEN);
    }

    static String distanceText(int m) {
        if (m < 0 || m > MAX_DISTANCE_M) return "";
        if (m == 0) return "Agora";
        if (m < 1_000) return "Em " + m + " m";
        if (m >= 10_000) return "Em " + (m + 500) / 1_000 + " km";
        int tenths = (m + 50) / 100;
        return "Em " + tenths / 10 + "," + tenths % 10 + " km";
    }

    /** C20: "Chegada 14:32 · 128 km" da viagem (linha de cima); "" quando o telefone não mandou nada (nunca deduzido). */
    static String tripText(NavigationSnapshot.Trip trip) {
        String eta = trip.etaText.isEmpty() ? "" : "Chegada " + trip.etaText;
        String dist = totalDistanceText(trip.totalDistanceMeters);
        if (eta.isEmpty()) return dist;
        return dist.isEmpty() ? eta : eta + " · " + dist;
    }

    /** C20: distância TOTAL restante ("850 m", "1,2 km", "128 km"); "" = desconhecida ou absurda. */
    static String totalDistanceText(int m) {
        if (m < 0 || m > MAX_TOTAL_DISTANCE_M) return "";
        if (m < 1_000) return m + " m";
        if (m < 10_000) {
            int tenths = (m + 50) / 100;
            return tenths / 10 + "," + tenths % 10 + " km";
        }
        return (m + 500) / 1_000 + " km";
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

    /**
     * C20: o que a faixa de orientação de via desenha (puro, sem android.* — testável na JVM; {@code LaneStripView} só
     * desenha). Só nasce do evento do telefone (códigos compactos do onNavigationTrip); nunca de GPS, texto ou dedução.
     * Oculto sem faixas, com distância da manobra desconhecida ou a >= {@link #SHOW_WITHIN_METERS}: perto do giro é que a
     * via importa; antes disso é ruído — e não se desenha uma via que o motorista ainda não vê.
     */
    public static final class LaneStripModel {
        public static final LaneStripModel HIDDEN = new LaneStripModel(new int[0], new boolean[0]);

        /** Mesmo teto do contrato do :aa (AapNavigationHelper): no máximo 8 faixas por via. */
        public static final int MAX_LANES = 8;
        /** Faixas só aparecem abaixo desta distância da manobra (em metros). */
        public static final int SHOW_WITHIN_METERS = 1_000;
        /** Bit do código do AIDL que marca a faixa recomendada (a direção ocupa só os 4 bits baixos). */
        public static final int RECOMMENDED_FLAG = 0x10;

        // Direções do contrato (4 bits baixos do código): números próprios e estáveis, nunca o ordinal do protobuf.
        public static final int SHAPE_UNKNOWN = 0;
        public static final int SHAPE_STRAIGHT = 1;
        public static final int SHAPE_SLIGHT_LEFT = 2;
        public static final int SHAPE_SLIGHT_RIGHT = 3;
        public static final int SHAPE_LEFT = 4;
        public static final int SHAPE_RIGHT = 5;
        public static final int SHAPE_SHARP_LEFT = 6;
        public static final int SHAPE_SHARP_RIGHT = 7;
        public static final int SHAPE_UTURN_LEFT = 8;
        public static final int SHAPE_UTURN_RIGHT = 9;

        /** Direções na ordem física da via (a posição é informação); vazio = oculto. */
        public final int[] shapes;
        /** true nas faixas que o telefone marcou como recomendadas; mesmo comprimento de {@link #shapes}. */
        public final boolean[] recommended;

        private LaneStripModel(int[] shapes, boolean[] recommended) {
            this.shapes = shapes;
            this.recommended = recommended;
        }

        public boolean visible() { return shapes.length > 0; }

        public int count() { return shapes.length; }

        /** Decodifica os códigos compactos do AIDL para a distância [distanceMeters] da manobra. */
        public static LaneStripModel of(int[] codes, int distanceMeters) {
            if (codes == null || codes.length == 0) return HIDDEN;
            if (distanceMeters < 0 || distanceMeters >= SHOW_WITHIN_METERS) return HIDDEN;
            int n = Math.min(codes.length, MAX_LANES);
            int[] sh = new int[n];
            boolean[] rec = new boolean[n];
            for (int i = 0; i < n; i++) {
                int shape = codes[i] & 0x0F;
                sh[i] = shape >= SHAPE_UNKNOWN && shape <= SHAPE_UTURN_RIGHT ? shape : SHAPE_UNKNOWN;   // fora do contrato: neutra
                rec[i] = (codes[i] & RECOMMENDED_FLAG) != 0;
            }
            return new LaneStripModel(sh, rec);
        }

        /** Nome da direção em pt-BR (acessibilidade e teste). */
        public static String shapeName(int shape) {
            switch (shape) {
                case SHAPE_STRAIGHT: return "frente";
                case SHAPE_SLIGHT_LEFT: return "levemente à esquerda";
                case SHAPE_SLIGHT_RIGHT: return "levemente à direita";
                case SHAPE_LEFT: return "esquerda";
                case SHAPE_RIGHT: return "direita";
                case SHAPE_SHARP_LEFT: return "fechada à esquerda";
                case SHAPE_SHARP_RIGHT: return "fechada à direita";
                case SHAPE_UTURN_LEFT: return "retorno à esquerda";
                case SHAPE_UTURN_RIGHT: return "retorno à direita";
                default: return "desconhecida";
            }
        }

        /** Descrição para acessibilidade: faixas na ordem da via e a(s) recomendada(s); "" quando oculto. */
        public String contentDescription() {
            if (!visible()) return "";
            StringBuilder b = new StringBuilder("Faixas: ");
            for (int i = 0; i < shapes.length; i++) {
                if (i > 0) b.append(i == shapes.length - 1 ? " e " : ", ");
                b.append(shapeName(shapes[i]));
            }
            int recCount = 0;
            for (boolean r : recommended) if (r) recCount++;
            if (recCount > 0) {
                b.append("; recomendada").append(recCount > 1 ? "s" : "").append(": ");
                boolean first = true;
                for (int i = 0; i < recommended.length; i++) {
                    if (!recommended[i]) continue;
                    if (!first) b.append(" e ");
                    b.append("a ").append(i + 1).append("ª");
                    first = false;
                }
            }
            return b.toString();
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof LaneStripModel)) return false;
            LaneStripModel m = (LaneStripModel) o;
            return java.util.Arrays.equals(shapes, m.shapes) && java.util.Arrays.equals(recommended, m.recommended);
        }

        @Override public int hashCode() { return java.util.Arrays.hashCode(shapes) * 31 + java.util.Arrays.hashCode(recommended); }
    }
}
