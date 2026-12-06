package br.os308.shell.vehicle;

import br.os308.shell.core.KeyValueStore;

/**
 * Memória do protocolo OBD confirmado POR ADAPTADOR (chave pelo MAC mascarado: só os 2 últimos octetos) nas preferências.
 * Valor "p:n" (p = 1..9, n = confirmações iguais seguidas). Uma confirmação por CONEXÃO (o provedor garante). Protocolo diferente
 * recomeça em 1. A estratégia de protocolo fixo (experimental, chave {@link #KEY_FIXED_PROTO}, DESLIGADA por padrão) só usa o
 * valor com {@link #MIN_CONFIRMATIONS} confirmações. Não grava nada se o armazenamento for somente leitura.
 */
public final class ObdProtocolMemory {
    /** Chave experimental (padrão false): iniciar com ATSPn em vez de ATSP0 depois de {@link #MIN_CONFIRMATIONS} confirmações. */
    public static final String KEY_FIXED_PROTO = "obd_fixed_proto";
    public static final int MIN_CONFIRMATIONS = 3;
    private static final int CAP = 1000;

    private final KeyValueStore prefs;
    private final KeyValueStore.Writable store;
    private final String key;

    /** @param maskedAddress "**:**:**:**:EE:FF" (BluetoothTransport.maskAddress); nada de MAC completo nas preferências. */
    public ObdProtocolMemory(KeyValueStore prefs, KeyValueStore.Writable store, String maskedAddress) {
        this.prefs = prefs;
        this.store = store;
        this.key = "obd_proto_" + String.valueOf(maskedAddress).replaceAll("[^0-9A-Fa-f]", "").toUpperCase(java.util.Locale.ROOT);
    }

    public String key() { return key; }

    /** Protocolo confirmado ("1".."9") ou null. */
    public String proto() {
        String v = prefs.getString(key, "");
        return v.length() >= 3 && v.charAt(1) == ':' && v.charAt(0) >= '1' && v.charAt(0) <= '9' ? v.substring(0, 1) : null;
    }

    public int count() {
        String v = prefs.getString(key, "");
        if (proto() == null) return 0;
        try { return Integer.parseInt(v.substring(2)); } catch (NumberFormatException ex) { return 0; }
    }

    /** Uma confirmação (uma por conexão). Igual ao guardado: n+1; diferente: recomeça em 1. Devolve a contagem nova. */
    public int confirm(String p) {
        if (p == null || p.length() != 1 || p.charAt(0) < '1' || p.charAt(0) > '9') return count();
        int n = p.equals(proto()) ? Math.min(count() + 1, CAP) : 1;
        if (store != null) store.putString(key, p + ":" + n);
        return n;
    }

    /** Zera a confiança (falha de protocolo fixo). */
    public void reset() { if (store != null) store.putString(key, ""); }

    /** Protocolo fixo liga? (chave experimental, padrão false). */
    public boolean fixedEnabled() { return prefs.getBool(KEY_FIXED_PROTO, false); }

    /** Há protocolo confirmado o bastante para iniciar fixo? */
    public String fixedCandidate() { return count() >= MIN_CONFIRMATIONS ? proto() : null; }
}
