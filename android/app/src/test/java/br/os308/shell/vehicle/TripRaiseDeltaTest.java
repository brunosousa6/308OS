package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** Diferença dos acumulados do Raise (Trip A/B): janela válida, reset, arredondamento e consistência com a distância própria. */
public class TripRaiseDeltaTest {
    @Test
    public void diferencaDeAcumuladosDaLitrosEKm() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);
        d.observe(160, 8.0, 60, 4.5, 60, 0);
        TripRaiseDelta.Result r = d.result();
        assertTrue(r.any());
        assertEquals(60.0, r.km, 1e-9);
        assertEquals(4.8, r.liters, 1e-9);        // 160 x 0,08 - 100 x 0,08
        assertEquals("o OBD estimou 4,5 L na mesma janela", 4.5, r.obdLiters, 1e-9);
    }

    @Test
    public void consumoMedioAcumuladoQueMudaEntraNaDiferenca() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);          // 8,0 L
        d.observe(120, 8.5, 20, 1.7, 20, 0);      // 10,2 L -> 2,2 L em 20 km
        assertEquals(2.2, d.result().liters, 1e-9);
    }

    @Test
    public void quedaDoAcumuladoEResetEFechaAJanela() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);
        d.observe(120, 8.0, 20, 1.6, 20, 0);
        d.observe(5, 7.0, 40, 3.2, 40, 0);        // zerou no painel: 20 km próprios sem quadro
        d.observe(25, 7.0, 60, 4.8, 60, 0);
        assertEquals(1, d.resets());
        TripRaiseDelta.Result r = d.result();
        assertEquals(40.0, r.km, 1e-9);           // 20 + 20, o salto não entra
        assertEquals(1.6 + 1.4, r.liters, 1e-9);
        assertEquals(3.2, r.obdLiters, 1e-9);
    }

    @Test
    public void janelaCurtaOuComErroGrandeNaoServe() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);
        d.observe(103, 8.0, 3, 0.2, 3, 0);
        assertFalse("3 km < 5 km: arredondamento domina", d.result().any());
        TripRaiseDelta e = new TripRaiseDelta();
        e.observe(900, 8.0, 0, 0, 0, 0);
        e.observe(906, 8.0, 6, 0.5, 6, 0);
        assertFalse("erro ~1 L contra 0,5 L medidos", e.result().any());
        assertTrue(TripRaiseDelta.errorL(900, 906, 8.0) > 0.9);
    }

    @Test
    public void distanciaIncompativelComAMedidaPeloShellInvalidaAJanela() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);
        d.observe(160, 8.0, 20, 1.5, 20, 0);      // o painel andou 60 km, o Shell mediu 20 km e nenhuma lacuna explica
        assertFalse(d.result().any());
        assertEquals("o salto fecha a janela e abre outra", 1, d.resets());
    }

    @Test
    public void lacunaDeDadoPermiteDiferencaMaiorQueAMedida() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(100, 8.0, 0, 0, 0, 0);
        d.observe(160, 8.0, 40, 3.0, 40, 30 * 60_000L);   // 30 min sem velocidade: até 65 km possíveis
        assertTrue(d.result().any());
    }

    @Test
    public void consumoAusenteComKmAcumuladoEIgnorado() {
        TripRaiseDelta d = new TripRaiseDelta();
        d.observe(0, null, 0, 0, 0, 0);           // logo após o reset: km 0 sem consumo vale 0 L
        d.observe(50, null, 50, 4, 50, 0);        // consumo ausente com km acumulado: observação ignorada
        d.observe(60, 8.0, 60, 4.8, 60, 0);
        TripRaiseDelta.Result r = d.result();
        assertTrue(r.any());
        assertEquals(60.0, r.km, 1e-9);
        assertEquals(4.8, r.liters, 1e-9);
    }
}
