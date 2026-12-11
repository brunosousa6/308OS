package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.widget.EcoPanelPresenter;

/** ECO semanal (ROM09): estados, cobertura mínima, hoje fora da referência e mesma referência da tela de 7 dias. Dados sintéticos. */
public class EcoWeeklyTest {
    private static final TimeZone TZ = EcoTestData.UTC;
    private static final long NOW = EcoTestData.at(TZ, 2026, 12, 10, 12, 0);

    private static long day(int offset) { return EcoTestData.at(TZ, 2026, 12, 10 + offset, 9, 0); }

    private static DailyEconomy build(List<MyTrip> l) {
        return DailyEconomy.build(l, NOW, TZ, EcoTestData.ledger(), EcoPolicy.DEFAULT);
    }

    /** 3 dias (D-3..D-1), 10 km / 1 L cada = 10 km/L (cobertura 0,5: a referência antiga o recusaria, a nova aceita). */
    private static List<MyTrip> threeDays() {
        List<MyTrip> l = new ArrayList<>();
        for (int o = -3; o <= -1; o++) l.add(EcoTestData.est(day(o), 10, 1.0, 0.5));
        return l;
    }

    private static TripStats.Current cur(double kmPerL, double km, long engineMs) {
        return new TripStats.Current(true, km, 0, 1.0, kmPerL, 100.0 / kmPerL, null, null, null, false, 6.0, "usuario", 0, engineMs, engineMs,
                MyTrip.FuelBasis.ESTIMATED, "Estimado", 0.95, 0.95, TripStats.Confidence.MEDIUM, 1_000L, false, true, false);
    }

