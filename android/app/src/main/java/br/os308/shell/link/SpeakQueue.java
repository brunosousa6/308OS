package br.os308.shell.link;

import java.util.ArrayDeque;

import br.os308.shell.vehicle.MonoClock;

/**
 * Fila de leitura em voz alta (C15): lógica pura, sem Android. Uma frase por vez; o foco de áudio é pedido ao começar e DEVOLVIDO
 * em todo fim: normal, erro do motor de voz, interrupção (chamada ou ré) e cão de guarda por tempo (motor de voz de central pode
 * nunca chamar "terminou"). Quem fala de verdade é o {@link Sink} ({@link MessageSpeaker}).
 *
 * <p>Privacidade: o texto só passa por aqui em memória e vai direto ao motor; o identificador da frase é um contador, nunca
 * parte do nome ou do texto. Nada é registrado em log.
 */
public final class SpeakQueue {
    /** Lado Android (ou falso, nos testes). */
    public interface Sink {
        /** Foco transitório que abaixa a música. false = negado: nada é falado. */
        boolean requestFocus();

        void abandonFocus();

        /** Começa a falar {@code text}; o resultado volta por {@link #onDone}/{@link #onError} com o mesmo {@code id}. */
        void speak(int id, String text);

        /** Para a fala em curso (sem erro, sem texto). */
        void stop();
    }

    public static final int MAX_PENDING = 3;
    /** Uma mensagem de 400 caracteres cabe com folga em 45 s; passou disso, o motor travou. */
    public static final long WATCHDOG_MS = 45_000;

    private final Sink sink;
    private final MonoClock clock;
    private final ArrayDeque<String> pending = new ArrayDeque<>();
    private boolean focus;
    private int nextId = 1, currentId;
    private long startedAt;
    private String current;

    public SpeakQueue(Sink sink, MonoClock clock) { this.sink = sink; this.clock = clock; }

    /**
     * Pede para falar. Parado: começa já (e pede o foco). Falando: entra na fila (no máximo {@link #MAX_PENDING}; passou disso,
     * a mais antiga sai). false = não começou (foco negado ou texto vazio).
     */
    public synchronized boolean enqueue(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        if (current != null) {
            pending.addLast(text);
            while (pending.size() > MAX_PENDING) pending.pollFirst();
            return true;
        }
        return start(text);
    }

    private boolean start(String text) {
        if (!focus) {
            if (!sink.requestFocus()) return false;
            focus = true;
        }
        current = text;
        currentId = nextId++;
        startedAt = clock.nowMs();
        sink.speak(currentId, text);
        return true;
    }

    /** O motor terminou a frase {@code id}. Ids velhos (de uma frase já interrompida) são ignorados. */
    public synchronized void onDone(int id) { finish(id); }

    /** O motor falhou na frase {@code id}: mesmo tratamento do fim, sem repetir sozinho. */
    public synchronized void onError(int id) { finish(id); }

    private void finish(int id) {
        if (current == null || id != currentId) return;
        current = null;
        next();
    }

    private void next() {
        while (current == null) {
            String t = pending.pollFirst();
            if (t == null) { release(); return; }
            if (!start(t)) { pending.clear(); release(); return; }
        }
    }

    /** Chamada ou ré: para tudo, esvazia a fila e devolve o foco. */
    public synchronized void interrupt() {
        pending.clear();
        boolean wasSpeaking = current != null;
        current = null;
        if (wasSpeaking) sink.stop();
        release();
    }

    /** Cão de guarda: chamar de vez em quando (a cada poucos segundos) enquanto {@link #speaking()}. */
    public synchronized void tick() {
        if (current != null && clock.nowMs() - startedAt >= WATCHDOG_MS) {
            sink.stop();
            current = null;
            next();
        }
    }

    private void release() {
        if (focus) { focus = false; sink.abandonFocus(); }
    }

    public synchronized boolean speaking() { return current != null; }

    public synchronized int pending() { return pending.size(); }

    /** O foco está com a fila (teste). */
    public synchronized boolean holdsFocus() { return focus; }
}
