package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import br.os308.shell.core.UiTokens;
import br.os308.shell.link.KdePacket;
import br.os308.shell.link.MessageCardPolicy.Level;
import br.os308.shell.link.MessageInbox;
import br.os308.shell.widget.MessageCard;
import br.os308.shell.widget.MessageCardModel;
import br.os308.shell.widget.MessageCardModel.Listen;
import br.os308.shell.widget.MessageCardModel.Notice;

/** C14/C16: modelo do cartão do WhatsApp. Nomes e textos abaixo são fictícios (SIMULADO); nada disto é do celular real. */
public class MessageCardModelTest {
    private static final String SIM_TEXT = "Mensagem SIMULADA: o portão está aberto";
    private static final List<String> REPLIES = Arrays.asList("Já estou chegando", "Te ligo já", "Terceira", "Quarta");
    private static final long T0 = 1_000_000L;

    private static KdePacket notification(String key, String title, String text, boolean group, String replyId, int lines) {
        KdePacket p = new KdePacket(KdePacket.NOTIFICATION).put("id", "0|com.whatsapp|" + key + "|sim|1").put("title", title);
        if (replyId != null) p.put("requestReplyId", replyId);
        if (group) p.put("groupName", title);
        List<Object> conv = new ArrayList<>();
        for (int i = 0; i < lines; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sender", group ? "Ana SIMULADA" : title);
            m.put("content", i == lines - 1 ? text : "linha " + i);
            conv.add(m);
        }
        p.put("conversation", conv);
        return p;
    }

    private static MessageInbox inbox(String title, String text, boolean group, int lines) {
        MessageInbox in = new MessageInbox();
        in.accept(notification("1", title, text, group, "rid-1", lines), T0);
        return in;
    }

    private static MessageCardModel.Ui build(MessageInbox in, long now, Level level, Notice n) {
        return MessageCardModel.build(in.chats(now), now, level, false, n, REPLIES, false, false);
    }

