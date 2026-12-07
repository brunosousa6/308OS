package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * REVISÃO 2026-12-07 (item 2): velocidade CAN fora do limite de 3 s sem OBD fresco. Retida não-zero (idade <= 30 s) integra
 * distância SEPARADA ({@code retainedKm}); zero retido com ACC ligada conta como parado-retido (não lacuna); a cobertura de
 * COMBUSTÍVEL não muda; sem ACC, ausência de velocidade não é "parado" (não zera noAccMoveMs).
 */
public class TripRetainedSpeedTest {
    static final long WALL0 = 1_700_000_000_000L;

    static final class Rig {
        final MemoryTripRepository repo = new MemoryTripRepository();
        final MyTripRecorder rec = new MyTripRecorder(repo);
        final TripEstimator est = new TripEstimator();
        long mono = 5_000, wall = WALL0;

        /** 1 tick/s; {@code retained} = velocidade CAN retida do tick (só vale com speed null). */
        void run(int seconds, Double speed, Double retained, Boolean acc) {
            for (int i = 0; i < seconds; i++) {
                mono += 1000;
                wall += 1000;
                est.feed(mono, speed, 18.0, false, false, false);
                rec.setRetainedKmh(retained);
                rec.feed(wall, mono, speed, false, acc, est.distKm(), est.fuelL(), est.baseKm(), est.fuelKnownMs(), est.fuelZeroMs(),
                        null, TripHistory.SRC_CAN);
            }
        }
    }

    @Test
    public void retidaNaoZeroIntegraDistanciaSeparadaENaoViraMedidaCompleta() {
        Rig r = new Rig();
        r.run(61, 60.0, null, true);
        MyTrip a = r.rec.current();
        assertEquals(0, a.retainedMs);
        assertTrue("só medido: completa medida", a.measuredOnly());
        double measured = a.distKm;
        long fuelGap0 = a.fuelGapMs;
        r.run(20, null, 60.0, true);                       // 20 s com a velocidade CAN vencida, retida a 60 km/h
        MyTrip b = r.rec.current();
        assertEquals("distância medida não muda", measured, b.distKm, 1e-9);
        assertEquals(20.0 * 60 / 3600.0, b.retainedKm, 0.002);
        assertEquals(20_000, b.retainedMs);
        assertEquals("retido não é lacuna de tempo", a.gapMs, b.gapMs);
        assertEquals(a.movingMs + 20_000, b.movingMs);
        assertFalse("não vira completa medida", b.measuredOnly());
        assertEquals(measured + b.retainedKm, b.totalKm(), 1e-9);
        // cobertura de COMBUSTÍVEL inalterada: os 20 s continuam sem combustível conhecido
        assertEquals(fuelGap0 + 20_000, b.fuelGapMs, 1_500);
        assertEquals(a.fuelKnownMs, b.fuelKnownMs);
    }

    @Test
    public void zeroRetidoComAccLigadaEPararoRetido_semAccOuIntervaloGrandeEhLacuna() {
        Rig r = new Rig();
        r.run(61, 60.0, null, true);
        MyTrip a = r.rec.current();
        r.run(30, null, 0.0, true);
        MyTrip b = r.rec.current();
        assertEquals(a.stoppedMs + 30_000, b.stoppedMs);
        assertEquals(30_000, b.retainedStoppedMs);
        assertEquals(a.gapMs, b.gapMs);
        assertEquals("zero retido não soma km", 0.0, b.retainedKm, 1e-9);
        assertFalse(b.measuredOnly());
        // ACC desconhecida: zero retido NÃO prova parado -> lacuna como hoje
        r.run(10, null, 0.0, null);
        MyTrip c = r.rec.current();
        assertEquals(b.stoppedMs, c.stoppedMs);
        assertEquals(b.gapMs + 10_000, c.gapMs);
        // sem retida nenhuma: lacuna
        r.run(5, null, null, true);
        assertEquals(c.gapMs + 5_000, r.rec.current().gapMs);
    }

    @Test
    public void retidaSoValeEmPassoCurto() {
        Rig r = new Rig();
        r.run(61, 60.0, null, true);
        MyTrip a = r.rec.current();
        r.mono += 8_000;                                    // salto > MAX_STEP_MS: não integra a retida
        r.wall += 8_000;
        r.rec.setRetainedKmh(60.0);
        r.rec.feed(r.wall, r.mono, null, false, true, r.est.distKm(), r.est.fuelL(), r.est.baseKm(), r.est.fuelKnownMs(),
                r.est.fuelZeroMs(), null, TripHistory.SRC_CAN);
        MyTrip b = r.rec.current();
        assertEquals(0.0, b.retainedKm, 1e-9);
        assertEquals(a.gapMs + 8_000, b.gapMs);
    }

