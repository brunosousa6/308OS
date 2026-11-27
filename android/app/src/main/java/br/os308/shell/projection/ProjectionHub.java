package br.os308.shell.projection;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.Prefs;

/**
 * Seleciona o backend de projeção ativo e registra seus eventos no formato do canal ADJACENTE do Digital Twin
 * (`adjacent_events`, canal `projection`). O padrão é UnavailableProjection: nada é aberto sem escolha explícita.
 */
public final class ProjectionHub implements ProjectionBackend.Listener {
    public interface Clock { long nowMs(); }

    private static final String PREF = "projection_backend";
    private static ProjectionHub instance;

    private final Map<String, ProjectionBackend> backends = new LinkedHashMap<>();
    private final Clock clock;
    private final List<long[]> events = new ArrayList<>();   // {nowMs, adjacent-index}
    private static final String[] ADJ = {"disconnected", "connecting", "connected"};
    private ProjectionBackend active;
    private int lastAdj = -1;
    private long firstMs = -1;

    /** O primeiro backend é o padrão. */
    public ProjectionHub(Clock clock, ProjectionBackend... list) {
        this.clock = clock;
        for (ProjectionBackend b : list) backends.put(b.id(), b);
        active = list[0];
        active.addListener(this);
        record(active.state());
    }

    public static synchronized ProjectionHub get(Context c, Prefs prefs) {
        if (instance == null) {
            instance = new ProjectionHub(System::currentTimeMillis, new UnavailableProjection(),
                    new ExternalReceiverProjection(new AndroidLauncher(c)), new SimulatedProjection());
            instance.select(prefs.getString(PREF, UnavailableProjection.ID));
        }
        return instance;
    }

    public static void remember(Prefs prefs, String id) { prefs.putString(PREF, id); }

    public synchronized ProjectionBackend active() { return active; }

    public List<ProjectionBackend> backends() { return new ArrayList<>(backends.values()); }

    /** Troca o backend; o anterior é desconectado (do lado do Shell). id desconhecido → false. */
    public synchronized boolean select(String id) {
        ProjectionBackend b = backends.get(id);
        if (b == null) return false;
        if (b == active) return true;
        active.removeListener(this);
        active.disconnect();
        active = b;
        active.addListener(this);
        record(active.state());
        return true;
    }

    @Override public synchronized void onProjectionState(ProjectionBackend.State s, String detail) { record(s); }

    private void record(ProjectionBackend.State s) {
        int a = s == ProjectionBackend.State.CONNECTING ? 1 : s == ProjectionBackend.State.CONNECTED ? 2 : 0;
        if (a == lastAdj) return;                       // só mudanças do valor adjacente
        long now = clock.nowMs();
        if (firstMs < 0) firstMs = now;
        events.add(new long[] {now - firstMs, a});
        lastAdj = a;
    }

    /**
     * Eventos de projeção como `adjacent_events` do cenário 308os.twin-scenario/1 (t_ms relativo ao primeiro evento;
     * nunca timestamps absolutos). Estados sem equivalente (UNAVAILABLE, IDLE, FAILED, DISCONNECTED) = "disconnected".
     */
    public synchronized String adjacentEventsJson() {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < events.size(); i++) {
            if (i > 0) b.append(',');
            b.append("{\"t_ms\":").append(events.get(i)[0]).append(",\"channel\":\"projection\",\"value\":\"")
                    .append(ADJ[(int) events.get(i)[1]]).append("\"}");
        }
        return b.append(']').toString();
    }
}
