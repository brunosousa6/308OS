package br.os308.shell.projection;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.Prefs;

/**
 * Seleciona o backend de projeção ativo e registra seus eventos no formato do canal ADJACENTE do Digital Twin
 * (`adjacent_events`, canal `projection`). Sem escolha gravada do usuário vale a prioridade Open Headunit (instalado) → HUR
 * (fallback) → UnavailableProjection; selecionar um backend nunca abre app nenhum (só connect() abre/comanda).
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
        active.onSelected();
    }

    /**
     * Escolha automática quando o usuário ainda não escolheu (sem preferência gravada): Open Headunit (se instalado e com a
     * API de automação) → HUR (fallback) → indisponível. Função pura: devolve o primeiro candidato fora de UNAVAILABLE, ou null.
     */
    static ProjectionBackend firstUsable(ProjectionBackend... priority) {
        for (ProjectionBackend b : priority) if (b != null && b.state() != ProjectionBackend.State.UNAVAILABLE) return b;
        return null;
    }

    /** Aplica a prioridade acima; sem candidato usável, fica/volta no primeiro backend (o padrão). */
    public synchronized void selectBest() {
        ProjectionBackend b = firstUsable(backends.get(OpenHeadunitProjection.ID), backends.get(ExternalReceiverProjection.ID));
        select(b != null ? b.id() : backends.values().iterator().next().id());
    }

    public static synchronized ProjectionHub get(Context c, Prefs prefs) {
        if (instance == null) {
            instance = new ProjectionHub(System::currentTimeMillis, new UnavailableProjection(),
                    new OpenHeadunitProjection(new AndroidOpenHeadunitControl(c)),
                    new ExternalReceiverProjection(new AndroidLauncher(c)),
                    new EmbeddedAaProjection(new AndroidAaEngine(c)), new SimulatedProjection());
            String saved = prefs.getString(PREF, "");
            if (saved.isEmpty() || !instance.select(saved)) instance.selectBest();   // escolha explícita do usuário prevalece
            // motor embutido gravado mas ausente: mantém o comportamento anterior (nunca fica preso num backend indisponível)
            else if (EmbeddedAaProjection.ID.equals(saved) && instance.active().state() == ProjectionBackend.State.UNAVAILABLE) instance.selectBest();
        }
        return instance;
    }

    /** O hub já criado, ou null (sem criar): usado por quem não tem Prefs, como o receiver de atualização. */
    public static synchronized ProjectionHub peek() { return instance; }

    public static void remember(Prefs prefs, String id) { prefs.putString(PREF, id); }

    public synchronized ProjectionBackend active() { return active; }

    /** O backend do motor embutido (mesmo se não for o ativo), ou null se este hub não o tem. */
    public synchronized EmbeddedAaProjection embedded() {
        ProjectionBackend b = backends.get(EmbeddedAaProjection.ID);
        return b instanceof EmbeddedAaProjection ? (EmbeddedAaProjection) b : null;
    }

    /** O backend ativo é o embutido? */
    public synchronized EmbeddedAaProjection activeEmbedded() { return active instanceof EmbeddedAaProjection ? (EmbeddedAaProjection) active : null; }

    public List<ProjectionBackend> backends() { return new ArrayList<>(backends.values()); }

    /** Troca o backend; o anterior é desconectado (do lado do Shell). id desconhecido → false. */
    public synchronized boolean select(String id) {
        ProjectionBackend b = backends.get(id);
        if (b == null) return false;
        if (b == active) return true;
        active.removeListener(this);
        active.disconnect();
        active.onDeselected();
        active = b;
        active.addListener(this);
        record(active.state());
        active.onSelected();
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
