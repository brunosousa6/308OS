package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.aaengine.EngineState;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.widget.CallCardModel;

/**
 * C19 — fusão AA × Bluetooth em UMA chamada ({@link CallCardModel}, puro, sem android.*). Prioridade no espaço
 * (ré &gt; chamada &gt; mensagem &gt; viagem), uma chamada por vez mesmo com as fontes discordando, botões só com o
 * Bluetooth confirmando (senão o texto prescrito "atenda no Android Auto"), chave PHONE_STATUS_ENABLED desligada =
 * só o estado Bluetooth, estados defensivos do AA nunca viram chamada. Fixtures SEMPRE genéricas ("A", "1"): nome,
 * número e foto de contato são PII e não existem em teste, log, caixa-preta ou exportação.
 */
public class CallCardModelTest {
    /** Valores genéricos (nunca um nome/número de verdade). */
    private static final String NAME = "A", NUMBER = "1", PHOTO = "p.png";

    private static CallCardModel.Ui merge(boolean reverse, boolean aaEnabled, int aaState, int aaSeconds,
                                          CallState bt, boolean btConfirmed) {
        return CallCardModel.merge(reverse, aaEnabled, aaState, aaSeconds, NAME, NUMBER, PHOTO, bt, btConfirmed);
    }

    // ------------------------------------------------------------------ sem chamada: nada aparece, nada inventado

