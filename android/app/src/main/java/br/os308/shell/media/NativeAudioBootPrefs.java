package br.os308.shell.media;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Configuração e marcas duráveis da restauração do som nativo ao ligar (vc48). Arquivo PRÓPRIO de SharedPreferences: nunca usa o
 * {@code Prefs} do app nem os arquivos {@code nwd_native_mine/prev/effect}. Gravações críticas são SÍNCRONAS ({@code commit}) e
 * devolvem false se falharem (quem chama não envia nada nesse caso). Sem nome, chamadas, contatos nem localização.
 * Injetável (interface): a JVM de teste usa uma implementação em memória.
 */
public interface NativeAudioBootPrefs {
    /** Escolha explícita do usuário. Padrão: false. */
    boolean enabled();

    boolean setEnabled(boolean on);

    /** Identificador da inicialização já tentada/vista (ver {@code NativeAudioBootCoordinator}); null = nenhuma. */
    String attemptedToken();

    boolean saveAttemptedToken(String token);

    /** Inicialização em que o usuário mexeu no EQ pelo 308OS; null = nenhuma. */
    String manualToken();

    boolean saveManualToken(String token);

    /** Último elapsedRealtime visto (detector de reinício sem BOOT_COUNT); -1 = nunca. */
    long seenElapsedMs();

    int bootSeq();

    boolean saveBootSeen(long elapsedMs, int seq);

    /** Resultado da última tentativa/avaliação (nome do enum), detalhe curto e instante (relógio de parede). */
    String lastResult();

    String lastDetail();

    long lastWallMs();

    boolean saveLast(String result, String detail, long wallMs);

    final class Impl implements NativeAudioBootPrefs {
        static final String FILE = "native_audio_boot_prefs";
        static final String K_ENABLED = "native_audio_auto_enabled", K_ATTEMPTED = "last_boot_token", K_MANUAL = "manual_boot_token",
                K_SEEN = "boot_seen_elapsed", K_SEQ = "boot_seq", K_RESULT = "last_attempt_result", K_DETAIL = "last_attempt_detail",
                K_WALL = "last_attempt_wall_ms";
        private final SharedPreferences sp;

        public Impl(Context ctx) { sp = ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE); }

        @Override public boolean enabled() { return sp.getBoolean(K_ENABLED, false); }

        @Override public boolean setEnabled(boolean on) { return sp.edit().putBoolean(K_ENABLED, on).commit(); }

        @Override public String attemptedToken() { return sp.getString(K_ATTEMPTED, null); }

        @Override public boolean saveAttemptedToken(String t) { return sp.edit().putString(K_ATTEMPTED, t).commit(); }

        @Override public String manualToken() { return sp.getString(K_MANUAL, null); }

        @Override public boolean saveManualToken(String t) { return sp.edit().putString(K_MANUAL, t).commit(); }

        @Override public long seenElapsedMs() { return sp.getLong(K_SEEN, -1L); }

        @Override public int bootSeq() { return sp.getInt(K_SEQ, 0); }

        @Override public boolean saveBootSeen(long elapsedMs, int seq) {
            return sp.edit().putLong(K_SEEN, elapsedMs).putInt(K_SEQ, seq).commit();
        }

        @Override public String lastResult() { return sp.getString(K_RESULT, null); }

        @Override public String lastDetail() { return sp.getString(K_DETAIL, ""); }

        @Override public long lastWallMs() { return sp.getLong(K_WALL, 0L); }

        @Override public boolean saveLast(String result, String detail, long wallMs) {
            return sp.edit().putString(K_RESULT, result).putString(K_DETAIL, detail == null ? "" : detail).putLong(K_WALL, wallMs).commit();
        }
    }
}
