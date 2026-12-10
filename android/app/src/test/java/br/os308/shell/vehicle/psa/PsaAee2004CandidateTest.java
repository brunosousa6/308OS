package br.os308.shell.vehicle.psa;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** Testes DOCUMENTAIS (fixtures SINTETICAS, nao capturas de carro): verificam a interpretacao do PSA-RE, nao o veiculo. */
public class PsaAee2004CandidateTest {
    @Test public void tanqueEmLitrosESentinela() {
        byte[] f = {0, 0, 0, 100, 0, 0};
        assertEquals(50.0, PsaAee2004Candidate.tankLiters612(f), 0.0001);
        f[3] = (byte) 0xFF;
        assertNull(PsaAee2004Candidate.tankLiters612(f));
    }

    @Test public void tanquePercentualESentinela() {
        byte[] f = {0, 0, 0, 66, 0, 0, 0};
        assertEquals(66.0, PsaAee2004Candidate.tankPercent161(f), 0.0001);
        f[3] = (byte) 125;
        assertNull(PsaAee2004Candidate.tankPercent161(f));
        f[3] = (byte) 0xFF;
        assertNull(PsaAee2004Candidate.tankPercent161(f));
    }

    @Test public void consumoEAutonomiaDocumentais() {
        // 0x007B = 12,3 L/100km (bytes 2-3 BE); 0x012C = 300 km (bytes 4-5 BE)
        byte[] f = {0, 0, 123, 1, 44, 0, 0};
        assertEquals(12.3, PsaAee2004Candidate.instantL100_221(f), 0.0001);
        assertEquals(300.0, PsaAee2004Candidate.autonomyKm221(f), 0.0001);
        f[0] = 0x40; // CHECK_AUTONOMY (1.6): autonomia invalida, consumo segue valido
        assertNull(PsaAee2004Candidate.autonomyKm221(f));
        assertEquals(12.3, PsaAee2004Candidate.instantL100_221(f), 0.0001);
        f[0] = (byte) 0x80; // CHECK_CONSUMPTION (1.7): consumo invalido, autonomia segue valida
        assertNull(PsaAee2004Candidate.instantL100_221(f));
        assertEquals(300.0, PsaAee2004Candidate.autonomyKm221(f), 0.0001);
    }

    @Test public void sentinelasELimitesDe221() {
        byte[] f = {0, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0};
        assertNull(PsaAee2004Candidate.instantL100_221(f));
        assertNull(PsaAee2004Candidate.autonomyKm221(f));
        byte[] g = {0, 0x01, 0x2D, 0x07, (byte) 0xD1, 0, 0}; // raw 301 (>30,0 L/100) e 2001 km (>2000)
        assertNull(PsaAee2004Candidate.instantL100_221(g));
        assertNull(PsaAee2004Candidate.autonomyKm221(g));
        g[2] = 0x2C; // bytes 2-3 = 0x012C = 300 -> 30,0 L/100 (limite inclusivo)
        g[4] = (byte) 0xD0; // bytes 4-5 = 0x07D0 = 2000 km (limite inclusivo)
        assertEquals(30.0, PsaAee2004Candidate.instantL100_221(g), 0.0001);
        assertEquals(2000.0, PsaAee2004Candidate.autonomyKm221(g), 0.0001);
    }

    @Test public void payloadTruncadoNuncaViraDado() {
        assertNull(PsaAee2004Candidate.tankLiters612(new byte[3]));
        assertNull(PsaAee2004Candidate.tankLiters612(new byte[7]));
        assertNull(PsaAee2004Candidate.tankPercent161(null));
        assertNull(PsaAee2004Candidate.instantL100_221(new byte[6]));
        assertNull(PsaAee2004Candidate.autonomyKm221(new byte[8]));
    }

    @Test public void decodeFrameMarcaCandidatoNaoVerificado() {
        byte[] f = {0, 0, 123, 1, 44, 0, 0};
        List<PsaCanEvidence> ev = PsaAee2004Candidate.decodeFrame(0x221, f, 1000L, true);
        assertEquals(2, ev.size());
        assertEquals("TRIP_INSTANT_FUEL_CONSUMPTION", ev.get(0).signal);
        assertEquals("AUTONOMY", ev.get(1).signal);
        for (PsaCanEvidence e : ev) {
            assertEquals(0x221, e.canId);
            assertEquals("LS.CONF", e.bus);
            assertEquals("PSA_CAN_PASSIVE_CANDIDATE", e.source);
            assertTrue(e.candidate);
            assertTrue(e.simulated);
            assertFalse(e.validatedOnVehicle);
            assertEquals(1000L, e.receivedAtMonoMs);
            assertTrue(e.provenance.contains("67f7581e7622410efdbb29c7eda3b86982b9b450"));
        }
        List<PsaCanEvidence> t = PsaAee2004Candidate.decodeFrame(0x612, new byte[]{0, 0, 0, 100, 0, 0}, 5L, false);
        assertEquals(1, t.size());
        assertEquals("HS.IS", t.get(0).bus);
        assertEquals("L", t.get(0).unit);
        assertFalse(t.get(0).simulated);
        assertFalse(t.get(0).validatedOnVehicle); // nunca promovido por replay
    }

    @Test public void decodeFrameRejeitaIdDesconhecidoEDlcErrado() {
        assertTrue(PsaAee2004Candidate.decodeFrame(0x123, new byte[7], 0L, true).isEmpty());
        assertTrue(PsaAee2004Candidate.decodeFrame(0x221, new byte[8], 0L, true).isEmpty());
        assertTrue(PsaAee2004Candidate.decodeFrame(0x612, null, 0L, true).isEmpty());
        byte[] invalido = {0, 0, 0, (byte) 0xFF, 0, 0};
        assertTrue(PsaAee2004Candidate.decodeFrame(0x612, invalido, 0L, true).isEmpty());
    }

    @Test public void quadroRaiseFdNaoEAceitoComoCanBruto() {
        // GA-06: quadro Raise (cabecalho FD + ...) tem tamanho distinto do DLC 6/7 dos IDs PSA; nao deve decodificar.
        // Fixture SINTETICA (nao e quadro real de carro).
        byte[] raise = {(byte) 0xFD, 0x08, 0x02, 0x10, 0x64, 0x01, 0x2C, 0x00, 0x5A};
        for (int id : new int[]{0x612, 0x161, 0x221}) {
            assertTrue(PsaAee2004Candidate.decodeFrame(id, raise, 0L, true).isEmpty());
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void evidenciaRecusaValorNulo() {
        new PsaCanEvidence(0x612, "HS.IS", "FUEL_LEVEL", null, "L", 0L, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void evidenciaRecusaBarramentoDesconhecido() {
        new PsaCanEvidence(0x612, "FD.RAISE", "FUEL_LEVEL", Double.valueOf(1), "L", 0L, true);
    }
}
