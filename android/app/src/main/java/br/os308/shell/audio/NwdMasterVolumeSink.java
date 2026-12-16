package br.os308.shell.audio;

/** Atua sobre o nível mestre publicado pela NWD. Usa o readback para confirmar cada passo. */
public final class NwdMasterVolumeSink implements SmartVolumeController.VolumePath, SmartVolumeCoordinator.Sink {
    public static final String ACTION = "com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME";
    public static final String EXTRA = "extra_volume";
    public static final String LEVEL_SETTING = "mcu_system_volume";

    public interface LevelReader { int read(); }
    public interface Broadcaster { void send(int level); }

    private static final int MAX_LEVEL = 40;
    private static final int MAX_OFFSET = 6;

    private final LevelReader reader;
    private final Broadcaster broadcaster;
    private int baseline = -1;
    private int observed = -1;
    private int pending = -1;
    private int target;
    private long lastStep = -1;
    private boolean readable;

    public NwdMasterVolumeSink(LevelReader reader, Broadcaster broadcaster) {
        this.reader = reader;
        this.broadcaster = broadcaster;
    }

    /** Uma tecla física invalida a referência anterior mesmo se o nível já estiver no limite. */
    public boolean observe(long now, boolean manual) {
        int level = reader.read();
        readable = level >= 0 && level <= MAX_LEVEL;
        if (manual) {
            baseline = -1;
            pending = -1;
            target = 0;
            lastStep = now;
        }
        if (!readable) return manual;
        if (baseline < 0 || (level != observed && level != pending)) {
            if (baseline >= 0) lastStep = now;
            baseline = observed = level;
            pending = -1;
            target = 0;
            return true;
        }
        if (level == pending) pending = -1;
        observed = level;
        return manual;
    }

    @Override public boolean applyOffset(int steps) {
        target = Math.min(MAX_OFFSET, Math.max(0, steps));
        return true;
    }

    public boolean atReference() { return readable && observed == baseline && pending < 0; }

    /** A NWD usa outra rota durante chamada e ré. O retorno fica pendente até a rota normal. */
    public void advance(long now, boolean enabled, boolean routeSafe) {
        if (!enabled || !routeSafe || !readable) return;
        if (lastStep >= 0 && now - lastStep < SmartVolumeCoordinator.MIN_APPLY_INTERVAL_MS) return;
        pending = -1; // encerra a espera por confirmação de um envio que não alterou o nível
        if (baseline == 0) return; // escrever um nível positivo desmutaria a NWD
        int desired = Math.min(MAX_LEVEL, baseline + target);
        if (desired == observed) return;
        int next = observed + Integer.signum(desired - observed);
        pending = next;
        lastStep = now;
        broadcaster.send(next);
    }
}
