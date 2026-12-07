package br.os308.shell.media;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Intenção de mídia (MEDIA-01): ação + ORIGEM + DESTINO. O destino explícito (AA, RADIO, BLUETOOTH, SESSION) nunca é trocado
 * pelo roteador; só {@link Target#ACTIVE} (controles genéricos e volante) segue a política de fonte ativa
 * ({@link MediaSourcePolicy}). Puro (sem android.*), testável em JVM.
 */
public final class MediaCommand {
    public enum Action { PLAY_PAUSE, PLAY, PAUSE, NEXT, PREVIOUS }

    /** Quem gerou a intenção. */
    public enum Origin {
        /** Controles do cartão do Android Auto (destino sempre AA). */
        CARD_AA,
        /** Cartão de mídia genérico da Home / tela Música (segue a fonte exibida). */
        CARD_GENERIC,
        /** Controles da tela do rádio / do Bluetooth (destino da própria fonte). */
        CARD_RADIO, CARD_BT,
        /** Teclas do volante / físicas (genérico: segue a fonte ativa; nunca abre apps nem acorda fonte parada). */
        STEERING
    }

    public enum Target {
        /** Segue a política de fonte ativa. */
        ACTIVE,
        /** Sessão de mídia local (MediaController). */
        SESSION,
        /** Motor Android Auto embutido. */
        AA,
        /** Rádio NWD (seek/busca; play/pausa abre o app NWD). */
        RADIO,
        /** Bluetooth NWD (A2DP). */
        BLUETOOTH,
        /** Telefone: o botão abre o app de telefone (só a partir de cartões). */
        PHONE,
        /** Tecla de mídia do sistema (último recurso, só cartão genérico sem nenhuma fonte). */
        SYSTEM_KEY
    }

    private static final AtomicLong SEQ = new AtomicLong();

    public final Action action;
    public final Origin origin;
    public final Target target;
    /** Sequência crescente (identidade da intenção para logs e dedupe). */
    public final long seq;

    private MediaCommand(Action action, Origin origin, Target target) {
        this.action = action;
        this.origin = origin;
        this.target = target;
        this.seq = SEQ.incrementAndGet();
    }

    public static MediaCommand of(Action action, Origin origin, Target target) {
        if (action == null || origin == null || target == null) throw new IllegalArgumentException("comando incompleto");
        return new MediaCommand(action, origin, target);
    }

    /** Cartão do AA: destino AA, sempre. */
    public static MediaCommand aaCard(Action a) { return new MediaCommand(a, Origin.CARD_AA, Target.AA); }

    /** Cartão/tela genérica: segue a fonte ativa. */
    public static MediaCommand generic(Action a) { return new MediaCommand(a, Origin.CARD_GENERIC, Target.ACTIVE); }

    /** Volante / tecla física: segue a fonte ativa. */
    public static MediaCommand steering(Action a) { return new MediaCommand(a, Origin.STEERING, Target.ACTIVE); }

    @Override public String toString() { return action + "<-" + origin + "->" + target + "#" + seq; }
}
