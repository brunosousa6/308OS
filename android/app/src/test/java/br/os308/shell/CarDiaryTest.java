package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.vehicle.CarDiary;
import br.os308.shell.vehicle.FuelLog;
import br.os308.shell.vehicle.MaintenancePlan;

/** Diário do carro (C24): próximo serviço, custo por km do mês × mês anterior e aviso de vencimento. */
public class CarDiaryTest {
    private static final TimeZone TZ = TimeZone.getTimeZone("GMT-03:00");   // meses sem horário de verão

    /** Meio-dia no fuso dado: dia inteiro, determinístico em qualquer máquina. */
    private static long at(int y, int m, int d, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.clear();
        c.set(y, m - 1, d, 12, 0, 0);
        return c.getTimeInMillis();
    }

    /** Datas do plano de manutenção: o addMonths do MaintenancePlan usa o fuso padrão, então o teste usa o mesmo. */
    private static long atDef(int y, int m, int d) { return at(y, m, d, TimeZone.getDefault()); }

    private static FuelLog.Entry fuel(long atMs, double liters, double odo, Double price) {
        return new FuelLog.Entry(atMs, liters, odo, true, price, 30, null, null);
    }

    private static MaintenancePlan.Status st(String id, String label, Integer ikm, Integer imo, Double lastKm, long lastMs,
                                             Double odo, long now) {
        return MaintenancePlan.evaluate(new MaintenancePlan.Item(id, label, ikm, imo, lastKm, lastMs, false), odo, now);
    }

    // ---------------------------------------------------------------- próximo serviço

