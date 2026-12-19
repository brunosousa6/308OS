package br.os308.shell.widget;

import java.util.List;

import br.os308.shell.link.MessageCardPolicy;
import br.os308.shell.link.MessageInbox;

/**
 * Modelo puro do cartão do WhatsApp na Home (C14/C16): decide o que o {@link MessageCard} mostra. Sem Android. Quem decide se
 * o texto pode aparecer é só o {@link MessageCardPolicy} (parado = texto; em movimento ou sem velocidade confiável = nome e
 * quantidade; ré = nada). Em NAME_ONLY este modelo NUNCA toca o texto da mensagem: o campo {@code line} vira "N mensagens novas",
 * e a view o sobrescreve no mesmo quadro (o texto não fica escondido na view, é trocado).
 *
 * <p>Nome, número e texto só existem aqui em memória, para a tela; nunca vão para log, caixa-preta, exportação ou Git.
 * "Enviada ao celular" só quando o pacote saiu; o protocolo não confirma entrega, então a palavra "entregue" não existe aqui.
 */
public final class MessageCardModel {
    private MessageCardModel() { }

    /** Conversa "recente" (a partir da última mensagem). Passou disso, o cartão devolve o lugar à "Minha viagem". */
    public static final long RECENT_MS = 10 * 60_000L;
    /** Velocidade conta como fresca com até 3 s (C14). */
    public static final long SPEED_FRESH_MS = 3_000L;
    public static final int MAX_QUICK = 2;

    /** Resultado do último pedido de resposta pronta. */
    public enum Notice { NONE, SENDING, SENT, FAILED, NO_LINK }

    /** O que o primeiro botão faz. */
    public enum Listen { LISTEN, STOP, OPEN_AA }

    public static final String TEXT_SENDING = "Enviando ao celular...", TEXT_SENT = "Enviada ao celular",
            TEXT_FAILED = "Não foi possível enviar. Nada foi reenviado.", TEXT_NO_LINK = "Celular desconectado. Não enviada.";

    /** Idade efetiva da velocidade: a do dado mais o tempo desde o último update do modelo da Home. */
    public static boolean speedFresh(long ageMs, long sinceUpdateMs) {
        return ageMs >= 0 && sinceUpdateMs >= 0 && ageMs + sinceUpdateMs <= SPEED_FRESH_MS;
    }

    /**
     * Nível do cartão. Velocidade simulada, ausente, vencida ou NaN conta como "em movimento": o texto só aparece com velocidade
     * REAL, fresca e abaixo do limite do {@link MessageCardPolicy}. {@code textParked=false} (opção do usuário) nunca passa de nome.
     */
    public static MessageCardPolicy.Level level(boolean reversing, boolean inCall, Double speedKmh, long speedAgeMs,
                                                 long sinceUpdateMs, boolean speedSimulated, boolean textParked) {
        boolean fresh = !speedSimulated && speedFresh(speedAgeMs, sinceUpdateMs);
        MessageCardPolicy.Level l = MessageCardPolicy.level(reversing, inCall, speedSimulated ? null : speedKmh, fresh, false);
        return l == MessageCardPolicy.Level.FULL && !textParked ? MessageCardPolicy.Level.NAME_ONLY : l;
    }

    /** O que desenhar. Imutável; {@link #equals} permite pular o redesenho quando nada mudou. */
    public static final class Ui {
        public static final Ui HIDDEN = new Ui(false, MessageCardPolicy.Level.HIDDEN, "", "", "", "", Listen.LISTEN, new String[0], false, false, "");

        public final boolean visible;
        public final MessageCardPolicy.Level level;
        /** Linha de cima: "WhatsApp · parado" ou o resultado do envio. */
        public final String header;
        public final String initial, title, line;
        public final Listen listen;
        /** Respostas prontas (0 a 2); vazio = botões escondidos. */
        public final String[] quick;
        /** Os botões de resposta valem (id de resposta ainda não usado e nada em envio). */
        public final boolean repliesEnabled;
        /** "Responder por voz" (no lugar das respostas prontas). */
        public final boolean voiceReply;
        /** Conversa em foco (id do Android); vazio sem conversa. */
        public final String chatId;

        Ui(boolean visible, MessageCardPolicy.Level level, String header, String initial, String title, String line, Listen listen,
           String[] quick, boolean repliesEnabled, boolean voiceReply, String chatId) {
            this.visible = visible; this.level = level; this.header = header; this.initial = initial; this.title = title;
            this.line = line; this.listen = listen; this.quick = quick; this.repliesEnabled = repliesEnabled;
            this.voiceReply = voiceReply; this.chatId = chatId;
        }

