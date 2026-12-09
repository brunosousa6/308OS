package br.os308.shell.vehicle.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.bridge.BridgeSignal.Confidence;
import br.os308.shell.vehicle.bridge.BridgeSignal.Id;
import br.os308.shell.vehicle.bridge.BridgeSignal.Origin;
import br.os308.shell.vehicle.bridge.VehicleBridge.Result;

/**
 * Vehicle Bridge v1 passiva: validação, TTL, sentinelas, sessões e indisponibilidade. Fixtures = SÓ bytes de quadro FD sintéticos
 * (len=9, soma de len..payload); nenhum serial, VIN, IP ou dado pessoal. NÃO_TESTADO_CARRO / NÃO_TESTADO_AVD.
 */
public class VehicleBridgeTest {
    static final class Clock implements MonoClock {
        long now = 100_000;
        @Override public long nowMs() { return now; }
    }

    private final Clock clock = new Clock();
    private final VehicleBridge b = new VehicleBridge(clock);
    private static final long WALL = 1_700_000_000_000L;

    /** Quadro FD íntegro: FD 09 tipo u16 u16 u16 ck, ck = (09 + tipo + payload) &amp; FF. */
    static String fd(int type, int a, int c, int d) {
        int[] p = {a >> 8 & 255, a & 255, c >> 8 & 255, c & 255, d >> 8 & 255, d & 255};
        int sum = 9 + type;
        StringBuilder s = new StringBuilder("FD09").append(String.format(Locale.ROOT, "%02X", type));
        for (int v : p) {
            sum += v;
            s.append(String.format(Locale.ROOT, "%02X", v));
        }
        return s.append(String.format(Locale.ROOT, "%02X", sum & 255)).toString();
    }

    static String tripA() { return fd(0x34, 98, 50, 61); }          // 9,8 L/100 km, 50 km/h, 61 km
    static String tripB() { return fd(0x35, 161, 21, 1521); }
    static String instant() { return fd(0x33, 0xFFFF, 140, 0x1999); }

    private void assertNoneValid() {
        for (BridgeSignal s : b.snapshot().values()) {
            assertFalse(s.toString(), s.valido);
            assertNull("ausente nunca vira 0", s.valor);
        }
    }

