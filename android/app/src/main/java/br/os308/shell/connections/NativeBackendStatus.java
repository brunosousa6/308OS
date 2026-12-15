package br.os308.shell.connections;

import java.util.EnumMap;
import java.util.Map;

/**
 * Situação dos backends NWD que a ROM 0.9 mantém (não remove): o 308 OS troca a tela, não o serviço.
 * Valores só mudam por observação; o padrão é {@link Health#UNKNOWN}.
 */
public final class NativeBackendStatus {
    public enum Backend {
        /** Daemon nativo {@code gocsdk_xr829} na UART1 (SPP/HFP/A2DP da central). */
        GOC_DAEMON,
        /** {@code com.bt.bc03} (BTFeature/nwdbt). */
        BT_SERVICE,
        /** {@code com.nwd.setting.service} (SettingFeature tx 6: áudio nativo). */
        SETTING_SERVICE,
        /** {@code com.nwd.audioset}: tela OEM de áudio, mantida como fallback oculto. */
        AUDIOSET_UI,
        /** {@code com.nwd.kernel}/MCU/CAN (somente leitura). */
        MCU_CAN
    }

    public enum Health { UNKNOWN, MISSING, PRESENT, RESPONDING, NOT_RESPONDING }

    private final EnumMap<Backend, Health> health = new EnumMap<>(Backend.class);

    public synchronized Health get(Backend b) {
        Health h = health.get(b);
        return h == null ? Health.UNKNOWN : h;
    }

    public synchronized void observe(Backend b, Health h) {
        if (b == null || h == null) return;
        health.put(b, h);
    }

    public synchronized Map<Backend, Health> snapshot() {
        EnumMap<Backend, Health> m = new EnumMap<>(Backend.class);
        for (Backend b : Backend.values()) m.put(b, get(b));
        return m;
    }

    /** Escrita de áudio nativo só com o serviço de ajustes respondendo. */
    public boolean nativeAudioWritable() { return get(Backend.SETTING_SERVICE) == Health.RESPONDING; }
}
