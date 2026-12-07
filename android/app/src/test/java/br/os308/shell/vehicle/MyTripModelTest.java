package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.core.KeyValueStore;

/** Modelo, resumos dia/semana/mês, CSV e migração do histórico antigo. */
public class MyTripModelTest {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long D = 24 * 3_600_000L;
    // 2026-12-02 (quarta) 12:00 UTC
    private static final long WED = 1_796_212_800_000L;

    private static MyTrip trip(long start, double km, double fuelKm, double fuelL, Double price) {
        MyTrip t = new MyTrip();
        t.id = "t" + start;
        t.startMs = start;
        t.endMs = start + 3_600_000L;
        t.closed = true;
        t.reason = MyTrip.CloseReason.IGNITION;
        t.distKm = km;
        t.movingMs = 2_400_000L;
        t.stoppedMs = 900_000L;
        t.gapMs = 300_000L;
        t.obdFuelKm = fuelKm;
        t.obdFuelL = fuelL;
        t.pricePerL = price;
        // P2-07: fixture do cálculo atual (cobertura de combustível por tempo conhecida, sem lacuna de tempo; a de distância vem de km - fuelKm);
        // trip() com calcVersion legado nunca sustenta custo completo (ver TripReliabilityV2Test).
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.fuelKnownMs = 3_600_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = Math.max(0, km - fuelKm);
        return t;
    }

    @Test
    public void consumoEKmCobertosSobreLitrosNuncaMediaAritmetica() {
        // 5 km a 40 km/L (0,125 L) e 5 km a 10 km/L (0,5 L): a média aritmética daria 25, a ponderada é 10 / 0,625 = 16
        MyTrip t = trip(WED, 10, 10, 0.625, 6.0);
        assertEquals(16.0, t.avgKmPerL(), 1e-9);
        assertFalse(t.incomplete());
        assertEquals(0.625 * 6.0, t.cost(), 1e-9);
    }

    @Test
    public void coberturaIncompletaNaoViraCustoNemKmPorLitroTotal() {
        MyTrip t = trip(WED, 20, 10, 0.5, 6.0);   // metade dos km sem combustível
        assertEquals(20.0, t.avgKmPerL(), 1e-9);  // 10 km / 0,5 L (e não 20 km / 0,5 L = 40)
        assertTrue(t.incomplete());
        assertNull(t.cost());
        assertEquals(0.5, t.coverageEstimated(), 1e-9);
    }

    @Test
    public void semCombustivelNaoInventaConsumo() {
        MyTrip t = trip(WED, 12, 0, 0, 6.0);
        assertNull(t.avgKmPerL());
        assertNull(t.cost());
        assertFalse(t.hasFuel());
        MyTrip curta = trip(WED, 12, 0.5, 0.04, 6.0);
        assertNull("menos de 1 km coberto: sem média", curta.avgKmPerL());
    }

    @Test
    public void velocidadeMediaContaAsParadas() {
        MyTrip t = trip(WED, 30, 30, 2, null);   // 30 km em 60 min (40 + 15 + 5 min)
        assertEquals(30.0, t.avgSpeedKmh(), 1e-9);
    }

    @Test
    public void resumosAgrupamPorDiaSemanaEMesComRazaoDeSomas() {
        List<MyTrip> l = new ArrayList<>();
        l.add(trip(WED, 10, 10, 1.0, 6.0));                 // quarta 02/12
        l.add(trip(WED + 3_600_000L, 10, 10, 0.5, 6.0));    // mesma quarta
        l.add(trip(WED + 2 * D, 20, 20, 2.0, 6.0));         // sexta 04/12
        l.add(trip(WED + 5 * D, 5, 5, 0.5, 6.0));           // segunda 07/12 (outra semana)
        l.add(trip(WED + 40 * D, 8, 8, 0.8, 6.0));          // janeiro/2027
        List<TripSummaries.Bucket> day = TripSummaries.group(l, TripSummaries.Period.DAY, UTC);
        assertEquals(4, day.size());
        TripSummaries.Bucket wed = day.get(day.size() - 1);
        assertEquals("02/12/2026", wed.label);
        assertEquals(2, wed.trips);
        assertEquals(20.0, wed.km, 1e-9);
        assertEquals(20.0 / 1.5, wed.avgKmPerL(), 1e-9);   // 13,33; a média dos km/L (10 e 20) daria 15
        List<TripSummaries.Bucket> week = TripSummaries.group(l, TripSummaries.Period.WEEK, UTC);
        assertEquals(3, week.size());
        assertEquals("Semana de 07/12", week.get(1).label);
        assertEquals(5.0, week.get(1).km, 1e-9);
        TripSummaries.Bucket w1 = week.get(2);
        assertEquals("Semana de 30/11", w1.label);
        assertEquals(3, w1.trips);
        assertEquals(40.0, w1.km, 1e-9);
        assertEquals(40.0 / 3.5, w1.avgKmPerL(), 1e-9);
        List<TripSummaries.Bucket> month = TripSummaries.group(l, TripSummaries.Period.MONTH, UTC);
        assertEquals(2, month.size());
        assertEquals("12/2026", month.get(1).label);
        assertEquals(45.0, month.get(1).km, 1e-9);
        assertEquals(6.0 * 4.0, month.get(1).cost(), 1e-9);
    }

