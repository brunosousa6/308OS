package br.os308.shell.navigation;

/**
 * Última orientação de navegação recebida, imutável e sem android.* (testável na JVM). Só nasce de evento explícito do telefone
 * (callback tipado onNavigationRich do motor do AA) ou da demonstração SIMULADA do eval. Nunca de GPS, seta do volante ou texto.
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
}