    @Test public void homeUsesSameReferenceAsSevenDayScreen() {
        DailyEconomy e = build(threeDays());
        assertTrue(e.weekRef.valid());
        assertEquals(3, e.weekRef.validDays);
        assertEquals(10.0, e.weekRef.kmPerL, 1e-9);
        EcoWeekly.Result r = EcoWeekly.evaluate(cur(10.0, 5, 600_000L), e.weekRef, false);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, r.state);
        assertEquals(e.weekRef.kmPerL, r.refKmPerL);
    }

    @Test public void semHistorico() {
        List<MyTrip> l = new ArrayList<>();
        l.add(EcoTestData.est(day(-1), 10, 1.0, 0.9));   // 1 dia, 10 km: abaixo de 3 dias e de 30 km
        EcoWeekly.Result r = EcoWeekly.evaluate(cur(10, 5, 600_000L), build(l).weekRef, false);
        assertEquals(EcoWeekly.State.SEM_HISTORICO, r.state);
        assertNull(r.deltaPct);
        assertTrue(r.missing, r.missing.contains("1 de 3 dias"));
        assertEquals(EcoWeekly.State.SEM_HISTORICO, EcoWeekly.evaluate(cur(10, 5, 600_000L), null, false).state);
    }

    @Test public void thirtyKmInOneDayIsEnough() {
        List<MyTrip> l = new ArrayList<>();
        l.add(EcoTestData.est(day(-2), 35, 3.5, 0.9));
        DailyEconomy.WeekRef ref = build(l).weekRef;
        assertTrue(ref.valid());
        assertEquals(1, ref.validDays);
        assertEquals(10.0, ref.kmPerL, 1e-9);
    }

    @Test public void aguardandoViagem() {
        DailyEconomy.WeekRef ref = build(threeDays()).weekRef;
        EcoWeekly.Result r = EcoWeekly.evaluate(cur(10, 0.8, 120_000L), ref, false);
        assertEquals(EcoWeekly.State.AGUARDANDO_VIAGEM, r.state);
        assertEquals("faltam 1,2 km ou 3 min", r.missing);
        assertEquals(EcoWeekly.State.AGUARDANDO_VIAGEM, EcoWeekly.evaluate(null, ref, false).state);
        // >= 2 km OU >= 5 min libera a avaliação
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(10, 2.0, 60_000L), ref, false).state);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(10, 0.5, 300_000L), ref, false).state);
    }

    @Test public void melhorNaReferenciaPior() {
        DailyEconomy.WeekRef ref = build(threeDays()).weekRef;   // 10 km/L
        EcoWeekly.Result better = EcoWeekly.evaluate(cur(10.4, 5, 600_000L), ref, false);
        assertEquals(EcoWeekly.State.MELHOR, better.state);
        assertEquals(4.0, better.deltaPct, 1e-9);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(10.25, 5, 600_000L), ref, false).state);
        assertEquals(EcoWeekly.State.NA_REFERENCIA, EcoWeekly.evaluate(cur(9.75, 5, 600_000L), ref, false).state);
        EcoWeekly.Result worse = EcoWeekly.evaluate(cur(9.0, 5, 600_000L), ref, false);
        assertEquals(EcoWeekly.State.PIOR, worse.state);
        EcoPanelPresenter.Model m = EcoPanelPresenter.ofWeekly(better, cur(10.4, 5, 600_000L), false);
        assertEquals("4% melhor que sua média semanal", m.reason);
        assertEquals("base: 7 dias completos (3 dias)", m.origin);
        assertEquals(EcoPanelPresenter.Tone.GOOD, m.tone);
        assertEquals(EcoPanelPresenter.Tone.WARN, EcoPanelPresenter.ofWeekly(worse, cur(9, 5, 600_000L), false).tone);
    }

    @Test public void dayWithoutFuelDoesNotCount() {
        List<MyTrip> l = threeDays();
        l.remove(2);   // 2 dias com combustível
        MyTrip noFuel = EcoTestData.est(day(-1), 10, 1.0, 0.5);
        noFuel.obdFuelKm = 0;
        noFuel.obdFuelL = 0;
        l.add(noFuel);   // D-1 sem combustível válido
        DailyEconomy.WeekRef ref = build(l).weekRef;
        assertEquals(2, ref.validDays);
        assertFalse(ref.valid());   // 2 dias, 20 km: abaixo de 3 dias e de 30 km
    }

    @Test public void todayIsOutsideReference() {
        List<MyTrip> l = threeDays();
        l.add(EcoTestData.est(day(0), 50, 2.0, 0.9));   // hoje: 25 km/L, não pode entrar
        DailyEconomy.WeekRef ref = build(l).weekRef;
        assertEquals(3, ref.validDays);
        assertEquals(10.0, ref.kmPerL, 1e-9);
        assertEquals(30.0, ref.km, 1e-9);
        List<MyTrip> old = threeDays();
        old.add(EcoTestData.est(day(-8), 50, 2.0, 0.9));   // D-8: fora da janela
        assertEquals(30.0, build(old).weekRef.km, 1e-9);
        // barras exibidas continuam D-6..D
        assertEquals(7, build(l).days.size());
        assertTrue(build(l).days.get(6).today);
    }

    @Test public void simulatedNeverComparedWithRealReference() {
        DailyEconomy.WeekRef ref = build(threeDays()).weekRef;
        EcoWeekly.Result r = EcoWeekly.evaluate(cur(12, 5, 600_000L), ref, true);
        assertEquals(EcoWeekly.State.SEM_HISTORICO, r.state);
        EcoPanelPresenter.Model m = EcoPanelPresenter.ofWeekly(r, null, true);
        assertTrue(m.origin.startsWith("SIMULADO"));
        assertNotNull(m.state);
        assertEquals(EcoPanelPresenter.NONE, m.number);
    }

    @Test public void hysteresisAroundBand() {
        DailyEconomy.WeekRef ref = build(threeDays()).weekRef;   // 10 km/L
        EcoWeekly.Display d = new EcoWeekly.Display();
        assertEquals(EcoWeekly.State.NA_REFERENCIA, step(d, 10.0, ref));
        assertEquals(EcoWeekly.State.NA_REFERENCIA, step(d, 10.35, ref));   // +3,5%: cru = MELHOR, mantém
        assertEquals(EcoWeekly.State.MELHOR, step(d, 10.4, ref));           // +4%: sai
        assertEquals(EcoWeekly.State.MELHOR, step(d, 10.25, ref));          // +2,5%: cru = NA, mantém MELHOR
        assertEquals(EcoWeekly.State.MELHOR, step(d, 10.21, ref));
        assertEquals(EcoWeekly.State.NA_REFERENCIA, step(d, 10.19, ref));    // +2%: volta
        assertEquals(EcoWeekly.State.PIOR, step(d, 9.6, ref));              // -4%
        assertEquals(EcoWeekly.State.PIOR, step(d, 9.75, ref));
        assertEquals(EcoWeekly.State.NA_REFERENCIA, step(d, 9.81, ref));     // -2%
        step(d, 10.4, ref);                                                 // MELHOR
        assertEquals(EcoWeekly.State.PIOR, step(d, 9.6, ref));              // salto direto
        assertEquals(EcoWeekly.State.AGUARDANDO_VIAGEM, d.update(EcoWeekly.evaluate(null, ref, false)).state);
    }

    private static EcoWeekly.State step(EcoWeekly.Display d, double kmpl, DailyEconomy.WeekRef ref) {
        return d.update(EcoWeekly.evaluate(cur(kmpl, 5, 600_000L), ref, false)).state;
    }
}
