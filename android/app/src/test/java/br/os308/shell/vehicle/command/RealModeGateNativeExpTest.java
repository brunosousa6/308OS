package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.core.RomFeatures;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

public class RealModeGateNativeExpTest {
    private static final String NATIVEEXP = "7.1-0.9-nativeexp";
    private static final String ENABLED = "\"raise_trip_query_real\":\"on\"";

    private final VehicleCommandExecutorTest.Facts facts = new VehicleCommandExecutorTest.Facts();
    private Boolean savedConsent;
    private final BooleanSupplier consent = () -> savedConsent != null && savedConsent;

    private static RomFeatures rom(String label, String features) {
        String json = "{\"schema\":1,\"rom\":\"" + label + "\",\"features\":{" + features + "}}";
        return RomFeatures.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private RealModeGate.LocalPermission permission(String label, String features, String propRom) {
        return RealModeGate.nativeExpTripQueryPermission(rom(label, features), propRom, consent, facts);
    }

    private static boolean open(RealModeGate.LocalPermission permission) {
        return RealModeGate.open(RealModeGate.BUILD_ALLOWS_REAL, permission);
    }

    @Test public void semFeatureRealNegaMesmoComConsentimento() {
        savedConsent = true;
        assertFalse(RealModeGate.BUILD_ALLOWS_REAL);
        assertFalse(open(permission(NATIVEEXP, "", NATIVEEXP)));
        assertFalse(open(permission(NATIVEEXP, "\"raise_trip_query\":\"pilot\"", NATIVEEXP)));
        assertFalse(open(permission(NATIVEEXP, "\"raise_trip_query_real\":\"off\"", NATIVEEXP)));
        assertFalse(open(permission(NATIVEEXP, "\"raise_trip_query_real\":true", NATIVEEXP)));
    }

    @Test public void featureEmOutraRomOuComRotuloDivergenteNega() {
        savedConsent = true;
        assertFalse(open(permission("7.1-0.9-compat", ENABLED, "7.1-0.9-compat")));
        assertFalse(open(permission(NATIVEEXP, ENABLED, "7.1-0.9-compat")));
    }

    /** ROM 1.0.0: mesmo patch GOC; libera com prop == arquivo; prop 0.9 com arquivo 1.0 (ou o inverso) nega. */
    @Test public void rom100LiberaSoComRotuloCoincidente() {
        savedConsent = true;
        String r100 = RomFeatures.NATIVE100_ROM;
        assertTrue(open(permission(r100, ENABLED, r100)));
        assertFalse(open(permission(r100, ENABLED, NATIVEEXP)));
        assertFalse(open(permission(NATIVEEXP, ENABLED, r100)));
        assertTrue(open(RealModeGate.nativeExpTripQueryPermission(rom(r100, ENABLED), true, consent, facts)));
        assertFalse(open(RealModeGate.nativeExpTripQueryPermission(rom(r100, ENABLED), false, consent, facts)));
    }

    @Test public void featureSemConsentimentoSalvoNega() {
        RealModeGate.LocalPermission grant = permission(NATIVEEXP, ENABLED, NATIVEEXP);
        assertFalse(open(grant));
        savedConsent = false;
        assertFalse(open(grant));
    }

    @Test public void featureEConsentimentoExigemIdentidadeVerificada() {
        savedConsent = true;
        RealModeGate.LocalPermission grant = permission(NATIVEEXP, ENABLED, NATIVEEXP);
        assertTrue(open(grant));
        facts.identity = Tri.UNKNOWN;
        assertFalse(open(grant));
        facts.identity = Tri.FALSE;
        assertFalse(open(grant));
        facts.identity = Tri.TRUE;
        savedConsent = false;
        assertFalse(open(grant));
    }

    @Test public void executorRealUsaSomenteAsTresConsultas() {
        savedConsent = true;
        VehicleCommandExecutorTest.Rx rx = new VehicleCommandExecutorTest.Rx();
        VehicleCommandExecutorTest.Port port = new VehicleCommandExecutorTest.Port();
        VehicleCommandExecutor executor = new VehicleCommandExecutor(facts, rx, new SimulatorTransport(),
                new NwdTripQueryTransport(port), permission(NATIVEEXP, ENABLED, NATIVEEXP), null, null,
                VehicleCommandCatalog.forTestWithRaiseMaturity(CommandMaturity.REAL_MINIMUM),
                RealModeGate.BUILD_ALLOWS_REAL, null);
        assertEquals(VehicleCommandExecutor.Mode.REAL, executor.mode());
        executor.policy().enableByUser();
        assertEquals(QueryStatus.AWAITING_RX, executor.requestTrio().status());
        assertEquals(Arrays.asList("FD048F3300", "FD048F3400", "FD048F3500"), port.received);

        rx.now += CommandPolicy.TIMEOUT_MS;
        executor.poll();
        assertEquals(QueryStatus.REFUSED, executor.requestTrio().status());
        assertEquals(3, port.received.size());
    }

    @Test public void quadroForaDasTresConsultasNegaComModoRealAberto() {
        savedConsent = true;
        assertTrue(open(permission(NATIVEEXP, ENABLED, NATIVEEXP)));
        byte[] fora = {(byte) 0xFD, 0x04, (byte) 0x8F, 0x38, 0x00};
        assertFalse(NwdQueryGuard.check(NwdQueryGuard.TX_WRITE_CHECKSUM_DATA, fora).allowed);
    }
}
