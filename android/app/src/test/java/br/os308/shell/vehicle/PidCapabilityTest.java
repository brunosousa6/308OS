package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import br.os308.shell.vehicle.PidCapability.Availability;
import br.os308.shell.vehicle.PidCapability.Bitmap;
import br.os308.shell.vehicle.PidCapability.Bitmaps;
import br.os308.shell.vehicle.PidCapability.History;
import br.os308.shell.vehicle.PidCapability.Query;

/**
 * Fixtures REAIS: só as 3 linhas de resposta de bitmap (sem VIN/MAC/identificadores) da central do 308, extraídas dos logs
 * de campo PRIVADOS (diagnostics/, fora do Git). Origem e SHA-256 do log original:
 * <ul>
 * <li>diagnostics/session_20261206_101445/logcat_campo_0_5_3.txt, linhas 30936/30938/30957, sha256
 * 67737c6ad38d2bb5899e5b9c2cd5b9cb06f84cb2775e03ae194e7d808de32de5</li>
 * <li>diagnostics/session_20261204_field040/logcat_full.txt, linhas 2060/2164/2234, sha256
 * a9705f777784eecb9e1532f658adab9c01002fcdbf3f2a477b6688d0e2b07ebb</li>
 * <li>diagnostics/session_20261201_173549/logcat_live.txt, linhas 53231/53241 (0100/0120), sha256
 * 46e48cc7f3ef8fedcbcd4e4cd32663914549eedb57a321f922993adb95532762</li>
 * </ul>
 * Tudo marcado SINTÉTICO abaixo é construído para exercitar caso negativo; NÃO é resposta de nenhuma ECU.
 */
public class PidCapabilityTest {
    // ---- REAL (confirmado em 3 sessões de campo)
    private static final String R0100 = "4100BE3EB811\r\r>";
    private static final String R0120 = "412080000001\r\r>";
    private static final String R0140 = "414002000400\r\r>";

    private static final int[] REAL_ADVERTISED = {0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11, 0x13,
            0x14, 0x15, 0x1C, 0x21, 0x47, 0x56};
    private static final int[] REAL_NOT_ADVERTISED = {0x02, 0x08, 0x09, 0x0A, 0x10, 0x12, 0x16, 0x1D, 0x1E, 0x1F, 0x2F, 0x31,
            0x33, 0x42, 0x46, 0x52, 0x5C, 0x5E};

    private static final long NOW = 5_000_000L;

