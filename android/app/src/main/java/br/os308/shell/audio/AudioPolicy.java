package br.os308.shell.audio;

/**
 * Política de áudio do 308 OS (docs/architecture/AUDIO_SYSTEM.md §4), sem dependência de Android (testável em JVM):
 *  - o EQ de software fica ligado ao ID de sessão do áudio que O PRÓPRIO app controla; sem sessão própria, indisponível;
 *  - a sessão global 0 é depreciada: só como opção experimental, DESLIGADA por padrão;
 *  - os controles do processador NWD (balanço, fader, graves/agudos do chip, loudness, preset) só existem com
 *    arm_ctrl_ic == 1 e passam pelo NwdMediaGuard (ADR-008); sem isso ficam INDISPONÍVEIS e nada é enviado.
 */
public final class AudioPolicy {
    public enum EqMode { NO_OWN_SESSION, OWN_SESSION, EXPERIMENTAL_GLOBAL }

    /** Sem sessão própria (o Shell hoje não reproduz áudio: só controla players externos). */
    public static final int NO_SESSION = -1;
    /** Sessão de áudio global do Android (depreciada). */
    public static final int GLOBAL_SESSION = 0;

    /** Controles que só existem no chip/MCU da central. */
    public static final String[] NWD_CONTROLS = {"Balanço", "Fader", "Graves (chip)", "Agudos (chip)", "Loudness (chip)", "Ganho / limitador"};

    private AudioPolicy() {}

    public static EqMode eqMode(int ownSessionId, boolean experimentalGlobal) {
        if (ownSessionId > 0) return EqMode.OWN_SESSION;
        return experimentalGlobal ? EqMode.EXPERIMENTAL_GLOBAL : EqMode.NO_OWN_SESSION;
    }

    /** Sessão-alvo dos efeitos, ou NO_SESSION se o EQ está indisponível. */
    public static int targetSession(EqMode m, int ownSessionId) {
        switch (m) {
            case OWN_SESSION: return ownSessionId;
            case EXPERIMENTAL_GLOBAL: return GLOBAL_SESSION;
            default: return NO_SESSION;
        }
    }

    public static boolean eqAvailable(EqMode m) { return m != EqMode.NO_OWN_SESSION; }

    public static String eqStatus(EqMode m) {
        switch (m) {
            case OWN_SESSION: return "EQ ligado à sessão de áudio do 308 Shell.";
            case EXPERIMENTAL_GLOBAL: return "EXPERIMENTAL: sessão global 0 (depreciada, não validada na central). Pode não ter efeito ou conflitar com outros efeitos.";
            default: return "EQ INDISPONÍVEL: o 308 Shell não reproduz áudio próprio (sem ID de sessão), então não há onde aplicar o EQ.";
        }
    }

    public static String nwdStatus() {
        return "INDISPONÍVEL: sem arm_ctrl_ic = 1 o processador de áudio da central não é controlado pelo ARM (ADR-008). "
                + "Nada é gravado nem enviado; use o app de áudio NWD.";
    }

    /** Texto quando os controles estão ligados (arm_ctrl_ic == 1): o que é enviado e o que continua proibido. */
    public static String nwdStatusActive() {
        return "Agudos/médios/graves/balanço/fader/loudness/preset vão pelo serviço de ajustes da NWD (ADR-008), só com "
                + "arm_ctrl_ic = 1. Ganho/limitador (setGainParam) vai ao MCU e continua proibido. O app de áudio NWD segue disponível.";
    }
}
