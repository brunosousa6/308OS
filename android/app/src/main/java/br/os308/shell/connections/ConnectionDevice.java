package br.os308.shell.connections;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Foto imutável de um dispositivo em um papel. O {@link #id} é canônico e mascarado (só os 4 últimos dígitos do MAC):
 * o MAC inteiro nunca entra em log exportável nem na UI.
 */
public final class ConnectionDevice {
    public final String id;
    public final ConnectionRole role;
    public final ConnectionState state;
    /** Chave de texto do motivo/detalhe (para a UI traduzir), ou null. */
    public final String detailKey;
    /** Relógio monotônico da última mudança de estado (ms). */
    public final long changedMono;
    private final Map<LinkLayer, ConnectionState> layers;

    public ConnectionDevice(String rawAddressOrId, ConnectionRole role, ConnectionState state, String detailKey,
                            long changedMono, Map<LinkLayer, ConnectionState> layers) {
        if (role == null || state == null) throw new IllegalArgumentException("papel e estado obrigatórios");
        this.id = maskId(rawAddressOrId);
        this.role = role;
        this.state = state;
        this.detailKey = detailKey;
        this.changedMono = changedMono;
        EnumMap<LinkLayer, ConnectionState> m = new EnumMap<>(LinkLayer.class);
        if (layers != null) m.putAll(layers);
        this.layers = Collections.unmodifiableMap(m);
    }

    /** Estado de uma camada; {@link ConnectionState#UNKNOWN} quando não observada. */
    public ConnectionState layer(LinkLayer l) {
        ConnectionState s = layers.get(l);
        return s == null ? ConnectionState.UNKNOWN : s;
    }

    public Map<LinkLayer, ConnectionState> layers() { return layers; }

    /**
     * "AA:BB:CC:DD:8D:C5" → "…8DC5"; ids sem formato de MAC passam inalterados (ex.: "usb-aa"); null → "?".
     */
    public static String maskId(String raw) {
        if (raw == null) return "?";
        String hex = raw.replace(":", "").replace("-", "").toUpperCase(java.util.Locale.ROOT);
        if (hex.length() == 12 && hex.matches("[0-9A-F]{12}")) return "…" + hex.substring(8);
        return raw;
    }
}