    @Test
    public void resumoMarcaPeriodoComViagemIncompletaESemCusto() {
        List<MyTrip> l = new ArrayList<>();
        l.add(trip(WED, 10, 10, 1.0, 6.0));
        l.add(trip(WED + 3600_000L, 10, 4, 0.3, 6.0));
        TripSummaries.Bucket b = TripSummaries.group(l, TripSummaries.Period.DAY, UTC).get(0);
        assertTrue(b.incomplete);
        assertTrue(b.anyCostMissing);
        assertEquals("só a viagem completa tem custo", 6.0, b.cost(), 1e-9);
    }

    @Test
    public void simuladaNuncaEntraNosResumosNemNoHistoricoReal() {
        MyTrip s = trip(WED, 50, 50, 5, 6.0);
        s.simulated = true;
        List<MyTrip> l = new ArrayList<>();
        l.add(s);
        assertTrue(TripSummaries.group(l, TripSummaries.Period.DAY, UTC).isEmpty());
        MemoryTripRepository repo = new MemoryTripRepository();
        repo.commit(s, null);
        assertTrue("simulada oculta do histórico real", repo.listClosed().isEmpty());
    }

    @Test
    public void csvUsaPontoEVirgulaVirgulaDecimalEColunaDeQualidade() {
        MyTrip t = trip(WED, 10, 10, 1.0, 6.0);
        t.calcVersion = MyTrip.CALC_VERSION;   // cálculo atual com cobertura temporal conhecida (legado nunca é "completa")
        t.fuelGapMs = 0;
        t.priceSrc = "padrao";
        MyTrip semComb = trip(WED + D, 5, 0, 0, null);
        List<MyTrip> l = new ArrayList<>();
        l.add(t);
        l.add(semComb);
        String csv = TripCsv.build(l, UTC);
        String[] lines = csv.split("\r\n");
        assertEquals(3, lines.length);
        assertEquals(TripCsv.HEADER, lines[0]);
        String[] h = lines[0].split(";", -1), c = lines[1].split(";", -1), s = lines[2].split(";", -1);
        assertEquals(h.length, c.length);
        assertEquals(h.length, s.length);
        assertEquals("2026-12-02 12:00:00", c[1]);
        assertEquals("10,00", c[4]);
        assertEquals("10,00", c[8]);              // km/L
        assertEquals("completa", c[20]);
        assertEquals("OBD (estimado)", c[22]);
        assertEquals("o preço padrão é marcado como premissa", "PADRÃO (premissa, edite em Viagem atual)", c[16]);
        assertEquals("", s[8]);                   // sem consumo: vazio, nunca 0
        assertEquals("sem combustivel", s[20]);
        assertEquals("", s[15]);                  // sem preço
        assertFalse(lines[1].contains("."));
    }

    @Test
    public void csvNuncaChamaViagemLegadaDeCompletaEExportaLacunaEMetodo() {
        MyTrip legacy = trip(WED, 10, 10, 1.0, 6.0);
        legacy.calcVersion = 0;
        legacy.fuelGapMs = -1;
        MyTrip cur = trip(WED + D, 10, 10, 1.0, 6.0);
        cur.calcVersion = MyTrip.CALC_VERSION;
        cur.fuelGapMs = 0;
        cur.fuelMethod = "speed_density";
        assertTrue(legacy.legacyFuel());
        if (!legacy.incomplete()) assertEquals("legado (cobertura desconhecida)", TripCsv.qualityText(legacy));
        List<MyTrip> l = new ArrayList<>();
        l.add(legacy);
        l.add(cur);
        String[] lines = TripCsv.build(l, UTC).split("\r\n");
        String[] h = lines[0].split(";", -1), a = lines[1].split(";", -1), b = lines[2].split(";", -1);
        assertEquals(h.length, a.length);
        assertNotEquals("completa", a[20]);
        assertEquals("", a[java.util.Arrays.asList(h).indexOf("lacuna_combustivel_s")]);              // lacuna desconhecida no legado: vazio, nunca 0
        assertEquals("speed_density", b[java.util.Arrays.asList(h).indexOf("metodo_combustivel")]);   // colunas novas ficam no fim
    }

    @Test
    public void csvEscapaTextoComPontoEVirgula() {
        MyTrip t = trip(WED, 10, 10, 1.0, 6.0);
        t.id = "a;b\"c";
        assertTrue(TripCsv.build(java.util.Collections.singletonList(t), UTC).contains("\"a;b\"\"c\""));
    }

