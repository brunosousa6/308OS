package br.os308.shell.vehicle;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * Decorador de {@link TripRepository} (O-08): sem a trava de dono ({@link ObdOwnership}) NENHUMA escrita de viagem acontece
 * (commit, commitAsync, delete, deleteAll, deleteClosed); a leitura segue livre. Defesa em profundidade: o gravador também deixa
 * de ser alimentado, mas migração, fila assíncrona e telas (excluir/purgar viagens) passam por aqui. Recusa = {@code false}/no-op —
 * em {@code deleteClosed} a recusa do dono VIRA {@link TripPurge.Result} falho com {@link ObdOwnership#reason()}, porque a purga
 * precisa dizer à tela que NADA foi apagado; nada é gravado "pela metade" e nenhum dado fictício é criado.
 */
public final class OwnerGuardedTripRepository implements TripRepository {
    private final TripRepository inner;
    private final ObdOwnership owner;
    private volatile int refused;

    public OwnerGuardedTripRepository(TripRepository inner, ObdOwnership owner) {
        this.inner = inner;
        this.owner = owner;
    }

    /** Repositório real (backup/exportação precisam do tipo concreto). */
    public TripRepository inner() { return inner; }

    /** Escritas recusadas por falta da trava (diagnóstico/teste). */
    public int refusedCount() { return refused; }

    private boolean allowed() {
        if (owner.mayRun()) return true;
        refused++;
        return false;
    }

    @Override public boolean commit(MyTrip trip, List<TripSegment> newSegments) { return allowed() && inner.commit(trip, newSegments); }

    @Override
    public void commitAsync(MyTrip trip, List<TripSegment> newSegments, Done cb) {
        if (!allowed()) {
            if (cb != null) cb.done(false);
            return;
        }
        inner.commitAsync(trip, newSegments, cb);
    }

    @Override public boolean healthy() { return inner.healthy(); }

    @Override public String readError() { return inner.readError(); }

    @Override public String writeError() { return owner.mayRun() ? inner.writeError() : owner.reason(); }

    @Override public void delete(String id) { if (allowed()) inner.delete(id); }

    @Override public void deleteAll() { if (allowed()) inner.deleteAll(); }

    @Override
    public TripPurge.Result deleteClosed(List<String> ids) {
        if (ids == null || ids.isEmpty()) return TripPurge.Result.done(0, 0);   // nada pedido: nem consulta a trava, sem refused++
        int n = new LinkedHashSet<>(ids).size();   // distintos, igual ao Result.requested do contrato
        if (!allowed()) return TripPurge.Result.failed(n, owner.reason());   // recusa do dono = falha VISÍVEL (nada foi apagado)
        return inner.deleteClosed(ids);
    }

    @Override public boolean exists(String id) { return inner.exists(id); }

    @Override public List<MyTrip> listClosed() { return inner.listClosed(); }

    @Override public List<MyTrip> listOpen() { return inner.listOpen(); }

    @Override public MyTrip get(String id) { return inner.get(id); }

    @Override public List<TripSegment> segments(String tripId) { return inner.segments(tripId); }

    @Override public long version() { return inner.version(); }
}