    @Test public void quadroValidoTripAComConfiancaPorCampo() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), WALL));
        BridgeSignal oil = b.signal(Id.TRIP_A_AVG_CONSUMPTION_L100), sp = b.signal(Id.TRIP_A_AVG_SPEED_KMH), km = b.signal(Id.TRIP_A_DISTANCE_KM);
        assertTrue(oil.valido);
        assertEquals(9.8, oil.valor, 0.001);
        assertEquals("L/100km", oil.unidade);
        assertEquals(Origin.RAISE_LOGCAT, oil.origem);
        assertEquals(Confidence.CONFIRMADO, oil.confianca);
        assertEquals(50.0, sp.valor, 0);
        assertEquals(Confidence.PROVAVEL, sp.confianca);
        assertEquals(61.0, km.valor, 0);
        assertEquals(NwdTripStore.TTL_MS, km.ttlMs);
        assertEquals(WALL, km.timestampWallMs);
        assertNull(oil.motivo);
        assertFalse(oil.simulado);
    }

    @Test public void checksumInvalidoERecusado() {
        String ok = tripA();
        String bad = ok.substring(0, ok.length() - 2) + (ok.endsWith("00") ? "01" : "00");
        assertEquals(Result.REJECT_CHECKSUM, b.ingestHex(bad, WALL));
        assertEquals(1, b.countOf(Result.REJECT_CHECKSUM));
        assertFalse(b.everReceived());
        assertNoneValid();
    }

    @Test public void quadroTruncadoOuMalformadoERecusado() {
        String ok = tripA();
        assertEquals(Result.REJECT_LENGTH, b.ingestHex(ok.substring(0, ok.length() - 4), WALL));   // faltam 2 bytes
        assertEquals(Result.REJECT_LENGTH, b.ingestHex(ok + "00", WALL));                           // sobra 1 byte
        assertEquals(Result.REJECT_MALFORMED, b.ingestHex("FD09", WALL));
        assertEquals(Result.REJECT_MALFORMED, b.ingestHex(ok.substring(0, ok.length() - 1), WALL)); // número ímpar de dígitos
        assertEquals(Result.REJECT_MALFORMED, b.ingestHex("ZZ09340062", WALL));
        assertEquals(Result.REJECT_MALFORMED, b.ingestHex(null, WALL));
        assertEquals(Result.REJECT_TYPE, b.ingestHex(fd(0x36, 1, 2, 3), WALL));
        assertEquals(Result.REJECT_NOT_FD, b.ingestHex("2E330600000000000000", WALL));              // formato 2E antigo: não verificado
        assertFalse(b.everReceived());
        assertNoneValid();
    }

    @Test public void rejectEParseConcordam() {
        String[] hs = {tripA(), tripB(), instant(), "FD09", "FD0934", fd(0x36, 1, 2, 3), tripA() + "00", "", "xx", tripA().substring(0, 18) + "00"};
        for (String h : hs) {
            boolean ok = NwdTripFrame.reject(h) == NwdTripFrame.Reject.NONE;
            assertEquals(h, ok, NwdTripFrame.parse(h) != null);
        }
    }

    @Test public void ordemInvertidaDoMesmoTipoNaoSobrescreve() {
        assertEquals(Result.ACCEPTED, b.ingestHex(fd(0x34, 98, 50, 61), 100_000, WALL, 0, false));
        assertEquals(Result.REJECT_REORDERED, b.ingestHex(fd(0x34, 120, 40, 99), 90_000, WALL - 10_000, 0, false));   // mais velho, chegou depois
        assertEquals(9.8, b.signal(Id.TRIP_A_AVG_CONSUMPTION_L100).valor, 0.001);
        assertEquals(1, b.countOf(Result.REJECT_REORDERED));
        // tipos diferentes chegando fora da sequência 33/34/35 são independentes
        assertEquals(Result.ACCEPTED, b.ingestHex(tripB(), 95_000, WALL, 0, false));
        assertTrue(b.signal(Id.TRIP_B_DISTANCE_KM).valido);
    }

    @Test public void duplicadoRenovaAChegadaSemMudarOValor() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), WALL));
        clock.now += 40_000;
        assertEquals(Result.DUPLICATE, b.ingestHex(tripA(), WALL + 40_000));
        clock.now += 50_000;   // 90 s do primeiro, 50 s do duplicado
        BridgeSignal s = b.signal(Id.TRIP_A_DISTANCE_KM);
        assertTrue("o carro reconfirmou o valor", s.valido);
        assertEquals(50_000, s.idadeMs);
        assertEquals(1, b.countOf(Result.DUPLICATE));
    }

    @Test public void sentinelasSaoIndisponiveisNuncaZero() {
        assertEquals(Result.ACCEPTED, b.ingestHex(instant(), WALL));
        assertTrue("autonomia 140 km é válida (provável)", b.signal(Id.RANGE_KM).valido);
        assertEquals(140.0, b.signal(Id.RANGE_KM).valor, 0);
        BridgeSignal oil = b.signal(Id.INST_CONSUMPTION_L100), dist = b.signal(Id.INST_DISTANCE_KM);
        assertFalse(oil.valido);
        assertFalse(dist.valido);
        assertNull(oil.valor);
        assertNull(dist.valor);
        // sentinelas também em Trip A (0xFFFF no consumo, 0x1999 na distância) e consumo 0
        assertEquals(Result.ACCEPTED, b.ingestHex(fd(0x34, 0xFFFF, 50, 0x1999), WALL));
        assertFalse(b.signal(Id.TRIP_A_AVG_CONSUMPTION_L100).valido);
        assertTrue(b.signal(Id.TRIP_A_AVG_CONSUMPTION_L100).motivo.contains("inválido"));
        assertFalse(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        assertTrue(b.signal(Id.TRIP_A_AVG_SPEED_KMH).valido);
        clock.now += 1000;
        assertEquals(Result.ACCEPTED, b.ingestHex(fd(0x35, 0, 21, 1521), WALL));
        assertFalse("consumo 0 não é consumo", b.signal(Id.TRIP_B_AVG_CONSUMPTION_L100).valido);
        assertNull(b.signal(Id.TRIP_B_AVG_CONSUMPTION_L100).valor);
    }

    @Test public void campoSemEvidenciaFicaIndisponivelMesmoComValorPlausivel() {
        // 0x33 consumo instantâneo/distância: só as sentinelas foram vistas em campo (RAISE_CAPTURE_ANALYSIS.md:128-130)
        assertEquals(Result.ACCEPTED, b.ingestHex(fd(0x33, 55, 140, 100), WALL));
        BridgeSignal oil = b.signal(Id.INST_CONSUMPTION_L100);
        assertFalse(oil.valido);
        assertNull(oil.valor);
        assertEquals(Confidence.NAO_VERIFICADO, oil.confianca);
        assertTrue(oil.motivo.contains("não verificado"));
        assertFalse(b.signal(Id.INST_DISTANCE_KM).valido);
        assertTrue(b.signal(Id.RANGE_KM).valido);
    }

    @Test public void dataCivilAlteradaNaoMudaAValidade() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), 100_000, WALL, 0, false));
        clock.now += 30_000;
        // RTC/GPS/NTP corrige a hora civil para 1970: o quadro seguinte chega com hora civil MENOR e é aceito
        assertEquals(Result.ACCEPTED, b.ingestHex(tripB(), clock.now, 5_000, 0, false));
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        assertTrue(b.signal(Id.TRIP_B_DISTANCE_KM).valido);
        assertEquals(30_000, b.signal(Id.TRIP_A_DISTANCE_KM).idadeMs);
        clock.now += 30_001;   // 60,001 s do A: vence pelo monotônico, qualquer que seja a hora civil
        assertFalse(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        assertTrue(b.signal(Id.TRIP_B_DISTANCE_KM).valido);
    }

    @Test public void ttlExpiradoVirIndisponivelSemZero() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), WALL));
        clock.now += NwdTripStore.TTL_MS;
        assertTrue("no limite ainda vale", b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        clock.now += 1;
        BridgeSignal s = b.signal(Id.TRIP_A_DISTANCE_KM);
        assertFalse(s.valido);
        assertNull(s.valor);
        assertTrue(s.motivo.startsWith("vencido"));
        assertEquals(NwdTripStore.TTL_MS + 1, s.idadeMs);
    }

    @Test public void atrasoDeLeituraEnvelheceAPartirDaPublicacao() {
        // o leitor só leu 45 s depois de publicado: a idade conta da publicação (atMonoMs), não da leitura
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), clock.now - 45_000, WALL, 0, false));
        assertEquals(45_000, b.signal(Id.TRIP_A_DISTANCE_KM).idadeMs);
        clock.now += 15_001;
        assertFalse(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        // publicação no futuro = relógio inconsistente
        assertEquals(Result.ACCEPTED, b.ingestHex(tripB(), clock.now + 5_000, WALL, 0, false));
        assertFalse(b.signal(Id.TRIP_B_DISTANCE_KM).valido);
        assertTrue(b.signal(Id.TRIP_B_DISTANCE_KM).motivo.contains("inconsistente"));
    }

    @Test public void sessaoAntigaERecusada() {
        long s1 = b.session();
        long s2 = b.onAccRestart();
        assertTrue(s2 > s1);
        assertEquals(Result.REJECT_STALE_SESSION, b.ingestHex(tripA(), clock.now, WALL, s1, false));
        assertNoneValid();
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), clock.now, WALL, s2, false));
        assertEquals(Result.ACCEPTED, b.ingestHex(tripB(), clock.now, WALL, 0, false));   // 0 = legado/teste: sempre aceita
        assertEquals(1, b.countOf(Result.REJECT_STALE_SESSION));
    }

    @Test public void reinicioDaAccZeraOsValoresAteUmQuadroNovo() {
        b.ingestHex(tripA(), WALL);
        b.ingestHex(tripB(), WALL);
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        b.onAccRestart();
        assertEquals(1, b.accRestarts());
        for (BridgeSignal s : b.snapshot().values()) {
            assertFalse(s.valido);
            assertNull(s.valor);
            assertTrue(s.motivo, s.motivo.contains("reinício da ACC"));
        }
        clock.now += 1000;
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), WALL + 1000));
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        assertFalse("B não volta sozinho", b.signal(Id.TRIP_B_DISTANCE_KM).valido);
        // a ordem também recomeça: o mesmo tipo com instante menor que o da sessão anterior é aceito
        assertEquals(Result.ACCEPTED, b.ingestHex(tripB(), clock.now - 20_000, WALL, b.session(), false));
    }

    @Test public void semRespostaTudoIndisponivel() {
        assertFalse(b.everReceived());
        assertEquals(Id.values().length, b.snapshot().size());
        for (BridgeSignal s : b.snapshot().values()) {
            assertFalse(s.valido);
            assertNull(s.valor);
            assertTrue(s.motivo, s.motivo.contains("sem resposta"));
            assertEquals(-1, s.idadeMs);
            assertEquals(Confidence.NAO_VERIFICADO, s.confianca);
        }
        clock.now += 10 * 60_000;
        assertNoneValid();
    }

    @Test public void tripAEspontaneoComOsOutrosAusentes() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), WALL));
        assertTrue(b.signal(Id.TRIP_A_AVG_CONSUMPTION_L100).valido);
        BridgeSignal inst = b.signal(Id.RANGE_KM), bkm = b.signal(Id.TRIP_B_DISTANCE_KM);
        assertFalse(inst.valido);
        assertFalse(bkm.valido);
        assertTrue(inst.motivo, inst.motivo.contains("sem quadro 0x33"));
        assertTrue(bkm.motivo, bkm.motivo.contains("sem quadro 0x35"));
        assertNull(inst.valor);
        assertNull(bkm.valor);
    }

    @Test public void fonteIndisponivelGocsdkTornaTudoIndisponivelEVoltaComQuadroNovo() {
        b.ingestHex(tripA(), WALL);
        b.ingestHex(tripB(), WALL);
        b.setSourceDown(Origin.RAISE_LOGCAT, "gocsdk indisponível");
        for (BridgeSignal s : b.snapshot().values()) {
            assertFalse(s.valido);
            assertNull(s.valor);
            assertEquals("gocsdk indisponível", s.motivo);
        }
        assertTrue(VehicleBridge.aidlCarInfoStatus().startsWith("indisponível"));
        clock.now += 1000;
        assertEquals(Result.DUPLICATE, b.ingestHex(tripA(), WALL));   // chegou quadro (idêntico, renova): a fonte vive
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        b.setSourceDown(Origin.AIDL_CARINFO, "sem caminho AIDL");     // outra origem fora do ar não derruba a Raise
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
    }

    @Test public void linhaDeLogcatEntraSoSeFdIntegro() {
        String line = "12-06 10:33:23.100 D/CAN ( 1234): SourceFile--distribution--1------" + tripA();
        assertEquals(Result.ACCEPTED, b.ingestLogLine(line, clock.now, WALL, 0, false));
        assertTrue(b.signal(Id.TRIP_A_DISTANCE_KM).valido);
        assertEquals(Result.REJECT_MALFORMED, b.ingestLogLine("12-06 10:33:23 D/CAN: ruido qualquer", clock.now, WALL, 0, false));
        String old2e = "D/CAN: DataHandler.java SourceFile--distribution--1------2E3306000000000000" + "C8";
        assertTrue(b.ingestLogLine(old2e, clock.now, WALL, 0, false) != Result.ACCEPTED);
    }

    @Test public void simuladoNuncaEReal() {
        assertEquals(Result.ACCEPTED, b.ingestHex(tripA(), clock.now, WALL, 0, true));
        BridgeSignal s = b.signal(Id.TRIP_A_DISTANCE_KM);
        assertTrue(s.simulado);
        assertTrue(s.valido);
    }
}
