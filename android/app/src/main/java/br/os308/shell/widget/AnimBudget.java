package br.os308.shell.widget;

import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;

/**
 * Orçamento de animação da central (C33). A central é fraca (Allwinner T3, ARMv7, 2 GB, Mali-400) e a projeção do
 * Android Auto já toma a GPU decodificando vídeo — o movimento do Shell segue as regras da 1.1
 * ({@code UX/AVALIACAO_DAS_TELAS.md}, "Regras de movimento"): animação mostra mudança, não decora; no máximo UMA
 * animação contínua por vez; ZERO com o Android Auto em tela cheia ou dividido; curta tem teto, nunca vira contínua.
 *
 * <p>Dois papéis:
 * <ul>
 * <li><b>Vaga contínua</b> — {@link #continuous(Object)} / {@link #release(Object)}: a única animação sem fim do
 * Shell (a pista do {@link StageView} andando com o carro) pede a vaga a cada quadro. Livre (ou já do dono) =
 * concede; de outro = nega (uma por vez); AA na tela = zero, e derruba quem estava (a projeção não divide GPU).</li>
 * <li><b>Curtas</b> — funções puras com relógio injetado: a janela da barra de som ({@link #soundLive}, teto de
 * {@link #SOUND_MAX_MS}), o deslize do número da viagem ({@link #TRIP_SLIDE_MS}, plano em {@link TripPresenter}) e o
 * crescimento da barra do gráfico ao abrir ({@link #growProgress}). Curta não ocupa a vaga: tem começo e fim.</li>
 * </ul>
 *
 * <p>Lógica pura, sem {@code android.*}: roda na JVM ({@code AnimBudgetTest}). O modo do AA não é registrado aqui —
 * é LIDO do {@link AaModeController} a cada pergunta (puxar, não ouvir: nenhuma tela precisa de wiring). Instância
 * única pela {@link #get()}, tráfego da main thread (o mesmo padrão do controlador).
 */
public final class AnimBudget {
    /** Teto da barra de som: 10 s por faixa/entrada de play (C33-1 — o disco girava sem parar, na taxa da tela). */
    public static final long SOUND_MAX_MS = 10_000L;
    /** Cadência da barra de som: 10 quadros por segundo (nunca a taxa máxima da tela). */
    public static final long SOUND_FRAME_MS = 100L;
    /** Deslize do número da viagem ao mudar: o tempo de cartão da 1.1 (o mesmo {@code Motion.Time.CARD} do C31). */
    public static final long TRIP_SLIDE_MS = 220L;
    /** Barra do gráfico crescendo ao abrir a tela: a mesma curta da porta que destaca no carro (260 ms). */
    public static final long CHART_GROW_MS = 260L;

    private static final AnimBudget INSTANCE = new AnimBudget();

    /** Instância única do Shell (main thread). */
    public static AnimBudget get() { return INSTANCE; }

    private AnimBudget() { }

    private boolean projection;   // AA em tela cheia ou dividido (lido a cada pergunta)
    private Object holder;        // dono da vaga contínua; null = vaga livre

    // ---------------------------------------------------------------- vaga contínua (uma por vez)

    /**
     * Pede (ou renova) a vaga contínua para {@code owner}, chamada a cada quadro por quem anima sem fim. Concede se a
     * vaga está livre ou já é dele; NEGA se outra view a tem (no máximo uma por vez) ou se o AA está em tela cheia ou
     * dividido — nesse caso a vaga cai na hora e quem estava animando para no quadro seguinte.
     */
    public synchronized boolean continuous(Object owner) {
        projection = projectionActive();
        if (projection) holder = null;
        boolean grant = grantContinuous(projection, holder, owner);
        if (grant) holder = owner;
        return grant;
    }

    /** Devolve a vaga contínua (só o dono devolve): a animação parou ou a view saiu da tela. */
    public synchronized void release(Object owner) {
        if (holder == owner) holder = null;
    }

    /** Dono atual da vaga (null = livre; teste/inspeção). */
    public synchronized Object holder() { return holder; }

    /**
     * Decisão PURA da vaga contínua (JVM): projeção ativa = zero; vaga livre ou já do dono = concede; outro dono =
     * nega. {@code holder} e {@code owner} são comparados por identidade (a própria view é o dono).
     */
    public static boolean grantContinuous(boolean projection, Object holder, Object owner) {
        if (projection) return false;
        return holder == null || holder == owner;
    }

    /** Android Auto em tela cheia ou dividido? (minimizado = sem projeção; lê o controlador). Puro. */
    public static boolean projectionActive() {
        AaMode m = AaModeController.get().mode();
        return m == AaMode.FULL || m == AaMode.SPLIT;
    }

    // ---------------------------------------------------------------- curtas (relógio injetado)

    /**
     * A barra de som ainda vale NESTE quadro? Vale enquanto {@code nowMs} estiver a menos de {@link #SOUND_MAX_MS}
     * de {@code startMs} (0 = não começou) e não houver projeção do AA na tela. A view agenda o próximo quadro a 10
     * qps; o primeiro quadro que achar {@code false} limpa a barra e para de agendar — a curta nunca vira contínua.
     */
    public static boolean soundLive(boolean projection, long startMs, long nowMs) {
        return !projection && startMs > 0L && nowMs >= startMs && nowMs - startMs < SOUND_MAX_MS;
    }

    /**
     * Progresso 0..1 da curta que cresce ao abrir (a barra do gráfico): desacelera no fim (ease-out por conta própria,
     * sem interpolador do android). {@code elapsedMs <= 0} = 0; {@code >= CHART_GROW_MS} = 1 (converge exato).
     */
    public static float growProgress(long elapsedMs) {
        if (elapsedMs <= 0L) return 0f;
        if (elapsedMs >= CHART_GROW_MS) return 1f;
        float t = elapsedMs / (float) CHART_GROW_MS;
        return 1f - (1f - t) * (1f - t);
    }
}
