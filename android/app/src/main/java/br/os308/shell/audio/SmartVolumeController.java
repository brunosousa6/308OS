package br.os308.shell.audio;

import br.os308.shell.core.KeyValueStore;

/**
 * Cola do {@link SmartVolumeCoordinator} (ROM 1.0.0 T07): lê o modo da pref {@value #PREF_MODE} (padrão OFF), agenda o tick de ~1 Hz
 * SÓ com modo != OFF e repassa ajustes manuais do usuário. Sem caminho de volume seguro ({@link VolumePath} ausente) o Sink devolve
 * false e o coordenador se marca "não suportado": nada é inventado (o volume da NWD/AA não é trocado sem prova de dono).
 * Tudo na thread principal (Handler do Shell); sem Android aqui para testar na JVM.
 */
public final class SmartVolumeController {
    public static final String PREF_MODE = "smart_volume_mode";
    public static final long TICK_MS = 1000;

    /** Entradas do tick (a Activity fornece; valores desconhecidos = conservador: fonte UNKNOWN, velocidade não fresca). */
    public interface Inputs {
        SmartVolumeCoordinator.Source source();
        double speedKmh();
        boolean speedFresh();
        boolean reversing();
        boolean inCall();
    }

    /** Caminho de volume seguro para a fonte (player próprio / AA). Hoje não existe um: ver pendências. */
    public interface VolumePath { boolean applyOffset(int steps); }

    public interface Scheduler { void postDelayed(Runnable r, long delayMs); void cancel(Runnable r); }
    public interface Clock { long now(); }

    private static volatile SmartVolumeController current;

    private final KeyValueStore prefs;
    private final Inputs inputs;
    private final Scheduler scheduler;
    private final Clock clock;
    private final SmartVolumeCoordinator coordinator;
    private final Runnable tickTask = new Runnable() { @Override public void run() { tick(); } };
    private boolean scheduled;
    private boolean applyingOwn;   // ajustes do próprio Sink não contam como ajuste manual

    public SmartVolumeController(KeyValueStore prefs, Inputs inputs, Scheduler scheduler, Clock clock, final VolumePath path) {
        this.prefs = prefs;
        this.inputs = inputs;
        this.scheduler = scheduler;
        this.clock = clock;
        this.coordinator = new SmartVolumeCoordinator(new SmartVolumeCoordinator.Sink() {
            @Override public boolean applyOffset(int steps) {
                if (path == null) return false;   // sem caminho seguro: não suportado
                applyingOwn = true;
                try { return path.applyOffset(steps); } finally { applyingOwn = false; }
            }
        });
    }

    public static SmartVolumeCoordinator.Mode parse(String s) {
        if (s == null) return SmartVolumeCoordinator.Mode.OFF;
        for (SmartVolumeCoordinator.Mode m : SmartVolumeCoordinator.Mode.values()) if (m.name().equalsIgnoreCase(s.trim())) return m;
        return SmartVolumeCoordinator.Mode.OFF;
    }

    public SmartVolumeCoordinator coordinator() { return coordinator; }

    /** Relê a pref e (des)agenda o tick. Idempotente; chamar ao retomar a Activity. */
    public synchronized void refresh() {
        coordinator.setMode(parse(prefs.getString(PREF_MODE, "OFF")));
        if (coordinator.mode() == SmartVolumeCoordinator.Mode.OFF) cancel();
        else if (!scheduled) { scheduled = true; scheduler.postDelayed(tickTask, TICK_MS); }
    }

    public synchronized void stop() {
        coordinator.setMode(SmartVolumeCoordinator.Mode.OFF);
        cancel();
    }

    private void cancel() {
        if (scheduled) { scheduled = false; scheduler.cancel(tickTask); }
    }

    synchronized void tick() {
        scheduled = false;
        if (coordinator.mode() == SmartVolumeCoordinator.Mode.OFF) return;
        try {
            coordinator.tick(clock.now(), inputs.source(), inputs.speedKmh(), inputs.speedFresh(), inputs.reversing(), inputs.inCall());
        } catch (RuntimeException ignored) { }
        scheduled = true;
        scheduler.postDelayed(tickTask, TICK_MS);
    }

    /** O usuário mexeu no volume (slider/teclas): o nível atual é a nova base. */
    public synchronized void onUserVolume() {
        if (applyingOwn) return;
        coordinator.onManualAdjust(clock.now());
    }

    public static void install(SmartVolumeController c) { current = c; }

    /** Desinstala só se {@code c} ainda é o instalado (a Activity nova não perde o seu para a velha que morre tarde). */
    public static synchronized void uninstall(SmartVolumeController c) { if (current == c) current = null; }

    /** Ponto de chamada para os manipuladores de volume do usuário (no-op sem controlador). */
    public static void noteManualVolume() {
        SmartVolumeController c = current;
        if (c != null) c.onUserVolume();
    }
}