    @Test public void semChamadaFicaOcultoNasDuasFontes() {
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, true, EngineState.PHONE_CALL_NONE, 0, CallState.IDLE, true));
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, false, EngineState.PHONE_CALL_NONE, 0, CallState.IDLE, true));
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, true, EngineState.PHONE_CALL_NONE, 0, CallState.UNKNOWN, true));
        assertFalse(CallCardModel.Ui.HIDDEN.visible());
        assertEquals("", CallCardModel.Ui.HIDDEN.hint());
    }

    // ------------------------------------------------------------------ ré > chamada: com ré, o cartão não existe

    @Test public void reEscondeQualquerChamadaDasDuasFontes() {
        assertEquals(CallCardModel.Ui.HIDDEN, merge(true, true, EngineState.PHONE_CALL_NONE, 0, CallState.RINGING, true));
        assertEquals(CallCardModel.Ui.HIDDEN, merge(true, true, EngineState.PHONE_STATE_INCOMING, 0, CallState.IDLE, true));
        assertEquals(CallCardModel.Ui.HIDDEN, merge(true, true, EngineState.PHONE_STATE_IN_CALL, 42, CallState.ACTIVE, true));
    }

    // ------------------------------------------------------------------ duas fontes discordando: UMA chamada, nunca duas

    @Test public void discordanciaEUmaChamadaSoComTipoDoBluetoothConfirmado() {
        // o carro (BT) diz ACTIVE, o telefone (AA) diz INCOMING: o confirmado manda no tipo; identidade do AA
        CallCardModel.Ui u = merge(false, true, EngineState.PHONE_STATE_INCOMING, 10, CallState.ACTIVE, true);
        assertTrue(u.visible());
        assertEquals(CallCardModel.Kind.ACTIVE, u.kind);
        assertEquals(NAME, u.name);
        assertEquals(NUMBER, u.number);
        assertEquals(PHOTO, u.photoPath);
        assertTrue("Bluetooth confirma: botões habilitados", u.commands);
        assertEquals("", u.hint());

        // o carro diz RINGING, o AA diz IN_CALL: continua UMA chamada, tipo do carro (ainda tocando)
        CallCardModel.Ui v = merge(false, true, EngineState.PHONE_STATE_IN_CALL, 30, CallState.RINGING, true);
        assertEquals(CallCardModel.Kind.INCOMING, v.kind);
        assertTrue(v.incoming());
        assertTrue(v.commands);
        assertEquals("Recusar", v.hangupLabel());
    }

    // ------------------------------------------------------------------ sem confirmação do Bluetooth: dica prescrita

    @Test public void aaSemConfirmacaoBluetoothMostraAtendaNoAndroidAuto() {
        CallCardModel.Ui u = merge(false, true, EngineState.PHONE_STATE_INCOMING, 0, CallState.IDLE, true);
        assertTrue(u.visible());
        assertEquals(CallCardModel.Kind.INCOMING, u.kind);
        assertFalse("BT diz IDLE: nenhum botão", u.commands);
        assertEquals(CallCardModel.ANSWER_IN_AA, u.hint());
        assertEquals("atenda no Android Auto", u.hint());

        // leitura que falhou (UNKNOWN) confirma menos ainda
        CallCardModel.Ui f = merge(false, true, EngineState.PHONE_STATE_IN_CALL, 5, CallState.UNKNOWN, true);
        assertFalse(f.commands);
        assertEquals(CallCardModel.ANSWER_IN_AA, f.hint());
    }

    @Test public void bluetoothSemConfirmacaoNaoHabilitaBotoes() {
        // reentrega velha do hub (não fresca): há chamada, mas o carro não confirmou AGORA
        CallCardModel.Ui u = merge(false, false, EngineState.PHONE_CALL_NONE, 0, CallState.RINGING, false);
        assertEquals(CallCardModel.Kind.INCOMING, u.kind);
        assertFalse(u.commands);
        assertEquals(CallCardModel.ANSWER_IN_AA, u.hint());

        CallCardModel.Ui a = merge(false, false, EngineState.PHONE_CALL_NONE, 0, CallState.ACTIVE, false);
        assertEquals(CallCardModel.Kind.ACTIVE, a.kind);
        assertFalse(a.commands);
        assertEquals(CallCardModel.ANSWER_IN_AA, a.hint());
    }

    // ------------------------------------------------------------------ chave PHONE_STATUS_ENABLED (C18): desligada = só o Bluetooth

    @Test public void chaveDesligadaIgnoraOsDadosDoAa() {
        // o AA diz INCOMING, o BT diz IDLE: desligada, o canal do AA NÃO é fonte
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, false, EngineState.PHONE_STATE_INCOMING, 9, CallState.IDLE, true));
        // e a identidade do AA nunca vaza com a chave desligada
        CallCardModel.Ui u = merge(false, false, EngineState.PHONE_STATE_INCOMING, 9, CallState.RINGING, true);
        assertEquals(CallCardModel.Kind.INCOMING, u.kind);
        assertEquals("", u.name);
        assertEquals("", u.number);
        assertEquals("", u.photoPath);
        assertEquals(0, u.seconds);
        assertTrue("só o estado Bluetooth: ele confirma, os botões existem", u.commands);
    }

    @Test public void bluetoothSozinhoSemDadosDoAaMostraAChamadaSemIdentidade() {
        // chave LIGADA, mas o telefone não mandou chamada nenhuma (PHONE_CALL_NONE): o BT sozinho sustenta o cartão
        CallCardModel.Ui u = merge(false, true, EngineState.PHONE_CALL_NONE, 0, CallState.RINGING, true);
        assertTrue(u.visible());
        assertEquals(CallCardModel.Kind.INCOMING, u.kind);
        assertEquals("Chamada entrando", u.title());   // sem nome/número: o rótulo do estado, nunca um "desconhecido"
        assertEquals("", u.line2());
        assertTrue(u.commands);

        CallCardModel.Ui d = merge(false, true, EngineState.PHONE_CALL_NONE, 0, CallState.DIALING, true);
        assertEquals(CallCardModel.Kind.OUTGOING, d.kind);
        assertEquals("Chamando…", d.statusText());
        assertEquals("Encerrar", d.hangupLabel());
    }

    // ------------------------------------------------------------------ estados defensivos do AA: nunca são chamada

    @Test public void estadosAaDefensivosNaoSaoChamada() {
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, true, EngineState.PHONE_STATE_UNKNOWN, 0, CallState.IDLE, true));
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, true, EngineState.PHONE_STATE_INACTIVE, 0, CallState.IDLE, true));
        // sem o canal do AA qualquer estado é ignorado
        assertEquals(CallCardModel.Ui.HIDDEN, merge(false, false, 99, 0, CallState.IDLE, true));
    }

    // ------------------------------------------------------------------ tipos, títulos e rótulos da fusão

    @Test public void tiposRotulosETitulosDaFusao() {
        // ON_HOLD sem confirmação do BT: em espera, encerrar é o único comando do cartão
        CallCardModel.Ui h = merge(false, true, EngineState.PHONE_STATE_ON_HOLD, 12, CallState.IDLE, true);
        assertEquals(CallCardModel.Kind.HELD, h.kind);
        assertEquals("Chamada em espera", h.statusText());
        assertEquals("Encerrar", h.hangupLabel());
        assertFalse(h.incoming());

        // CONFERENCED/MUTED são "em chamada"; duração viaja com a identidade do AA
        CallCardModel.Ui m = merge(false, true, EngineState.PHONE_STATE_MUTED, 62, CallState.IDLE, true);
        assertEquals(CallCardModel.Kind.ACTIVE, m.kind);
        assertEquals(62, m.seconds);
        assertEquals(NAME, m.title());
        assertEquals(NUMBER, m.line2());

        // só o número: o número é o título, sem linha secundária
        CallCardModel.Ui n = CallCardModel.merge(false, true, EngineState.PHONE_STATE_IN_CALL, 0, "", NUMBER, "", CallState.IDLE, true);
        assertEquals(NUMBER, n.title());
        assertEquals("", n.line2());

        // nulls viram vazios: nunca estoura e nunca mostra "null"
        CallCardModel.Ui z = CallCardModel.merge(false, true, EngineState.PHONE_STATE_IN_CALL, -3, null, null, null, null, true);
        assertEquals(CallCardModel.Kind.ACTIVE, z.kind);
        assertEquals("", z.name);
        assertEquals("", z.number);
        assertEquals("", z.photoPath);
        assertEquals("duração negativa nunca vira número negativo", 0, z.seconds);
    }

    // ------------------------------------------------------------------ espelhos: os AA_* batem com o contrato do motor (C18)

    @Test public void espelhosBatemComOContratoDoMotor() {
        assertEquals(EngineState.PHONE_CALL_NONE, CallCardModel.AA_NONE);
        assertEquals(EngineState.PHONE_STATE_UNKNOWN, CallCardModel.AA_UNKNOWN);
        assertEquals(EngineState.PHONE_STATE_IN_CALL, CallCardModel.AA_IN_CALL);
        assertEquals(EngineState.PHONE_STATE_ON_HOLD, CallCardModel.AA_ON_HOLD);
        assertEquals(EngineState.PHONE_STATE_INACTIVE, CallCardModel.AA_INACTIVE);
        assertEquals(EngineState.PHONE_STATE_INCOMING, CallCardModel.AA_INCOMING);
        assertEquals(EngineState.PHONE_STATE_CONFERENCED, CallCardModel.AA_CONFERENCED);
        assertEquals(EngineState.PHONE_STATE_MUTED, CallCardModel.AA_MUTED);
    }

    // ------------------------------------------------------------------ igualdade: só a MUDANÇA REAL repinta

    @Test public void iguaisDiferemSoNoQueMudou() {
        CallCardModel.Ui a = merge(false, true, EngineState.PHONE_STATE_IN_CALL, 10, CallState.ACTIVE, true);
        assertEquals(a, merge(false, true, EngineState.PHONE_STATE_IN_CALL, 10, CallState.ACTIVE, true));
        assertEquals(a.hashCode(), merge(false, true, EngineState.PHONE_STATE_IN_CALL, 10, CallState.ACTIVE, true).hashCode());
        assertFalse(a.equals(merge(false, true, EngineState.PHONE_STATE_IN_CALL, 11, CallState.ACTIVE, true)));   // duração
        assertFalse(a.equals(merge(false, true, EngineState.PHONE_STATE_IN_CALL, 10, CallState.ACTIVE, false)));  // confirmação
        // tipo: com o Bluetooth confirmado o tipo vem do carro (regra do merge), então a mudança de tipo vem do Bluetooth
        assertFalse(a.equals(merge(false, true, EngineState.PHONE_STATE_IN_CALL, 10, CallState.RINGING, true)));
        assertFalse(a.equals(CallCardModel.Ui.HIDDEN));
    }
}
