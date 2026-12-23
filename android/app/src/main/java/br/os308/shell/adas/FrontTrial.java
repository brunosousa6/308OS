package br.os308.shell.adas;

import java.util.List;

import br.os308.shell.kit.KitPacket;

/**
 * Radar dianteiro em ENSAIO: conta quando TERIA avisado e nunca avisa. Serve para medir alarme falso antes de existir qualquer som.
 * Alvo que chega na velocidade do próprio carro está parado (placa, poste ou carro parado): o radar não distingue, então conta à parte.
 */
public final class FrontTrial {
    public enum Kind { NONE, MOVING, STATIONARY }

    static final double TTC_S = 2.5, SAME_KMH = 6, MIN_OWN_KMH = 20;
    /** Mesmo episódio enquanto não passar 3 s sem alvo perigoso. */
    static final long EPISODE_MS = 3000;

    private long lastMoving = Long.MIN_VALUE, lastStationary = Long.MIN_VALUE, lastTick = Long.MIN_VALUE;
    private long drivenMs;
    private int moving, stationary;
    private double farthest;

    /** Velocidade do carro desconhecida = não classifica (devolve NONE). */
    public Kind update(List<KitPacket.Target> targets, Double ownKmh, long nowMs) {
        if (targets == null || ownKmh == null) { lastTick = Long.MIN_VALUE; return Kind.NONE; }
        if (lastTick != Long.MIN_VALUE && nowMs > lastTick && nowMs - lastTick < 2000 && ownKmh >= MIN_OWN_KMH) drivenMs += nowMs - lastTick;
        lastTick = nowMs;
        Kind k = Kind.NONE;
        for (KitPacket.Target t : targets) {
            if (t.side != 'f' || t.kmh <= 0) continue;
            farthest = Math.max(farthest, t.meters);
            if (ownKmh < MIN_OWN_KMH || t.meters / (t.kmh / 3.6) > TTC_S) continue;
            if (Math.abs(t.kmh - ownKmh) > SAME_KMH) k = Kind.MOVING; else if (k == Kind.NONE) k = Kind.STATIONARY;
        }
        if (k == Kind.MOVING) {
            if (lastMoving == Long.MIN_VALUE || nowMs - lastMoving > EPISODE_MS) moving++;
            lastMoving = nowMs;
        } else if (k == Kind.STATIONARY) {
            if (lastStationary == Long.MIN_VALUE || nowMs - lastStationary > EPISODE_MS) stationary++;
            lastStationary = nowMs;
        }
        return k;
    }

    public int movingEpisodes() { return moving; }
    public int stationaryEpisodes() { return stationary; }
    /** Maior distância em que o radar viu algo chegando: o alcance real. */
    public double farthestMeters() { return farthest; }
    public double drivenHours() { return drivenMs / 3_600_000.0; }
}