    @Test public void paradoMostraOTextoEAteDuasFrasesProntas() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 2);
        MessageCardModel.Ui u = build(in, T0 + 1000, Level.FULL, Notice.NONE);
        assertTrue(u.visible);
        assertEquals(SIM_TEXT, u.line);
        assertEquals("WhatsApp · parado", u.header);
        assertEquals("C", u.initial);
        assertEquals(2, u.quick.length);
        assertEquals("Já estou chegando", u.quick[0]);
        assertEquals("Te ligo já", u.quick[1]);
        assertTrue(u.repliesEnabled);
        assertFalse(u.voiceReply);
    }

    @Test public void entrouEmMovimentoComTextoAbertoOTextoSomeNoProximoQuadro() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 2);
        MessageCardModel.Ui parado = build(in, T0 + 1000, Level.FULL, Notice.NONE);
        assertTrue(parado.line.contains("portão"));
        MessageCardModel.Ui andando = build(in, T0 + 1250, Level.NAME_ONLY, Notice.NONE);
        assertEquals("2 mensagens novas", andando.line);
        assertFalse("nenhum campo do modelo guarda o texto", andando.line.contains("portão") || andando.header.contains("portão")
                || andando.title.contains("portão"));
        assertEquals("WhatsApp · em movimento", andando.header);
        assertEquals("sem respostas prontas em movimento", 0, andando.quick.length);
        assertTrue("em movimento: responder por voz no lugar", andando.voiceReply);
        assertEquals("Contato SIMULADO", andando.title);
    }

    @Test public void umaMensagemEOutrasConversasContam() {
        MessageInbox in = new MessageInbox();
        in.accept(notification("1", "Contato A SIMULADO", "a", false, "r1", 1), T0);
        in.accept(notification("2", "Contato B SIMULADO", "b", false, "r2", 1), T0 + 10);
        MessageCardModel.Ui u = build(in, T0 + 20, Level.NAME_ONLY, Notice.NONE);
        assertEquals("1 mensagem nova · +1 conversa", u.line);
        assertEquals("a mais nova em foco", "Contato B SIMULADO", u.title);
    }

    @Test public void reNaoMostraNada() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        MessageCardModel.Ui u = build(in, T0 + 100, Level.HIDDEN, Notice.SENT);
        assertFalse(u.visible);
        assertEquals("", u.line);
        assertEquals("", u.title);
    }

    @Test public void politicaDeVelocidadeFrescaRealEAbaixoDoLimite() {
        // parado, real, fresco: texto
        assertEquals(Level.FULL, MessageCardModel.level(false, false, 0.0, 500, 0, false, true));
        // 3 s é o limite de frescor
        assertEquals(Level.FULL, MessageCardModel.level(false, false, 0.0, 2000, 1000, false, true));
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, false, 0.0, 2000, 1001, false, true));
        // sem velocidade, simulada, em movimento, chamada: nome e quantidade
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, false, null, 0, 0, false, true));
        assertEquals("simulado nunca vira texto liberado", Level.NAME_ONLY, MessageCardModel.level(false, false, 0.0, 0, 0, true, true));
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, false, 40.0, 0, 0, false, true));
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, false, Double.NaN, 0, 0, false, true));
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, true, 0.0, 0, 0, false, true));
        // opção "texto só parado" desligada: nunca passa de nome
        assertEquals(Level.NAME_ONLY, MessageCardModel.level(false, false, 0.0, 0, 0, false, false));
        // ré vence tudo
        assertEquals(Level.HIDDEN, MessageCardModel.level(true, false, 0.0, 0, 0, false, true));
    }

    @Test public void emojiNomeLongoEGrupoNaoQuebramOCartao() {
        MessageInbox in = new MessageInbox();
        String longName = "Grupo SIMULADO da família e dos amigos do condomínio do bairro e arredores de toda a cidade";
        in.accept(notification("g", longName, "😀😀 oi de todos " + SIM_TEXT, true, "rg", 3), T0);
        MessageCardModel.Ui u = build(in, T0 + 5, Level.FULL, Notice.NONE);
        assertTrue("grupo: remetente antes do texto", u.line.startsWith("Ana SIMULADA: "));
        assertTrue(u.title.length() <= 60);   // o inbox já corta em 60: a view só faz a reticência
        assertEquals("G", u.initial);
        assertEquals("😀", MessageCardModel.initial("😀 Ana"));   // um par substituto inteiro, sem partir
        assertEquals("É", MessageCardModel.initial("érica"));
        assertEquals("?", MessageCardModel.initial("   "));
        assertEquals("?", MessageCardModel.initial(null));
    }

    @Test public void idDeRespostaValeUmaVezEBotoesDesabilitam() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        String chatId = in.chats(T0 + 1).get(0).id;
        assertTrue(build(in, T0 + 1, Level.FULL, Notice.NONE).repliesEnabled);
        assertNotNull(in.takeReplyId(chatId));
        MessageCardModel.Ui u = build(in, T0 + 2, Level.FULL, Notice.NONE);
        assertFalse("sem id: botões desabilitados até chegar mensagem nova", u.repliesEnabled);
        assertEquals("os botões continuam na tela, só desabilitados", 2, u.quick.length);
        in.accept(notification("1", "Contato SIMULADO", "outra SIMULADA", false, "rid-2", 1), T0 + 3);
        assertTrue("mensagem nova traz id novo", build(in, T0 + 4, Level.FULL, Notice.NONE).repliesEnabled);
    }

    @Test public void duranteOEnvioOsBotoesFicamDesabilitadosETextoDizEnviando() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        MessageCardModel.Ui u = build(in, T0 + 1, Level.FULL, Notice.SENDING);
        assertFalse(u.repliesEnabled);
        assertEquals(MessageCardModel.TEXT_SENDING, u.header);
    }

    @Test public void enviadaSoComPacoteSaidoENuncaEntregue() {
        for (Notice n : Notice.values()) {
            String t = MessageCardModel.noticeText(n).toLowerCase();
            assertFalse("o protocolo não confirma entrega: " + n, t.contains("entregue") || t.contains("entregu"));
        }
        assertEquals("Enviada ao celular", MessageCardModel.noticeText(Notice.SENT));
        assertEquals("Enviada ao celular", MessageCardModel.TEXT_SENT);
        assertTrue(MessageCardModel.TEXT_FAILED.contains("Nada foi reenviado"));
        assertTrue(MessageCardModel.TEXT_NO_LINK.contains("não enviada") || MessageCardModel.TEXT_NO_LINK.contains("Não enviada"));
    }

    @Test public void enlaceCaiuDepoisDoToqueAindaMostraAFalhaSemConversa() {
        // a caixa foi limpa quando o enlace caiu: sem conversa, mas o resultado do envio precisa aparecer
        MessageCardModel.Ui u = MessageCardModel.build(Collections.<MessageInbox.Chat>emptyList(), T0, Level.NAME_ONLY, false,
                Notice.FAILED, REPLIES, false, false);
        assertTrue(u.visible);
        assertEquals(MessageCardModel.TEXT_FAILED, u.header);
        assertFalse(u.hasChat());
        assertEquals("nenhum botão de resposta sem conversa", 0, u.quick.length);
        assertFalse(MessageCardModel.build(Collections.<MessageInbox.Chat>emptyList(), T0, Level.NAME_ONLY, false, Notice.NONE,
                REPLIES, false, false).visible);
    }

    @Test public void conversaVelhaDevolveOLugarAViagem() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        assertTrue(build(in, T0 + MessageCardModel.RECENT_MS, Level.FULL, Notice.NONE).visible);
        assertFalse(build(in, T0 + MessageCardModel.RECENT_MS + 1, Level.FULL, Notice.NONE).visible);
    }

    @Test public void botaoOuvirTrocaConformeAVoz() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        assertEquals(Listen.LISTEN, MessageCardModel.build(in.chats(T0), T0, Level.FULL, false, Notice.NONE, REPLIES, false, false).listen);
        assertEquals("sem voz pt-BR (D2): abre o Android Auto", Listen.OPEN_AA,
                MessageCardModel.build(in.chats(T0), T0, Level.FULL, false, Notice.NONE, REPLIES, true, false).listen);
        assertEquals(Listen.STOP, MessageCardModel.build(in.chats(T0), T0, Level.FULL, false, Notice.NONE, REPLIES, false, true).listen);
    }

    @Test public void semRespostasConfiguradasOferecePorVozMesmoParado() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        MessageCardModel.Ui u = MessageCardModel.build(in.chats(T0), T0, Level.FULL, false, Notice.NONE,
                Collections.<String>emptyList(), false, false);
        assertEquals(0, u.quick.length);
        assertTrue(u.voiceReply);
    }

    @Test public void modeloIgualNaoRedesenha() {
        MessageInbox in = inbox("Contato SIMULADO", SIM_TEXT, false, 1);
        assertEquals(build(in, T0 + 1, Level.FULL, Notice.NONE), build(in, T0 + 2, Level.FULL, Notice.NONE));
    }

    @Test public void letrasEBotoesDoCartaoRespeitamOMinimoDeDirigir() {
        for (int sp : MessageCard.DRIVE_NOTE_SP) assertTrue(sp >= UiTokens.DRIVE_FONT_NOTE);
        for (int sp : MessageCard.DRIVE_TEXT_SP) assertTrue(sp >= UiTokens.DRIVE_FONT_TEXT);
        assertTrue(MessageCard.BUTTON_DP >= UiTokens.DRIVE_TOUCH);
    }
}