    private static Bitmaps real() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, R0100);
        b.put(0x20, R0120);
        b.put(0x40, R0140);
        return b;
    }

    private static Set<Integer> set(int... v) {
        Set<Integer> s = new HashSet<>();
        for (int x : v) s.add(x);
        return s;
    }

    private static PidCapability find(List<PidCapability> l, int pid) {
        for (PidCapability c : l) if (c.pid == pid) return c;
        return null;
    }

    // ------------------------------------------------------------------ decodificação do bitmap REAL

    @Test public void realBitmaps_decodeToTheAdvertisedSet() {
        assertEquals(set(0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11, 0x13, 0x14, 0x15, 0x1C, 0x20),
                Obd2Decoder.supported(0x00, R0100));
        assertEquals(set(0x21, 0x40), Obd2Decoder.supported(0x20, R0120));
        assertEquals(set(0x47, 0x56), Obd2Decoder.supported(0x40, R0140));
        Bitmaps b = real();
        assertEquals(set(REAL_ADVERTISED), b.advertised());       // marcadores 20/40 ficam de fora
        assertEquals(3, b.validRanges());
    }

    @Test public void realBitmaps_eachPidClassified() {
        Bitmaps b = real();
        for (int p : REAL_ADVERTISED) assertEquals("pid " + p, Bitmap.ADVERTISED, b.of(p));
        for (int p : REAL_NOT_ADVERTISED) assertEquals("pid " + p, Bitmap.NOT_ADVERTISED, b.of(p));
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x10));          // MAF: faixa lida, bit zero
    }

    @Test public void rangeBeyondTheWhitelist_isUnknown() {
        // 0140 real não anuncia 0x60: a faixa 0x61.. nunca é lida (0160 não está na whitelist) => UNKNOWN, nunca NOT_ADVERTISED
        Bitmaps b = real();
        assertEquals(Bitmap.UNKNOWN, b.of(0x61));
        assertEquals(Bitmap.UNKNOWN, b.of(0x80));
        assertEquals(Bitmap.UNKNOWN, b.of(0));
        assertEquals(Bitmap.UNKNOWN, b.of(0x100));
    }

    // ------------------------------------------------------------------ negativos SINTÉTICOS de bitmap

    @Test public void synthetic_truncatedRange_isUnknownNotUnsupported() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, "4100BE3E\r\r>");                              // SINTÉTICO: faixa truncada
        assertEquals(Bitmap.UNKNOWN, b.of(0x10));
        assertEquals(Bitmap.UNKNOWN, b.of(0x0C));
        assertNull(PidCapability.parse(0x00, "4100BE3E"));
        assertTrue(b.advertised().isEmpty());
        b.put(0x20, R0120);                                        // faixa seguinte real: sem cadeia, continua desconhecida
        assertEquals(Bitmap.UNKNOWN, b.of(0x21));
        assertEquals(Bitmap.UNKNOWN, b.of(0x2F));
    }

    @Test public void synthetic_garbageAndNoData_areUnknown() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, "NO DATA");                                    // SINTÉTICO
        assertEquals(Bitmap.UNKNOWN, b.of(0x0C));
        b.put(0x00, null);
        assertEquals(Bitmap.UNKNOWN, b.of(0x10));
        b.put(0x00, "41 7F BE 3E B8 11");                          // SINTÉTICO: eco de outro PID, não é o bitmap 00
        assertEquals(Bitmap.UNKNOWN, b.of(0x0C));
        assertNull(PidCapability.parse(0x00, null));
        assertNull(PidCapability.parse(0x00, ""));
    }

    @Test public void synthetic_continuationBitAbsent_keepsNextRangeUnknown() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, "4100BE3EB810\r\r>");                          // SINTÉTICO: igual ao real mas SEM o bit 0x20
        b.put(0x20, R0120);                                        // faixa 0x20 lida, mas ninguém anunciou a continuação
        assertEquals(Bitmap.ADVERTISED, b.of(0x0C));
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x10));           // faixa 00 foi lida: NOT_ADVERTISED é fato
        assertEquals(Bitmap.UNKNOWN, b.of(0x21));
        assertEquals(Bitmap.UNKNOWN, b.of(0x2F));
        assertFalse(b.usable(0x20));
        assertTrue(b.advertised().contains(0x0C));
        assertFalse(b.advertised().contains(0x21));
        b.put(0x40, R0140);                                        // 0140 real, mas a cadeia 00 -> 20 -> 40 está quebrada no início
        assertEquals(Bitmap.UNKNOWN, b.of(0x47));                  // a continuação NÃO é transitiva: ninguém anunciou 0x20
        assertEquals(Bitmap.UNKNOWN, b.of(0x42));
        assertFalse(b.usable(0x40));
        assertFalse(b.advertised().contains(0x47));
    }

    @Test public void synthetic_validAllZeroRange_isNotAdvertisedNotUnknown() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, R0100);
        b.put(0x20, "412000000000\r\r>");                          // SINTÉTICO: bitmap válido sem nenhum PID
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x21));
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x2F));
        assertEquals(Bitmap.UNKNOWN, b.of(0x41));                  // 0x40 não foi anunciado pela faixa 20 e nunca lido
        assertEquals(set(0x21, 0x40), Obd2Decoder.supported(0x20, R0120));
        assertTrue(Obd2Decoder.supported(0x20, "412000000000").isEmpty());   // ≠ null no DTO, vazio no decoder
        assertNotNull(PidCapability.parse(0x20, "412000000000"));
    }

    @Test public void synthetic_silentEcu_nothingConcluded() {
        Bitmaps b = new Bitmaps();                                 // nenhuma faixa lida (ECU silenciosa/dormindo)
        List<PidCapability> l = PidCapability.build(b, new ArrayList<ObdPidMetrics.Row>(), new ObdScheduler(), NOW);
        assertFalse(l.isEmpty());
        for (PidCapability c : l) {
            assertEquals(Bitmap.UNKNOWN, c.bitmap);
            assertEquals(Availability.NOT_TESTED, c.availability);
            assertEquals(Query.NOT_QUERIED, c.query);
            assertEquals(-1L, c.lastValidAt);
        }
    }

    @Test public void synthetic_stopRestart_clearsEvidence() {
        Bitmaps b = real();
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x10));
        b.clear();                                                 // nova conexão
        assertEquals(Bitmap.UNKNOWN, b.of(0x10));
        assertEquals(Bitmap.UNKNOWN, b.of(0x0C));
        assertTrue(b.advertised().isEmpty());
        b.put(0x00, R0100);                                        // relê só a primeira faixa
        assertEquals(Bitmap.ADVERTISED, b.of(0x0C));
        assertEquals(Bitmap.UNKNOWN, b.of(0x21));                  // faixa 20 ainda não lida nesta conexão
    }

    @Test public void synthetic_supportThatVanishes_followsLatestRead() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, "4100BE3FB811\r\r>");                          // SINTÉTICO: o 2º byte 3F anuncia também o 0x10
        assertEquals(Bitmap.ADVERTISED, b.of(0x10));
        b.put(0x00, R0100);                                        // releitura real: o suporte "sumiu"
        assertEquals(Bitmap.NOT_ADVERTISED, b.of(0x10));
        b.put(0x00, "4100BE3E");                                   // SINTÉTICO: releitura truncada => volta a desconhecido
        assertEquals(Bitmap.UNKNOWN, b.of(0x0C));
    }

    // ------------------------------------------------------------------ classificação (precedência)

    private static final long STALE = SignalBank.Level.SLOW.limitMs;

    @Test public void notAdvertised_withBitmap_isUnsupportedEvenWhenNeverQueried() {
        PidCapability c = PidCapability.classify(0x10, Bitmap.NOT_ADVERTISED, History.NONE, false, true, NOW, STALE);
        assertEquals(Availability.UNSUPPORTED_BY_ECU, c.availability);
        assertEquals(Query.NOT_QUERIED, c.query);
        assertEquals("OBD_MODE01", c.source);
    }

    @Test public void timeoutsAndNoData_neverBecomeUnsupportedWithoutBitmap() {
        History h = new History(30, 0, 12, 18, 0, Query.TIMEOUT, -1);
        assertEquals(Availability.UNRESPONSIVE, PidCapability.classify(0x10, Bitmap.UNKNOWN, h, false, true, NOW, STALE).availability);
        History t = new History(30, 0, 0, 30, 0, Query.TIMEOUT, -1);   // só timeout: não conta para o critério do escalonador
        PidCapability c = PidCapability.classify(0x0C, Bitmap.ADVERTISED, t, false, true, NOW, STALE);
        assertEquals(Availability.NOT_TESTED, c.availability);
        assertEquals(Query.TIMEOUT, c.query);
        PidCapability u = PidCapability.classify(0x10, Bitmap.UNKNOWN, t, false, true, NOW, STALE);
        assertEquals(Availability.NOT_TESTED, u.availability);
    }

    @Test public void unresponsive_followsSchedulerCriterion() {
        History nine = new History(9, 0, 9, 0, 0, Query.NO_DATA, -1);
        History ten = new History(ObdScheduler.NEVER_MISSES, 0, ObdScheduler.NEVER_MISSES, 0, 0, Query.NO_DATA, -1);
        assertEquals(Availability.NOT_TESTED, PidCapability.classify(0x04, Bitmap.ADVERTISED, nine, false, true, NOW, STALE).availability);
        assertEquals(Availability.UNRESPONSIVE, PidCapability.classify(0x04, Bitmap.ADVERTISED, ten, false, true, NOW, STALE).availability);
        // ECU sem nenhum DATA em lugar nenhum: nada é aprendido (como no escalonador)
        assertEquals(Availability.NOT_TESTED, PidCapability.classify(0x04, Bitmap.ADVERTISED, ten, false, false, NOW, STALE).availability);
        // silenciado pelo escalonador
        assertEquals(Availability.UNRESPONSIVE, PidCapability.classify(0x04, Bitmap.ADVERTISED, nine, true, true, NOW, STALE).availability);
    }

    @Test public void freshDataAvailable_oldDataStale_neverQueriedLastValid() {
        History fresh = new History(10, 8, 2, 0, 0, Query.DATA, NOW - 1_000);
        PidCapability a = PidCapability.classify(0x0C, Bitmap.ADVERTISED, fresh, false, true, NOW, SignalBank.Level.FAST.limitMs);
        assertEquals(Availability.AVAILABLE, a.availability);
        assertEquals(NOW - 1_000, a.lastValidAt);
        History old = new History(10, 8, 2, 0, 0, Query.NO_DATA, NOW - 60_000);
        PidCapability s = PidCapability.classify(0x05, Bitmap.ADVERTISED, old, false, true, NOW, SignalBank.Level.SLOW.limitMs);
        assertEquals(Availability.STALE, s.availability);
        assertEquals(Query.NO_DATA, s.query);
        assertEquals(-1L, PidCapability.classify(0x05, Bitmap.ADVERTISED, History.NONE, false, true, NOW, STALE).lastValidAt);
    }

    @Test public void observedData_winsOverContraryBitmap_conflictStaysVisible() {
        History h = new History(5, 5, 0, 0, 0, Query.DATA, NOW - 100);
        PidCapability c = PidCapability.classify(0x10, Bitmap.NOT_ADVERTISED, h, false, true, NOW, STALE);
        assertEquals(Availability.AVAILABLE, c.availability);
        assertEquals(Bitmap.NOT_ADVERTISED, c.bitmap);
    }

    @Test public void advertisedWithoutDecoder_isNoDecoder_decoderErrorIsSeparate() {
        PidCapability c = PidCapability.classify(0x5E, Bitmap.ADVERTISED, History.NONE, false, true, NOW, STALE);
        assertEquals(Availability.NO_DECODER, c.availability);
        assertEquals(Query.NOT_QUERIED, c.query);
        History bad = new History(3, 3, 0, 0, 0, Query.DATA, -1).decoderFailed();
        PidCapability d = PidCapability.classify(0x0C, Bitmap.ADVERTISED, bad, false, true, NOW, STALE);
        assertEquals(Query.DECODER_ERROR, d.query);
        assertEquals(Availability.NO_DECODER, d.availability);
        // adaptador com erro não é erro de decoder nem NO DATA
        assertEquals(Query.ADAPTER_ERROR, PidCapability.queryOf(ObdPidMetrics.Outcome.UNABLE_TO_CONNECT));
        assertEquals(Query.ADAPTER_ERROR, PidCapability.queryOf(ObdPidMetrics.Outcome.ERROR));
    }

    @Test public void decoderErrorOutcome_mapsToDecoderErrorQuery_andKeepsLastValid() {
        assertEquals(Query.DECODER_ERROR, PidCapability.queryOf(ObdPidMetrics.Outcome.DECODER_ERROR));
        // SINTÉTICO: nenhum DATA válido anterior, só DECODER_ERROR -> NO_DECODER, sem lastValidAt
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DECODER_ERROR, 30, NOW);
        History h = History.of(m.row("010C", NOW + 10), NOW + 10);
        assertEquals(-1L, h.lastValidAt);
        assertEquals(Query.DECODER_ERROR, h.last);
        PidCapability c = PidCapability.classify(0x0C, Bitmap.ADVERTISED, h, false, true, NOW + 10, STALE);
        assertEquals(Availability.NO_DECODER, c.availability);
        assertEquals(Query.DECODER_ERROR, c.query);
        // SINTÉTICO: DATA válido anterior + DECODER_ERROR depois -> lastValidAt preservado, última consulta com erro
        m.record("010C", ObdPidMetrics.Outcome.DATA, 20, NOW + 100);
        m.record("010C", ObdPidMetrics.Outcome.DECODER_ERROR, 20, NOW + 200);
        History h2 = History.of(m.row("010C", NOW + 300), NOW + 300);
        assertEquals(NOW + 100, h2.lastValidAt);
        PidCapability c2 = PidCapability.classify(0x0C, Bitmap.ADVERTISED, h2, false, true, NOW + 300, STALE);
        assertEquals(NOW + 100, c2.lastValidAt);
        assertEquals(Query.DECODER_ERROR, c2.query);
        assertEquals(Availability.AVAILABLE, c2.availability);
    }

    // ------------------------------------------------------------------ matriz completa a partir de métricas reais

    @Test public void build_realBitmapsPlusMetrics() {
        Bitmaps b = real();
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 20; i++) m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW - 20_000 + i * 1000L);
        for (int i = 0; i < 12; i++) m.record("0104", ObdPidMetrics.Outcome.NO_DATA, 400, NOW - 40_000 + i * 1000L);
        for (int i = 0; i < 7; i++) m.record("0110", ObdPidMetrics.Outcome.NO_DATA, 400, NOW - 30_000 + i * 1000L);   // como no log 0.5.3
        m.record("012F", ObdPidMetrics.Outcome.TIMEOUT, 800, NOW - 5_000);
        m.record("0111", ObdPidMetrics.Outcome.DATA, 400, NOW - 120_000);                                           // vence
        List<PidCapability> l = PidCapability.build(b, m.rows(NOW), new ObdScheduler(), NOW);

        PidCapability rpm = find(l, 0x0C);
        assertEquals(Availability.AVAILABLE, rpm.availability);
        assertEquals(Query.DATA, rpm.query);
        assertEquals(NOW - 20_000 + 19_000, rpm.lastValidAt);
        assertEquals(20, rpm.attempts);

        assertEquals(Availability.UNRESPONSIVE, find(l, 0x04).availability);   // anunciado, 12 NO DATA, nenhum DATA, ECU viva
        assertEquals(Availability.STALE, find(l, 0x11).availability);

        PidCapability maf = find(l, 0x10);                                      // 0110: NO DATA mas NÃO anunciado => ECU não suporta
        assertEquals(Bitmap.NOT_ADVERTISED, maf.bitmap);
        assertEquals(Query.NO_DATA, maf.query);
        assertEquals(Availability.UNSUPPORTED_BY_ECU, maf.availability);
        assertEquals("não anunciado pela ECU", maf.reasonText());
        assertEquals("MAF air flow rate", maf.name);

        PidCapability fuel = find(l, 0x2F);
        assertEquals(Query.TIMEOUT, fuel.query);
        assertEquals(Availability.UNSUPPORTED_BY_ECU, fuel.availability);

        assertEquals(Availability.UNSUPPORTED_BY_ECU, find(l, 0x42).availability);
        assertEquals(Availability.UNSUPPORTED_BY_ECU, find(l, 0x46).availability);
        PidCapability ign = find(l, 0x0E);                                      // anunciado, nunca consultado
        assertEquals(Availability.NOT_TESTED, ign.availability);
        assertEquals("ainda não consultado", ign.reasonText());

        // anunciados sem decoder no app (real): 03, 13, 14, 15, 1C, 47, 56
        for (int p : new int[] {0x03, 0x13, 0x14, 0x15, 0x1C, 0x47, 0x56}) {
            PidCapability c = find(l, p);
            assertNotNull("pid " + p, c);
            assertEquals("pid " + p, Availability.NO_DECODER, c.availability);
            assertEquals("pid " + p, Query.NOT_QUERIED, c.query);
        }
        assertNull(find(l, 0x20));                                              // marcadores de faixa fora
        assertNull(find(l, 0x40));
        assertNull(find(l, 0x5E));                                              // 5E não anunciado nem decodificável: fora da lista
    }

    @Test public void build_syntheticAdvertised5E_isNoDecoder() {
        Bitmaps b = new Bitmaps();
        b.put(0x00, R0100);
        b.put(0x20, R0120);
        b.put(0x40, "414002000404\r\r>");                          // SINTÉTICO: real + bit do 0x5E (k=29 -> 0x04 no 4º byte)
        PidCapability c = find(PidCapability.build(b, null, null, NOW), 0x5E);
        assertNotNull(c);
        assertEquals(Bitmap.ADVERTISED, c.bitmap);
        assertEquals(Availability.NO_DECODER, c.availability);
        assertEquals("anunciado, sem decoder no app", c.reasonText());
    }

    @Test public void build_schedulerMutedPid_isUnresponsive() {
        Bitmaps b = real();
        ObdScheduler s = new ObdScheduler();
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW - 1_000);
        for (int i = 0; i < ObdScheduler.NEVER_MISSES; i++) s.onNoData(0x06, NOW - 10_000 + i, true);
        assertTrue(s.unsupported(NOW).contains(0x06));
        PidCapability c = find(PidCapability.build(b, m.rows(NOW), s, NOW), 0x06);
        assertEquals(Availability.UNRESPONSIVE, c.availability);
        assertEquals("anunciado/consultado, sem resposta", c.reasonText());
    }

    @Test public void historyOf_neverDataHasNoLastValid() {
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("0110", ObdPidMetrics.Outcome.NO_DATA, 400, NOW);
        History h = History.of(m.row("0110", NOW + 10), NOW + 10);
        assertEquals(-1L, h.lastValidAt);
        assertEquals(Query.NO_DATA, h.last);
        assertEquals(History.NONE, History.of(null, NOW));
    }

    // ------------------------------------------------------------------ a whitelist da ObdGuard NÃO cresceu

    @Test public void guardWhitelist_unchanged() {
        for (String c : Arrays.asList("0160", "015E", "ATSP5", "ATRV", "AT RV")) assertFalse(c, ObdGuard.ALLOWED.contains(c));
        assertTrue(ObdGuard.ALLOWED.contains("0100"));
        assertTrue(ObdGuard.ALLOWED.contains("0120"));
        assertTrue(ObdGuard.ALLOWED.contains("0140"));
        assertEquals(0, Obd2Decoder.pidLen(0x5E));
        assertEquals("Engine fuel rate", PidCapability.nameOf(0x5E));
        assertEquals("PID 99", PidCapability.nameOf(0x99));
    }
}
