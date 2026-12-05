package br.os308.shell.vehicle;

/**
 * Estado de carroceria vindo dos broadcasts da NWD (ré, iluminação, aviso de portas). Java puro, thread-safe.
 * Os broadcasts não são sticky: o valor inicial vem de Settings.System ({@link #onSetting}) e só vale enquanto NENHUM
 * evento já o tiver definido (um evento é sempre mais novo que a leitura inicial). Evento inválido torna o sinal
 * desconhecido (nunca mantém o valor antigo nem assume "desligado"). Ver classificação em {@link NwdBroadcastDecode}.
 */
public final class NwdBroadcastState {
    /**
     * O aviso de portas da NWD dura ~4-5 s (observado) e some sozinho; se o "oculto" se perder, o "exibido" expira aqui
     * para não ficar preso. Valor escolhido sem medição em hardware: NÃO VERIFICADO.
     */
    public static final long DOOR_NOTICE_TTL_MS = 15_000;

    private final MonoClock clock;
    /** Instantes MONOTÔNICOS da última evidência (evento ou leitura inicial) e se vieram de Settings.System. */
    private long reverseAt = SignalBank.NEVER, illAt = SignalBank.NEVER;
    private boolean reverseFromSetting, illFromSetting;
    private Boolean reverse;
    private boolean reverseSet;
    private Boolean illumination;
    private boolean illuminationSet;
    private Boolean notice;
    private boolean noticeSet;
    private long noticeAtMs;

    private int events;
    private int invalid;
    private int forcedExit;
    private String lastAction = "";

    public NwdBroadcastState() { this(MonoClock.SYSTEM); }

    public NwdBroadcastState(MonoClock clock) { this.clock = clock == null ? MonoClock.SYSTEM : clock; }

    public synchronized void clear() {
        reverseAt = SignalBank.NEVER;
        illAt = SignalBank.NEVER;
        reverseFromSetting = false;
        illFromSetting = false;
        reverse = null;
        reverseSet = false;
        illumination = null;
        illuminationSet = false;
        notice = null;
        noticeSet = false;
        noticeAtMs = 0;
        events = 0;
        invalid = 0;
        forcedExit = 0;
        lastAction = "";
    }

    /** Aplica um broadcast. Ação desconhecida é ignorada (não conta). */
    public synchronized void onBroadcast(String action, Object primary, Object checkFrom, long nowMs) {
        if (NwdBroadcastDecode.ACTION_BACKCAR.equals(action)) {
            reverse = NwdBroadcastDecode.reverse(primary, checkFrom);
            reverseSet = true;
            reverseAt = reverse == null ? SignalBank.NEVER : clock.nowMs();
            reverseFromSetting = false;
            if (NwdBroadcastDecode.isForcedExit(checkFrom)) forcedExit++;
            count(action, reverse != null || NwdBroadcastDecode.isForcedExit(checkFrom));
        } else if (NwdBroadcastDecode.ACTION_ILL.equals(action)) {
            illumination = NwdBroadcastDecode.illumination(primary);
            illuminationSet = true;
            illAt = illumination == null ? SignalBank.NEVER : clock.nowMs();
            illFromSetting = false;
            count(action, illumination != null);
        } else if (NwdBroadcastDecode.ACTION_DOOR_NOTICE.equals(action)) {
            notice = NwdBroadcastDecode.doorNotice(primary);
            noticeSet = true;
            noticeAtMs = nowMs;
            count(action, notice != null);
        }
    }

    /** Leitura inicial de Settings.System: só preenche sinais que nenhum evento definiu ainda. */
    public synchronized void onSetting(String key, int value, long nowMs) {
        if (NwdBroadcastDecode.SETTING_BACKCAR.equals(key)) {
            if (!reverseSet) {
                reverse = NwdBroadcastDecode.reverseFromSetting(value);
                reverseAt = reverse == null ? SignalBank.NEVER : clock.nowMs();
                reverseFromSetting = true;
            }
        } else if (NwdBroadcastDecode.SETTING_NO_SOURCE.equals(key)) {
            if (!illuminationSet) {
                illumination = NwdBroadcastDecode.illuminationFromSetting(value);
                illAt = illumination == null ? SignalBank.NEVER : clock.nowMs();
                illFromSetting = true;
            }
        } else if (NwdBroadcastDecode.SETTING_DOOR_NOTICE.equals(key)) {
            if (!noticeSet) {
                notice = NwdBroadcastDecode.doorNoticeFromSetting(value);
                noticeAtMs = nowMs;
            }
        }
    }

    private void count(String action, boolean valid) {
        lastAction = action;
        events++;
        if (!valid) invalid++;
    }

    /** Ré: true/false, ou null (desconhecida). */
    public synchronized Boolean reverse() { return reverse; }

    /** Idade (ms, monotônico) da evidência da ré; -1 se desconhecida. */
    public synchronized long reverseAgeMs() { return reverseAt == SignalBank.NEVER ? -1 : Math.max(0, clock.nowMs() - reverseAt); }

    /** A ré atual veio da leitura inicial de Settings.System (e não de um evento)? */
    public synchronized boolean reverseFromSetting() { return reverseFromSetting; }

    /** Idade (ms, monotônico) da evidência do ILL; -1 se desconhecida. */
    public synchronized long illuminationAgeMs() { return illAt == SignalBank.NEVER ? -1 : Math.max(0, clock.nowMs() - illAt); }

    public synchronized boolean illuminationFromSetting() { return illFromSetting; }

    /** Iluminação (ILL): true/false, ou null (desconhecida). */
    public synchronized Boolean illumination() { return illumination; }

    /**
     * Aviso de portas da NWD: TRUE = exibido há no máximo {@link #DOOR_NOTICE_TTL_MS}; FALSE = sem aviso ativo (NÃO
     * significa portas fechadas); null = nunca informado/inválido.
     */
    public synchronized Boolean doorNotice(long nowMs) {
        if (notice == null) return null;
        if (notice && nowMs - noticeAtMs > DOOR_NOTICE_TTL_MS) return Boolean.FALSE;
        return notice;
    }

    public synchronized boolean anyKnown(long nowMs) {
        return reverse != null || illumination != null || doorNotice(nowMs) != null;
    }

    public synchronized int events() { return events; }

    public synchronized int invalid() { return invalid; }

    public synchronized int forcedExit() { return forcedExit; }

    /** Texto curto para o Diagnóstico. */
    public synchronized String describe(long nowMs) {
        return "ré=" + tri(reverse) + " · iluminação(ILL)=" + tri(illumination) + " · aviso de porta=" + tri(doorNotice(nowMs))
                + "\neventos: " + events + " (inválidos: " + invalid + ", saída forçada da ré: " + forcedExit + ")"
                + (lastAction.isEmpty() ? "" : " · último: " + lastAction);
    }

    private static String tri(Boolean v) { return v == null ? "?" : v ? "1" : "0"; }
}
