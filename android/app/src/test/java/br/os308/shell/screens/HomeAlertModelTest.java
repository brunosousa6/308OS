package br.os308.shell.screens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.screens.HomeAlertModel.Alert;
import br.os308.shell.screens.HomeAlertModel.Signal;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import org.junit.Test;

/**
 * UX-05 (C16): o chip de falha OBD/Bluetooth da Home aparece após N amostras ruins SEGUIDAS, some sozinho na
 * primeira amostra boa e UNKNOWN não conta como falha nem como recuperação (nada pisca por falta de leitura).
 */
public class HomeAlertModelTest {
    private static final long T0 = 100_000L;

    private final HomeAlertModel m = new HomeAlertModel(3);

    private Alert obd(Signal s, long at) { return m.sample(s, "OBD: falha de enlace", Signal.UNKNOWN, "", at); }

    private Alert bt(Signal s, long at) {
        return m.sample(Signal.UNKNOWN, "", s, HomeAlertModel.BT_OFF_REASON, at);
    }

    @Test
    public void apareceAposFalhasSeguidas() {
        assertFalse(obd(Signal.FAILING, T0).visible());
        assertFalse(obd(Signal.FAILING, T0 + 1000).visible());
        Alert a = obd(Signal.FAILING, T0 + 2000);
        assertTrue(a.visible());
        assertTrue(a.obd);
        assertFalse(a.bluetooth);
        assertEquals("OBD sem resposta", a.chipText);
        assertTrue(a.reason.startsWith("OBD:"));
    }

    @Test
    public void falhaIsoladaNuncaAparece() {
        assertFalse(obd(Signal.FAILING, T0).visible());
        assertFalse(obd(Signal.OK, T0 + 1000).visible());   // recuperou antes do limite
        assertFalse(obd(Signal.FAILING, T0 + 2000).visible());
        assertFalse(obd(Signal.FAILING, T0 + 3000).visible());   // contagem reiniciou: 2 falhas não bastam
        assertFalse(m.alert().visible());
    }

    @Test
    public void someNaPrimeiraAmostraBoa() {
        obd(Signal.FAILING, T0);
        obd(Signal.FAILING, T0 + 1000);
        assertTrue(obd(Signal.FAILING, T0 + 2000).visible());
        Alert gone = obd(Signal.OK, T0 + 3000);
        assertFalse(gone.visible());
        assertEquals(T0 + 3000, m.recoveredAtMono());
        assertTrue(m.lastReason().startsWith("OBD:"));   // o motivo sobrevive para a tela Conexões
    }

    @Test
    public void unknownNaoContaNemLimpa() {
        obd(Signal.FAILING, T0);
        obd(Signal.FAILING, T0 + 1000);
        obd(Signal.UNKNOWN, T0 + 2000);   // sem leitura: não é falha nem recuperação
        assertTrue(obd(Signal.FAILING, T0 + 3000).visible());   // 3ª falha chega: o UNKNOWN não zerou a contagem
        assertTrue(m.sample(Signal.UNKNOWN, "", Signal.UNKNOWN, "", T0 + 4000).visible());   // nem escondeu o chip
    }

    @Test
    public void bluetoothSoAlertaSeJaEsteveLigado() {
        for (int i = 0; i < 6; i++) assertFalse(bt(Signal.FAILING, T0 + i * 1000).visible());   // nunca ligado: sem alerta
        bt(Signal.OK, T0 + 7000);   // a partir daqui uma queda conta
        assertFalse(bt(Signal.FAILING, T0 + 8000).visible());
        assertFalse(bt(Signal.FAILING, T0 + 9000).visible());
        Alert a = bt(Signal.FAILING, T0 + 10000);
        assertTrue(a.visible());
        assertTrue(a.bluetooth);
        assertFalse(a.obd);
        assertEquals("Bluetooth caiu", a.chipText);
        assertEquals(HomeAlertModel.BT_OFF_REASON, a.reason);
    }

