package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Registro de abastecimentos, calibração da VE entre tanques cheios e custo por km. */
public class FuelLogTest {
    private static final long DAY = 86_400_000L;

    private static FuelLog.Entry e(int day, double liters, double odo, boolean full, Double price, Double mf, Double mk) {
        return new FuelLog.Entry(1_000_000_000L + day * DAY, liters, odo, full, price, 30, mf, mk);
    }

    private static FuelLog log(MapStore s, FuelLog.Entry... es) {
        FuelLog l = new FuelLog(s);
        for (FuelLog.Entry x : es) assertEquals(FuelLog.AddResult.OK, l.add(x, false));
        return l;
    }

    @Test public void simuladoNuncaEntraNoRegistro() {
        MapStore s = new MapStore();
        FuelLog l = new FuelLog(s);
        assertEquals(FuelLog.AddResult.SIMULATED, l.add(e(0, 40, 1000, true, null, 0.0, 0.0), true));
        assertEquals(0, l.size());
        assertFalse(s.m.containsKey(FuelLog.KEY));                // nem chegou a gravar
        // pelo ponto de entrada do app
        BoardFeed.get();                                           // singleton sem Prefs: recordFueling recusa
        assertEquals(FuelLog.AddResult.INVALID, BoardFeed.get().recordFueling(40, 1000, true, null, 30, 1_000_000_000L, true));
    }

    @Test public void validacaoEOrdem() {
        FuelLog l = new FuelLog(new MapStore());
        assertEquals(FuelLog.AddResult.INVALID, l.add(e(0, 0, 1000, true, null, null, null), false));       // 0 L
        assertEquals(FuelLog.AddResult.INVALID, l.add(e(0, 500, 1000, true, null, null, null), false));     // acima do tanque
        assertEquals(FuelLog.AddResult.INVALID, l.add(e(0, 40, -5, true, null, null, null), false));
        assertEquals(FuelLog.AddResult.INVALID, l.add(e(0, 40, 1000, true, 99.0, null, null), false));      // preço absurdo
        assertEquals(FuelLog.AddResult.INVALID, l.add(e(0, 40, 1000, true, null, 5.0, null), false));       // contadores pela metade
        assertEquals(FuelLog.AddResult.OK, l.add(e(0, 40, 1000, true, null, null, null), false));
        assertEquals(FuelLog.AddResult.ODOMETER_NOT_INCREASING, l.add(e(1, 30, 1000, true, null, null, null), false));
        assertEquals(FuelLog.AddResult.DATE_BEFORE_LAST, l.add(e(-1, 30, 1100, true, null, null, null), false));
        assertEquals(1, l.size());
        assertTrue(l.removeLast());
        assertFalse(l.removeLast());
    }

    @Test public void persisteEIgnoraLinhasCorrompidas() {
        MapStore s = new MapStore();
        log(s, e(0, 40, 1000, true, 6.0, 0.0, 0.0), e(5, 30.5, 1400, false, null, 20.25, 300.5));
        FuelLog again = new FuelLog(s);
        assertEquals(2, again.size());
        assertEquals(30.5, again.entries().get(1).liters, 0);
        assertNull(again.entries().get(1).pricePerL);             // ausente nunca vira 0
        assertEquals(6.0, again.entries().get(0).pricePerL, 0);
        s.putString(FuelLog.KEY, "lixo\n1,1,2\n1,abc,40,1000,1,-,30,-,-\n" + s.getString(FuelLog.KEY, ""));
        assertEquals(2, new FuelLog(s).size());
    }

    @Test public void calibracaoEntreDoisTanquesCheios() {
        // real: 40 L em 500 km (8,0 L/100 km, com um parcial de 10 L no meio); estimado: 35 L em 480 km (7,2917 L/100 km)
        FuelLog l = log(new MapStore(),
                e(0, 38, 1000, true, 6.0, 0.0, 0.0),
                e(3, 10, 1200, false, 6.0, 14.0, 190.0),
                e(6, 30, 1500, true, 6.2, 35.0, 480.0));
        List<FuelLog.Interval> iv = l.intervals();
        assertEquals(1, iv.size());
        assertTrue(iv.get(0).reason, iv.get(0).valid);
        assertEquals(500.0, iv.get(0).km, 0);
        assertEquals(40.0, iv.get(0).liters, 0);
        assertEquals(12.5, iv.get(0).realKmPerL, 1e-9);
        double est = 100.0 * 35 / 480;
        assertEquals(8.0 / est, iv.get(0).rawFactor, 1e-9);
        FuelLog.Calibration c = l.calibration();
        assertEquals(1, c.validIntervals);
        assertEquals(8.0 / est, c.factor, 1e-9);                  // ~1,097: dentro da faixa, sem limitar
        assertFalse(c.clamped);
        assertEquals(12.5, c.realKmPerL, 1e-9);
        // custo: litros do trecho x preços (10 x 6,0 + 30 x 6,2 = 246) / 500 km
        assertEquals(246.0 / 500, c.costPerKm, 1e-9);
    }

