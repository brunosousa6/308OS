package br.os308.shell.core;

/**
 * Modo condução (redução de distrações). Lógica pura (sem android.*), com o relógio injetado.
 *
 * <p>Modos: DESLIGADO, AUTOMÁTICO (padrão: liga ao passar de {@link #ENTER_KMH}, desliga após {@link #EXIT_HOLD_MS} em
 * {@link #EXIT_KMH} ou menos) e LIGADO. Velocidade desconhecida/desatualizada NÃO é "parado": o estado atual é mantido
 * (não inventa parada). O que o modo faz: esconde o texto das notificações, bloqueia telas de configuração/edição e
 * dispensa animações de entrada. O que ele NUNCA faz: atrasar, esconder ou substituir a ré/câmera, nem alertas de portas.
 */
public final class DriveMode {
    public static final int OFF = 0, AUTO = 1, ON = 2;
    public static final String KEY_MODE = "drive_mode";
    public static final String KEY_HIDE_NOTIF = "drive_hide_notif";
    public static final String KEY_BLOCK_CONFIG = "drive_block_config";
    /** Mesmo limiar de {@code VehicleSnapshot.isMoving()} (trava de campos do Ajustes). */
    public static final float ENTER_KMH = 8f;
    public static final float EXIT_KMH = 3f;
    public static final long EXIT_HOLD_MS = 4000;

    private boolean active;
    private long lowSinceMs = -1;
    /** A última leitura atual foi exatamente 0: o CAN só avisa mudança, então o silêncio depois do zero é carro parado. */
    private boolean restedAtZero;

    public boolean active() { return active; }

    /**
     * @param mode     OFF/AUTO/ON (valor inválido vale AUTO)
     * @param speedKmh velocidade ou null se desconhecida
     * @param live     true somente se a leitura é atual (BoardModel LIVE)
     */
    public boolean update(int mode, Float speedKmh, boolean live, long nowMs) {
        if (mode == ON) { active = true; lowSinceMs = -1; return true; }
        if (mode == OFF) { active = false; lowSinceMs = -1; return false; }
        if (live && speedKmh != null && !speedKmh.isNaN()) restedAtZero = speedKmh == 0f;
        else if (active && restedAtZero && lowSinceMs >= 0) {   // parou e o CAN calou antes dos 4 s (sem OBD): a contagem segue
            if (nowMs - lowSinceMs >= EXIT_HOLD_MS) { active = false; lowSinceMs = -1; }
            return active;
        }
        if (speedKmh == null || !live || speedKmh.isNaN()) return active;   // sem dado confiável: mantém
        float v = speedKmh;
        if (v > ENTER_KMH) { active = true; lowSinceMs = -1; }
        else if (v <= EXIT_KMH) {
            if (active) {
                if (lowSinceMs < 0) lowSinceMs = nowMs;
                if (nowMs - lowSinceMs >= EXIT_HOLD_MS) { active = false; lowSinceMs = -1; }
            }
        } else lowSinceMs = -1;   // faixa intermediária: não conta como parado
        return active;
    }

    public static int sanitizeMode(int m) { return m == OFF || m == ON ? m : AUTO; }

    public static int nextMode(int m) { m = sanitizeMode(m); return m == AUTO ? ON : m == ON ? OFF : AUTO; }

    public static String modeLabel(int m) {
        m = sanitizeMode(m);
        return m == ON ? "Ligado" : m == OFF ? "Desligado" : "Automático (acima de 8 km/h)";
    }

    /** Telas de configuração/edição (campos de texto, tema) bloqueadas com o modo ativo. */
    public static boolean screenBlocked(boolean active, boolean blockConfig, String key) {
        if (!active || !blockConfig || key == null) return false;
        return "settings".equals(key) || "maint".equals(key) || "profiles".equals(key) || "calib".equals(key)
                || "theme".equals(key) || "eq".equals(key) || "settings_appearance".equals(key)
                || "settings_connections".equals(key) || "settings_trips".equals(key) || "settings_sound".equals(key)
                || "settings_original".equals(key) || "settings_advanced".equals(key) || "sound_advanced".equals(key);
    }

    /** Animações de entrada de tela só com o modo inativo. */
    public static boolean allowEntryAnimation(boolean active) { return !active; }
}
