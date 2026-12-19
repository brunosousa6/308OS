package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

public class VehicleCommandCatalogTest {
    private final VehicleCommandCatalog cat = VehicleCommandCatalog.standard();

    @Test public void soOTrioRaiseTemMaturidadeRealPorDecisaoD6() {
        for (CommandId id : new CommandId[] {CommandId.RAISE_TRIP_INSTANT_QUERY, CommandId.RAISE_TRIP_A_QUERY, CommandId.RAISE_TRIP_B_QUERY}) {
            CommandCapability c = cat.capability(id);
            assertEquals(CommandMaturity.PARKED_PILOT_APPROVED, c.maturity());
            assertTrue(c.canSimulate());
            assertTrue("D6: provado em campo (raise_logcat 2026-12-06)", c.canRunReal());
        }
    }

    @Test public void nenhumOutroComandoDoCatalogoPodeSairReal() {
        java.util.Set<CommandId> trio = java.util.EnumSet.of(CommandId.RAISE_TRIP_INSTANT_QUERY, CommandId.RAISE_TRIP_A_QUERY,
                CommandId.RAISE_TRIP_B_QUERY);
        int outros = 0;
        for (CommandId id : CommandId.values()) {
            CommandCapability c = cat.capability(id);
            if (trio.contains(id)) continue;
            outros++;
            assertFalse(id.name(), c.canRunReal());
            assertFalse(id.name(), c.canSimulate());
            assertFalse(id.name(), c.maturity().atLeast(CommandMaturity.BENCH_VERIFIED));
            assertNull(id.name() + ": sem payload, sem fila de bytes", id.raiseQuery());
        }
        assertEquals("catálogo fechado: 7 ids, 3 do trio", 4, outros);
    }

    @Test public void ideiasNaoTemPayloadNemSimulacao() {
        for (CommandId id : new CommandId[] {CommandId.BSI_DOOR_LOCK_IDEA, CommandId.COURTESY_LIGHTING_IDEA, CommandId.BSI_COMFORT_SETTINGS_IDEA}) {
            CommandContract k = cat.capability(id).contract();
            assertEquals(CommandMaturity.IDEA, k.statusHomologacao);
            assertNull("nenhum byte inventado", k.payloadExatoHex);
            assertFalse(cat.capability(id).canSimulate());
            assertNull(id.raiseQuery());
            assertEquals(0, k.timeoutMs);
        }
    }

    @Test public void catalogoFechadoEComPayloadsExatos() {
        assertEquals("6 originais + TRIP_A_RESET indisponivel (RESET_CAN_PENDENTE)", 7, cat.all().size());
        assertEquals("FD048F3300", cat.capability(CommandId.RAISE_TRIP_INSTANT_QUERY).contract().payloadExatoHex);
        assertEquals("FD048F3400", cat.capability(CommandId.RAISE_TRIP_A_QUERY).contract().payloadExatoHex);
        assertEquals("FD048F3500", cat.capability(CommandId.RAISE_TRIP_B_QUERY).contract().payloadExatoHex);
        for (CommandCapability c : cat.all()) {
            String s = c.contract().id.name();
            for (String x : new String[] {"INJET", "THROTTLE", "ACCEL", "BRAKE", "STEER", "AIRBAG", "IMMOB", "REMOTE_START"}) assertFalse(s, s.contains(x));
        }
    }

    @Test public void contratoTemTodosOsCamposEHashEstavel() {
        for (CommandCapability c : cat.all()) {
            CommandContract k = c.contract();
            for (Field f : CommandContract.class.getFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    Object v = f.get(k);
                    if (!f.getName().equals("payloadExatoHex")) assertNotNull(k.id + "." + f.getName(), v);
                    if (v instanceof String) assertFalse(k.id + "." + f.getName(), ((String) v).trim().isEmpty());
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            }
            assertEquals(64, k.sha256().length());
            assertEquals(k.sha256(), k.sha256());
        }
        assertNotEquals(cat.capability(CommandId.RAISE_TRIP_A_QUERY).contract().sha256(),
                cat.capability(CommandId.RAISE_TRIP_B_QUERY).contract().sha256());
        CommandContract k = cat.capability(CommandId.RAISE_TRIP_A_QUERY).contract();
        assertNotEquals("o hash muda com a maturidade", k.sha256(), k.withMaturity(CommandMaturity.BENCH_VERIFIED).sha256());
    }