        public boolean hasChat() { return !chatId.isEmpty(); }

        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Ui)) return false;
            Ui u = (Ui) o;
            return visible == u.visible && level == u.level && header.equals(u.header) && initial.equals(u.initial) && title.equals(u.title)
                    && line.equals(u.line) && listen == u.listen && java.util.Arrays.equals(quick, u.quick)
                    && repliesEnabled == u.repliesEnabled && voiceReply == u.voiceReply && chatId.equals(u.chatId);
        }

        @Override public int hashCode() { return header.hashCode() * 31 + title.hashCode(); }
    }

    /**
     * @param chats        conversas, a mais nova primeiro ({@link MessageInbox#chats})
     * @param level        já calculado (ver {@link #level}); HIDDEN = ré = nada
     * @param allowMoving  usuário permitiu resposta pronta em movimento (hoje sempre false: sem chave no app)
     * @param replies      respostas prontas já higienizadas (PhoneScreenModel.replies)
     * @param voiceMissing a medida do C15 achou o motor de voz sem pt-BR: o botão vira "Abrir no Android Auto"
     * @param speaking     a leitura em voz alta está em curso: o botão vira "Parar"
     */
    public static Ui build(List<MessageInbox.Chat> chats, long nowMono, MessageCardPolicy.Level level, boolean allowMoving,
                           Notice notice, List<String> replies, boolean voiceMissing, boolean speaking) {
        if (level == MessageCardPolicy.Level.HIDDEN) return Ui.HIDDEN;
        MessageInbox.Chat c = chats == null || chats.isEmpty() ? null : chats.get(0);
        if (c != null && (nowMono - c.atMono > RECENT_MS || nowMono < c.atMono)) c = null;
        String noticeText = noticeText(notice);
        if (c == null) {
            if (notice == Notice.NONE) return Ui.HIDDEN;
            // enlace caiu logo depois do toque: a caixa foi limpa, mas o resultado do envio ainda precisa aparecer
            return new Ui(true, level, noticeText, "W", "WhatsApp", "", Listen.LISTEN, new String[0], false, false, "");
        }
        boolean full = level == MessageCardPolicy.Level.FULL;
        String header = notice != Notice.NONE ? noticeText : full ? "WhatsApp · parado" : "WhatsApp · em movimento";
        String line;
        if (full) {
            MessageInbox.Line l = c.last();
            line = c.group && !l.sender.isEmpty() ? l.sender + ": " + l.text : l.text;
        } else {
            int n = c.lines.size();
            int others = Math.max(0, countRecent(chats, nowMono) - 1);
            line = (n == 1 ? "1 mensagem nova" : n + " mensagens novas") + (others > 0 ? " · +" + others + (others == 1 ? " conversa" : " conversas") : "");
        }
        String[] quick = MessageCardPolicy.canQuickReply(level, allowMoving) ? pick(replies) : new String[0];
        Listen listen = speaking ? Listen.STOP : voiceMissing ? Listen.OPEN_AA : Listen.LISTEN;
        boolean enabled = c.replyId != null && notice != Notice.SENDING;
        return new Ui(true, level, header, initial(c.title), c.title, line, listen, quick, enabled, quick.length == 0, c.id);
    }

    private static int countRecent(List<MessageInbox.Chat> chats, long now) {
        int n = 0;
        for (MessageInbox.Chat x : chats) if (now >= x.atMono && now - x.atMono <= RECENT_MS) n++;
        return n;
    }

    private static String[] pick(List<String> replies) {
        if (replies == null) return new String[0];
        int n = 0;
        String[] r = new String[MAX_QUICK];
        for (String s : replies) {
            if (s == null || s.trim().isEmpty()) continue;
            r[n++] = s;
            if (n == MAX_QUICK) break;
        }
        return n == MAX_QUICK ? r : java.util.Arrays.copyOf(r, n);
    }

    /** Primeira letra do nome, sem partir emoji; vazio vira "?". */
    public static String initial(String title) {
        if (title == null || title.trim().isEmpty()) return "?";
        String t = title.trim();
        int cp = Character.toUpperCase(t.codePointAt(0));
        return new String(Character.toChars(cp));
    }

    public static String noticeText(Notice n) {
        switch (n) {
            case SENDING: return TEXT_SENDING;
            case SENT: return TEXT_SENT;
            case FAILED: return TEXT_FAILED;
            case NO_LINK: return TEXT_NO_LINK;
            default: return "";
        }
    }
}
