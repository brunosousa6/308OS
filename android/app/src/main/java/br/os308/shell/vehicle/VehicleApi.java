package br.os308.shell.vehicle;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 308 Vehicle API — ponto único de acesso aos dados do carro dentro do app.
 * Troca de provedor não afeta a UI (a UI só conhece VehicleSnapshot). Atualiza a 1 Hz.
 */
public final class VehicleApi {
    public interface Listener { void onVehicle(VehicleSnapshot s); }

    private static VehicleApi instance;
    private final List<VehicleProvider> providers = new ArrayList<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VehicleProvider active;
    private VehicleSnapshot last;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            VehicleSnapshot s = active != null ? active.read(now) : null;
            // fonte sem resposta: notifica "sem dados" em vez de deixar a UI congelada no último valor (honestidade)
            if (s == null && active != null) s = VehicleSnapshot.noData(active.id(), active.isSimulated(), now);
            if (s != null) {
                last = s;
                for (Listener l : listeners) l.onVehicle(s);
            }
            handler.postDelayed(this, 1000);
        }
    };

    private VehicleApi() {
        providers.add(new SimulatedVehicleProvider(System.currentTimeMillis() - 30_000));
        providers.add(new TwinReplayProvider("short_trip"));   // Digital Twin: replay SIMULADO do cenário curto
        providers.add(new Obd2VehicleProvider());
        providers.add(new NwdVehicleProvider());
        active = providers.get(0);
    }

    public static synchronized VehicleApi get() {
        if (instance == null) instance = new VehicleApi();
        return instance;
    }

    public List<VehicleProvider> providers() { return providers; }
    public VehicleProvider active() { return active; }
    public VehicleSnapshot last() { return last; }

    /** Seleciona provedor; provedores indisponíveis/bloqueados são recusados (retorna false). */
    public boolean select(String id) {
        for (VehicleProvider p : providers) {
            if (p.id().equals(id)) {
                if (p.status() != VehicleProvider.Status.AVAILABLE) return false;
                active = p;
                return true;
            }
        }
        return false;
    }

    public void resetTrip() {
        if (active instanceof SimulatedVehicleProvider) ((SimulatedVehicleProvider) active).resetTrip();
    }

    public void addListener(Listener l) {
        listeners.add(l);
        if (last != null) l.onVehicle(last);
    }

    public void removeListener(Listener l) { listeners.remove(l); }

    public void start() {
        if (running) return;
        running = true;
        handler.post(tick);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }
}
