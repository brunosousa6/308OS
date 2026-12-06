package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ObdEngineViewTest {
    private static final long NOW = 1_000_000L;

    private static VehicleSnapshot obd(boolean sim) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = sim ? "simulated" : Obd2VehicleProvider.SOURCE_REAL;
        s.simulated = sim;
        s.timestampMs = NOW;
        s.rpm = 1850f;
        s.engineLoadPct = 34f;
        s.throttlePct = 18f;
        s.batteryV = 14.1f;
        s.intakeTempC = 38f;
        s.fuelLevelPct = 42f;
        s.coolantTempC = 88f;
        s.fuelTrimShortPct = 1.6f;
        s.fuelTrimLongPct = -2.3f;
        s.outsideTempC = 27f;
        return s;
    }

    private static List<EngineInfo.Row> rows(VehicleSnapshot s) {
        return EngineInfo.rows(Arrays.asList(s), NOW, null);
    }

    private static ObdEngineView.Item find(List<ObdEngineView.Item> l, String pid) {
        for (ObdEngineView.Item i : l) if (i.pid.equals(pid)) return i;
        throw new AssertionError(pid);
    }

    @Test public void grade16PidsComCodigos() {
        List<ObdEngineView.Item> g = ObdEngineView.grid(rows(obd(false)), false);
        assertEquals(16, g.size());
        String[] pids = {"0C", "04", "11", "0B", "05", "0F", "10", "0E", "06", "07", "42", "2F", "46", "52", "5C", "1F"};
        for (int i = 0; i < pids.length; i++) assertEquals(pids[i], g.get(i).pid);
    }

    @Test public void valoresVivosFormatadosComSinalNasCorrecoes() {
        List<ObdEngineView.Item> g = ObdEngineView.grid(rows(obd(false)), false);
        assertEquals("1850", find(g, "0C").value);
        assertEquals("rpm", find(g, "0C").unit);
        assertEquals("+1,6", find(g, "06").value);
        assertEquals("-2,3", find(g, "07").value);
        assertEquals("14,1", find(g, "42").value);
        assertEquals("27", find(g, "46").value);
        assertTrue(find(g, "0C").live);
    }

    @Test public void semDadoVivoViraTracoSemUnidade() {
        List<ObdEngineView.Item> g = ObdEngineView.grid(rows(obd(false)), false);
        ObdEngineView.Item map = find(g, "0B");   // MAP nunca lido
        assertEquals("—", map.value);
        assertEquals("", map.unit);
        assertFalse(map.live);
        assertEquals("sem leitura", map.note);
        for (ObdEngineView.Item i : ObdEngineView.grid(null, false)) assertEquals("—", i.value);
    }

    @Test public void declaradosSempreComNotaEMesmoSemDado() {
        List<ObdEngineView.Item> g = ObdEngineView.grid(rows(obd(false)), false);
        for (String p : new String[] {"52", "5C", "1F"}) {
            assertTrue(p, find(g, p).declared);
            assertEquals("—", find(g, p).value);
            assertEquals("só se a ECU declarar suporte", find(g, p).note);
        }
        assertFalse(find(g, "0C").declared);
    }

    @Test public void declaradoComLeituraMostraValorENota() {
        VehicleSnapshot s = obd(false);
        s.ethanolPct = 27f;
        ObdEngineView.Item e = find(ObdEngineView.grid(rows(s), false), "52");
        assertEquals("27", e.value);
        assertEquals(ObdEngineView.DECLARED_NOTE, e.note);
    }

    @Test public void pausadoPorChamadaTudoTraco() {
        List<EngineInfo.Row> r = rows(obd(false));
        for (ObdEngineView.Item i : ObdEngineView.grid(r, true)) assertEquals(i.pid, "—", i.value);
        for (ObdEngineView.Item i : ObdEngineView.chips(r, true)) assertEquals("—", i.value);
        for (ObdEngineView.Item i : ObdEngineView.tcColumn(r, true)) {
            assertEquals("—", i.value);
            assertEquals("pausado (chamada)", i.note);
        }
        assertEquals("—", ObdEngineView.milText(true, true));
        assertEquals("—", ObdEngineView.dtcText(2, true));
    }

    @Test public void vencidoViraTraco() {
        VehicleSnapshot s = obd(false);
        s.timestampMs = NOW - BoardModel.SNAPSHOT_MAX_AGE_MS - 1000;   // passou do prazo mas dentro da retenção
        for (ObdEngineView.Item i : ObdEngineView.chips(rows(s), false)) assertEquals("—", i.value);
        assertEquals("vencido", find(ObdEngineView.grid(rows(s), false), "0C").note);
    }

    @Test public void chipsSeisNaOrdemDaReferencia() {
        List<ObdEngineView.Item> c = ObdEngineView.chips(rows(obd(false)), false);
        assertEquals(6, c.size());
        String[] l = {"RPM", "Carga", "Borboleta", "Bateria", "Ar adm.", "Comb."};
        String[] v = {"1850", "34", "18", "14,1", "38", "42"};
        String[] u = {"rpm", "%", "%", "V", "°C", "%"};
        for (int i = 0; i < 6; i++) {
            assertEquals(l[i], c.get(i).label);
            assertEquals(v[i], c.get(i).value);
            assertEquals(u[i], c.get(i).unit);
        }
    }

    @Test public void chipsSemOsDadosSemFonteTodosTraco() {
        for (ObdEngineView.Item i : ObdEngineView.chips(rows(new VehicleSnapshot()), false)) {
            assertEquals("—", i.value);
            assertEquals("", i.unit);
        }
        for (ObdEngineView.Item i : ObdEngineView.chips(null, false)) assertEquals("—", i.value);
    }

    @Test public void chipsIgnoramCanSoObd() {
        VehicleSnapshot can = obd(false);
        can.source = "nwd_can";
        List<ObdEngineView.Item> c = ObdEngineView.chips(rows(can), false);
        assertEquals("CAN", rows(can).get(0).origin);
        for (ObdEngineView.Item i : c) assertEquals("—", i.value);
        assertEquals("1850", find(ObdEngineView.grid(rows(can), false), "0C").value);   // a grade mescla (origem na nota)
        assertEquals("CAN", find(ObdEngineView.grid(rows(can), false), "0C").note);
    }

    @Test public void simuladoTemSelo() {
        List<EngineInfo.Row> r = rows(obd(true));
        assertTrue(ObdEngineView.anySimulated(ObdEngineView.grid(r, false)));
        assertEquals("SIMULADO", find(ObdEngineView.grid(r, false), "0C").note);
        assertTrue(ObdEngineView.anySimulated(ObdEngineView.chips(r, false)));
        assertEquals("SIMULADO", ObdEngineView.tcColumn(r, false).get(0).note);
        assertFalse(ObdEngineView.anySimulated(ObdEngineView.grid(rows(obd(false)), false)));
    }

    @Test public void colunaDoDivididoCincoLinhas() {
        List<ObdEngineView.Item> t = ObdEngineView.tcColumn(rows(obd(false)), false);
        assertEquals(5, t.size());
        String[] l = {"Rotação", "Carga do motor", "Arrefecimento", "Ar admitido", "Bateria"};
        String[] v = {"1850", "34", "88", "38", "14,1"};
        for (int i = 0; i < 5; i++) {
            assertEquals(l[i], t.get(i).label);
            assertEquals(v[i], t.get(i).value);
        }
        assertEquals("sem dado", ObdEngineView.tcColumn(null, false).get(0).note);
    }

    @Test public void estadoDoAdaptador() {
        assertEquals("desligado", ObdEngineView.adapterState(null, null, false, false).text);
        assertEquals("pausado (chamada)", ObdEngineView.adapterState(ObdLinkState.CALL_ACTIVE, ObdCause.UNKNOWN, true, false).text);
        assertEquals("retomando após a chamada", ObdEngineView.adapterState(ObdLinkState.CONNECTED, ObdCause.SETTLING, true, false).text);
        ObdEngineView.AdapterState live = ObdEngineView.adapterState(ObdLinkState.CONNECTED, ObdCause.UNKNOWN, true, true);
        assertEquals("ao vivo", live.text);
        assertTrue(live.good);
        assertEquals("adaptador ok, ECU sem resposta", ObdEngineView.adapterState(ObdLinkState.CONNECTED, ObdCause.ECU_NO_DATA, true, false).text);
        assertFalse(ObdEngineView.adapterState(ObdLinkState.RECOVERING, ObdCause.UNKNOWN, false, false).good);
        assertTrue(ObdEngineView.pausedByCall(ObdLinkState.CALL_ACTIVE, ObdCause.UNKNOWN));
        assertTrue(ObdEngineView.pausedByCall(ObdLinkState.CONNECTED, ObdCause.SETTLING));
        assertFalse(ObdEngineView.pausedByCall(ObdLinkState.CONNECTED, ObdCause.UNKNOWN));
    }

    @Test public void protocoloSoConfirmadoComEcuViva() {
        assertEquals("ISO 15765-4 CAN 11/500 (6)", ObdEngineView.protocolName("6"));
        assertNull(ObdEngineView.protocolName("0"));
        assertNull(ObdEngineView.protocolName(null));
        assertEquals("—", ObdEngineView.protocolText("6", 3, false));
        assertEquals("—", ObdEngineView.protocolText(null, 0, true));
        assertEquals("ISO 15765-4 CAN 11/500 (6) · confirmado por ATDPN após o 1º DATA", ObdEngineView.protocolText("6", 1, true));
        assertEquals("ISO 15765-4 CAN 11/500 (6) · confirmado por ATDPN após o 1º DATA (4×)", ObdEngineView.protocolText("6", 4, true));
    }

    @Test public void taxaDeRespostasValidas() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 9; i++) m.record("010C", ObdPidMetrics.Outcome.DATA, 50, 1000 + i);
        m.record("010C", ObdPidMetrics.Outcome.NO_DATA, 50, 2000);
        m.record("0100", ObdPidMetrics.Outcome.NO_DATA, 50, 2000);   // descoberta: fora da conta
        m.record("ATDPN", ObdPidMetrics.Outcome.DATA, 5, 2000);       // não é PID
        assertEquals(90, ObdEngineView.validRatePct(m.rows(3000)));
        assertEquals("90%", ObdEngineView.rateText(90));
        assertEquals("—", ObdEngineView.rateText(-1));
        assertEquals(-1, ObdEngineView.validRatePct(new ArrayList<ObdPidMetrics.Row>()));
        assertEquals(-1, ObdEngineView.validRatePct(null));
    }

    @Test public void protocoloFixo() {
        assertEquals("desligado", ObdEngineView.fixedText(false, false, 5));
        assertEquals("ativo nesta conexão".toUpperCase().substring(0, 5), ObdEngineView.fixedText(true, true, 5).substring(0, 5));
        assertEquals("ligado · aguardando confirmações (1/3)", ObdEngineView.fixedText(true, false, 1));
        assertEquals("ligado · vale na próxima conexão", ObdEngineView.fixedText(true, false, 3));
    }

    @Test public void diagnosticoSomenteLeitura() {
        assertEquals("ACESA", ObdEngineView.milText(true, false));
        assertEquals("apagada", ObdEngineView.milText(false, false));
        assertEquals("—", ObdEngineView.milText(null, false));
        assertEquals("2", ObdEngineView.dtcText(2, false));
        assertEquals("—", ObdEngineView.dtcText(null, false));
        VehicleSnapshot s = obd(false);
        s.milDistanceKm = 120f;
        assertEquals("120 km", ObdEngineView.milKmText(rows(s), false));
        assertEquals("—", ObdEngineView.milKmText(rows(obd(false)), false));
        assertEquals("—", ObdEngineView.milKmText(rows(s), true));
    }

    @Test public void temperaturaExternaEstaNaLinha19() {
        assertEquals(19, rows(obd(false)).size());
        assertEquals("0x46", EngineInfo.PIDS[18]);
        assertEquals("outside_temp_c", EngineInfo.KEYS[18]);
    }
}