    @Test public void fatorLimitadoAFaixaDoPerfil() {
        FuelLog l = log(new MapStore(), e(0, 38, 1000, true, null, 0.0, 0.0), e(6, 60, 1500, true, null, 35.0, 480.0));
        FuelLog.Calibration c = l.calibration();                  // real 12 L/100 / est 7,29 = 1,646 (coerente, mas acima de 1,25)
        assertEquals(1.646, c.rawFactor, 0.001);
        assertEquals(1.25, c.factor, 0);
        assertTrue(c.clamped);
    }

    @Test public void trechosInvalidosNaoCalibram() {
        // curto (50 km)
        FuelLog.Calibration c = log(new MapStore(), e(0, 30, 1000, true, null, 0.0, 0.0), e(1, 5, 1050, true, null, 3.0, 49.0)).calibration();
        assertEquals(0, c.validIntervals);
        assertNull(c.factor);
        assertNull(c.realKmPerL);                                 // trecho curto também não entra na média real
        // sem estimativa no trecho
        FuelLog l2 = log(new MapStore(), e(0, 30, 1000, true, null, null, null), e(5, 40, 1500, true, 6.0, null, null));
        assertEquals("sem estimativa no trecho", l2.intervals().get(0).reason);
        assertNull(l2.calibration().factor);
        assertEquals(12.5, l2.calibration().realKmPerL, 1e-9);    // o consumo real e o custo ainda existem sem estimativa
        assertEquals(240.0 / 500, l2.calibration().costPerKm, 1e-9);
        // estimativa cobriu só 20 % do trecho
        FuelLog l3 = log(new MapStore(), e(0, 30, 1000, true, null, 0.0, 0.0), e(5, 40, 1500, true, null, 7.0, 100.0));
        assertTrue(l3.intervals().get(0).reason, l3.intervals().get(0).reason.contains("20 %"));
        // contadores que diminuíram (reinício do medidor)
        FuelLog l4 = log(new MapStore(), e(0, 30, 1000, true, null, 50.0, 700.0), e(5, 40, 1500, true, null, 1.0, 10.0));
        assertNull(l4.calibration().factor);
        // consumo real absurdo (abastecimento esquecido: 5 L em 500 km)
        FuelLog l5 = log(new MapStore(), e(0, 30, 1000, true, null, 0.0, 0.0), e(5, 5, 1500, true, null, 35.0, 480.0));
        assertNull(l5.calibration().factor);
        // estimativa incoerente (fator bruto > 2)
        FuelLog l6 = log(new MapStore(), e(0, 30, 1000, true, null, 0.0, 0.0), e(5, 60, 1300, true, null, 5.0, 290.0));
        assertNull(l6.calibration().factor);
    }

    @Test public void soAplicaComPeloMenosUmIntervaloValidoEUsaOsMaisRecentes() {
        List<FuelLog.Entry> es = new ArrayList<>();
        double odo = 1000, mf = 0, mk = 0;
        es.add(e(0, 30, odo, true, null, mf, mk));
        for (int i = 1; i <= 7; i++) {
            odo += 400;
            mk += 400;
            mf += 30;                                             // estimado 7,5 L/100
            es.add(e(i * 5, i <= 2 ? 36 : 33, odo, true, null, mf, mk));   // real 9,0 nos 2 primeiros, 8,25 depois
        }
        FuelLog l = log(new MapStore(), es.toArray(new FuelLog.Entry[0]));
        assertEquals(7, l.intervals().size());
        FuelLog.Calibration c = l.calibration();
        assertEquals(7, c.totalIntervals);
        assertEquals(7, c.validIntervals);
        assertEquals(8.25 / 7.5, c.factor, 1e-9);                 // janela = 5 últimos (os de 8,25)
        assertEquals(0, new FuelLog(new MapStore()).calibration().validIntervals);
    }

    @Test public void primeiroParcialSemBaseNaoGeraTrecho() {
        FuelLog l = log(new MapStore(), e(0, 20, 1000, false, null, 0.0, 0.0), e(5, 30, 1400, true, null, 10.0, 300.0));
        assertTrue(l.intervals().isEmpty());                       // o tanque cheio inicial é só o ponto de partida
    }

    /** Campo 13/12 e 19/12: 20 L parciais marcados como tanque cheio davam 2,6 km/L. */
    @Test public void corrigirTanqueCheioErradoTiraOTrechoImpossivel() {
        MapStore s = new MapStore();
        FuelLog l = log(s, e(0, 20, 127607, true, 6.69, 21.838, 123.05), e(6, 47.28, 127732, true, 4.7899, 36.853, 224.63));
        assertEquals(2.64, l.suspicious().realKmPerL, 0.01);
        assertNull("trecho incoerente nunca calibra", l.calibration().factor);
        long first = l.entries().get(0).atMs, last = l.last().atMs;
        assertEquals(1, l.fixable().size());
        assertFalse("o último não muda por aqui: o nível do tanque parte dele", l.setFull(last, false));
        assertTrue(l.setFull(first, false));
        assertNull(l.suspicious());
        assertNull(l.calibration().realKmPerL);
        FuelLog again = new FuelLog(s);   // persistiu, e só a marca mudou
        assertFalse(again.entries().get(0).full);
        assertEquals(20, again.entries().get(0).liters, 0);
        assertEquals(6.69, again.entries().get(0).pricePerL, 0);
        assertTrue("dá para voltar atrás", l.setFull(first, true));
        assertNotNull(l.suspicious());
    }
}
