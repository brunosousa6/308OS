package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.Map;

import org.junit.Test;

/**
 * Camada pura do SQLite: o DDL e o mapeamento linha &lt;-&gt; MyTrip. O SQLiteOpenHelper em si NÃO roda na JVM (o projeto não
 * tem Robolectric e returnDefaultValues faria um teste "passar" sem tocar em banco); ele é validado no aparelho.
 */
public class TripDbSchemaTest {
    @Test
    public void ddlTemTodasAsColunasMapeadasEVersao1() {
        assertEquals(1, TripDbSchema.VERSION);
        for (String c : TripDbSchema.TRIP_COLS) assertTrue("coluna " + c, TripDbSchema.DDL_TRIPS.contains(c + " "));
        for (String c : TripDbSchema.SEG_COLS) assertTrue("coluna " + c, TripDbSchema.DDL_SEGS.contains(c + " "));
        assertEquals(3, TripDbSchema.create().length);
        assertEquals("v1 não tem migração de esquema", 0, TripDbSchema.upgrade(0).length);
        Map<String, Object> row = TripDbSchema.toRow(new MyTrip());
        assertEquals("o mapeamento cobre exatamente as colunas do DDL", TripDbSchema.TRIP_COLS.length, row.size());
        for (String c : TripDbSchema.TRIP_COLS) assertTrue(row.containsKey(c));
    }

    @Test
    public void viagemSobreviveAoIdaEVoltaDeLinha() {
        MyTrip t = new MyTrip();
        t.id = "abc";
        t.startMs = 1_700_000_000_000L;
        t.endMs = t.startMs + 3_600_000L;
        t.closed = true;
        t.reason = MyTrip.CloseReason.POWER_LOSS;
        t.checkpointMs = t.endMs;
        t.lastSpeed = 12.5;
        t.distKm = 33.25;
        t.movingMs = 1_800_000L;
        t.stoppedMs = 900_000L;
        t.gapMs = 60_000L;
        t.obdFuelL = 2.5;
        t.obdFuelKm = 30;
        t.raiseL = 1.2;
        t.raiseKm = 12;
        t.raiseObdL = 1.0;
        t.raiseObdKm = 11;
        t.raiseTrip = "B";
        t.pricePerL = 5.99;
        t.priceSrc = "abastecimento";
        t.speedSrc = TripHistory.SRC_MIXED;
        t.resumes = 2;
        t.origin = MyTrip.ORIGIN_MIGRATED;
        t.ignitionSeen = true;
        t.startedWithoutIgnition = true;
        MyTrip b = TripDbSchema.fromRow(TripDbSchema.toRow(t));
        assertEquals(t.id, b.id);
        assertEquals(t.startMs, b.startMs);
        assertEquals(t.endMs, b.endMs);
        assertTrue(b.closed);
        assertEquals(MyTrip.CloseReason.POWER_LOSS, b.reason);
        assertEquals(t.distKm, b.distKm, 0);
        assertEquals(t.movingMs, b.movingMs);
        assertEquals(t.fuelL(), b.fuelL(), 1e-12);
        assertEquals(t.fuelKm(), b.fuelKm(), 1e-12);
        assertEquals("B", b.raiseTrip);
        assertEquals(5.99, b.pricePerL, 0);
        assertEquals("abastecimento", b.priceSrc);
        assertEquals(2, b.resumes);
        assertEquals(MyTrip.ORIGIN_MIGRATED, b.origin);
        assertTrue(b.ignitionSeen && b.startedWithoutIgnition && !b.simulated);
    }

    @Test
    public void precoNuloEDesconhecidoViramNuloENaoZero() {
        MyTrip t = new MyTrip();
        t.id = "x";
        t.movingMs = -1;
        t.stoppedMs = -1;
        MyTrip b = TripDbSchema.fromRow(TripDbSchema.toRow(t));
        assertNull(b.pricePerL);
        assertEquals(-1, b.movingMs);
    }

    @Test
    public void trechoIdaEVolta() {
        TripSegment s = new TripSegment(3, 1000L, 1.02, 0.08, 1.0);
        TripSegment b = TripDbSchema.segFromRow(TripDbSchema.segToRow("id", s));
        assertEquals(3, b.idx);
        assertEquals(1.02, b.km, 0);
        assertEquals(1.0 / 0.08, b.kmPerL(), 1e-9);
        assertFalse(b.partial());
        assertTrue(new TripSegment(0, 0, 1.0, 0.05, 0.4).partial());
        assertTrue(new TripSegment(0, 0, 1.0, 0, 0).noData());
    }
}