    @Test
    public void semAccComVelocidadeQuePisca_aViagemAbre() {
        Rig r = new Rig();
        // ACC=false; velocidade 50 km/h viva alternando com ticks sem velocidade (vencida): ausência não é "parado"
        for (int k = 0; k < 60 && !r.rec.active(); k++) {
            r.run(1, 50.0, null, false);
            if (!r.rec.active()) r.run(1, null, null, false);
        }
        assertTrue("viagem sem ACC abre com movimento intermitente", r.rec.active());
    }

    @Test
    public void semAccVelocidadeZeroVivaOuRetidaReinicia_silencioLongoNaoCarregaMovimentoAntigo() {
        Rig r = new Rig();
        r.run(20, 50.0, null, false);                       // 20 s de evidência de movimento
        r.run(1, 0.0, null, false);                         // evidência de PARADO (zero vivo): reinicia
        r.run(20, 50.0, null, false);
        assertFalse(r.rec.active());
        // silêncio longo (40 s sem velocidade) expira a evidência anterior: 25 s + 10 s NÃO completam a janela de 30 s
        Rig d = new Rig();
        d.run(25, 50.0, null, false);
        d.run(40, null, null, false);
        d.run(10, 50.0, null, false);
        assertFalse("o movimento antigo não completa a janela de 30 s", d.rec.active());
        // zero retido também é evidência de parado
        Rig q = new Rig();
        q.run(20, 50.0, null, false);
        q.run(1, null, 0.0, false);
        q.run(20, 50.0, null, false);
        assertFalse(q.rec.active());
    }

    @Test
    public void colunasAditivasPersistemEDefaultsLegadosSaoZero() {
        MyTrip t = new MyTrip();
        t.id = "x";
        t.retainedMs = 7_000;
        t.retainedKm = 0.25;
        t.retainedStoppedMs = 3_000;
        Map<String, Object> row = TripDbSchema.toRow(t);
        MyTrip u = TripDbSchema.fromRow(row);
        assertEquals(7_000, u.retainedMs);
        assertEquals(0.25, u.retainedKm, 1e-9);
        assertEquals(3_000, u.retainedStoppedMs);
        assertEquals(7_000, u.copy().retainedMs);
        Map<String, Object> v1 = new HashMap<>(row);
        v1.remove("retained_ms");
        v1.remove("retained_km");
        v1.remove("retained_stopped_ms");
        MyTrip l = TripDbSchema.fromRow(v1);
        assertEquals(0, l.retainedMs);
        assertEquals(0.0, l.retainedKm, 0);
        assertTrue(l.measuredOnly());
    }

    @Test
    public void migracaoAcrescentaAsTresColunasNovas() {
        java.util.List<String> have = java.util.Arrays.asList(TripDbSchema.TRIP_COLS_V1);
        String[] alters = TripDbSchema.addMissingColumns(have);
        boolean ms = false, km = false, st = false;
        for (String a : alters) {
            ms |= a.contains("retained_ms");
            km |= a.contains("retained_km");
            st |= a.contains("retained_stopped_ms");
            if (a.contains("retained")) assertTrue(a, a.contains("DEFAULT 0"));
        }
        assertTrue(ms && km && st);
    }

    @Test
    public void leituraCaiParaV1QuandoAsColunasAditivasNaoExistem() {
        // migração falhou / banco só-leitura: o SELECT usa só as colunas que existem (piso = v1), nunca "vazio"
        String[] only1 = TripDbSchema.readableCols(java.util.Arrays.asList(TripDbSchema.TRIP_COLS_V1));
        assertArrayEquals(TripDbSchema.TRIP_COLS_V1, only1);
        assertArrayEquals(TripDbSchema.TRIP_COLS, TripDbSchema.readableCols(java.util.Arrays.asList(TripDbSchema.TRIP_COLS)));
        assertArrayEquals(TripDbSchema.TRIP_COLS_V1, TripDbSchema.readableCols(null));
        assertArrayEquals(TripDbSchema.TRIP_COLS_V1, TripDbSchema.readableCols(java.util.Collections.<String>emptyList()));
        // parcial: v1 + as extras presentes (ordem do esquema)
        List<String> part = new java.util.ArrayList<>(java.util.Arrays.asList(TripDbSchema.TRIP_COLS_V1));
        part.add("calc_ver");
        String[] r = TripDbSchema.readableCols(part);
        assertEquals(TripDbSchema.TRIP_COLS_V1.length + 1, r.length);
        assertEquals("calc_ver", r[r.length - 1]);
        // linha lida só com v1 = legado, nunca "completa"
        Map<String, Object> m = new HashMap<>();
        m.put("id", "a");
        MyTrip t = TripDbSchema.fromRow(m);
        assertTrue(t.legacyFuel());
        assertEquals(-1, t.fuelGapMs);
    }
}
