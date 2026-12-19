package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.MessageDigest;
import java.util.function.BooleanSupplier;

/**
 * C41/D6: identidade do APK da NWD (falha fechada) e a permissão nominal do botão. Fakes; nada de PackageManager real.
 */
public class NwdApkIdentityTest {
    private static NwdApkIdentity.Probe probe(final NwdApkIdentity.Info i) {
        return new NwdApkIdentity.Probe() {
            @Override public NwdApkIdentity.Info probe() { return i; }
        };
    }

    @Test public void constantesBatemComOsDocumentosDeCampo() {
        assertEquals(26103024, NwdApkIdentity.VERSION_CODE_26_10_30A);
        assertEquals(26012726, NwdApkIdentity.VERSION_CODE_26_01_27A);
        assertEquals(64, NwdApkIdentity.CERT_SHA256.length());
        assertTrue(NwdApkIdentity.CERT_SHA256.startsWith("715eb4d7"));
        assertTrue(NwdApkIdentity.CERT_SHA256.endsWith("507590"));
    }

    @Test public void semSondaOuPacoteAusenteOuErroNuncaEhVerdadeiro() {
        assertEquals(Tri.UNKNOWN, NwdApkIdentity.verify(null));
        assertEquals(Tri.UNKNOWN, NwdApkIdentity.verify(probe(null)));
        assertEquals(Tri.UNKNOWN, NwdApkIdentity.verify(new NwdApkIdentity.Probe() {
            @Override public NwdApkIdentity.Info probe() { throw new IllegalStateException("x"); }
        }));
        assertEquals(Tri.UNKNOWN, NwdApkIdentity.verify(new NwdApkIdentity.Probe() {
            @Override public NwdApkIdentity.Info probe() throws Exception { throw new Exception("x"); }
        }));
    }

