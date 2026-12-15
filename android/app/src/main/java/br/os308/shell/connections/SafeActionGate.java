package br.os308.shell.connections;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Porta única das ações com risco na tela Conexões e no 308 Audio (contrato ROM 0.9). Puro: recebe o contexto, devolve
 * permitido/negado e a chave do motivo. Falha fechada: contexto desconhecido (velocidade, chamada, ré) nega ação de risco.
 *
 * <p>Restrições do contrato: {@code NO_UNPROVEN_SPP_INDEX_DISCONNECT} (nenhum {@code SppDisConnect}/{@code AT#VH} por índice
 * sem método provado), {@code NO_DAEMON_RESTART_DURING_CALL_OR_DRIVING}. Em produção o conjunto de métodos provados é vazio:
 * as ações de recuperação do Bluetooth ficam indisponíveis até haver prova em campo.
 */
public final class SafeActionGate {
    public enum Action {
        /** Nova tentativa de conexão OBD pelo app. */
        OBD_RECONNECT,
        /** Desconectar uma instância SPP pela pilha NWD (BTFeature tx 48 / AT#VH). */
        BT_SPP_INSTANCE_RELEASE,
        /** Reiniciar o daemon GOC/serviço BT da NWD. */
        BT_STACK_RESTART,
        /** Desconectar o telefone. */
        PHONE_DISCONNECT,
        /** Escrever controle de áudio nativo (SettingFeature tx 6). */
        AUDIO_NATIVE_WRITE,
        /** Ligar/alterar efeito digital (Bass Boost/EQ/preamp) da mídia. */
        AUDIO_DSP_CHANGE
    }

    /** Tri-estado: null = desconhecido. */
    public static final class Context {
        public final Boolean driving;
        public final Boolean callActive;
        public final Boolean reverse;
        public final boolean userConfirmed;
        /** Estado atual do OBD (para não oferecer laço de reconexão com SPP preso). */
        public final ConnectionState obdState;

        public Context(Boolean driving, Boolean callActive, Boolean reverse, boolean userConfirmed, ConnectionState obdState) {
            this.driving = driving;
            this.callActive = callActive;
            this.reverse = reverse;
            this.userConfirmed = userConfirmed;
            this.obdState = obdState == null ? ConnectionState.UNKNOWN : obdState;
        }
    }

    public static final class Decision {
        public final boolean allowed;
        /** Chave do motivo (para a UI); "ok" quando permitido. */
        public final String reasonKey;
        /** A ação exige confirmação explícita do usuário antes de executar. */
        public final boolean needsConfirmation;

        Decision(boolean allowed, String reasonKey, boolean needsConfirmation) {
            this.allowed = allowed;
            this.reasonKey = reasonKey;
            this.needsConfirmation = needsConfirmation;
        }
    }

    private final Set<Action> provenMethods;

    private SafeActionGate(Set<Action> proven) {
        this.provenMethods = Collections.unmodifiableSet(proven.isEmpty() ? EnumSet.noneOf(Action.class) : EnumSet.copyOf(proven));
    }

    /** Produção: nenhuma ação de recuperação do Bluetooth tem método provado. */
    public static SafeActionGate production() { return new SafeActionGate(EnumSet.noneOf(Action.class)); }

    /** Para testes e para quando houver prova registrada (ADR + campo). */
    public static SafeActionGate withProven(Set<Action> proven) { return new SafeActionGate(proven); }

    public boolean isProven(Action a) { return provenMethods.contains(a); }

    public Decision check(Action a, Context c) {
        if (a == null || c == null) return deny("gate_sem_contexto");
        switch (a) {
            case OBD_RECONNECT:
                if (c.obdState == ConnectionState.SPP_STUCK) return deny("obd_spp_preso_sem_laco");
                if (!Boolean.FALSE.equals(c.callActive)) return deny(c.callActive == null ? "chamada_desconhecida" : "chamada_ativa");
                return allow(false);
            case BT_SPP_INSTANCE_RELEASE:
            case BT_STACK_RESTART:
                if (!isProven(a)) return deny("metodo_nao_provado");
                if (!Boolean.FALSE.equals(c.driving)) return deny(c.driving == null ? "conducao_desconhecida" : "em_movimento");
                if (!Boolean.FALSE.equals(c.callActive)) return deny(c.callActive == null ? "chamada_desconhecida" : "chamada_ativa");
                if (!Boolean.FALSE.equals(c.reverse)) return deny(c.reverse == null ? "re_desconhecida" : "re_ativa");
                if (!c.userConfirmed) return new Decision(false, "confirmar", true);
                return allow(true);
            case PHONE_DISCONNECT:
                // chamada desconhecida (null) conta como possível chamada: exige confirmação, como se estivesse ativa
                if (c.callActive == null && !c.userConfirmed) return new Decision(false, "confirmar_chamada_desconhecida", true);
                if (Boolean.TRUE.equals(c.callActive) && !c.userConfirmed) return new Decision(false, "confirmar_interrompe_chamada", true);
                return allow(!Boolean.FALSE.equals(c.callActive));
            case AUDIO_NATIVE_WRITE:
            case AUDIO_DSP_CHANGE:
                if (!Boolean.FALSE.equals(c.callActive)) return deny(c.callActive == null ? "chamada_desconhecida" : "chamada_ativa");
                if (!Boolean.FALSE.equals(c.reverse)) return deny(c.reverse == null ? "re_desconhecida" : "re_ativa");
                return allow(false);
            default:
                return deny("acao_desconhecida");
        }
    }

    private static Decision allow(boolean confirmed) { return new Decision(true, "ok", confirmed); }

    private static Decision deny(String key) { return new Decision(false, key, false); }
}
