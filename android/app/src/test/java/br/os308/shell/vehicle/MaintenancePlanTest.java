package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.List;

import org.junit.Test;

/** Manutenção: cálculo por km/data, hodômetro ausente (nunca 0), valores inválidos e persistência. */
public class MaintenancePlanTest {
    private static final long DAY = 86_400_000L, NOW = 1_800_000_000_000L;

    private static MaintenancePlan.Item item(Integer ikm, Integer imo, Double lastKm, long lastMs) {
        return new MaintenancePlan.Item("oil", "Óleo", ikm, imo, lastKm, lastMs, false);
    }

    @Test public void emDiaEmBreveEVencidoPorKm() {
        assertEquals(MaintenancePlan.Level.OK, MaintenancePlan.evaluate(item(10000, null, 50000.0, 0), 52000.0, NOW).level);
        MaintenancePlan.Status soon = MaintenancePlan.evaluate(item(10000, null, 50000.0, 0), 59500.0, NOW);
        assertEquals(MaintenancePlan.Level.SOON, soon.level);
        assertEquals(500.0, soon.remainingKm, 0.001);
        MaintenancePlan.Status due = MaintenancePlan.evaluate(item(10000, null, 50000.0, 0), 60300.0, NOW);
        assertEquals(MaintenancePlan.Level.DUE, due.level);
        assertTrue(due.text().startsWith("VENCIDO há 300"));
    }

    @Test public void porDataEmMeses() {
        long last = NOW - 100 * DAY;
        MaintenancePlan.Status s = MaintenancePlan.evaluate(item(null, 12, null, last), null, NOW);
        assertEquals(MaintenancePlan.Level.OK, s.level);
        assertNotNull(s.remainingDays);
        assertNull("sem intervalo em km a parte em km não existe", s.remainingKm);
        assertEquals(MaintenancePlan.Level.DUE, MaintenancePlan.evaluate(item(null, 3, null, NOW - 200 * DAY), null, NOW).level);
        assertEquals(MaintenancePlan.Level.SOON, MaintenancePlan.evaluate(item(null, 3, null, NOW - 80 * DAY), null, NOW).level);
    }

    @Test public void semHodometroAParteEmKmEIndisponivelNaoZero() {
        MaintenancePlan.Status s = MaintenancePlan.evaluate(item(10000, null, 50000.0, 0), null, NOW);
        assertEquals(MaintenancePlan.Level.UNKNOWN, s.level);
        assertNull(s.remainingKm);
        assertEquals("hodômetro indisponível", s.text());
        MaintenancePlan.Status both = MaintenancePlan.evaluate(item(10000, 12, 50000.0, NOW - 10 * DAY), null, NOW);
        assertEquals("a data continua valendo", MaintenancePlan.Level.OK, both.level);
        assertNull(both.remainingKm);
        assertTrue(both.text().contains("hodômetro indisponível"));
    }

    @Test public void semUltimoServicoEhSemDados() {
        MaintenancePlan.Status s = MaintenancePlan.evaluate(item(10000, 12, null, 0), 50000.0, NOW);
        assertEquals(MaintenancePlan.Level.UNKNOWN, s.level);
        assertEquals("Registre o último serviço", s.text());
        assertEquals(MaintenancePlan.Level.UNKNOWN, MaintenancePlan.evaluate(item(null, null, null, 0), 1.0, NOW).level);
    }

    @Test public void ultimoServicoMaiorQueOHodometroEInvalido() {
        MaintenancePlan.Status s = MaintenancePlan.evaluate(item(10000, null, 70000.0, 0), 60000.0, NOW);
        assertEquals(MaintenancePlan.Level.INVALID, s.level);
        assertNull(s.remainingKm);
        assertEquals(MaintenancePlan.Level.INVALID, MaintenancePlan.evaluate(item(null, 12, null, NOW + 5 * DAY), null, NOW).level);
    }

    @Test public void validacaoRecusaForaDaFaixa() {
        assertNull(item(10000, 12, 1000.0, NOW).validate());
        assertNotNull(item(50, null, null, 0).validate());
        assertNotNull(item(null, 0, null, 0).validate());
        assertNotNull(item(null, 500, null, 0).validate());
        assertNotNull(item(null, null, -1.0, 0).validate());
        assertNotNull(item(null, null, null, -1).validate());
    }

    @Test public void padroesVemDoPerfilESaoPremissa() {
        MaintenancePlan p = new MaintenancePlan(new MapStore(), VehicleProfile.fallback());
        assertEquals(MaintenancePlan.ITEMS.length, p.items().size());
        for (MaintenancePlan.Item i : p.items()) {
            assertTrue(i.defaults);
            assertNull("último serviço nunca é inventado", i.lastKm);
            assertEquals(0, i.lastMs);
        }
        assertTrue(MaintenancePlan.NOTE.contains("manual do proprietário"));
    }