    @Test
    public void doisAlertasJuntos() {
        obd(Signal.FAILING, T0);
        obd(Signal.FAILING, T0 + 1000);
        obd(Signal.FAILING, T0 + 2000);
        bt(Signal.OK, T0 + 3000);
        bt(Signal.FAILING, T0 + 4000);
        bt(Signal.FAILING, T0 + 5000);
        Alert a = bt(Signal.FAILING, T0 + 6000);
        assertTrue(a.visible());
        assertTrue(a.obd && a.bluetooth);
        assertEquals("OBD e Bluetooth", a.chipText);
        assertTrue(a.reason.contains("OBD:"));
        assertTrue(a.reason.contains(HomeAlertModel.BT_OFF_REASON));
    }

    @Test
    public void recuperaUmSemEsconderOOutro() {
        obd(Signal.FAILING, T0);
        obd(Signal.FAILING, T0 + 1000);
        obd(Signal.FAILING, T0 + 2000);
        bt(Signal.OK, T0 + 3000);
        bt(Signal.FAILING, T0 + 4000);
        bt(Signal.FAILING, T0 + 5000);
        bt(Signal.FAILING, T0 + 6000);
        Alert a = obd(Signal.OK, T0 + 7000);   // OBD voltou; Bluetooth continua caindo
        assertTrue(a.visible());
        assertFalse(a.obd);
        assertTrue(a.bluetooth);
        assertEquals("Bluetooth caiu", a.chipText);
    }

    @Test
    public void ultimoMotivoComIdadeNaTelaDeConexoes() {
        obd(Signal.FAILING, T0);
        obd(Signal.FAILING, T0 + 1000);
        obd(Signal.FAILING, T0 + 2000);
        obd(Signal.OK, T0 + 3000);
        assertFalse(m.alert().visible());
        assertTrue(m.lastReason().startsWith("OBD:"));
        long age = (T0 + 3000 + 42_000L) - m.recoveredAtMono();
        assertEquals("há 42 s", HomeAlertModel.ageText(age));
    }

    @Test
    public void mapeacaoDoSinalObd() {
        assertEquals(Signal.OK, HomeAlertModel.obdSignal(ObdLinkState.CONNECTED, false));
        assertEquals(Signal.OK, HomeAlertModel.obdSignal(ObdLinkState.VERIFYING_ELM, false));
        assertEquals(Signal.FAILING, HomeAlertModel.obdSignal(ObdLinkState.RECOVERING, false));
        assertEquals(Signal.FAILING, HomeAlertModel.obdSignal(ObdLinkState.BLOCKED, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.STANDBY, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.WAITING_GOC, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.CONNECTING, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.CALL_ACTIVE, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.OTHER_INSTANCE, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(null, false));
        assertEquals(Signal.UNKNOWN, HomeAlertModel.obdSignal(ObdLinkState.CONNECTED, true));   // pausa do usuário
    }

    @Test
    public void mapeacaoDoSinalBt() {
        assertEquals(Signal.UNKNOWN, HomeAlertModel.btSignal(null));
        assertEquals(Signal.OK, HomeAlertModel.btSignal(Boolean.TRUE));
        assertEquals(Signal.FAILING, HomeAlertModel.btSignal(Boolean.FALSE));
    }

    @Test
    public void motivosLegiveis() {
        assertTrue(HomeAlertModel.obdReason(ObdCause.CONNECT_TIMEOUT).startsWith("OBD:"));
        assertTrue(HomeAlertModel.obdReason(ObdCause.SLOT_STUCK).contains("presa"));
        assertTrue(HomeAlertModel.obdReason(ObdCause.PEER_CLOSED).contains("provável"));
        assertFalse(HomeAlertModel.obdReason(null).isEmpty());
    }

    @Test
    public void idadeCurta() {
        assertEquals("agora", HomeAlertModel.ageText(2_000L));
        assertEquals("há 30 s", HomeAlertModel.ageText(30_000L));
        assertEquals("há 1 min", HomeAlertModel.ageText(90_000L));
        assertEquals("há 2 h", HomeAlertModel.ageText(7_200_000L));
        assertEquals("agora", HomeAlertModel.ageText(-1L));
    }

    @Test
    public void limiteDeFalhasMinimoUm() {
        HomeAlertModel one = new HomeAlertModel(0);
        assertTrue(one.sample(Signal.FAILING, "OBD: falha de enlace", Signal.UNKNOWN, "", T0).visible());
    }

    @Test
    public void alertaNuloNuncaVisivel() {
        assertFalse(Alert.NONE.visible());
        assertFalse(new HomeAlertModel(3).alert().visible());
    }
}
