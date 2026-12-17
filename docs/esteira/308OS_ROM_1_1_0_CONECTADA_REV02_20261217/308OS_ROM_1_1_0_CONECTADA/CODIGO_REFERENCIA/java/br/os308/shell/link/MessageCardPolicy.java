package br.os308.shell.link;

/** O que o cartão do WhatsApp pode mostrar e fazer agora. Lógica pura; dado de velocidade ausente ou velho = em movimento. */
public final class MessageCardPolicy {
    private MessageCardPolicy() { }

    /** FULL = texto e respostas; NAME_ONLY = só quem mandou + Ouvir/Responder por voz; HIDDEN = nada (ré). */
    public enum Level { HIDDEN, NAME_ONLY, FULL }

    public static final double STOPPED_KMH = 3;

    public static Level level(boolean reversing, boolean inCall, Double speedKmh, boolean speedFresh, boolean passengerOrPrivate) {
        if (reversing) return Level.HIDDEN;
        if (inCall || passengerOrPrivate) return Level.NAME_ONLY;
        if (speedKmh == null || !speedFresh || speedKmh.isNaN() || speedKmh > STOPPED_KMH) return Level.NAME_ONLY;
        return Level.FULL;
    }

    /** Leitura em voz alta só por toque ou com a opção ligada; nunca em ré ou chamada. */
    public static boolean canSpeak(boolean reversing, boolean inCall, boolean userTapped, boolean autoRead) {
        return !reversing && !inCall && (userTapped || autoRead);
    }

    /** Respostas prontas: um toque, permitido em movimento só se o usuário ligou; texto livre, só parado. */
    public static boolean canQuickReply(Level level, boolean allowMoving) {
        return level == Level.FULL || (level == Level.NAME_ONLY && allowMoving);
    }

    public static String spoken(MessageInbox.Chat c) {
        MessageInbox.Line l = c.last();
        return c.group ? l.sender + ", no grupo " + c.title + ", disse: " + l.text : "Mensagem de " + c.title + ": " + l.text;
    }
}