    @Test public void proximoServicoPorKmEPorData() {
        long now = atDef(2026, 12, 18);
        List<MaintenancePlan.Status> all = Arrays.asList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59600.0, now),   // faltam 400 km
                st("tires", "Pneus", 20000, null, 40500.0, 0, 59600.0, now),                // faltam 900 km
                st("service", "Revisão geral", null, 12, null, atDef(2026, 1, 18), null, now),  // faltam 31 dias
                st("spark", "Velas", null, 12, null, atDef(2025, 12, 20), null, now));         // faltam 2 dias
        CarDiary.Next n = CarDiary.nextService(all);
        assertEquals("oil", n.byKm.item.id);
        assertEquals("spark", n.byDate.item.id);
        assertTrue(n.text(), n.text().contains("Por km: Óleo e filtro de óleo — faltam 400 km"));
        assertTrue(n.text(), n.text().contains("Por data: Velas — faltam 2 dias"));
    }

    @Test public void vencidoPorKmApareceComoVencido() {
        long now = atDef(2026, 12, 18);
        CarDiary.Next n = CarDiary.nextService(Arrays.asList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 60300.0, now),   // VENCIDO há 300 km
                st("tires", "Pneus", 20000, null, 40500.0, 0, 60300.0, now)));               // faltam 200 km
        assertEquals("oil", n.byKm.item.id);   // vencido é o mais próximo
        assertTrue(n.text(), n.text().contains("VENCIDO há 300 km"));
    }

    @Test public void semHodometroNaoPrometeData() {
        long now = atDef(2026, 12, 18);
        CarDiary.Next n = CarDiary.nextService(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, null, now)));
        assertNull("sem hodômetro real não há nada por km", n.byKm);
        assertNull(n.byDate);
        String t = n.text();
        assertTrue(t, t.contains("hodômetro"));
        assertFalse("km restante nunca vira promessa de dia", t.contains("dias"));
    }

    @Test public void listaVaziaEhSemDadosHonestos() {
        CarDiary.Next n = CarDiary.nextService(new ArrayList<MaintenancePlan.Status>());
        assertNull(n.byKm);
        assertNull(n.byDate);
        assertTrue(n.text(), n.text().contains("Por km:"));
        assertTrue(n.text(), n.text().contains("Por data:"));
    }

    // ---------------------------------------------------------------- custo por km do mês

    @Test public void cadernoDoMesContraOMesAnterior() {
        long now = at(2026, 12, 18, TZ);
        List<FuelLog.Entry> es = Arrays.asList(
                fuel(at(2026, 11, 5, TZ), 40, 10000, 6.00),
                fuel(at(2026, 11, 20, TZ), 40, 10500, 6.10),
                fuel(at(2026, 12, 10, TZ), 40, 11100, 6.20),
                fuel(at(2026, 12, 16, TZ), 20, 11300, null));
        CarDiary.Month m = CarDiary.month(es, now, TZ, 11500.0);
        assertEquals("dez", m.nowLabel);
        assertEquals("nov", m.prevLabel);
        // mês corrente: 2 lançamentos, 60 L, R$ 248,00 (um sem preço), janela 10500 -> 11500 (hodômetro atual)
        assertEquals(2, m.now.entries);
        assertEquals(60.0, m.now.liters, 1e-9);
        assertEquals(248.0, m.now.cost, 1e-9);
        assertEquals(1, m.now.unpriced);
        assertEquals(1000.0, m.now.km, 1e-9);
        assertTrue(m.now.kmToNow);
        assertFalse(m.now.kmPartial);
        assertEquals(0.248, m.now.costPerKm, 1e-9);
        // mês anterior: janela parcial (nada antes de nov): 10000 -> 10500
        assertEquals(484.0, m.prev.cost, 1e-9);
        assertEquals(500.0, m.prev.km, 1e-9);
        assertTrue(m.prev.kmPartial);
        assertFalse(m.prev.kmToNow);
        assertEquals(0.968, m.prev.costPerKm, 1e-9);
        // comparação: 0,248 contra 0,968 = 74% menor
        assertTrue(m.compareText(), m.compareText().contains("74% menor"));
        assertTrue(m.text(), m.text().contains("R$ 248,00"));
        assertTrue(m.text(), m.text().contains("1.000 km até agora"));
        assertTrue(m.text(), m.text().contains("1 sem preço não conta"));
        assertTrue(m.text(), m.text().contains("nov: R$ 0,97/km"));
    }

    @Test public void hodometroAtualVelhoNaoEsticaAJanela() {
        long now = at(2026, 12, 18, TZ);
        List<FuelLog.Entry> es = Arrays.asList(
                fuel(at(2026, 11, 20, TZ), 40, 10500, 6.10),
                fuel(at(2026, 12, 16, TZ), 40, 11300, 6.20));
        CarDiary.Month m = CarDiary.month(es, now, TZ, 11200.0);   // leitura velha: menor que o último lançamento
        assertFalse(m.now.kmToNow);
        assertEquals(800.0, m.now.km, 1e-9);
        assertEquals(248.0 / 800, m.now.costPerKm, 1e-9);
        // sem hodômetro atual nenhum: a janela vai até o último abastecimento do mês
        CarDiary.Month s = CarDiary.month(es, now, TZ, null);
        assertFalse(s.now.kmToNow);
        assertEquals(800.0, s.now.km, 1e-9);
        assertTrue(s.text(), s.text().contains("800 km até o último abastecimento do mês"));
    }

    @Test public void mesVazioOuSemPrecoEhHonesto() {
        long now = at(2026, 12, 18, TZ);
        CarDiary.Month m = CarDiary.month(Collections.<FuelLog.Entry>emptyList(), now, TZ, 1200.0);
        assertEquals(0, m.now.entries);
        assertNull(m.now.cost);
        assertNull(m.now.km);
        assertNull(m.now.costPerKm);
        assertTrue(m.text(), m.text().contains("nenhum lançamento"));
        assertTrue(m.text(), m.text().contains("sem janela de hodômetro"));
        assertTrue(m.compareText(), m.compareText().contains("sem comparação"));
        // lançamentos sem preço: custo não existe (nunca 0 no lugar de "sem dado")
        CarDiary.Month u = CarDiary.month(Arrays.asList(
                fuel(at(2026, 11, 20, TZ), 40, 10500, null),
                fuel(at(2026, 12, 16, TZ), 20, 11300, null)), now, TZ, null);
        assertEquals(1, u.now.entries);
        assertEquals(1, u.now.unpriced);
        assertNull(u.now.cost);
        assertNull(u.now.costPerKm);
        assertTrue(u.text(), u.text().contains("sem preço lançado"));
    }

    // ---------------------------------------------------------------- aviso (Home)

    @Test public void avisoNaJanelaPorKmEForaDelas() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59500.0, now)), true);   // faltam 500 km
        assertTrue(w.visible());
        assertEquals("Óleo: faltam 500 km", w.chipText);
        assertTrue(w.reason, w.reason.startsWith("Óleo e filtro de óleo"));
        // 501 km: fora da janela, nada pisca
        CarDiary.Warning out = CarDiary.warning(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59499.0, now)), true);
        assertFalse(out.visible());
    }

    @Test public void avisoNaJanelaPorData() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Collections.singletonList(
                st("service", "Revisão geral", null, 12, null, atDef(2026, 1, 2), null, now)), true);   // faltam 15 dias
        assertTrue(w.visible());
        assertEquals("Revisão: faltam 15 dias", w.chipText);
        CarDiary.Warning out = CarDiary.warning(Collections.singletonList(
                st("service", "Revisão geral", null, 12, null, atDef(2026, 1, 3), null, now)), true);   // faltam 16 dias
        assertFalse(out.visible());
    }

    @Test public void vencidoPorKmEDiasJuntos() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, 12, 50000.0, atDef(2025, 12, 1), 60300.0, now)), true);
        assertEquals("Óleo: VENCIDO há 300 km e 17 dias", w.chipText);
    }

    @Test public void avisoComKmEDiasDentroDaJanela() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, 12, 50000.0, atDef(2025, 12, 23), 59600.0, now)), true);
        assertEquals("Óleo: faltam 400 km · 5 dias", w.chipText);
    }

    @Test public void andandoNaoAvisa() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Collections.singletonList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59500.0, now)), false);
        assertFalse(w.visible());   // carro andando: silêncio, nem vencido pisca
    }

    @Test public void oMaisUrgenteVence() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Arrays.asList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59600.0, now),      // faltam 400 km
                st("tires", "Pneus", 20000, null, 40000.0, 0, 60300.0, now)), true);             // VENCIDO há 300 km
        assertEquals("Pneus: VENCIDO há 300 km", w.chipText);
    }

    @Test public void diasPodemSerMaisUrgentesQueKm() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Arrays.asList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 59600.0, now),      // faltam 400 km
                st("service", "Revisão geral", null, 12, null, atDef(2025, 12, 20), null, now)), true);   // faltam 2 dias
        assertEquals("Revisão: faltam 2 dias", w.chipText);
    }

    @Test public void longeDoVencimentoNadaAvisa() {
        long now = atDef(2026, 12, 18);
        CarDiary.Warning w = CarDiary.warning(Arrays.asList(
                st("oil", "Óleo e filtro de óleo", 10000, null, 50000.0, 0, 55000.0, now),     // faltam 5.000 km
                st("service", "Revisão geral", null, 12, null, atDef(2026, 1, 18), null, now)), true);     // faltam 31 dias
        assertFalse(w.visible());
    }
}