    @Test public void atualizarPersisteEPadraoSegueOPerfil() {
        MapStore s = new MapStore();
        MaintenancePlan p = new MaintenancePlan(s, VehicleProfile.fallback());
        MaintenancePlan.Item oil = p.item("oil");
        assertTrue(p.update(oil.withLast(48000.0, NOW - DAY)));
        MaintenancePlan p2 = new MaintenancePlan(s, VehicleProfile.fallback());
        assertEquals(48000.0, p2.item("oil").lastKm, 0.0);
        assertEquals(NOW - DAY, p2.item("oil").lastMs);
        assertTrue(p2.item("oil").defaults);
        assertTrue(p2.update(p2.item("oil").withInterval(7000, 6)));
        MaintenancePlan p3 = new MaintenancePlan(s, VehicleProfile.fallback());
        assertEquals(Integer.valueOf(7000), p3.item("oil").intervalKm);
        assertFalse(p3.item("oil").defaults);
        assertTrue(p3.resetIntervals("oil"));
        assertTrue(p3.item("oil").defaults);
        assertEquals("o último serviço fica", 48000.0, p3.item("oil").lastKm, 0.0);
    }

    @Test public void updateInvalidoOuIdDesconhecidoEhRecusado() {
        MapStore s = new MapStore();
        MaintenancePlan p = new MaintenancePlan(s, VehicleProfile.fallback());
        assertFalse(p.update(p.item("oil").withInterval(5, null)));
        assertFalse(p.update(new MaintenancePlan.Item("nada", "x", 1000, null, null, 0, false)));
        assertFalse(p.resetIntervals("nada"));
        assertNull(p.item("nada"));
        assertFalse(s.m.containsKey(MaintenancePlan.KEY));
    }

    @Test public void textoPersistidoInvalidoEhIgnorado() {
        MapStore s = new MapStore();
        s.putString(MaintenancePlan.KEY, "lixo\n1,oil,x,y,z,w,1\n1,desconhecido,1000,-,-,0,0\n1,oil,50,-,-,0,0\n1,tires,-,-,-,-9,0\n1,oil\n");
        MaintenancePlan p = new MaintenancePlan(s, VehicleProfile.fallback());
        assertEquals(MaintenancePlan.ITEMS.length, p.items().size());
        for (MaintenancePlan.Item i : p.items()) assertTrue(i.id, i.defaults);
        assertTrue(MaintenancePlan.parse(null).isEmpty());
    }

    @Test public void avaliarTodosUsaOHodometroDado() {
        MaintenancePlan p = new MaintenancePlan(new MapStore(), VehicleProfile.fallback());
        List<MaintenancePlan.Status> all = p.evaluateAll(null, NOW);
        assertEquals(MaintenancePlan.ITEMS.length, all.size());
        for (MaintenancePlan.Status st : all) assertNull(st.remainingKm);
    }

    @Test public void dataParseEFormata() {
        long ms = MaintenancePlan.parseDate("05/03/2024");
        assertTrue(ms > 0);
        assertEquals("05/03/2024", MaintenancePlan.formatDate(ms));
        assertEquals("—", MaintenancePlan.formatDate(0));
        assertEquals(MaintenancePlan.parseDate("05/03/2024"), MaintenancePlan.parseDate(" 5/3/24 "));
        for (String bad : new String[] {null, "", "x", "31/02/2024", "00/01/2024", "01/13/2024", "01/01/1980", "1/2", "a/b/c"}) {
            assertEquals(bad, -1, MaintenancePlan.parseDate(bad));
        }
    }

    @Test public void feitoAgoraSemOdometroMantemOKmAnterior() {
        MaintenancePlan.Item cur = item(10000, 12, 50000.0, NOW - 100 * DAY);
        MaintenancePlan.Item n = MaintenancePlan.markDone(cur, null, NOW);
        assertEquals(50000.0, n.lastKm, 0.0);                     // não apaga com null
        assertEquals(NOW, n.lastMs);
        MaintenancePlan.Item o = MaintenancePlan.markDone(cur, 52345.6, NOW);
        assertEquals(52346.0, o.lastKm, 0.0);
        assertNull(MaintenancePlan.markDone(item(10000, 12, null, 0), null, NOW).lastKm);   // sem anterior: continua em branco
    }

    @Test public void relogioAtrasDaUltimaManutencaoNuncaGeraDiasNegativos() {
        MaintenancePlan.Status s = MaintenancePlan.evaluate(item(null, 12, null, NOW + 400 * DAY), null, NOW);
        assertEquals(MaintenancePlan.Level.INVALID, s.level);
        assertNull(s.remainingDays);
        assertTrue(s.dateNote, s.dateNote.contains("relógio"));
    }
}
