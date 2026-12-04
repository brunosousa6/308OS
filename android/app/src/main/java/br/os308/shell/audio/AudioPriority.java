package br.os308.shell.audio;

import br.os308.shell.core.KeyValueStore;

/**
 * Prioridade de fontes e ducking (puro, onda 4a): telefone > navegação/AA/prompts > mídia.
 * Só descreve o que o player PRÓPRIO do 308 OS deve fazer; o volume do rádio e do Bluetooth é do MCU/NWD (não controlado aqui).
 * Entradas: telefone em chamada (btInCall da NWD), mudança de foco de áudio do Android (API 25, listener de requestAudioFocus)
 * e perda permanente. Saída da mídia: PLAY, DUCK (abaixa para o nível configurado) ou PAUSE (retoma sozinha quando o motivo some).
 */
public final class AudioPriority {
    public enum Action { PLAY, DUCK, PAUSE }

    /** Constantes de AudioManager (API 25), copiadas para manter a classe testável na JVM. */
    public static final int FOCUS_GAIN = 1, FOCUS_LOSS = -1, FOCUS_LOSS_TRANSIENT = -2, FOCUS_LOSS_TRANSIENT_CAN_DUCK = -3;

    public static final String KEY_MEDIA_VOL = "src_vol_media", KEY_DUCK_NAV = "src_duck_nav";
    public static final int DEFAULT_MEDIA_VOL = 80, DEFAULT_DUCK_PCT = 30;

    private boolean phone, navPrompt, transientLoss, permanentLoss;

    public void setPhoneActive(boolean on) { phone = on; }

    public boolean phoneActive() { return phone; }

    /** Mapeia onAudioFocusChange. GAIN limpa as perdas (menos a permanente, que exige novo pedido de foco). */
    public void onFocusChange(int change) {
        switch (change) {
            case FOCUS_GAIN: navPrompt = false; transientLoss = false; break;
            case FOCUS_LOSS_TRANSIENT_CAN_DUCK: navPrompt = true; break;
            case FOCUS_LOSS_TRANSIENT: transientLoss = true; break;
            case FOCUS_LOSS: permanentLoss = true; navPrompt = false; transientLoss = false; break;
            default: break;
        }
    }

    /** O usuário deu play de novo (pediu foco outra vez): zera a perda permanente. */
    public void onFocusRegained() { permanentLoss = false; navPrompt = false; transientLoss = false; }

    public boolean permanentLoss() { return permanentLoss; }

    public Action mediaAction() {
        if (permanentLoss || phone || transientLoss) return Action.PAUSE;
        return navPrompt ? Action.DUCK : Action.PLAY;
    }

    /** Navegação/AA: abaixa sob o telefone (prompt falado continua audível, mas mais baixo). */
    public Action navAction() { return phone ? Action.DUCK : Action.PLAY; }

    /** Ganho 0..1 do MediaPlayer: volume da fonte (0..100) e, em DUCK, o nível de ducking (0..100% do volume). */
    public static float gain(Action a, int volumePct, int duckPct) {
        float v = clamp(volumePct) / 100f;
        switch (a) {
            case PAUSE: return 0f;
            case DUCK: return v * clamp(duckPct) / 100f;
            default: return v;
        }
    }

    public static int clamp(int pct) { return Math.max(0, Math.min(100, pct)); }

    // ---- volume por fonte persistido (só o player próprio é controlado)

    public static int mediaVolume(KeyValueStore kv) { return clamp(kv.getInt(KEY_MEDIA_VOL, DEFAULT_MEDIA_VOL)); }

    public static int duckPercent(KeyValueStore kv) { return clamp(kv.getInt(KEY_DUCK_NAV, DEFAULT_DUCK_PCT)); }

    public static void setMediaVolume(KeyValueStore.Writable kv, int pct) { kv.putInt(KEY_MEDIA_VOL, clamp(pct)); }

    public static void setDuckPercent(KeyValueStore.Writable kv, int pct) { kv.putInt(KEY_DUCK_NAV, clamp(pct)); }
}
