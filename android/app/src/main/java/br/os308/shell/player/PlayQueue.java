package br.os308.shell.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Fila do player local (puro, onda 4a): lista de faixas, atual, aleatório e repetir (desligado / tudo / uma).
 * Aleatório embaralha a ORDEM de reprodução (a lista visível não muda) com a faixa atual primeiro; desligar volta à ordem
 * original mantendo a faixa atual. "Anterior" com mais de {@link #RESTART_MS} de faixa volta ao início dela.
 * Faixas são strings opacas (caminho). Sem android.*.
 */
public final class PlayQueue {
    public enum Repeat { OFF, ALL, ONE }

    public static final long RESTART_MS = 3000;

    private final Random rnd;
    private final List<String> tracks = new ArrayList<>();
    private final List<Integer> order = new ArrayList<>();   // índices de tracks na ordem de reprodução
    private int pos = -1;                                    // posição em order
    private boolean shuffle;
    private Repeat repeat = Repeat.OFF;

    public PlayQueue(Random rnd) { this.rnd = rnd; }

    /** Substitui a fila; toca a partir de start (0 se fora da faixa). */
    public void set(List<String> list, int start) {
        tracks.clear();
        if (list != null) tracks.addAll(list);
        pos = tracks.isEmpty() ? -1 : (start >= 0 && start < tracks.size() ? start : 0);
        rebuild(pos);
    }

    public int size() { return tracks.size(); }

    public boolean isEmpty() { return tracks.isEmpty(); }

    public List<String> tracks() { return Collections.unmodifiableList(tracks); }

    /** Índice da faixa atual em tracks(), ou -1. */
    public int currentIndex() { return pos < 0 ? -1 : order.get(pos); }

    public String current() { return pos < 0 ? null : tracks.get(order.get(pos)); }

    public boolean shuffle() { return shuffle; }

    public Repeat repeat() { return repeat; }

    public void setShuffle(boolean on) {
        if (on == shuffle) return;
        shuffle = on;
        rebuild(currentIndex());
    }

    public void setRepeat(Repeat r) { repeat = r == null ? Repeat.OFF : r; }

    public Repeat cycleRepeat() {
        repeat = repeat == Repeat.OFF ? Repeat.ALL : repeat == Repeat.ALL ? Repeat.ONE : Repeat.OFF;
        return repeat;
    }

    /** Vai direto a uma faixa de tracks(); false se índice inválido. */
    public boolean jumpTo(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= tracks.size()) return false;
        pos = order.indexOf(trackIndex);
        return true;
    }

    /** Avança por fim natural da faixa (respeita repetir uma). Devolve a nova atual ou null se terminou. */
    public String onTrackEnded() {
        if (pos < 0) return null;
        if (repeat == Repeat.ONE) return current();
        return advance();
    }

    /** Botão "próximo": ignora repetir uma, respeita repetir tudo. null no fim da fila sem repetir (pos não muda). */
    public String next() {
        if (pos < 0) return null;
        return advance();
    }

    private String advance() {
        if (pos + 1 < order.size()) { pos++; return current(); }
        if (repeat == Repeat.ALL) {
            if (shuffle) rebuild(-1);   // nova rodada embaralhada
            pos = 0;
            return current();
        }
        return null;
    }

    /** Botão "anterior": passou de 3 s -> reinicia a faixa (devolve a mesma); senão volta uma (dá a volta com repetir tudo). */
    public String previous(long positionMs) {
        if (pos < 0) return null;
        if (positionMs > RESTART_MS) return current();
        if (pos > 0) { pos--; return current(); }
        if (repeat == Repeat.ALL) { pos = order.size() - 1; return current(); }
        return current();   // primeira faixa: reinicia
    }

    private void rebuild(int currentTrack) {
        order.clear();
        for (int i = 0; i < tracks.size(); i++) order.add(i);
        if (shuffle && order.size() > 1) {
            Collections.shuffle(order, rnd);
            if (currentTrack >= 0) {   // a atual vai para o começo
                order.remove(Integer.valueOf(currentTrack));
                order.add(0, currentTrack);
            }
        }
        pos = tracks.isEmpty() ? -1 : currentTrack >= 0 ? order.indexOf(currentTrack) : 0;
    }
}
