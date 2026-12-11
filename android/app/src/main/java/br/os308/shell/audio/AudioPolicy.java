package br.os308.shell.audio;

/**
 * Política de áudio do 308 OS (docs/architecture/AUDIO_SYSTEM.md §4), sem dependência de Android (testável em JVM):
 *  - o EQ de software fica ligado ao ID de sessão do áudio que O PRÓPRIO app controla (player local, ID estável);
 *    sem sessão própria, indisponível;
 *  - a sessão global 0 é depreciada: só como opção experimental, DESLIGADA por padrão;
 *  - os controles do processador NWD (balanço, fader, graves/agudos do chip, loudness, preset) só existem com
 *    arm_ctrl_ic == 1 e passam pelo NwdMediaGuard (ADR-008); sem isso ficam INDISPONÍVEIS e nada é enviado.
 */
public final class AudioPolicy {
    public enum EqMode { NO_OWN_SESSION, OWN_SESSION, EXPERIMENTAL_GLOBAL }

    /** Sem sessão própria (o LocalPlayer ainda não gerou o ID; players externos não são controlados). */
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

    /**
     * Com o gate global ({@code GlobalSettingsPort.allowed}): na Eval (false) a sessão global 0 NUNCA é escolhida, mesmo com a
     * preferência experimental ligada (restos de prefs); sessão própria continua valendo.
     */
    public static EqMode eqMode(int ownSessionId, boolean experimentalGlobal, boolean globalAllowed) {
        return eqMode(ownSessionId, experimentalGlobal && globalAllowed);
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
            case OWN_SESSION: return "EQ do framework ligado à sessão do player do 308 Shell (cascata com o 308 OS Audio DSP do player).";
            case EXPERIMENTAL_GLOBAL: return "EXPERIMENTAL: sessão global 0 (depreciada, não validada na central). Pode não ter efeito ou conflitar com outros efeitos.";
            default: return "EQ INDISPONÍVEL: o player do 308 Shell ainda não criou a sessão de áudio (abra o Player uma vez); players externos não são controlados.";
        }
    }

    // ---- Tela Som (plano VC42, S1-S3): textos de honestidade, sem dependência de Android

    /** Rótulo padrão do perfil de referência: orientação manual, sem leitura de volta da central. */
    public static final String REFERENCE_STATUS = "Perfil de referência — configure no app NWD";
    /** Padrão quando já existe ajuste nativo salvo: nada é redefinido. */
    public static final String KEEP_CURRENT = "Manter ajuste atual";
    /** Escopo do DSP do 308 OS (somente fontes cobertas). */
    public static final String DSP_SCOPE = "Ajustes avançados 308 OS — DSP só para fontes cobertas (player próprio e Android Auto); "
            + "rádio FM e Bluetooth nativos não passam por ele";

    /**
     * Rótulo de estado do ajuste nativo. Não há contrato de leitura de volta que prove a curva ativa na central: o texto
     * NUNCA diz "Ativo na central". Com referência nativa já salva, o padrão é manter o ajuste atual (sem reset).
     */
    public static String referenceStatus(boolean nativeAdjustSaved) {
        return nativeAdjustSaved ? KEEP_CURRENT + " · " + REFERENCE_STATUS : REFERENCE_STATUS;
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
