package br.os308.shell.link;

import static br.os308.shell.link.MessageCardPolicy.Level.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class MessageCardPolicyTest {
    @Test public void soMostraTextoParadoComVelocidadeFresca() {
        assertEquals(FULL, MessageCardPolicy.level(false, false, 0.0, true, false));
        assertEquals(NAME_ONLY, MessageCardPolicy.level(false, false, 40.0, true, false));
        assertEquals("sem velocidade = em movimento", NAME_ONLY, MessageCardPolicy.level(false, false, null, true, false));
        assertEquals("velocidade velha = em movimento", NAME_ONLY, MessageCardPolicy.level(false, false, 0.0, false, false));
        assertEquals(NAME_ONLY, MessageCardPolicy.level(false, false, 0.0, true, true));
    }

    @Test public void reEscondeEChamadaReduz() {
        assertEquals(HIDDEN, MessageCardPolicy.level(true, false, 0.0, true, false));
        assertEquals(NAME_ONLY, MessageCardPolicy.level(false, true, 0.0, true, false));
        assertFalse(MessageCardPolicy.canSpeak(true, false, true, true));
        assertFalse(MessageCardPolicy.canSpeak(false, true, true, true));
        assertFalse("sem toque e sem opção não fala", MessageCardPolicy.canSpeak(false, false, false, false));
    }

    @Test public void respostaProntaEmMovimentoSoComOpcao() {
        assertTrue(MessageCardPolicy.canQuickReply(FULL, false));
        assertFalse(MessageCardPolicy.canQuickReply(NAME_ONLY, false));
        assertTrue(MessageCardPolicy.canQuickReply(NAME_ONLY, true));
        assertFalse(MessageCardPolicy.canQuickReply(HIDDEN, true));
    }
}
