package br.os308.shell.connections;

import br.os308.shell.diagnostics.BlackBoxBus;
import br.os308.shell.diagnostics.IncidentTrigger;

import java.util.EnumMap;

/**
 * Adaptador somente leitura: observa {@link ConnectionDevice} já existentes e publica SPP_STALE na transição para
 * STALE/SPP_STUCK nos papéis OBD e PHONE (borda, sem repetir). Não toca no enlace nem na política de áudio.
 */
public final class SppStaleReporter {
    private final BlackBoxBus bus;
    private final EnumMap<ConnectionRole, ConnectionState> last = new EnumMap<ConnectionRole, ConnectionState>(ConnectionRole.class);

    public SppStaleReporter(BlackBoxBus bus) { this.bus = bus; }

    public synchronized void observe(ConnectionDevice d) {
        if (d == null || bus == null) return;
        if (d.role != ConnectionRole.OBD && d.role != ConnectionRole.PHONE) return;
        ConnectionState prev = last.put(d.role, d.state);
        boolean bad = d.state == ConnectionState.STALE || d.state == ConnectionState.SPP_STUCK;
        if (!bad || prev == d.state) return;
        bus.trigger(IncidentTrigger.SPP_STALE, "connections",
                "role=" + d.role + " state=" + d.state + " id=" + d.id + " detail=" + d.detailKey);
    }
}