    @Test public void versaoDesconhecidaOuCertificadoDiferenteRecusa() {
        String[] qualquer = {"00"};
        assertEquals("versão fora da lista", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(221229, qualquer))));
        assertEquals("sem certificado", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, new String[0]))));
        assertEquals("certificado nulo", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, null))));
        assertEquals("certificado diferente", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, qualquer))));
        assertEquals("versão da captura, certificado diferente", Tri.FALSE,
                NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26012726, qualquer))));
        assertEquals("versão 0", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(0, qualquer))));
    }

    @Test public void aceitaSoAsDuasVersoesAnalisadasComTodosOsCertificadosIguais() throws Exception {
        String cert = NwdApkIdentity.sha256Hex(new java.io.ByteArrayInputStream(new byte[] {9, 8, 7}));
        String h = cert;
        assertEquals(Tri.TRUE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, new String[] {cert})), h));
        assertEquals(Tri.TRUE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26012726, new String[] {cert, cert})), h));
        assertEquals("um assinante extra diferente", Tri.FALSE,
                NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, new String[] {cert, "00"})), h));
        assertEquals("versão fora da lista", Tri.FALSE, NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103025, new String[] {cert})), h));
        assertEquals("hash esperado diferente", Tri.FALSE,
                NwdApkIdentity.verify(probe(new NwdApkIdentity.Info(26103024, new String[] {cert})), NwdApkIdentity.CERT_SHA256));
    }

    @Test public void sha256HexEhMinusculoDe64Caracteres() throws Exception {
        String h = NwdApkIdentity.sha256Hex(new java.io.ByteArrayInputStream(new byte[] {1, 2, 3}));
        assertEquals(64, h.length());
        assertEquals(h, h.toLowerCase(java.util.Locale.ROOT));
        byte[] ref = MessageDigest.getInstance("SHA-256").digest(new byte[] {1, 2, 3});
        assertEquals(ref[0] & 0xFF, Integer.parseInt(h.substring(0, 2), 16));
        assertNotEquals(h, NwdApkIdentity.CERT_SHA256);
    }

    // ---- adaptador: cache, fonte ausente, erro

    private static final class Clock implements br.os308.shell.vehicle.MonoClock {
        long now = 1_000;
        @Override public long nowMs() { return now; }
    }

    @Test public void adaptadorSemFonteOuComErroNuncaDizVerdadeiro() {
        Clock clk = new Clock();
        VehicleFactsReadOnlyAdapter a = new VehicleFactsReadOnlyAdapter(clk);
        assertEquals(Tri.UNKNOWN, a.nwdApkIdentityVerified());
        a.setIdentitySource(new VehicleFactsReadOnlyAdapter.IdentitySource() {
            @Override public Tri identity() { throw new RuntimeException("boom"); }
        });
        assertEquals(Tri.UNKNOWN, a.nwdApkIdentityVerified());
        a.setIdentitySource(new VehicleFactsReadOnlyAdapter.IdentitySource() {
            @Override public Tri identity() { return null; }
        });
        assertEquals(Tri.UNKNOWN, a.nwdApkIdentityVerified());
    }

    @Test public void adaptadorUsaCacheCurtoEReleDepois() {
        final Clock clk = new Clock();
        final int[] calls = {0};
        final Tri[] val = {Tri.TRUE};
        VehicleFactsReadOnlyAdapter a = new VehicleFactsReadOnlyAdapter(clk);
        a.setIdentitySource(new VehicleFactsReadOnlyAdapter.IdentitySource() {
            @Override public Tri identity() { calls[0]++; return val[0]; }
        });
        assertEquals(Tri.TRUE, a.nwdApkIdentityVerified());
        assertEquals(Tri.TRUE, a.nwdApkIdentityVerified());
        assertEquals(1, calls[0]);
        val[0] = Tri.FALSE;
        clk.now += 31_000;
        assertEquals("depois do cache, relê e vê a troca de APK", Tri.FALSE, a.nwdApkIdentityVerified());
        assertEquals(2, calls[0]);
    }

    // ---- permissão nominal do botão D6

    private static VehicleFacts factsWith(final Tri identity) {
        VehicleCommandExecutorTest.Facts f = new VehicleCommandExecutorTest.Facts();
        f.identity = identity;
        return f;
    }

    private static BooleanSupplier sw(final boolean[] on) {
        return new BooleanSupplier() {
            @Override public boolean getAsBoolean() { return on[0]; }
        };
    }

    @Test public void permissaoDoBotaoExigeChaveEIdentidadeVerdadeira() {
        boolean[] on = {true};
        assertTrue(RealModeGate.open(false, RealModeGate.tripButtonPermission(sw(on), factsWith(Tri.TRUE))));
        assertFalse("identidade FALSE", RealModeGate.open(false, RealModeGate.tripButtonPermission(sw(on), factsWith(Tri.FALSE))));
        assertFalse("identidade UNKNOWN", RealModeGate.open(false, RealModeGate.tripButtonPermission(sw(on), factsWith(Tri.UNKNOWN))));
        on[0] = false;
        assertFalse("chave desligada", RealModeGate.open(false, RealModeGate.tripButtonPermission(sw(on), factsWith(Tri.TRUE))));
        assertFalse(RealModeGate.open(false, RealModeGate.tripButtonPermission(null, factsWith(Tri.TRUE))));
        assertFalse(RealModeGate.open(false, RealModeGate.tripButtonPermission(sw(new boolean[] {true}), null)));
        assertFalse("erro na chave = negada", RealModeGate.open(false, RealModeGate.tripButtonPermission(new BooleanSupplier() {
            @Override public boolean getAsBoolean() { throw new RuntimeException("x"); }
        }, factsWith(Tri.TRUE))));
    }

    @Test public void permissaoComumSemBuildFlagContinuaFechada() {
        assertFalse(RealModeGate.open(false, new RealModeGate.LocalPermission() {
            @Override public boolean explicitlyGranted() { return true; }
        }));
        assertFalse(RealModeGate.open(false, RealModeGate.DENIED));
    }

    @Test public void executorPublicoAbreRealSoComBotaoChaveEIdentidade() {
        VehicleCommandExecutorTest.Facts f = new VehicleCommandExecutorTest.Facts();
        VehicleCommandExecutorTest.Rx rx = new VehicleCommandExecutorTest.Rx();
        VehicleCommandExecutorTest.Port port = new VehicleCommandExecutorTest.Port();
        boolean[] on = {true};
        VehicleCommandExecutor ex = new VehicleCommandExecutor(f, rx, new NwdTripQueryTransport(port),
                RealModeGate.tripButtonPermission(sw(on), f), new EmergencyStop(), new CommandAudit());
        assertEquals(VehicleCommandExecutor.Mode.REAL, ex.mode());
        f.identity = Tri.FALSE;
        assertEquals("APK da NWD trocado: volta a SIMULADO", VehicleCommandExecutor.Mode.SIMULATED, ex.mode());
        f.identity = Tri.TRUE;
        on[0] = false;
        assertEquals(VehicleCommandExecutor.Mode.SIMULATED, ex.mode());
        on[0] = true;
        ex.policy().enableByUser();
        QueryReport r = ex.requestTrio();
        assertEquals(QueryStatus.AWAITING_RX, r.status());
        assertEquals(java.util.Arrays.asList("FD048F3300", "FD048F3400", "FD048F3500"), port.received);
        assertEquals(java.util.Arrays.asList("FD048F33C6", "FD048F34C7", "FD048F35C8"), port.wire);
    }

    @Test public void saidaRealRecusaSeAlgumaPreCondicaoFalha() {
        VehicleCommandExecutorTest.Facts f = new VehicleCommandExecutorTest.Facts();
        VehicleCommandExecutorTest.Rx rx = new VehicleCommandExecutorTest.Rx();
        VehicleCommandExecutorTest.Port port = new VehicleCommandExecutorTest.Port();
        boolean[] on = {true};
        VehicleCommandExecutor ex = new VehicleCommandExecutor(f, rx, new NwdTripQueryTransport(port),
                RealModeGate.tripButtonPermission(sw(on), f), new EmergencyStop(), new CommandAudit());
        ex.policy().enableByUser();
        f.stationary = Tri.FALSE;
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        f.stationary = Tri.TRUE;
        f.acc = Tri.UNKNOWN;
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        f.acc = Tri.TRUE;
        f.call = Tri.TRUE;
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        f.call = Tri.FALSE;
        f.binder = Tri.FALSE;
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        f.binder = Tri.TRUE;
        f.sim = Tri.TRUE;
        assertEquals(QueryStatus.REFUSED, ex.requestTrio().status());
        assertEquals("nada saiu em nenhuma das recusas", 0, port.received.size());
    }
}
