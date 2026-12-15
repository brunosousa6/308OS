package br.os308.shell.screens.audio;

/**
 * Textos e listas fixas do 308 Audio (puro). Nenhuma tela do 308 OS abre o app de som da NWD ({@code com.nwd.audioset}, ADR-019):
 * o app continua instalado, mas sem botão aqui. O "sumir" na central é um passo de campo ({@code pm disable}).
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

    public static final String RECOVERY_TITLE = "Ferramentas de recuperação";
    public static final String RECOVERY_NOTE = "Diagnóstico avançado: preset da central, sentido do palco e restauração. "
            + "Todo ajuste de som é feito aqui, no 308 Audio.";

    public static final String HEAVY_NOTE = "indisponível nesta rota (sem prova de efeito).";
    public static final String HEAVY_SEAL_NOTE = "efeito sem teste: a central aceita o valor, mas ninguém mediu se muda o som.";
    public static final String LOUDNESS_CONFIRM = "Loudness muda o som e a central pode não guardar o ajuste. Baixe o volume e toque de novo para confirmar.";
    public static final String DSP_NOTE = "HPF 90 Hz acompanha o realce de graves: sem subwoofer, não eleva 20-50 Hz.";
    /** AU04: o toque em "Confirmei no som" é autoatesto do usuário, nunca prova física de cada controle. */
    public static final String HEARD_LABEL = "marcado pelo usuário (não é prova física)";
    /** AU05: DSP fora do caminho do áudio (bypass) guarda a configuração, mas não muda o som. */
    public static final String DSP_BYPASS_NOTE = "DSP configurado, sem efeito (bypass).";
    public static final String NATIVE_NOTE = "Nativo único (todas as fontes). Médios: não ofertado.";
    public static final String VOLUME_NOTE = "Volume: pelo volante/central (o 308 OS não escreve o volume).";

    private Audio308Texts() { }
}
