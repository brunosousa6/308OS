package br.os308.shell.navigation;

/**
 * C12 — botão do computador de bordo: o 308 OS permanece na tela atual. A tecla interna 56 do serviço CAN da NWD faz
 * {@code startActivity} explícito de {@code com.nwd.can.setting/.ui.MainActivity} (AppStartHelper.startCanApp, CONFIRMADO
 * em campo — logcat 15/12 19:20 e 19:27); não há como interceptar. A NWD então emite o broadcast
 * {@code com.nwd.action.ACTION_START_NWD_ACTIVITY} (extra {@code extra_package_name}, CONFIRMADO na decompilação e nos
 * receptores NWD) DEPOIS do lançamento, avisando a troca. O Shell ouve esse aviso e, quando a subida não foi voluntária,
 * devolve a própria tarefa à frente com a tela intacta (troca visual momentânea é esperada).
 *
 * <p>Regra: retornar somente quando (1) o Shell estava em primeiro plano há &lt;= {@link #MAX_FOREGROUND_AGE_MS},
 * (2) o app que subiu é {@code com.nwd.can.setting} e (3) o próprio Shell NÃO o lançou nos últimos
 * {@link #SHELL_LAUNCH_GRACE_MS} — o usuário abrindo o menu do carro (ou outro app NWD) pelo 308 OS continua funcionando.
 * Máximo de {@link #MAX_RETURNS} retornos a cada {@link #RETURN_WINDOW_MS} (anti-loop; cobre o toque duplo na haste). Pref {@code bc_keep_shell}, padrão ligado.
 *
 * <p>Implementado, aguardando homologação física. O computador de bordo do painel (visor) não é afetado: a tecla segue
 * para a NWD normalmente e nada é interceptado ou abortado; o Shell apenas decide se volta à frente.
 *
 * <p>Java puro (sem {@code android.*}), relógio injetado; testado na JVM ({@code BcReturnPolicyTest}).
 */
public final class BcReturnPolicy {
    /** App que a tecla 56 sobe (o mesmo aberto pelo menu Carro em Ajustes). */
    public static final String BC_PACKAGE = "com.nwd.can.setting";
    /** Aviso de troca de app da NWD (SourceMgr.sendBroadcast, depois do lançamento; não dá para abortar). */
    public static final String NWD_SWITCH_ACTION = "com.nwd.action.ACTION_START_NWD_ACTIVITY";
    /** Extra do aviso com o pacote que subiu (CONFIRMADO: receptores NWD leem getStringExtra("extra_package_name")). */
    public static final String NWD_SWITCH_EXTRA = "extra_package_name";
    /** Pref (padrão true): devolver o Shell à frente quando o BC sobe sozinho. */
    public static final String PREF_KEEP_SHELL = "bc_keep_shell";
    /** O Shell tinha que estar em primeiro plano até <= 1500 ms antes do aviso. */
    public static final long MAX_FOREGROUND_AGE_MS = 1_500L;
    /** O Shell lançou o app BC há <= 5 s = entrada voluntária do usuário pelo 308 OS: não devolver. */
    public static final long SHELL_LAUNCH_GRACE_MS = 5_000L;
    /** Anti-loop: no máximo {@link #MAX_RETURNS} retornos nesta janela. Com 1 a cada 3 s, o 2º toque rápido ficava no app da NWD. */
    public static final long RETURN_WINDOW_MS = 10_000L;
    public static final int MAX_RETURNS = 4;

    private static final long UNSET = Long.MIN_VALUE;
    private static final BcReturnPolicy SHARED = new BcReturnPolicy();

    private long shellLaunchedAt = UNSET;
    /** Instantes dos últimos retornos, em rodízio; {@code oldest} aponta o mais antigo. */
    private final long[] returns = new long[MAX_RETURNS];
    private int oldest;

    /** Compartilhada via {@link #get()}; os testes usam instâncias frescas (mesmo pacote). */
    BcReturnPolicy() { java.util.Arrays.fill(returns, UNSET); }

    /** Instância viva do processo (Apps/AndroidLauncher marcam; MainActivity decide). */
    public static BcReturnPolicy get() { return SHARED; }

    /**
     * Marca um lançamento feito pelo próprio Shell (furo central {@code Apps.start} e o {@code AndroidLauncher}):
     * o BC aberto pelo usuário não pode ser devolvido. Outros pacotes não armam a carência.
     */
    public static void noteShellLaunched(String pkg, long nowMs) { SHARED.recordShellLaunch(pkg, nowMs); }

    /** Idem na instância (testes usam instâncias frescas; a compartilhada fica intocada). */
    public void recordShellLaunch(String pkg, long nowMs) {
        if (BC_PACKAGE.equals(pkg)) shellLaunchedAt = nowMs;
    }

    /**
     * Decide devolver o Shell à frente. Consome a carência anti-loop só quando decide retornar.
     *
     * @param risenPackage      pacote que subiu (extra do aviso; null/extras ilegíveis = não retorna, falha fechada)
     * @param msSinceForeground há quanto tempo o Shell saiu do primeiro plano (0 ou negativo = ainda resumido)
     * @param keepShell         pref {@code bc_keep_shell}
     * @param nowMs             relógio monotônico injetado (elapsedRealtime no aparelho)
     */
    public boolean shouldReturn(String risenPackage, long msSinceForeground, boolean keepShell, long nowMs) {
        if (!keepShell || !BC_PACKAGE.equals(risenPackage)) return false;
        if (msSinceForeground > MAX_FOREGROUND_AGE_MS) return false;   // Shell não estava no topo há pouco
        if (shellLaunchedAt != UNSET && nowMs - shellLaunchedAt >= 0
                && nowMs - shellLaunchedAt < SHELL_LAUNCH_GRACE_MS) return false;   // o usuário abriu pelo Shell
        long first = returns[oldest];
        if (first != UNSET && nowMs - first >= 0 && nowMs - first < RETURN_WINDOW_MS) return false;   // anti-loop
        returns[oldest] = nowMs;
        oldest = (oldest + 1) % MAX_RETURNS;
        return true;
    }
}
