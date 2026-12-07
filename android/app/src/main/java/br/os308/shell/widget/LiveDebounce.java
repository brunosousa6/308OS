package br.os308.shell.widget;

/**
 * Histerese LIVE/STALE para a apresentação (UI-01): velocidade CAN em cruzeiro passa do limite de ~3 s e volta a cada quadro;
 * sem isto o rótulo piscaria "ao vivo"/"vencido" a cada tique. Só afeta o TEXTO exibido, nunca o dado nem a integração da viagem.
 * Vira "vencido" só após {@code graceMs} contínuos sem LIVE; volta a "ao vivo" só após {@code settleMs} contínuos de LIVE.
 * Tempo monotônico fornecido pelo chamador (sem relógio interno: testável).
 */
public final class LiveDebounce {
    private final long graceMs, settleMs;
    private boolean shownLive;
    private long since = -1;     // início do estado bruto contrário ao exibido
    private boolean init;

    public LiveDebounce(long graceMs, long settleMs) { this.graceMs = graceMs; this.settleMs = settleMs; }

    /** Estado a EXIBIR dado o estado bruto [liveNow] no instante [nowMs]. */
    public boolean update(boolean liveNow, long nowMs) {
        if (!init) { init = true; shownLive = liveNow; return shownLive; }
        if (liveNow == shownLive) { since = -1; return shownLive; }
        if (since < 0) since = nowMs;
        long need = shownLive ? graceMs : settleMs;
        if (nowMs - since >= need) { shownLive = liveNow; since = -1; }
        return shownLive;
    }

    public boolean shownLive() { return shownLive; }
}
