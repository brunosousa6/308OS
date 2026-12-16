package br.os308.shell.keys;

/**
 * UD-08s (decisão do proprietário, 2026-12-16): ÚNICO ponto de decisão de gesto do volante. Pura (sem android.*), sem alocação por evento.
 * Regras: 1 toque = 1 ação; 2 toques intencionais = 2 ações; nunca o mesmo comando por dois caminhos; volume é sempre do OEM.
 * <ol>
 *   <li>DUPLICATA: mesmo {@code eventId} já visto (mesmo evento por duas rotas) ou mesmo código a ≤ {@link #DUP_MS} do anterior
 *       (entrega dupla). Descartada, não avança a cadência.</li>
 *   <li>Teclas de faixa/chamada ({@link Kind#TRACK}, {@link Kind#CALL}): cada toque separado por mais de {@link #DUP_MS} age,
 *       inclusive dois toques em menos de 350 ms.</li>
 *   <li>Tecla segurada (HEURÍSTICA; fase não existe no broadcast NWD, e não se sabe se NEXT/PREV repetem ao segurar): a partir do
 *       {@link #HOLD_RUN_MIN}º evento seguido do mesmo código com cadência &lt; {@link #HOLD_CADENCE_MS}, os seguintes são
 *       {@link Action#DROP_HOLD_REPEAT} (segurar pula no máximo {@code HOLD_RUN_MIN - 1}). Volume ({@link Kind#VOLUME}) nunca é suprimido.</li>
 * </ol>
 * Os eventos suprimidos como segurar continuam alimentando a cadência (segurar por tempo indefinido segue suprimido).
 */
public final class WheelGesturePolicy {
    /** Entrega dupla: mesmo código a ≤ este intervalo é o mesmo evento. */
    public static final long DUP_MS = 40;
    /** Cadência abaixo da qual eventos seguidos do mesmo código contam como tecla segurada. */
    public static final long HOLD_CADENCE_MS = 260;
    /** A partir deste evento seguido (1-based) o repetidor é suprimido: segurar age no máximo HOLD_RUN_MIN - 1 vezes. */
    public static final int HOLD_RUN_MIN = 3;
    /** Quantos eventIds recentes são lembrados para detectar o mesmo evento por duas rotas. */
    public static final int ID_MEMORY = 16;

    public enum Action { ACT, DROP_DUPLICATE, DROP_HOLD_REPEAT }

    public enum Source { NWD_BROADCAST, ANDROID_KEYEVENT, MCU_FRAME, SIMULATED }

    /** TRACK = próxima/anterior/play-pausa; CALL = atender/desligar; VOLUME = volume/mudo (sempre OEM); OTHER = demais. */
    public enum Kind { TRACK, CALL, VOLUME, OTHER }

    /** Saída imutável e compartilhada (nenhuma alocação por evento). */
    public static final class Decision {
        public final Action action;
        public final String reason;
        private Decision(Action action, String reason) { this.action = action; this.reason = reason; }
        public boolean act() { return action == Action.ACT; }
        @Override public String toString() { return action + ":" + reason; }
    }

    public static final Decision ACT = new Decision(Action.ACT, "ACT");
    public static final Decision DUP_ID = new Decision(Action.DROP_DUPLICATE, "MESMO_EVENT_ID");
    public static final Decision DUP_TIME = new Decision(Action.DROP_DUPLICATE, "MESMO_CODIGO_ATE_DUP_MS");
    public static final Decision HOLD = new Decision(Action.DROP_HOLD_REPEAT, "SEGURADA_A_PARTIR_DO_" + HOLD_RUN_MIN + "o");

    // códigos Android (KeyEvent) copiados como constantes para manter a classe sem android.*
    private static final int AND_CALL = 5, AND_ENDCALL = 6, AND_PLAY_PAUSE = 85, AND_NEXT = 87, AND_PREV = 88,
            AND_PLAY = 126, AND_PAUSE = 127, AND_VOL_UP = 24, AND_VOL_DOWN = 25, AND_MUTE = 164, AND_VOL_MUTE = 91;

    /** Classifica um código Android KeyEvent. */
    public static Kind kindOfAndroid(int keyCode) {
        switch (keyCode) {
            case AND_NEXT: case AND_PREV: case AND_PLAY_PAUSE: case AND_PLAY: case AND_PAUSE: return Kind.TRACK;
            case AND_CALL: case AND_ENDCALL: return Kind.CALL;
            case AND_VOL_UP: case AND_VOL_DOWN: case AND_MUTE: case AND_VOL_MUTE: return Kind.VOLUME;
            default: return Kind.OTHER;
        }
    }

    /**
     * Classifica um {@code extra_key_value} da NWD: 5/6/7 = próxima/anterior/play-pausa e 14/15/2 = volume+/volume-/mudo (confirmados
     * em campo, NWD_AUDIO_KEYS_CONTRACT). Códigos de chamada da NWD: NÃO VERIFICADO (ficam OTHER até haver captura).
     */
    public static Kind kindOfNwd(int code) {
        switch (code) {
            case 5: case 6: case 7: return Kind.TRACK;
            case 14: case 15: case 2: return Kind.VOLUME;
            default: return Kind.OTHER;
        }
    }

    private final String[] ids = new String[ID_MEMORY];
    private int idPos;
    private boolean hasLast;
    private int lastCode;
    private long lastAt;
    private int run;

    /** Conveniência: código Android KeyEvent. */
    public synchronized Decision decide(long nowMs, int keyCode, Source source, String eventId) {
        return decide(nowMs, keyCode, kindOfAndroid(keyCode), source, eventId);
    }

    /**
     * @param keyCode identidade opaca da tecla (código Android ou NWD, o chamador escolhe e usa o mesmo sempre)
     * @param source  origem da entrega (só diagnóstico; a decisão não depende dela: a mesma tecla por duas rotas é duplicata)
     * @param eventId identidade única do gesto, ou null
     */
    public synchronized Decision decide(long nowMs, int keyCode, Kind kind, Source source, String eventId) {
        if (eventId != null) {
            for (String s : ids) if (eventId.equals(s)) return DUP_ID;
            ids[idPos] = eventId;
            idPos = (idPos + 1) % ID_MEMORY;
        }
        long gap = nowMs - lastAt;
        if (hasLast && keyCode == lastCode && gap >= 0 && gap <= DUP_MS) return DUP_TIME;
        if (hasLast && keyCode == lastCode && gap >= 0 && gap < HOLD_CADENCE_MS) run++;
        else run = 1;
        hasLast = true;
        lastCode = keyCode;
        lastAt = nowMs;
        if ((kind == Kind.TRACK || kind == Kind.CALL) && run >= HOLD_RUN_MIN) return HOLD;
        return ACT;
    }

    /** Esquece o estado (troca de fonte/sessão). */
    public synchronized void reset() {
        hasLast = false;
        run = 0;
        for (int i = 0; i < ids.length; i++) ids[i] = null;
        idPos = 0;
    }
}
