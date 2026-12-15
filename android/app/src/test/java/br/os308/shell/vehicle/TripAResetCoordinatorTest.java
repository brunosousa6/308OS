package br.os308.shell.vehicle;

import br.os308.shell.vehicle.TripAResetCoordinator.Context;
import br.os308.shell.vehicle.TripAResetCoordinator.InMemoryStore;
import br.os308.shell.vehicle.command.CommandCapability;
import br.os308.shell.vehicle.command.CommandId;
import br.os308.shell.vehicle.command.CommandMaturity;
import br.os308.shell.vehicle.command.VehicleCommandCatalog;

import org.junit.Test;

import static br.os308.shell.vehicle.TripAResetCoordinator.State.*;
import static org.junit.Assert.*;

public class TripAResetCoordinatorTest {
    private static final Context PARKED = new Context(0.0, false, false, true, 100, 20, true);

    @Test public void blocksUnsafeRequestsBeforeSending() {
        TripAResetCoordinator reset = new TripAResetCoordinator(new InMemoryStore(), () -> {
            throw new AssertionError("Envio em contexto negado");
        });
        Context[] blocked = {
                new Context(null, false, false, true, 100, 20, true),
                new Context(1.0, false, false, true, 100, 20, true),
                new Context(0.0, true, false, true, 100, 20, true),
                new Context(0.0, false, true, true, 100, 20, true),
                new Context(0.0, false, false, false, 100, 20, true),
                new Context(0.0, false, false, true, 100, 20, false)
        };
        for (Context ctx : blocked) assertNull(reset.request("trip", ctx));
    }

    @Test public void recordsPendingWithoutTransportAndRejectsDuplicateAcrossInstances() {
        InMemoryStore store = new InMemoryStore();
        TripAResetCoordinator reset = new TripAResetCoordinator(store, null);
        assertFalse(reset.isAutoZeroEnabled());
        reset.setAutoZeroEnabled(true);
        assertTrue(reset.isAutoZeroEnabled());
        assertEquals(PENDING_NO_TRANSPORT, reset.request("trip", PARKED));
        assertEquals(PENDING_NO_TRANSPORT, reset.confirm("trip", 0, 100, true));
        assertNull(new TripAResetCoordinator(store, () -> true).request("trip", PARKED));
    }

    @Test public void confirmsOnlyFreshReadbackAndSendsOnce() {
        InMemoryStore store = new InMemoryStore();
        int[] sends = {0};
        TripAResetCoordinator reset = new TripAResetCoordinator(store, () -> {
            assertEquals(PREPARED, store.get("trip").state);
            sends[0]++;
            return true;
        });
        assertEquals(AWAITING_READBACK, reset.request("trip", PARKED));
        assertEquals(AWAITING_READBACK, reset.confirm("trip", 0, 99, false));
        assertEquals(CONFIRMED, reset.confirm("trip", 1, 100, true));
        assertNull(reset.request("trip", PARKED));
        assertEquals(1, sends[0]);
    }

    @Test public void classifiesFreshReadbackWithoutRetry() {
        TripAResetCoordinator reset = new TripAResetCoordinator(new InMemoryStore(), () -> true);
        reset.request("lower-b", PARKED);
        assertEquals(FAILED, reset.confirm("lower-b", 0, 99, true));
        assertNull(reset.request("lower-b", PARKED));
        reset.request("higher-b", PARKED);
        assertEquals(AMBIGUOUS, reset.confirm("higher-b", 0, 101, true));
        reset.request("high-a", PARKED);
        assertEquals(AMBIGUOUS, reset.confirm("high-a", 1.01, 100, true));
    }

    @Test public void recordsSendRejectionOrUncertaintyWithoutRetry() {
        TripAResetCoordinator rejected = new TripAResetCoordinator(new InMemoryStore(), () -> false);
        assertEquals(FAILED, rejected.request("trip", PARKED));
        assertNull(rejected.request("trip", PARKED));
        TripAResetCoordinator uncertain = new TripAResetCoordinator(new InMemoryStore(), () -> {
            throw new IllegalStateException("Resposta do transporte indisponivel");
        });
        assertEquals(AMBIGUOUS, uncertain.request("trip", PARKED));
        assertNull(uncertain.request("trip", PARKED));
    }

    @Test public void catalogResetIsUnavailable() {
        CommandId id = CommandId.TRIP_A_RESET;
        CommandCapability capability = VehicleCommandCatalog.standard().capability(id);
        assertEquals(CommandMaturity.IDEA, capability.maturity());
        assertNull(capability.contract().payloadExatoHex);
        assertEquals("RESET_CAN_PENDENTE", capability.contract().modoExecucao);
        assertNull(id.raiseQuery());
        assertFalse(capability.canSimulate());
        assertFalse(capability.canRunReal());
    }
}
