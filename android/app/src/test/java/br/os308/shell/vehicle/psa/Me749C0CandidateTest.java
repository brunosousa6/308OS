package br.os308.shell.vehicle.psa;

import static org.junit.Assert.*;

import org.junit.Test;

/** Testes DOCUMENTAIS com payload SINTETICO (nao e ECU real): verificam posicoes/escalas do PSA-RE LID C0. */
public class Me749C0CandidateTest {
    @Test public void interpretaPosicoesDaEspecificacao() {
        byte[] payload = new byte[32];
        payload[19] = (byte) 128; // 20.7-20.0
        payload[4] = 10;          // 5.7-5.0
        payload[5] = 1;           // 6.7-6.0
        payload[26] = 72;         // 27.7-27.0
        Me749C0Candidate.Values v = Me749C0Candidate.decode(payload, true);
        assertNotNull(v);
        assertEquals(49.92, v.alcoholPct, 0.00001);
        assertEquals(8.5333335, v.injectionMs, 0.00001);
        assertEquals(Boolean.TRUE, v.decelCutoff);
        assertEquals(40.0, v.estimatedFuelTempC, 0.00001);
    }

    @Test public void marcaCandidatoNaoVerificado() {
        Me749C0Candidate.Values v = Me749C0Candidate.decode(new byte[32], true);
        assertTrue(v.candidate);
        assertFalse(v.validatedOnVehicle);
        assertTrue(v.simulated);
        assertEquals("ECU_PROPRIETARY_C0_CANDIDATE", v.source);
        assertTrue(v.provenance.contains("67f7581e7622410efdbb29c7eda3b86982b9b450"));
        assertFalse(Me749C0Candidate.decode(new byte[32], false).simulated);
    }

    @Test public void tamanhoInvalidoOuCutoffDesconhecido() {
        assertNull(Me749C0Candidate.decode(new byte[31], true));
        assertNull(Me749C0Candidate.decode(new byte[33], true));
        assertNull(Me749C0Candidate.decode(null, true));
        byte[] p = new byte[32];
        p[5] = 2;
        assertNull(Me749C0Candidate.decode(p, true).decelCutoff);
        p[5] = 0;
        assertEquals(Boolean.FALSE, Me749C0Candidate.decode(p, true).decelCutoff);
    }

    @Test public void extremosSemSentinelaInventada() {
        byte[] p = new byte[32];
        p[19] = (byte) 0xFF;  // JSON: max 99,45; nenhuma sentinela documentada -> valor numerico, nao null
        p[26] = 0;
        Me749C0Candidate.Values v = Me749C0Candidate.decode(p, true);
        assertEquals(99.45, v.alcoholPct, 0.00001);
        assertEquals(-32.0, v.estimatedFuelTempC, 0.00001);
    }

    @Test public void outrosBytesNaoAfetamCamposLidos() {
        byte[] p = new byte[32];
        for (int i = 0; i < 32; i++) p[i] = (byte) 0xAA;
        p[19] = 100; p[4] = 0; p[5] = 0; p[26] = 32;
        Me749C0Candidate.Values v = Me749C0Candidate.decode(p, true);
        assertEquals(39.0, v.alcoholPct, 0.00001);
        assertEquals(0.0, v.injectionMs, 0.00001);
        assertEquals(Boolean.FALSE, v.decelCutoff);
        assertEquals(0.0, v.estimatedFuelTempC, 0.00001);
    }
}
