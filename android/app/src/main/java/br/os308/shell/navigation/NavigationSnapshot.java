package br.os308.shell.navigation;

/**
 * Última orientação de navegação recebida, imutável e sem android.* (testável na JVM). Só nasce de evento explícito do telefone
 * (callback tipado onNavigationRich do motor do AA) ou da demonstração SIMULADA do eval. Nunca de GPS, seta do volante ou texto.
 *
 * <p>Desde o C20 a viagem (chegada/distância total) e as faixas da manobra chegam no evento irmão [Trip] (callback
 * onNavigationTrip, sempre logo após o onNavigationRich do mesmo snapshot) e são amarradas à manobra por [maneuverKey].
 *
 * <p>Não há campo de radar/câmera: nenhuma fonte verificada entrega esse evento (docs/research/NAV_WAZE_LIMITES_VC48.md).
 */
public final class NavigationSnapshot {
    public enum Source { ANDROID_AUTO, NONE }

    /** ACTIVE = chegaram dados de manobra; CONFIRMED = o telefone também informou rota ativa; REROUTING = recalculando. */
    public enum Status { ACTIVE, CONFIRMED, REROUTING, ENDED }

    /** Códigos estáveis do AIDL (EngineState.NAV_*). Código novo ou desconhecido vira UNKNOWN: nunca se adivinha direção. */
    public enum Maneuver {
        UNKNOWN(0), STRAIGHT(1), LEFT(2), RIGHT(3), SLIGHT_LEFT(4), SLIGHT_RIGHT(5), SHARP_LEFT(6), SHARP_RIGHT(7),
        UTURN_LEFT(8), UTURN_RIGHT(9), EXIT_LEFT(10), EXIT_RIGHT(11), ROUNDABOUT(12);

        public final int code;

        Maneuver(int code) { this.code = code; }

        public static Maneuver ofCode(int code) {
            for (Maneuver m : values()) if (m.code == code) return m;
            return UNKNOWN;
        }
    }

    public static final NavigationSnapshot NONE =
            new NavigationSnapshot(Source.NONE, Status.ENDED, Maneuver.UNKNOWN, -1, "", "", 0, 0L, 0L, false);

    public final Source source;
    public final Status status;
    public final Maneuver maneuver;
    /** Metros até a manobra; -1 = desconhecida. */
    public final int distanceMeters;
    /** Texto da ação vindo do motor (ex.: "Chegada"); usado só quando não há seta. */
    public final String actionText;
    public final String road;
    /** Número da saída da rotatória; 0 = desconhecido. */
    public final int roundaboutExit;
    /** Relógio monotônico (elapsedRealtime) da chegada ao Shell. */
    public final long receivedElapsedMs;
    /** Sessão do AA em que o evento chegou: evento de sessão anterior é descartado. */
    public final long session;
    public final boolean simulated;

    public NavigationSnapshot(Source source, Status status, Maneuver maneuver, int distanceMeters, String actionText, String road,
                              int roundaboutExit, long receivedElapsedMs, long session, boolean simulated) {
        this.source = source == null ? Source.NONE : source;
        this.status = status == null ? Status.ENDED : status;
        this.maneuver = maneuver == null ? Maneuver.UNKNOWN : maneuver;
        this.distanceMeters = distanceMeters < 0 ? -1 : distanceMeters;
        this.actionText = actionText == null ? "" : actionText.trim();
        this.road = road == null ? "" : road.trim();
        this.roundaboutExit = Math.max(0, roundaboutExit);
        this.receivedElapsedMs = receivedElapsedMs;
        this.session = session;
        this.simulated = simulated;
    }

    /** Converte o callback do motor. Estado desconhecido = encerrada (nada é mostrado). */
    public static Status statusOfCode(int code) {
        switch (code) {
            case 1: return Status.ACTIVE;
            case 2: return Status.CONFIRMED;
            case 3: return Status.REROUTING;
            default: return Status.ENDED;
        }
    }

    /**
     * C20: identidade da manobra (manobra + via + saída, sem distância). Trocar de manobra troca a chave — e o evento de
     * viagem/faixas da manobra anterior deixa de valer na hora (nada de faixa antiga sobre manobra nova).
     */
    public String maneuverKey() { return maneuver.code + "|" + road + "|" + roundaboutExit; }

    /**
     * C20: viagem e faixas da manobra corrente (callback onNavigationTrip do motor, logo após o onNavigationRich do mesmo
     * snapshot). Imutável e sem android.* — testável na JVM. Só carrega o que o telefone mandou: nada aqui é deduzido.
     */
    public static final class Trip {
        /** Sem dado do telefone (valor inicial e pós-limpeza). */
        public static final Trip NONE = new Trip("", -1, null, "", 0L, 0L);

        /** Hora de chegada formatada pelo :aa; "" = o telefone não informou. */
        public final String etaText;
        /** Distância total restante em metros; -1 = desconhecida. */
        public final int totalDistanceMeters;
        /**
         * Faixas da manobra corrente como códigos compactos do AIDL, na ordem física da via: 4 bits baixos = direção
         * (0 desconhecida, 1 frente, 2 levemente à esquerda, 3 levemente à direita, 4 esquerda, 5 direita, 6 fechada à
         * esquerda, 7 fechada à direita, 8 retorno à esquerda, 9 retorno à direita); bit 16 = faixa recomendada.
         * Vazio = o telefone não mandou faixas.
         */
        public final int[] lanes;
        /** Manobra a que o evento pertence (maneuverKey do snapshot vigente na chegada): faixa de manobra trocada nunca é exibida. */
        public final String maneuverKey;
        /** Relógio monotônico (elapsedRealtime) da chegada ao Shell. */
        public final long receivedElapsedMs;
        /** Sessão do AA em que o evento chegou: evento de sessão anterior é descartado. */
        public final long session;

        public Trip(String etaText, int totalDistanceMeters, int[] lanes, String maneuverKey,
                    long receivedElapsedMs, long session) {
            this.etaText = etaText == null ? "" : etaText.trim();
            this.totalDistanceMeters = totalDistanceMeters < 0 ? -1 : totalDistanceMeters;
            this.lanes = lanes == null ? new int[0] : lanes.clone();
            this.maneuverKey = maneuverKey == null ? "" : maneuverKey;
            this.receivedElapsedMs = receivedElapsedMs;
            this.session = session;
        }
    }
}
