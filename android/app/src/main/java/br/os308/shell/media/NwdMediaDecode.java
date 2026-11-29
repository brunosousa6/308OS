package br.os308.shell.media;

/**
 * Decodificação PURA (sem android.*, testável em JVM) do que a NWD publica sobre Bluetooth e rádio.
 * Somente leitura: nenhum valor aqui é enviado à central. Entrada ausente ou de tipo errado vira
 * "indisponível" (null / UNKNOWN / NONE), nunca um valor inventado.
 *
 * Classificação (ver docs/research/NWD_REVERSE_ENGINEERING.md §12.1/§12.2):
 *  - ação e extras do ID3 (String): confirmado por código (BTDefine.java:10,55-56; BTDefineSender.java:42-48).
 *  - key_bt_state 3/4/5: provável (código em BtBroadcastReceiver.java:491-518; observado em campo só o 0).
 *  - key_bt_a2dp_state 0/1/2/3: provável (A2DPManager.java:279-322; observado em campo só 0 e 2).
 *  - frequência (int, 10 kHz no FM) e banda (byte, 0-2 FM / 3-5 AM): provável (AWRadioManager.java:598-601,
 *    AWFMFeature.java:71,320); nenhuma frequência foi observada em campo.
 *  - mcu_current_source == 4 = rádio: provável (SourceMgr.java:469; SourceConstant.java:174).
 */
public final class NwdMediaDecode {
    public static final String ACTION_ID3 = "com.bt.ACTION_AVRCP_MUSIC_ID3";
    public static final String EXTRA_ID3_TITLE = "extra_avrcp_id3_title";
    public static final String EXTRA_ID3_ARTIST = "extra_avrcp_id3_artist";

    public static final String ACTION_RADIO_FREQ = "com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW";
    public static final String EXTRA_FREQ = "extra_frequence";   // Integer
    public static final String EXTRA_BAND = "extra_band";        // Byte

    public static final String KEY_BT_STATE = "key_bt_state";
    public static final String KEY_BT_A2DP_STATE = "key_bt_a2dp_state";
    public static final String KEY_CURRENT_SOURCE = "mcu_current_source";

    public static final int SOURCE_RADIO = 4;
    private static final int MAX_TEXT = 200;

    private NwdMediaDecode() {}

    public enum Call { NONE, INCOMING, OUTGOING, ACTIVE }

    /** Estado A2DP do módulo BT. UNKNOWN = ausente ou fora de 0..3. */
    public enum A2dp { UNKNOWN, DISCONNECTED, CONNECTING, CONNECTED, PLAYING }

    /** Fonte exibida: a precedência está em {@link #pick}. */
    public enum Pick { CALL, SESSION, RADIO, BLUETOOTH, NONE }

