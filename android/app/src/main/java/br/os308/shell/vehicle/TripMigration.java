package br.os308.shell.vehicle;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import br.os308.shell.core.KeyValueStore;

/**
 * Migra o histórico antigo ({@link TripHistory}, texto nas Prefs) para o repositório. Idempotente: ID determinístico
 * ({@code UUID.nameUUIDFromBytes("legacy:"+início)}) + marcador; a chave antiga NÃO é apagada (reversão = ignorar o banco).
 * Campos que o formato antigo não tinha ficam desconhecidos (-1), nunca zero.
 */
public final class TripMigration {
    public static final String FLAG = "mytrip_migrated_v1";

    private TripMigration() { }

    public static String legacyId(long startMs) {
        return UUID.nameUUIDFromBytes(("legacy:" + startMs).getBytes(StandardCharsets.UTF_8)).toString();
    }

    public static MyTrip fromLegacy(TripHistory.Entry e) {
        MyTrip t = new MyTrip();
        t.id = legacyId(e.startMs);
        t.startMs = e.startMs;
        t.endMs = e.endMs;
        t.closed = true;
        t.reason = MyTrip.CloseReason.LEGACY;
        t.checkpointMs = e.endMs;
        t.distKm = e.km;
        t.movingMs = -1;      // o formato antigo não separava movimento de parado
        t.stoppedMs = -1;
        t.gapMs = -1;
        if (e.fuelL != null && e.fuelKm != null) {
            t.obdFuelL = e.fuelL;   // sempre estimativa OBD (vazão de ar)
            t.obdFuelKm = e.fuelKm;
        }
        t.pricePerL = e.pricePerL;
        t.priceSrc = e.pricePerL == null ? "" : "abastecimento";   // o histórico antigo gravava o preço do último abastecimento
        t.speedSrc = e.distSrc;
        t.origin = MyTrip.ORIGIN_MIGRATED;
        return t;
    }

    /**
     * Migra uma vez. O marcador só é gravado se TODOS os registros foram gravados (falha de escrita = tenta de novo no próximo
     * início; o ID determinístico evita duplicar). @return quantas viagens entraram nesta chamada.
     */
    public static int migrate(KeyValueStore.Writable prefs, TripRepository repo) {
        if (prefs.getBool(FLAG, false)) return 0;
        int n = 0;
        boolean allOk = true;
        for (TripHistory.Entry e : new TripHistory(prefs).entries()) {
            MyTrip t = fromLegacy(e);
            if (repo.exists(t.id)) continue;
            if (repo.commit(t, null)) n++;
            else allOk = false;
        }
        if (allOk) prefs.putBool(FLAG, true);
        return n;
    }
}
