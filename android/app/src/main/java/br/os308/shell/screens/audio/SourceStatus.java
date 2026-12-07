package br.os308.shell.screens.audio;

/**
 * Estado do DSP por fonte de áudio (lógica pura). Regras de honestidade:
 *  - "ativo" só com prova do caminho: player local com motor DSP e faixa pronta; AA com fluxo de mídia no motor e sem bypass;
 *  - Bluetooth e Rádio FM passam pela rota da NWD (MCU/amplificador): o DSP do app NUNCA está no caminho;
 *  - o flag bypass da DspSettings sozinho nunca prova nada (só diz que, se houver DSP no caminho, ele está contornado);
 *  - sem telemetria do motor AA (não conectado/exposto) o estado é DESCONHECIDO, não "ativo".
 */
public final class SourceStatus {
    public enum Source {
        LOCAL_PLAYER("Player local"), ANDROID_AUTO("Android Auto"), BLUETOOTH("Bluetooth"), RADIO("Rádio FM");
        public final String label;
        Source(String l) { label = l; }
    }

    /** ACTIVE = DSP no caminho; BYPASS = no caminho mas contornado (som original); NONE = sem DSP nesta fonte;
     *  IDLE = nada tocando/carregado; UNKNOWN = sem informação (não verificado);
     *  READY = processador PREPARADO (estágio alocado), mas sem prova de áudio processado recentemente. */
    public enum Level { ACTIVE, BYPASS, NONE, IDLE, UNKNOWN, READY }

    /** "Recentemente": último bloco ativo processado há no máximo isto (ms). */
    public static final long RECENT_MS = 2500;

    public static final String NWD_ROUTE = "O DSP do app não está nesta rota. Use os controles de som da central.";

    public final Source source;
    public final Level level;
    public final String text;
    public final boolean inUse;

    public SourceStatus(Source source, Level level, String text, boolean inUse) {
        this.source = source; this.level = level; this.text = text; this.inUse = inUse;
    }

    /** Rótulo curto do selo ("DSP NO CAMINHO", ...). */
    public String badge() {
        switch (level) {
            case ACTIVE: return "DSP NO CAMINHO";
            case BYPASS: return "BYPASS";
            case NONE: return "SEM DSP";
            case IDLE: return "SEM ÁUDIO";
            case READY: return "DSP PREPARADO";
            default: return "NÃO VERIFICADO";
        }
    }

    /**
     * Player local. {@code dspActive}: motor DSP e faixa pronta (LocalPlayer.dspActive()); {@code fallback}: faixa tocada pelo
     * MediaPlayer sem DSP; {@code note}: LocalPlayer.dspNote().
     */
    public static SourceStatus player(boolean dspActive, boolean fallback, String note, boolean playing, boolean bypass) {
        if (dspActive) {
            return bypass
                    ? new SourceStatus(Source.LOCAL_PLAYER, Level.BYPASS, "DSP do 308 OS em bypass (A); o app não aplica processamento a esta faixa", playing)
                    : new SourceStatus(Source.LOCAL_PLAYER, Level.ACTIVE, "Motor próprio do 308 OS: toda a faixa passa pelo DSP", playing);
        }
        if (fallback) {
            String n = note == null || note.isEmpty() ? "DSP indisponível para esta faixa"
                    : (note.startsWith("DSP") ? note : "DSP indisponível para esta faixa (" + note + ")");
            return new SourceStatus(Source.LOCAL_PLAYER, Level.NONE, n, playing);
        }
        return new SourceStatus(Source.LOCAL_PLAYER, Level.IDLE, "Nenhuma faixa carregada: o DSP atua quando o player local tocar", false);
    }

    /** Android Auto; {@code stats == null} = motor não conectado ou telemetria não exposta ao Shell. */
    public static SourceStatus androidAuto(AaStats stats) {
        if (stats == null) {
            return new SourceStatus(Source.ANDROID_AUTO, Level.UNKNOWN,
                    "Não verificado: sem telemetria do motor (Android Auto desconectado ou não exposta ao Shell)", false);
        }
        boolean media = stats.streams > 0;
        if (media && !stats.hasActivity) {
            return new SourceStatus(Source.ANDROID_AUTO, Level.READY,
                    "DSP preparado (fluxo alocado), mas o motor não informa atividade de áudio: processamento não verificado", false);
        }
        if (media && (stats.ageMs < 0 || stats.ageMs > RECENT_MS)) {
            return new SourceStatus(Source.ANDROID_AUTO, Level.READY,
                    "DSP preparado" + (stats.bypass ? " (em bypass)" : "") + ", sem áudio processado nos últimos "
                            + (RECENT_MS / 1000.0 + "").replace('.', ',') + " s" + (stats.ageMs < 0 ? " (nenhum desde a conexão)" : ""), false);
        }
        if (media && !stats.bypass) {
            return new SourceStatus(Source.ANDROID_AUTO, Level.ACTIVE, "Mídia processada agora há pouco; navegação/voz sem DSP", true);
        }
        if (media) {
            return new SourceStatus(Source.ANDROID_AUTO, Level.BYPASS,
                    "Mídia processada pelo motor em bypass; o app não aplica DSP à mídia. Navegação/voz sem DSP", true);
        }
        return new SourceStatus(Source.ANDROID_AUTO, Level.IDLE,
                "Motor conectado, sem mídia tocando" + (stats.bypass ? " (DSP em bypass)" : "") + "; só a mídia é processada, navegação/voz não", false);
    }

    /** Bluetooth: sempre pela rota da NWD; nunca "ativo". */
    public static SourceStatus bluetooth(boolean inUse) { return new SourceStatus(Source.BLUETOOTH, Level.NONE, NWD_ROUTE, inUse); }

    /** Rádio FM: idem. */
    public static SourceStatus radio(boolean inUse) { return new SourceStatus(Source.RADIO, Level.NONE, NWD_ROUTE, inUse); }

    /** Linha de resumo da fonte em uso (a primeira na ordem player, AA, rádio, BT) e, se houver, as demais. */
    public static String summary(SourceStatus[] all) {
        SourceStatus first = null;
        StringBuilder more = new StringBuilder();
        for (SourceStatus s : all) {
            if (s == null || !s.inUse) continue;
            if (first == null) first = s;
            else more.append(more.length() == 0 ? " (+ " : ", ").append(s.source.label);
        }
        if (first == null) return "Nenhuma fonte tocando agora";
        String tail = more.length() == 0 ? "" : more + ")";
        return first.source.label + ": " + first.badge().toLowerCase(java.util.Locale.ROOT).replace("dsp", "DSP") + tail;
    }
}
