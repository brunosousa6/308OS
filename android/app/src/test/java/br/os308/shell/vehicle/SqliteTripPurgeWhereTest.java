package br.os308.shell.vehicle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** A purga só apaga trechos de viagens fechadas: a viagem em andamento mantém os seus. */
public class SqliteTripPurgeWhereTest {
    @Test public void trechosSoDeViagensFechadas() {
        String w = SqliteTripRepository.purgeSegsWhere(3);
        assertTrue(w, w.startsWith("trip_id IN (?,?,?)"));
        assertTrue(w, w.contains("trip_id IN (SELECT id FROM " + TripDbSchema.T_TRIPS + " WHERE closed=1)"));
    }

    @Test public void umPlaceholderPorId() {
        String w = SqliteTripRepository.purgeSegsWhere(1);
        assertEquals(1, w.length() - w.replace("?", "").length());
    }
}
