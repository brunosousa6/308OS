package br.os308.shell.media;

import java.util.EnumMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ÚNICO roteador de comandos de mídia (MEDIA-01). Cada comando leva origem e destino:
 * <ul>
 *   <li>destino explícito (AA, RADIO, BLUETOOTH, SESSION) vai SÓ a esse sink; se ele não existe ou recusa, o resultado é
 *       {@link Result#NO_SINK}/{@link Result#REFUSED}: nunca se redireciona a outra fonte (o play do cartão AA com o FM tocando
 *       não vira comando ao FM; desconectar o AA não passa o comando pendente a outra fonte);</li>
 *   <li>destino {@link MediaCommand.Target#ACTIVE} (genéricos e volante) resolve pela {@link MediaSourcePolicy} no instante
 *       do envio.</li>
 * </ul>
 * Os sinks são registrados pelos donos de cada fonte. Thread: a do chamador (UI/main); não cria threads. Sem android.*.
 */
public final class MediaCommandRouter {
    public enum Result { DELIVERED, NO_SINK, REFUSED, IGNORED }

    public interface Sink {
        /** @return true se o comando foi aceito pela fonte. */
        boolean deliver(MediaCommand c);
    }

    /** Dados da fonte ativa no instante do envio (preenchido pelo MediaHub). */
    public interface Policy {
        /** Destino concreto para um comando ACTIVE; null = ignorar. */
        MediaCommand.Target resolve(MediaCommand c);
    }

    private static final MediaCommandRouter SHARED = new MediaCommandRouter();

    public static MediaCommandRouter shared() { return SHARED; }

    private final EnumMap<MediaCommand.Target, Sink> sinks = new EnumMap<>(MediaCommand.Target.class);
    private volatile Policy policy;
    private volatile java.util.function.BooleanSupplier aaPlaying, aaPaused;
    private volatile String lastRoute = "";
    private final AtomicInteger delivered = new AtomicInteger(), dropped = new AtomicInteger();

    public MediaCommandRouter() { }

    public synchronized void setSink(MediaCommand.Target t, Sink s) {
        if (t == null || t == MediaCommand.Target.ACTIVE) throw new IllegalArgumentException("destino sem sink: " + t);
        if (s == null) sinks.remove(t); else sinks.put(t, s);
    }

    /** Remove o sink só se ainda é {@code s} (um sink novo não é apagado por um velho que se desliga tarde). */
    public synchronized void clearSink(MediaCommand.Target t, Sink s) {
        if (t != null && sinks.get(t) == s) sinks.remove(t);
    }

    public void setPolicy(Policy p) { policy = p; }

    /** O AA embutido informa se tem sessão viva, tocando e não suspensa (null = não há AA). */
    public void setAaPlayingProbe(java.util.function.BooleanSupplier p) { aaPlaying = p; }

    public void clearAaPlayingProbe(java.util.function.BooleanSupplier p) { if (aaPlaying == p) aaPlaying = null; }

    /** Sessão AA viva com mídia parada (o volante pode retomar); null = não há AA. */
    public void setAaPausedProbe(java.util.function.BooleanSupplier p) { aaPaused = p; }

    public void clearAaPausedProbe(java.util.function.BooleanSupplier p) { if (aaPaused == p) aaPaused = null; }

    public boolean isAaPlaying() { return ask(aaPlaying); }

    public boolean isAaPaused() { return ask(aaPaused); }

    private static boolean ask(java.util.function.BooleanSupplier p) {
        try { return p != null && p.getAsBoolean(); } catch (RuntimeException e) { return false; }
    }

    private synchronized Sink sink(MediaCommand.Target t) { return sinks.get(t); }

    public Result dispatch(MediaCommand c) {
        MediaCommand.Target t = c.target;
        if (t == MediaCommand.Target.ACTIVE) {
            Policy p = policy;
            t = p == null ? null : p.resolve(c);
            if (t == null) return done(c, null, Result.IGNORED);
        }
        Sink s = sink(t);
        if (s == null) return done(c, t, Result.NO_SINK);
        boolean ok;
        try {
            ok = s.deliver(c);
        } catch (RuntimeException e) {
            ok = false;
        }
        return done(c, t, ok ? Result.DELIVERED : Result.REFUSED);
    }

    private Result done(MediaCommand c, MediaCommand.Target t, Result r) {
        lastRoute = c + " => " + t + " " + r;
        if (r == Result.DELIVERED) delivered.incrementAndGet(); else dropped.incrementAndGet();
        return r;
    }

    /** Último roteamento (diagnóstico/log). */
    public String lastRoute() { return lastRoute; }

    public int deliveredCount() { return delivered.get(); }

    public int droppedCount() { return dropped.get(); }
}
