package br.os308.shell.media;

import java.util.LinkedHashSet;
import java.util.Set;

import br.os308.shell.core.BtAddr;
import br.os308.shell.core.KeyValueStore;

/**
 * Preferências do Bluetooth próprio (puro, onda 4a): último aparelho conectado, reconexão automática ligada/desligada e
 * aparelhos "esquecidos" NESTE app. A guarda NWD não tem comando de despareamento: esquecer aqui só tira o aparelho da
 * lista do 308 OS e da reconexão; o pareamento real continua no menu Bluetooth da NWD. Endereços sempre canônicos.
 */
public final class BtDevicePrefs {
    public static final String KEY_LAST_MAC = "bt_last_mac", KEY_LAST_NAME = "bt_last_name",
            KEY_AUTO = "bt_autoreconnect", KEY_FORGOTTEN = "bt_forgotten";

    private final KeyValueStore.Writable kv;

    public BtDevicePrefs(KeyValueStore.Writable kv) { this.kv = kv; }

    public boolean autoReconnect() { return kv.getBool(KEY_AUTO, true); }

    public void setAutoReconnect(boolean on) { kv.putBool(KEY_AUTO, on); }

    /** Último aparelho conectado (MAC canônico) ou null. */
    public String lastMac() { return BtAddr.canonical(kv.getString(KEY_LAST_MAC, "")); }

    public String lastName() { return kv.getString(KEY_LAST_NAME, ""); }

    /** Grava o último aparelho; ignora MAC inválido e aparelho esquecido (volta a valer se o usuário conectar de novo). */
    public void remember(String mac, String name) {
        String c = BtAddr.canonical(mac);
        if (c == null) return;
        Set<String> f = forgotten();
        if (f.remove(c)) putForgotten(f);   // conectou de novo: deixa de ser esquecido
        kv.putString(KEY_LAST_MAC, c);
        kv.putString(KEY_LAST_NAME, name == null ? "" : name);
    }

    public Set<String> forgotten() {
        Set<String> s = new LinkedHashSet<>();
        String raw = kv.getString(KEY_FORGOTTEN, "");
        if (raw != null) for (String p : raw.split(",")) {
            String c = BtAddr.canonical(p);
            if (c != null) s.add(c);
        }
        return s;
    }

    private void putForgotten(Set<String> s) {
        StringBuilder b = new StringBuilder();
        for (String m : s) { if (b.length() > 0) b.append(','); b.append(m); }
        kv.putString(KEY_FORGOTTEN, b.toString());
    }

    public boolean isForgotten(String mac) {
        String c = BtAddr.canonical(mac);
        return c != null && forgotten().contains(c);
    }

    /** Esquece o aparelho neste app; se era o último, a reconexão automática deixa de apontar para ele. */
    public void forget(String mac) {
        String c = BtAddr.canonical(mac);
        if (c == null) return;
        Set<String> f = forgotten();
        f.add(c);
        putForgotten(f);
        if (c.equals(lastMac())) { kv.putString(KEY_LAST_MAC, ""); kv.putString(KEY_LAST_NAME, ""); }
    }

    public void restoreAll() { kv.putString(KEY_FORGOTTEN, ""); }

    /** Alvo da reconexão: o último aparelho, se existe, não foi esquecido e a opção está ligada. */
    public String reconnectTarget() {
        String m = lastMac();
        return autoReconnect() && m != null && !isForgotten(m) ? m : null;
    }
}
