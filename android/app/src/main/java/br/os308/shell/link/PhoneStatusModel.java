package br.os308.shell.link;

/**
 * Estado do celular para a barra de cima (C17): bateria e carga, com a idade do dado, e o aviso "celular esquecido".
 * Lógica pura (relógio injetado pelo chamador), sem Android. Só guarda número (porcentagem) e se está carregando: nenhum nome,
 * número de telefone ou texto de mensagem passa por aqui.
 *
 * <p>Honestidade: a bateria vem do pacote {@code kdeconnect.battery} (NÃO VERIFICADO no celular real: F05/F08). O pacote não
 * traz tipo de rede, então a barra NÃO mostra "4G" nem sinal. Dado com mais de {@link #DIM_MS} aparece atenuado; com mais de
 * {@link #HIDE_MS} some (não mostra número velho como se fosse de agora).
 */
public final class PhoneStatusModel {
    public static final long DIM_MS = 5 * 60_000L, HIDE_MS = 60 * 60_000L, ALERT_MS = 10_000L, ACC_TRUE_MAX_AGE_MS = 30_000L;

    /**
     * Trava do item 2 do C17 ("celular esquecido"): só ACC=1 foi conferido com o painel (STATUS.md, provider NWD CAN). O ACC=0 vem
     * de uma heurística do freio de mão e a central pode matar o app em mcu_state 0 antes do aviso (ANDROID_AUTO.md). Virar true
     * só depois do ensaio F08 (ou por decisão do arquiteto, no APK de teste).
     */
    public static final boolean ACC_OFF_PROVEN = br.os308.shell.BuildConfig.TESTE_308;

    private int percent = -1;
    private boolean charging;
    private long atMono;
    private final AccWatch acc = new AccWatch();

    /** Pacote de bateria do celular; outros tipos são ignorados. Valor fora de 0..100 é descartado (o dado anterior segue velho). */
    public synchronized void accept(KdePacket p, long nowMono) {
        if (p == null || !KdePacket.BATTERY.equals(p.type)) return;
        long v = p.number("currentCharge", -1);
        if (v < 0 || v > 100) return;
        percent = (int) v;
        charging = p.flag("isCharging");
        atMono = nowMono;
    }

    /** Enlace caiu, chave desligada ou celular esquecido: nenhum dado fica. */
    public synchronized void clear() {
        percent = -1;
        charging = false;
        atMono = 0;
        acc.reset();
    }

    public synchronized boolean hasData() { return percent >= 0; }

    /** O que a barra mostra agora. */
    public static final class Chip {
        public static final Chip HIDDEN = new Chip(false, false, "");
        public final boolean visible, dim;
        public final String text;

        Chip(boolean visible, boolean dim, String text) { this.visible = visible; this.dim = dim; this.text = text; }
    }

    /** {@code enabled}: chave "Celular (ponte)" ligada. Sem dado, ou dado de mais de 1 h, a barra não mostra nada. */
    public synchronized Chip chip(long nowMono, boolean enabled) {
        if (!enabled || percent < 0 || nowMono < atMono) return Chip.HIDDEN;
        long age = nowMono - atMono;
        if (age > HIDE_MS) return Chip.HIDDEN;
        StringBuilder b = new StringBuilder("Celular ").append(percent).append('%');   // formato curto: a barra de cima é estreita (a maquete: "Celular 64%")
        if (charging) b.append(" · carga");
        String a = ageText(age);
        if (!a.isEmpty()) b.append(" · ").append(a);
        return new Chip(true, age > DIM_MS, b.toString());
    }

    /** "" até 1 min (dado de agora), depois "N min" e "N h" (a idade do dado, sem o "há" para caber na barra). */
    public static String ageText(long ageMs) {
        if (ageMs < 60_000L) return "";
        long min = ageMs / 60_000L;
        if (min < 60) return min + " min";
        return (min / 60) + " h";
    }

    public AccWatch accWatch() { return acc; }

    /**
     * "Você esqueceu o celular?": dispara UMA vez quando o ACC passa de ligado (visto agora há pouco) para desligado (dado fresco)
     * com o celular ainda conectado e a função ligada. Nulo (dado ausente ou vencido) nunca conta como desligado: sem um ligado
     * visto nos últimos {@link #ACC_TRUE_MAX_AGE_MS}, nada dispara. NÃO VERIFICADO no carro: só o ACC=1 foi conferido com o painel;
     * o ACC=0 e o que a central faz ao desligar (pode fechar o app antes do aviso) ficam para o ensaio F08.
     */
    public static final class AccWatch {
        private long lastTrueAt = Long.MIN_VALUE;
        private long alertUntil;

        /**
         * @return true no instante em que o aviso começa. TRAVADO por {@link #ACC_OFF_PROVEN}: enquanto o ACC=0 não for comprovado
         * no carro (F08), nunca dispara; a lógica está em {@link #evaluate} e é testada na JVM.
         */
        public synchronized boolean onAcc(Boolean accFresh, boolean linkConnected, boolean featureOn, long nowMono) {
            return ACC_OFF_PROVEN && evaluate(accFresh, linkConnected, featureOn, nowMono);
        }

        synchronized boolean evaluate(Boolean accFresh, boolean linkConnected, boolean featureOn, long nowMono) {
            if (accFresh == null) return false;
            if (accFresh) { lastTrueAt = nowMono; alertUntil = 0; return false; }
            boolean seenOn = lastTrueAt != Long.MIN_VALUE && nowMono >= lastTrueAt && nowMono - lastTrueAt <= ACC_TRUE_MAX_AGE_MS;
            lastTrueAt = Long.MIN_VALUE;   // um desligar dispara uma vez; precisa de novo ligado
            if (!seenOn || !linkConnected || !featureOn) return false;
            alertUntil = nowMono + ALERT_MS;
            return true;
        }

        /** O aviso de 10 s está na tela. */
        public synchronized boolean active(long nowMono) { return alertUntil != 0 && nowMono >= 0 && nowMono < alertUntil; }

        /** Toque em "Fazer tocar" (ou fim do aviso). */
        public synchronized void dismiss() { alertUntil = 0; }

        synchronized void reset() { lastTrueAt = Long.MIN_VALUE; alertUntil = 0; }
    }
}
