package br.os308.shell.adas;

import java.util.List;

import br.os308.shell.kit.KitPacket;

/**
 * Radar traseiro: decide o aviso de cada lado. Pura. Níveis: NO_DATA (radar mudo: nunca "livre"), CLEAR, PRESENT (alguém vem
 * chegando: luz) e WARN (vem chegando e o pisca deste lado está ligado: som). O radar não vê quem anda parado ao lado, na mesma
 * velocidade: CLEAR não é "pode ir", e a tela não pode dizer isso.
 */
public final class RearWatch {
    public enum Level { NO_DATA, CLEAR, PRESENT, WARN }

    /** Radar calado há mais que isto = sem dado. */
    public static final long MAX_AGE_MS = 600;
    static final double MIN_CLOSING_KMH = 5, NEAR_M = 8, PRESENT_TTC_S = 6, WARN_TTC_S = 4;
    /** Andando devagar no trânsito todo mundo chega perto: abaixo disto, silêncio. */
    static final double MIN_OWN_KMH = 15;
    static final long HOLD_MS = 1200;
    static final int CONFIRM = 2;

    private final int[] seen = new int[2];
    private final long[] until = {Long.MIN_VALUE, Long.MIN_VALUE};
    private long lastSample = Long.MIN_VALUE;

    /** Segundos até alcançar o carro; infinito se não está chegando. */
    static double ttc(KitPacket.Target t) { return t.kmh < MIN_CLOSING_KMH ? Double.POSITIVE_INFINITY : t.meters / (t.kmh / 3.6); }

    private static boolean threat(KitPacket.Target t) { return t.kmh >= MIN_CLOSING_KMH && (t.meters <= NEAR_M || ttc(t) <= PRESENT_TTC_S); }

    /**
     * @param targets alvos de agora; null = radar mudo
     * @param ownKmh velocidade do carro; null = desconhecida (avisa mesmo assim: na dúvida, não cala)
     * @param left,right pisca de cada lado; null = desconhecido (então nunca passa de PRESENT)
     * @param sampleAt instante do pacote do radar: redesenhar a tela com o mesmo pacote não conta como nova confirmação
     * @return {esquerda, direita}
     */
    public Level[] update(List<KitPacket.Target> targets, long sampleAt, Double ownKmh, Boolean left, Boolean right, long nowMs) {
        if (targets == null) { reset(); return new Level[] {Level.NO_DATA, Level.NO_DATA}; }
        boolean fresh = sampleAt != lastSample;
        lastSample = sampleAt;
        boolean slow = ownKmh != null && ownKmh < MIN_OWN_KMH;
        Level[] out = new Level[2];
        for (int i = 0; i < 2; i++) {
            char side = i == 0 ? 'e' : 'd';
            boolean threat = false, near = false;
            for (KitPacket.Target t : targets) {
                if (slow || t.side != side || !threat(t)) continue;
                threat = true;
                near |= t.meters <= NEAR_M || ttc(t) <= WARN_TTC_S;
            }
            if (fresh) seen[i] = threat ? Math.min(CONFIRM, seen[i] + 1) : 0;
            if (seen[i] >= CONFIRM) until[i] = nowMs + HOLD_MS;
            boolean on = nowMs < until[i];
            Boolean blink = i == 0 ? left : right;
            out[i] = !on ? Level.CLEAR : near && Boolean.TRUE.equals(blink) ? Level.WARN : Level.PRESENT;
        }
        return out;
    }

    public void reset() {
        seen[0] = seen[1] = 0;
        until[0] = until[1] = Long.MIN_VALUE;
        lastSample = Long.MIN_VALUE;
    }
}
