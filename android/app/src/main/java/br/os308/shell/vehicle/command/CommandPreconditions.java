package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Avalia pré-condições: devolve um motivo CONCRETO por bloqueio. Vazio = liberado. Desconhecido bloqueia. */
public final class CommandPreconditions {
    private CommandPreconditions() {}

    public static final class Block {
        public final Precondition precondition;
        public final String reason;

        Block(Precondition p, String reason) {
            this.precondition = p;
            this.reason = reason;
        }

        @Override public String toString() { return precondition + ": " + reason; }
    }

    private static void need(List<Block> out, Precondition p, Tri v, Tri want, String unknown, String wrong) {
        if (v == null || v == Tri.UNKNOWN) out.add(new Block(p, unknown));
        else if (v != want) out.add(new Block(p, wrong));
    }

    public static List<Block> evaluate(Set<Precondition> required, VehicleFacts f, RxObserver rx) {
        List<Block> out = new ArrayList<>();
        if (f == null) {
            for (Precondition p : required) out.add(new Block(p, "estado do carro indisponível (sem leitor ligado)"));
            return Collections.unmodifiableList(out);
        }
        for (Precondition p : Precondition.values()) {
            if (!required.contains(p)) continue;
            switch (p) {
                case NWD_IDENTITY_VERIFIED:
                    need(out, p, f.nwdApkIdentityVerified(), Tri.TRUE, "identidade/versão do APK da NWD não verificada",
                            "APK da NWD diferente do analisado (sha256 351d63fc...)");
                    break;
                case BINDER_CONNECTED:
                    need(out, p, f.binderConnected(), Tri.TRUE, "estado do Binder do CanService desconhecido", "Binder do CanService desconectado");
                    break;
                case ACC_FRESH_ON:
                    need(out, p, f.accOnFresh(), Tri.TRUE, "ACC desconhecido ou dado vencido", "ACC desligado");
                    break;
                case VEHICLE_STATIONARY:
                    need(out, p, f.stationary(), Tri.TRUE, "velocidade desconhecida", "carro em movimento");
                    break;
                case NO_REVERSE:
                    need(out, p, f.reverseGear(), Tri.FALSE, "marcha à ré desconhecida", "marcha à ré engatada");
                    break;
                case NO_PHONE_CALL:
                    need(out, p, f.phoneCallActive(), Tri.FALSE, "estado de chamada desconhecido", "chamada em andamento");
                    break;
                case NOT_SIMULATED:
                    need(out, p, f.simulatedMode(), Tri.FALSE, "origem dos dados (real/simulado) desconhecida", "dados SIMULADOS: modo real recusado");
                    break;
                case RX_OBSERVABLE: {
                    String why = rx == null ? "sem observador de RX" : rx.health() == null ? "saúde do RX indisponível" : rx.health().blocker();
                    if (why != null) out.add(new Block(p, "SEM_RX_OBSERVAVEL: " + why));
                    break;
                }
                default:
                    out.add(new Block(p, "pré-condição sem avaliador"));
            }
        }
        return Collections.unmodifiableList(out);
    }
}
