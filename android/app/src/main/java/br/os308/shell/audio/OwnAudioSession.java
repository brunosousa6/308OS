package br.os308.shell.audio;

/**
 * ID de sessão de áudio ESTÁVEL do player próprio (puro, sem android.*). O LocalPlayer gera um ID uma vez
 * ({@code AudioManager.generateAudioSessionId()}, API 21) e o passa a TODO AudioTrack/MediaPlayer que cria, então o
 * Equalizer do framework aberto pelo {@link AudioEngine} não fica órfão na troca de faixa. A sessão global 0 nunca é
 * usada aqui (ID <= 0 vira {@link AudioPolicy#NO_SESSION}).
 */
public final class OwnAudioSession {
    private static volatile int id = AudioPolicy.NO_SESSION;

    private OwnAudioSession() { }

    /** Adota o ID gerado pelo framework; ID inválido (ERROR = -1, 0 = global) mantém NO_SESSION. Idempotente: o 1º válido vale. */
    public static synchronized int adopt(int generated) {
        if (id <= 0 && generated > 0) id = generated;
        return id;
    }

    /** Sessão própria ou {@link AudioPolicy#NO_SESSION} se o player ainda não foi criado. */
    public static int id() { return id; }

    /** Só para testes. */
    static synchronized void resetForTest() { id = AudioPolicy.NO_SESSION; }
}
