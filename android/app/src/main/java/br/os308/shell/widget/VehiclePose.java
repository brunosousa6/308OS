package br.os308.shell.widget;

import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/**
 * Pose animável (Java puro) das seis aberturas: progresso 0..1 por abertura, com transição linear from -> to
 * controlada por uma fração 0..1 (o ValueAnimator do view só alimenta {@link #setFraction(float)}).
 * Sem alocação após a construção. Estado UNKNOWN/qualidade ruim = alvo 0 (desenhada fechada, mas marcada como
 * desconhecida pelo view: "desconhecido" nunca é apresentado como "fechado" confirmado).
 */
public final class VehiclePose {
    private static final int N = VehicleBodyState.N_OPEN;
    private static final Opening[] OPS = Opening.values();

    private final float[] cur = new float[N];
    private final float[] from = new float[N];
    private final float[] to = new float[N];

    /** Alvo de progresso para um estado efetivo. */
    public static float targetOf(Status effective) { return effective == Status.OPEN ? 1f : 0f; }

    /**
     * Define novos alvos a partir do estado; a transição parte da pose atual.
     * @return true se algum alvo mudou (precisa animar/redesenhar).
     */
    public boolean setTargets(VehicleBodyState s) {
        if (!wouldChange(s)) return false;
        for (int i = 0; i < N; i++) {
            from[i] = cur[i];
            to[i] = targetOf(s.effective(OPS[i]));
        }
        return true;
    }

    /** Algum alvo mudaria com este estado? (sem efeito colateral) */
    public boolean wouldChange(VehicleBodyState s) {
        for (int i = 0; i < N; i++) if (targetOf(s.effective(OPS[i])) != to[i]) return true;
        return false;
    }

    /** Fração 0..1 da transição corrente (já com interpolador aplicado). */
    public void setFraction(float t) {
        float f = VehicleGeometry.clamp01(t);
        for (int i = 0; i < N; i++) cur[i] = from[i] + (to[i] - from[i]) * f;
    }

    /** Pula para o alvo (sem animação). */
    public void snap() {
        for (int i = 0; i < N; i++) {
            cur[i] = to[i];
            from[i] = to[i];
        }
    }

    public float progress(Opening o) { return cur[o.ordinal()]; }

    public float target(Opening o) { return to[o.ordinal()]; }

    public boolean settled() {
        for (int i = 0; i < N; i++) if (cur[i] != to[i]) return false;
        return true;
    }

    /** Ângulo de Canvas.rotate da abertura na pose atual (0 para tampa/capô). */
    public float angleDeg(Opening o) { return VehicleGeometry.angleDeg(o, cur[o.ordinal()]); }

    /** Escala em y de tampa/capô na pose atual (1 para portas). */
    public float lidScale(Opening o) { return o.isDoor() ? 1f : VehicleGeometry.lidScale(cur[o.ordinal()]); }

    /** Intensidade do destaque âmbar (0..1) = progresso. */
    public float highlight(Opening o) { return cur[o.ordinal()]; }
}
