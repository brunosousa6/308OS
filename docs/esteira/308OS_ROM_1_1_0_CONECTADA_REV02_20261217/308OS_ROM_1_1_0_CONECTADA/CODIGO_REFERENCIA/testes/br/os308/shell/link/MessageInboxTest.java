package br.os308.shell.link;

import static org.junit.Assert.*;

import org.junit.Test;

public class MessageInboxTest {
    private static final String KEY = "0|com.whatsapp|1|abc|10234";

    private static KdePacket msg(String key, String title, String text, String extra) {
        return KdePacket.parse("{\"id\":1,\"type\":\"kdeconnect.notification\",\"body\":{\"id\":" + Json.write(key) + ",\"appName\":\"WhatsApp\",\"title\":"
                + Json.write(title) + ",\"text\":" + Json.write(text) + ",\"requestReplyId\":\"r1\"" + extra + "}}");
    }

    @Test public void mensagemNovaERepetida() {
        MessageInbox b = new MessageInbox();
        assertNotNull(b.accept(msg(KEY, "Ana", "Oi", ""), 10));
        assertNull("repetição não anuncia de novo", b.accept(msg(KEY, "Ana", "Oi", ""), 20));
        assertNotNull(b.accept(msg(KEY, "Ana", "Chegou?", ""), 30));
        assertEquals(1, b.chats(40).size());
    }

    @Test public void outroAppComNomeWhatsAppERecusado() {
        MessageInbox b = new MessageInbox();
        assertNull(b.accept(msg("0|com.golpe.app|1|abc|1", "Ana", "Oi", ""), 1));
        assertNull(b.accept(msg("sem-formato", "Ana", "Oi", ""), 1));
        assertTrue(b.chats(2).isEmpty());
    }

    @Test public void grupoUsaConversaEAutor() {
        MessageInbox b = new MessageInbox();
        MessageInbox.Chat c = b.accept(msg(KEY, "Obra", "Léo: chego 10h",
                ",\"groupName\":\"Obra\",\"conversation\":[{\"sender\":\"Bia\",\"content\":\"e aí\"},{\"sender\":\"Léo\",\"content\":\"chego 10h\"}]"), 1);
        assertTrue(c.group);
        assertEquals("Léo", c.last().sender);
        assertEquals("Léo, no grupo Obra, disse: chego 10h", MessageCardPolicy.spoken(c));
    }

    @Test public void silenciosaEntraSemAnunciar() {
        MessageInbox b = new MessageInbox();
        assertNull(b.accept(msg(KEY, "Ana", "Oi", ",\"silent\":true"), 1));
        assertEquals(1, b.chats(2).size());
    }

    @Test public void cancelarExpirarELimitar() {
        MessageInbox b = new MessageInbox();
        for (int i = 0; i < 9; i++) b.accept(msg("0|com.whatsapp|1|t" + i + "|1", "C" + i, "x", ""), i);
        assertEquals(MessageInbox.MAX_CHATS, b.chats(10).size());
        assertEquals("C8", b.chats(10).get(0).title);
        b.accept(KdePacket.parse("{\"type\":\"kdeconnect.notification\",\"body\":{\"id\":\"0|com.whatsapp|1|t8|1\",\"isCancel\":true}}"), 11);
        assertEquals("C7", b.chats(11).get(0).title);
        assertTrue(b.chats(MessageInbox.TTL_MS + 100).isEmpty());
    }

    @Test public void respostaValeUmaVez() {
        MessageInbox b = new MessageInbox();
        b.accept(msg(KEY, "Ana", "Oi", ""), 1);
        assertEquals("r1", b.takeReplyId(KEY));
        assertNull(b.takeReplyId(KEY));
    }

    @Test public void textoHostilFicaLimpo() {
        assertEquals("ab c", MessageInbox.clean("a\u202Eb\nc\u0007", 50));
        String emoji = new String(Character.toChars(0x1F600));
        assertEquals(emoji + emoji, MessageInbox.clean(emoji + emoji + emoji, 2));
    }

    @Test public void conteudoBloqueadoNaoInventaMensagem() {
        KdePacket p = KdePacket.parse("{\"type\":\"kdeconnect.notification\",\"body\":{\"id\":\"" + KEY + "\",\"appName\":\"WhatsApp\"}}");
        assertNull(new MessageInbox().accept(p, 1));
    }
}