    @Test public void consultasExigemTodasAsPreCondicoes() {
        for (CommandId id : new CommandId[] {CommandId.RAISE_TRIP_INSTANT_QUERY, CommandId.RAISE_TRIP_A_QUERY, CommandId.RAISE_TRIP_B_QUERY}) {
            assertEquals(Arrays.asList(Precondition.values()).size(), cat.capability(id).contract().precondicoes.size());
        }
    }

    @Test public void modoRealFechadoPorPadrao() {
        assertFalse(RealModeGate.BUILD_ALLOWS_REAL);
        assertFalse(RealModeGate.DENIED.explicitlyGranted());
        assertFalse(RealModeGate.open(true, RealModeGate.DENIED));
        assertFalse(RealModeGate.open(false, new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return true; }
        }));
    }

    // ---- API pública sem canal de bytes livre

    private static List<Class<?>> publicClasses() {
        return Arrays.<Class<?>>asList(VehicleCommandExecutor.class, NwdTripQueryTransport.class, SimulatorTransport.class,
                CommandTransport.class, VehicleCommandCatalog.class, CommandCapability.class, CommandContract.class, CommandPolicy.class,
                CommandAudit.class, EmergencyStop.class, RealModeGate.class, CommandPreconditions.class, QueryReport.class,
                NwdStoreRxObserver.class, RxObserver.class, RxObserver.Arrival.class, RxObserver.Health.class, RaiseTripQuery.class,
                CommandId.class, Tri.class, CommandMaturity.class, QueryStatus.class, CommandTransport.SendResult.class,
                NwdTripQueryTransport.BinderSource.class, VehicleFacts.class);
    }

    private static boolean livre(Class<?> t) {
        return t == byte[].class || t == String.class || t == CharSequence.class || t == int.class || t == long.class
                || t == short.class || t == byte.class || t == char.class || t == int[].class || t == long[].class
                || (t.isArray() && t.getComponentType() == byte.class);
    }

    @Test public void nenhumMembroPublicoRecebeOuDevolveByteArrayENenhumParametroLivre() {
        List<String> ruim = new ArrayList<>();
        for (Class<?> c : publicClasses()) {
            assertTrue(c.getName(), Modifier.isPublic(c.getModifiers()));
            for (Constructor<?> k : c.getConstructors()) {
                for (Class<?> p : k.getParameterTypes()) if (livre(p)) ruim.add(c.getSimpleName() + " ctor(" + p.getSimpleName() + ")");
            }
            for (Method m : c.getMethods()) {
                if (m.getDeclaringClass() == Object.class || (c.isEnum() && (m.getName().equals("valueOf") || m.getName().equals("values")))) continue;
                if (m.getReturnType() == byte[].class) ruim.add(c.getSimpleName() + "." + m.getName() + " devolve byte[]");
                for (Class<?> p : m.getParameterTypes()) if (livre(p)) ruim.add(c.getSimpleName() + "." + m.getName() + "(" + p.getSimpleName() + ")");
            }
            for (Field f : c.getFields()) if (f.getType() == byte[].class) ruim.add(c.getSimpleName() + "." + f.getName() + " é byte[]");
        }
        assertEquals(ruim.toString(), 0, ruim.size());
    }

    @Test public void classesDeBytesSaoDoPacote() {
        for (Class<?> c : new Class<?>[] {RaiseTripQueryFrames.class, NwdQueryGuard.class}) assertFalse(c.getName(), Modifier.isPublic(c.getModifiers()));
    }

    @Test public void oExecutorSoTemUmaOperacaoDeSolicitacaoESemArgumentos() {
        List<String> ops = new ArrayList<>();
        for (Method m : VehicleCommandExecutor.class.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers()) && m.getReturnType() == QueryReport.class) ops.add(m.getName() + m.getParameterTypes().length);
        }
        java.util.Collections.sort(ops);
        assertEquals("[last0, poll0, requestTrio0]", ops.toString());
        assertTrue(Pattern.compile("requestTrio").matcher(ops.toString()).find());
    }

    @Test public void transportesTemConjuntoFechado() throws Exception {
        for (Method m : CommandTransport.class.getDeclaredMethods()) {
            if (Modifier.isAbstract(m.getModifiers())) assertFalse("abstrato público permitiria transporte externo: " + m, Modifier.isPublic(m.getModifiers()));
        }
        Constructor<?> k = CommandTransport.class.getDeclaredConstructors()[0];
        assertFalse(Modifier.isPublic(k.getModifiers()) || Modifier.isProtected(k.getModifiers()));
    }
}