    /** Valor de Settings.System (sempre texto) → int; null se ausente ou não numérico. */
    public static Integer parseInt(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        if (t.isEmpty() || t.length() > 9) return null;
        try {
            return Integer.valueOf(Integer.parseInt(t));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** key_bt_state: 3 entrando, 4 saindo, 5 em chamada; qualquer outro valor (0, 1, 2, lixo, ausente) = sem chamada. */
    public static Call call(String rawBtState) {
        Integer v = parseInt(rawBtState);
        if (v == null) return Call.NONE;
        switch (v.intValue()) {
            case 3: return Call.INCOMING;
            case 4: return Call.OUTGOING;
            case 5: return Call.ACTIVE;
            default: return Call.NONE;
        }
    }

    public static String callLabel(Call c) {
        switch (c) {
            case INCOMING: return "Chamada entrando";
            case OUTGOING: return "Chamada saindo";
            case ACTIVE: return "Em chamada";
            default: return null;
        }
    }

    /** key_bt_a2dp_state: 0 liberado, 1 conectando, 2 conectado/pausado, 3 tocando. */
    public static A2dp a2dp(String rawA2dpState) {
        Integer v = parseInt(rawA2dpState);
        if (v == null) return A2dp.UNKNOWN;
        switch (v.intValue()) {
            case 0: return A2dp.DISCONNECTED;
            case 1: return A2dp.CONNECTING;
            case 2: return A2dp.CONNECTED;
            case 3: return A2dp.PLAYING;
            default: return A2dp.UNKNOWN;
        }
    }

    /** mcu_current_source == 4 (rádio). Ausente ou não numérico = falso. */
    public static boolean radioSource(String rawCurrentSource) {
        Integer v = parseInt(rawCurrentSource);
        return v != null && v.intValue() == SOURCE_RADIO;
    }

    /**
     * Título/artista do ID3: só String não vazia vale; controles removidos, aparado, limitado a 200 caracteres.
     * Qualquer outro tipo (Integer, byte[] …) ou null → null.
     */
    public static String id3Text(Object extra) {
        if (!(extra instanceof String)) return null;
        String s = (String) extra;
        StringBuilder b = new StringBuilder(Math.min(s.length(), MAX_TEXT));
        for (int i = 0; i < s.length() && b.length() < MAX_TEXT; i++) {
            char c = s.charAt(i);
            b.append(c < 0x20 || c == 0x7f ? ' ' : c);
        }
        String t = b.toString().trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * "FM 98,5 MHz" / "AM 531 kHz". freq deve ser Integer e band Byte (tipos reais do broadcast); outro tipo,
     * null, banda fora de 0..5 ou frequência fora da faixa → null. FM em unidades de 10 kHz (8750 = 87,5 MHz;
     * faixas regionais 6500-10800), AM em kHz (520-1710).
     */
    public static String frequencyLabel(Object band, Object freq) {
        if (!(band instanceof Byte) || !(freq instanceof Integer)) return null;
        int b = ((Byte) band).intValue();
        int f = ((Integer) freq).intValue();
        if (b >= 0 && b <= 2) {
            if (f < 6500 || f > 10800) return null;
            StringBuilder sb = new StringBuilder("FM ").append(f / 100).append(',');
            int frac = f % 100;
            if (frac % 10 == 0) sb.append(frac / 10);
            else sb.append(frac / 10).append(frac % 10);
            return sb.append(" MHz").toString();
        }
        if (b >= 3 && b <= 5) {
            if (f < 520 || f > 1710) return null;
            return "AM " + f + " kHz";
        }
        return null;
    }

    /**
     * Precedência (decisão de projeto, não da NWD): chamada > player com sessão tocando > rádio (fonte 4)
     * > Bluetooth tocando (a2dp 3) > sessão pausada > nada.
     */
    public static Pick pick(Call call, boolean sessionPlaying, boolean sessionPresent, boolean radioSource, A2dp a2dp) {
        if (call != null && call != Call.NONE) return Pick.CALL;
        if (sessionPresent && sessionPlaying) return Pick.SESSION;
        if (radioSource) return Pick.RADIO;
        if (a2dp == A2dp.PLAYING) return Pick.BLUETOOTH;
        if (sessionPresent) return Pick.SESSION;
        return Pick.NONE;
    }

    /** O que os botões play/próxima/anterior devem fazer (ver {@link #control}). */
    public enum Control { OPEN_PHONE, OPEN_RADIO, OPEN_BLUETOOTH, SESSION, SEND_KEY }

    /**
     * Decisão dos botões de mídia. Regra de segurança: {@link Control#SEND_KEY} (tecla de mídia ao SISTEMA, que a NWD pode
     * tratar como troca de fonte no MCU) só quando NÃO há chamada, nem rádio (fonte 4), nem A2DP conectado/tocando, nem
     * sessão a controlar. OPEN_* é só a CLASSIFICAÇÃO: o MediaHub abre o app NWD apenas para chamada; para rádio e BT usa os
     * comandos diretos do ADR-008 (sempre atrás do NwdMediaGuard).
     * Ordem (igual à de {@link #pick} para o que está EXIBIDO; sessão pausada continua a ser controlada diretamente, via
     * TransportControls da própria sessão, que não é tecla de sistema): chamada &gt; sessão tocando &gt; rádio &gt;
     * sessão presente (pausada) &gt; A2DP CONNECTED/PLAYING &gt; tecla. Decisão: a sessão exibida pausada tem precedência
     * sobre A2DP CONNECTED (coerente com a tela); sem sessão, A2DP CONNECTED já impede a tecla.
     */
    public static Control control(Call call, boolean sessionPlaying, boolean sessionPresent, boolean radioSource, A2dp a2dp) {
        if (call != null && call != Call.NONE) return Control.OPEN_PHONE;
        if (sessionPresent && sessionPlaying) return Control.SESSION;
        if (radioSource) return Control.OPEN_RADIO;
        if (sessionPresent) return Control.SESSION;
        if (a2dp == A2dp.CONNECTED || a2dp == A2dp.PLAYING) return Control.OPEN_BLUETOOTH;
        return Control.SEND_KEY;
    }
}
