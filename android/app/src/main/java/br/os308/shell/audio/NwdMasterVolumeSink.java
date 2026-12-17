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

    /** Base e offset pertencem ao processo, não à Activity que trouxe o leitor/emissor atual. */
    private static final class ProcessState {
        int baseline = -1;
        int observed = -1;
        int pending = -1;
        int target;
        int resume;
        long lastStep = -1;
        long owner;
        boolean readable;
        boolean suspended;
    }

    private static final Object PROCESS_LOCK = new Object();
    private static final ProcessState PROCESS = new ProcessState();
    private static long nextOwner;

    private final LevelReader reader;
    private final Broadcaster broadcaster;
    private final long owner;
    private boolean firstObserve = true;

    public NwdMasterVolumeSink(LevelReader reader, Broadcaster broadcaster) {
        this.reader = reader;
        this.broadcaster = broadcaster;
        synchronized (PROCESS_LOCK) {
            if (!PROCESS.suspended) {
                PROCESS.baseline = -1;
                PROCESS.observed = -1;
                PROCESS.pending = -1;
                PROCESS.target = 0;
                PROCESS.resume = 0;
                PROCESS.lastStep = -1;
                PROCESS.readable = false;
            }
            owner = ++nextOwner;
            PROCESS.owner = owner;
            PROCESS.suspended = false;
        }
    }

    /** Só testes JVM: zera o estado do processo para que uma classe de teste não herde a anterior. */
    static void resetForTest() {
        synchronized (PROCESS_LOCK) {
            PROCESS.baseline = -1;
            PROCESS.observed = -1;
            PROCESS.pending = -1;
            PROCESS.target = 0;
            PROCESS.resume = 0;
            PROCESS.lastStep = -1;
            PROCESS.owner = 0;
            PROCESS.readable = false;
            PROCESS.suspended = false;
        }
    }

    private boolean ownsProcess() { return PROCESS.owner == owner; }

    /** Uma tecla física invalida a referência anterior mesmo se o nível já estiver no limite. */
    public boolean observe(long now, boolean manual) {
        int level = reader.read();
        synchronized (PROCESS_LOCK) {
            if (!ownsProcess()) return false;
            boolean wasReadable = PROCESS.readable;
            PROCESS.readable = level >= 0 && level <= MAX_LEVEL;
            if (manual) {
                PROCESS.baseline = -1;
                PROCESS.pending = -1;
                PROCESS.target = 0;
                PROCESS.resume = 0;
                PROCESS.lastStep = now;
            }
            if (!PROCESS.readable) return manual;
            boolean rebase = PROCESS.baseline < 0 || (level != PROCESS.observed && level != PROCESS.pending)
                    || (firstObserve && !wasReadable && PROCESS.resume == 0);
            firstObserve = false;
            if (rebase) {
                if (PROCESS.baseline >= 0) PROCESS.lastStep = now;
                PROCESS.baseline = PROCESS.observed = level;
                PROCESS.pending = -1;
                PROCESS.target = 0;
                PROCESS.resume = 0;
                return true;
            }
            if (level == PROCESS.pending) PROCESS.pending = -1;
            PROCESS.observed = level;
            return manual;
        }
    }

    @Override public boolean applyOffset(int steps) {
        if (steps == 0 && SmartVolumeCoordinator.isDisabling()) return disable();
        synchronized (PROCESS_LOCK) {
            if (!ownsProcess()) return true;
            PROCESS.target = Math.min(MAX_OFFSET, Math.max(0, steps));
            PROCESS.resume = 0;
            return true;
        }
    }

    @Override public int currentOffset() {
        synchronized (PROCESS_LOCK) {
            if (!ownsProcess()) return 0;
            return PROCESS.target > 0 ? PROCESS.target : PROCESS.resume;
        }
    }

    /** OFF/destroy não têm outro tick: cancela um envio pendente e devolve a base imediatamente. */
    @Override public boolean disable() {
        synchronized (PROCESS_LOCK) {
            if (!ownsProcess()) return true;
            if (PROCESS.target > 0) PROCESS.resume = PROCESS.target;
            PROCESS.target = 0;
            PROCESS.suspended = true;
            if (PROCESS.readable && PROCESS.baseline >= 0
                    && (PROCESS.observed != PROCESS.baseline
                    || (PROCESS.pending >= 0 && PROCESS.pending != PROCESS.baseline))) {
                PROCESS.pending = PROCESS.baseline;
                broadcaster.send(PROCESS.baseline);
            }
            return true;
        }
    }

    @Override public void cancelResume() {
        synchronized (PROCESS_LOCK) {
            if (ownsProcess()) {
                PROCESS.resume = 0;
                PROCESS.suspended = false;
            }
        }
    }

    public boolean atReference() {
        synchronized (PROCESS_LOCK) {
            return ownsProcess() && PROCESS.readable && PROCESS.observed == PROCESS.baseline && PROCESS.pending < 0;
        }
    }

    /** A NWD usa outra rota durante chamada e ré. O retorno fica pendente até a rota normal. */
    public void advance(long now, boolean enabled, boolean routeSafe) {
        synchronized (PROCESS_LOCK) {
            if (!ownsProcess() || !enabled || !routeSafe || !PROCESS.readable) return;
            if (PROCESS.lastStep >= 0 && now - PROCESS.lastStep < SmartVolumeCoordinator.MIN_APPLY_INTERVAL_MS) return;
            PROCESS.pending = -1; // encerra a espera por confirmação de um envio que não alterou o nível
            if (PROCESS.baseline == 0) return; // escrever um nível positivo desmutaria a NWD
            int desired = Math.min(MAX_LEVEL, PROCESS.baseline + PROCESS.target);
            if (desired == PROCESS.observed) return;
            int next = PROCESS.observed + Integer.signum(desired - PROCESS.observed);
            PROCESS.pending = next;
            PROCESS.lastStep = now;
            broadcaster.send(next);
        }
    }
}
