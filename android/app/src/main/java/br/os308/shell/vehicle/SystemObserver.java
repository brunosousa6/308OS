package br.os308.shell.vehicle;

import br.os308.shell.core.RomFeatures;

/**
 * Observador único do diagnóstico integrado da ROM: amostra o provedor OBD a cada passo que a {@link VehicleApi} já dá
 * (1 s) e alimenta o {@link ObdPipeline}. Não cria thread, não abre canal, não envia nada à GOC, à Raise ou à NWD.
 */
public final class SystemObserver implements VehicleApi.Listener {
    private static final SystemObserver I = new SystemObserver();

    private final ObdPipeline pipeline = new ObdPipeline();
    private volatile RomFeatures features = RomFeatures.parse(null);
    private boolean installed;

    public static SystemObserver get() { return I; }

    public ObdPipeline pipeline() { return pipeline; }

    public RomFeatures features() { return features; }

    /** Idempotente; thread principal (a lista de ouvintes da Vehicle API não é para outras threads). */
    public void install(RomFeatures f) {
        features = f == null ? RomFeatures.parse(null) : f;
        if (installed || !features.enabled(RomFeatures.Feature.OBD_PIPELINE)) return;
        installed = true;
        VehicleApi.get().addListener(this);
    }

    @Override public void onVehicle(VehicleSnapshot s) {
        Obd2VehicleProvider p = null;
        for (VehicleProvider vp : VehicleApi.get().providers()) if (vp instanceof Obd2VehicleProvider) { p = (Obd2VehicleProvider) vp; break; }
        pipeline.observe(input(p, MonoClock.SYSTEM.nowMs()), MonoClock.SYSTEM.nowMs());
    }

    /** Fotografia do provedor (só getters). {@code now} no mesmo relógio do provedor ({@link MonoClock#SYSTEM}). */
    static ObdPipeline.Input input(Obd2VehicleProvider p, long now) {
        ObdPipeline.Input in = new ObdPipeline.Input();
        if (p == null || p.transport() == null) return in;
        in.configured = true;
        in.bluetooth = p.transport() instanceof BluetoothTransport;
        in.simulated = p.isSimulated();
        ObdLink l = p.link();
        in.link = l.state();
        Obd2VehicleProvider.ObdInfo i = p.lastInfo();
        in.cause = l.cause() != ObdCause.UNKNOWN || i == null ? l.cause() : i.cause;
        GocSppGate g = l.gate();
        in.gocReady = g.generation() == 0 ? null : (Boolean) (!g.mustClose() && !g.inGrace(now));
        in.layers = p.layers();
        return in;
    }
}