    // ---- migração

    private static final class MapStore implements KeyValueStore.Writable {
        final java.util.Map<String, Object> m = new java.util.HashMap<>();
        @Override public String getString(String k, String d) { Object o = m.get(k); return o == null ? d : (String) o; }
        @Override public int getInt(String k, int d) { Object o = m.get(k); return o == null ? d : (Integer) o; }
        @Override public boolean getBool(String k, boolean d) { Object o = m.get(k); return o == null ? d : (Boolean) o; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    @Test
    public void migraHistoricoAntigoUmaVezComIdDeterministicoSemApagarAChave() {
        MapStore p = new MapStore();
        TripHistory h = new TripHistory(p);
        long s1 = WED, s2 = WED + 2 * D;
        assertEquals(TripHistory.AddResult.OK, h.add(new TripHistory.Entry(s1, s1 + 1_800_000L, 1_500_000L, 12.0, 1.0, 12.0, 5.9, "can"), false));
        assertEquals(TripHistory.AddResult.OK, h.add(new TripHistory.Entry(s2, s2 + 1_800_000L, 1_500_000L, 8.0, null, null, null, "obd"), false));
        String legacyText = p.getString(TripHistory.KEY, "");
        MemoryTripRepository repo = new MemoryTripRepository();
        assertEquals(2, TripMigration.migrate(p, repo));
        assertEquals("segunda chamada não duplica", 0, TripMigration.migrate(p, repo));
        assertEquals(legacyText, p.getString(TripHistory.KEY, ""));
        List<MyTrip> l = repo.listClosed();
        assertEquals(2, l.size());
        MyTrip a = l.get(1);
        assertEquals(TripMigration.legacyId(s1), a.id);
        assertEquals(MyTrip.ORIGIN_MIGRATED, a.origin);
        assertEquals(12.0, a.distKm, 0);
        assertEquals(12.0, a.avgKmPerL(), 1e-9);
        assertEquals(5.9, a.pricePerL, 0);
        assertEquals("abastecimento", a.priceSrc);
        assertEquals("duração do início/fim (o antigo não separava parado)", 1_800_000L, a.durationMs());
        assertEquals(-1, a.movingMs);
        assertNull("sem combustível no registro antigo: sem consumo", l.get(0).avgKmPerL());
        p.putBool(TripMigration.FLAG, false);
        assertEquals("ID determinístico: refazer não duplica", 0, TripMigration.migrate(p, repo));
        assertEquals(2, repo.listClosed().size());
    }

    @Test
    public void csvDeRegistroMigradoDeixaTemposDesconhecidosVazios() {
        MyTrip t = TripMigration.fromLegacy(new TripHistory.Entry(WED, WED + 1_800_000L, 1_500_000L, 12.0, 1.0, 12.0, null, "can"));
        String[] c = TripCsv.build(java.util.Collections.singletonList(t), UTC).split("\r\n")[1].split(";", -1);
        assertEquals("", c[5]);
        assertEquals("", c[6]);
        assertEquals("", c[7]);
        assertEquals("1800", c[3]);
        assertEquals("migrado", c[23]);
    }

    @Test
    public void migracaoComFalhaDeEscritaNaoGravaOMarcadorETentaDeNovo() {
        MapStore p = new MapStore();
        TripHistory h = new TripHistory(p);
        h.add(new TripHistory.Entry(WED, WED + 1_800_000L, 1_500_000L, 12.0, 1.0, 12.0, 5.9, "can"), false);
        h.add(new TripHistory.Entry(WED + 2 * D, WED + 2 * D + 1_800_000L, 1_500_000L, 8.0, null, null, null, "obd"), false);
        MemoryTripRepository repo = new MemoryTripRepository();
        repo.failWrites = true;
        assertEquals(0, TripMigration.migrate(p, repo));
        assertFalse("falha de escrita: o marcador NÃO pode ser gravado", p.getBool(TripMigration.FLAG, false));
        repo.failWrites = false;
        assertEquals(2, TripMigration.migrate(p, repo));
        assertTrue(p.getBool(TripMigration.FLAG, false));
        assertEquals(2, repo.listClosed().size());
    }

    @Test
    public void bancoQueNaoAbreCaiParaMemoriaENaoPersistente() {
        MyTripService.Choice bad = MyTripService.choose(() -> { throw new IllegalStateException("sem armazenamento"); });
        assertFalse(bad.persistent);
        assertTrue(bad.repo instanceof MemoryTripRepository);
        MemoryTripRepository ok = new MemoryTripRepository();
        MyTripService.Choice good = MyTripService.choose(() -> ok);
        assertTrue(good.persistent);
        assertSame(ok, good.repo);
        ok.failWrites = true;
        assertFalse("escrita que falha vira healthy=false (aviso na tela)", ok.healthy());
    }
}
