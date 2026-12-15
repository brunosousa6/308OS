package br.os308.shell.screens.audio;

/**
 * Textos e listas fixas do 308 Audio (puro). Separa o fluxo principal (nada do app OEM) das "Ferramentas de recuperação"
 * (diagnóstico avançado), onde ficam os botões que abrem o app de áudio da NWD. O app {@code com.nwd.audioset} NÃO é desativado
 * nem removido: continua como fallback (docs/rom09/AUDIO_SOURCE_CAPABILITIES.md seção 3.4).
 */
public final class Audio308Texts {
    public static final String TITLE = "308 Audio";
    public static final String RESTORE_PROFILE = "Restaurar perfil";
    public static final String SAVE_PROFILE = "Salvar Meu Som";
    public static final String CONFIRM_HEARD = "Confirmei no som";
    public static final String UNDO = "Desfazer";
    public static final String PROTECTION = "Proteção e recuperação";
    public static final String TAB_NATIVE = "Nativo (central)";
    public static final String TAB_DSP = "DSP digital";

    /** Ações da tela principal (não abrem nenhum app da NWD). */
    public static final String[] PRIMARY_ACTIONS = {
        Audio308Presets.MEU_SOM, Audio308Presets.EQUILIBRADO, Audio308Presets.VOZ, Audio308Presets.GRAVE_PRESENTE,
        RESTORE_PROFILE, SAVE_PROFILE, CONFIRM_HEARD, UNDO, PROTECTION, TAB_NATIVE, TAB_DSP
    };

    /** Botões que abrem o app de áudio da NWD: só em "Ferramentas de recuperação". */
    public static final String NWD_SOUND_BUTTON = "Som da central (NWD)";
    public static final String NWD_OPEN_BUTTON = "Abrir áudio NWD";
    public static final String[] RECOVERY_TOOLS = {NWD_SOUND_BUTTON, NWD_OPEN_BUTTON};
    public static final String RECOVERY_TITLE = "Ferramentas de recuperação";
    public static final String RECOVERY_NOTE = "Diagnóstico avançado. O app de áudio da central (NWD) continua instalado como reserva; "
            + "o uso normal é aqui, no 308 Audio.";
    public static final String NWD_MISSING = "App de áudio da NWD não encontrado (ou oculto).";

    public static final String HEAVY_NOTE = "desativado até medir o efeito.";
    public static final String LOUDNESS_CONFIRM = "Loudness muda o som e a central pode não guardar o ajuste. Baixe o volume e toque de novo para confirmar.";
    public static final String DSP_NOTE = "HPF 90 Hz acompanha o realce de graves: sem subwoofer, não eleva 20-50 Hz.";
    public static final String VOLUME_NOTE = "Volume: pelo volante/central (o 308 OS não escreve o volume).";

    private Audio308Texts() { }

    /** O texto do botão abre o app da NWD? (o fluxo principal nunca pode ter um assim). */
    public static boolean opensNwd(String label) {
        if (label == null) return false;
        for (String r : RECOVERY_TOOLS) if (r.equals(label)) return true;
        return label.toLowerCase(java.util.Locale.ROOT).contains("nwd");
    }
}
