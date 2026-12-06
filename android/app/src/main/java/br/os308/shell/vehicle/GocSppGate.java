package br.os308.shell.vehicle;

/**
 * Porta de conexão ao SPP da pilha Bluetooth da NWD (gocsdk). Lógica pura, sem Android, relógio injetado pelo chamador.
 *
 * <p>Campo 2026-12-05 (logcat da central, CONFIRMADO): ao acordar da suspensão de ACC o Settings.System {@code mcu_state}
 * vai de 0 para 1; ~3 s depois a gocsdk reinicia e o SPP dela só termina de iniciar ~8 s mais tarde. Um connect RFCOMM
 * feito antes disso ("sppAppInst == NULL") deixa a vaga de cliente SPP presa ("all clients are connected") até a próxima
 * reinicialização da GOC; nem o close limpo a devolve. Regras (janela de 20 s é margem medida no campo, não valor do
 * fabricante):
 * <ul>
 *   <li>mcu_state = 0 (único valor de espera observado; outro valor desconhecido NÃO bloqueia para sempre: espera a graça
 *       como num acordar e conecta, para o OBD nunca ficar preso por um número não visto em campo): central em espera, NÃO conectar e o chamador deve FECHAR o transporte
 *       ({@link #mustClose()}) para a GOC reiniciar limpa;</li>
 *   <li>transição para 1 (ou 1ª leitura com o app recém-iniciado, uptime &lt; {@link #BOOT_WINDOW_MS}): bloqueia
 *       {@link #WAKE_GRACE_MS} a partir da leitura que viu a transição;</li>
 *   <li>mcu_state desconhecido (null): permite (não inventa bloqueio) e o motivo diz que é desconhecido.</li>
 * </ul>
 */
public final class GocSppGate {
    public static final long WAKE_GRACE_MS = 20_000;
    public static final long BOOT_WINDOW_MS = 60_000;

    private Integer state;            // último mcu_state conhecido (null = nunca lido)
    private boolean unknownNow;       // a leitura mais recente foi null
    private long graceUntil;          // monotônico; só vale com graceActive
    private boolean graceActive;
    private long generation;          // cresce a cada mudança do estado conhecido
    private String reason = "sem leitura de mcu_state ainda (sem bloqueio)";
    private String reasonKey = reason;

    /**
     * @param mcuState Settings.System mcu_state (null = desconhecido/ausente)
     * @param nowMono  relógio monotônico (ms) desta leitura
     * @param uptimeMs ms desde o boot (SystemClock.elapsedRealtime); só importa na 1ª leitura conhecida
     */
    public synchronized void onMcuState(Integer mcuState, long nowMono, long uptimeMs) {
        if (mcuState == null) {
            unknownNow = true;
            return;
        }
        unknownNow = false;
        boolean first = state == null;
        Integer prev = state;
        if (prev == null || !prev.equals(mcuState)) generation++;
        state = mcuState;
        if (isStandby(mcuState)) {
            graceActive = false;
            return;
        }
        // 1 = ativo (confirmado). Valor nunca observado: NÃO bloqueia para sempre (o OBD nunca conectaria); trata como acordar
        // e espera a mesma graça, para não ocupar a vaga SPP antes da GOC iniciar se for de fato uma transição.
        boolean wake = !first && (prev == null || isStandby(prev) || !prev.equals(mcuState));
        if (wake || (first && uptimeMs >= 0 && uptimeMs < BOOT_WINDOW_MS)) {
            graceActive = true;
            graceUntil = nowMono + WAKE_GRACE_MS;
        }
    }

    /** Pode abrir o socket agora? Atualiza {@link #reason()}. */
    public synchronized boolean canConnect(long nowMono) {
        if (!unknownNow && state != null && isStandby(state)) {
            reason = "central em espera (mcu_state=" + state + ")";
            reasonKey = reason;
            return false;
        }
        if (graceActive) {
            long rem = graceUntil - nowMono;
            if (rem > 0) {
                reason = "aguardando a pilha Bluetooth da central iniciar (" + (rem + 999) / 1000 + "s)";
                reasonKey = "aguardando a pilha Bluetooth da central iniciar (graça de " + WAKE_GRACE_MS / 1000 + " s)";
                return false;
            }
            graceActive = false;
        }
        if (unknownNow) {
            reason = "mcu_state desconhecido (sem bloqueio)";
            reasonKey = reason;
        } else if (state == null) {
            reason = "sem leitura de mcu_state ainda (sem bloqueio)";
            reasonKey = reason;
        } else if (state == 1) {
            reason = "central ativa (mcu_state=1)";
            reasonKey = reason;
        } else {
            reason = "mcu_state=" + state + " nunca observado em campo: tratado como ativo (sem bloqueio permanente)";
            reasonKey = reason;
        }
        return true;
    }

    /** Espera CONFIRMADA em campo: só 0 (2026-12-05). Outros valores não observados não bloqueiam para sempre. */
    static boolean isStandby(int mcuState) { return mcuState == 0; }

    /** Última razão calculada por {@link #canConnect}, legível (com contagem regressiva durante a graça). */
    public synchronized String reason() { return reason; }

    /** Razão estável (sem contagem), para log só nas mudanças. */
    public synchronized String reasonKey() { return reasonKey; }

    /** Central em espera (mcu_state conhecido != 1): o transporte deve ser fechado. */
    public synchronized boolean mustClose() { return !unknownNow && state != null && isStandby(state); }

    /** Contador que muda quando o estado conhecido muda (ciclo de ACC): zera diagnósticos de vaga presa. */
    public synchronized long generation() { return generation; }

    /** Graça de acordar ainda ativa em nowMono? (sem alterar o estado) */
    public synchronized boolean inGrace(long nowMono) { return graceActive && nowMono < graceUntil; }

    /** Copia o estado de outra porta (provedor recriado herda a graça em curso e o último mcu_state conhecido). */
    public void inheritFrom(GocSppGate o) {
        if (o == null || o == this) return;
        Integer st;
        boolean un, ga;
        long gu, gen;
        synchronized (o) {
            st = o.state;
            un = o.unknownNow;
            ga = o.graceActive;
            gu = o.graceUntil;
            gen = o.generation;
        }
        synchronized (this) {
            if (state != null) return;          // esta porta já leu o estado: não sobrescreve
            state = st;
            unknownNow = un;
            graceActive = ga;
            graceUntil = gu;
            generation = gen;
        }
    }
}
