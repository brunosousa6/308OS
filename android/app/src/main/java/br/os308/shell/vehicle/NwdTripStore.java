package br.os308.shell.vehicle;

/**
 * Últimos quadros de viagem da NWD (Raise 0x33/0x34/0x35). Valores BRUTOS. A VALIDADE vale em relógio MONOTÔNICO
 * ({@link MonoClock#ELAPSED}, que conta o sono da central): {@link Stamped#atMs} é a chegada na base do store ({@link #nowMs()}),
 * por isso mudança do relógio civil (RTC/GPS/NTP) nunca torna dado velho em novo. A hora civil ({@link Stamped#wallMs}) só serve
 * para persistir e para a idade de quadro {@link Stamped#restored restaurado}, que NUNCA é "ao vivo". Cada quadro carrega o id da
 * sessão do leitor que o produziu: sessão antiga (processo destruído, leitor reiniciado) é rejeitada. Quadro de fonte simulada
 * (emulador) nunca é gravado (regra 3). {@link #get()} é o repositório do app; os testes criam instâncias próprias.
 */
public final class NwdTripStore {
    public static final long TTL_MS = 60_000;
    private static final NwdTripStore I = new NwdTripStore();

    /** Quadro + instantes + origem. */
    public static final class Stamped {
        public final NwdTripFrame frame;
        /**
         * ESTIMATIVA monotônica da PUBLICAÇÃO do quadro no log da NWD (base do store; P2-02): leitura menos o atraso medido entre a
         * hora civil da linha e a hora civil da leitura. Quadro lido 30 s depois de publicado tem idade de 30 s. Não é o instante do
         * barramento. Para restaurado = agora menos a idade civil na restauração.
         */
        public final long atMs;
        /** Instante (base do store) em que o app LEU o quadro; só diagnóstico/sonda (== atMs nas entradas legadas/teste). */
        public final long readMs;
        /** Hora civil da chegada (só persistência/exibição); para restaurado = a gravada. */
        public final long wallMs;
        /** Sessão do leitor que o produziu (0 = legado/teste ou restaurado). */
        public final long sessionId;
        public final boolean simulated;
        /** Veio de {@link #restore}: dado de uma execução anterior, jamais ao vivo (idade aproximada, por relógio civil). */
        public final boolean restored;

        Stamped(NwdTripFrame frame, long atMs, long wallMs, long sessionId, boolean simulated, boolean restored) {
            this(frame, atMs, atMs, wallMs, sessionId, simulated, restored);
        }

        Stamped(NwdTripFrame frame, long atMs, long readMs, long wallMs, long sessionId, boolean simulated, boolean restored) {
            this.frame = frame;
            this.atMs = atMs;
            this.readMs = readMs;
            this.wallMs = wallMs;
            this.sessionId = sessionId;
            this.simulated = simulated;
            this.restored = restored;
        }
    }

    private final MonoClock clock;
    private final Stamped[] last = new Stamped[3];
    /**
     * Último 0x33 cuja AUTONOMIA era fisicamente válida (VC41 A5). Um quadro seguinte com sentinela (0xFFFF/0x1999/0) NÃO apaga a
     * última autonomia boa: ela segue com a idade do quadro de origem (vence pelo TTL/HOLD de {@link RaiseTrip}). Só é retida
     * dentro do mesmo "mundo" (real/simulado) e da mesma sessão do leitor (sessão 0 = legado/restaurado/teste casa com qualquer).
     */
    private Stamped lastRange;
    private int count, duplicates;
    private long minSession, nextSession;

    public NwdTripStore() { this(MonoClock.ELAPSED); }

    public NwdTripStore(MonoClock clock) { this.clock = clock == null ? MonoClock.ELAPSED : clock; }

    public static NwdTripStore get() { return I; }

    /** Agora, na base monotônica do store (a mesma de {@link Stamped#atMs} e do {@code nowMs} de {@link RaiseTrip#compute}). */
    public long nowMs() { return clock.nowMs(); }

    /** Nova sessão do leitor: ids crescentes; quadros de sessões anteriores passam a ser recusados. */
    public synchronized long beginSession() {
        minSession = ++nextSession;
        return minSession;
    }

    /** Legado/teste: {@code nowMs} na base do store, hora civil = nowMs, sessão 0 (sempre aceita). */
    public synchronized void put(NwdTripFrame f, long nowMs) { put(f, nowMs, false); }

    /** {@code simulated}: o quadro veio de fonte simulada (emulador); nunca vira dado real. */
    public synchronized void put(NwdTripFrame f, long nowMs, boolean simulated) { put(f, nowMs, nowMs, 0, simulated); }

    /**
     * Quadro recebido ao vivo. {@code atMono} na base do store; {@code wallMs} só para persistir. Sessão menor que a vigente
     * (leitor antigo, processo abandonado) é recusada. Quadro idêntico ao anterior (duplicado) renova a chegada: o valor
     * continua confirmado pelo carro. @return false se recusado.
     */
    public synchronized boolean put(NwdTripFrame f, long atMono, long wallMs, long sessionId, boolean simulated) {
        return put(f, atMono, atMono, wallMs, sessionId, simulated);
    }

    /** Como acima, com {@code readMono} = quando o app leu a linha ({@code atMono} = estimativa da publicação, <= readMono). */
    public synchronized boolean put(NwdTripFrame f, long atMono, long readMono, long wallMs, long sessionId, boolean simulated) {
        if (f == null) return false;
        if (sessionId != 0 && sessionId < minSession) return false;
        int i = f.type - NwdTripFrame.INSTANT;
        Stamped old = last[i];
        if (old != null && !old.restored && old.frame.hex.equals(f.hex) && old.simulated == simulated) duplicates++;
        Stamped n = new Stamped(f, atMono, readMono, wallMs, sessionId, simulated, false);
        last[i] = n;
        if (i == 0) {
            if (f.second != null) lastRange = n;
            else if (old != null && old.frame.second != null && old.simulated == simulated
                    && (old.sessionId == 0 || sessionId == 0 || old.sessionId == sessionId)) lastRange = old;   // sentinela: mantém a última boa
            else if (lastRange != null && (lastRange.simulated != simulated || (lastRange.sessionId != 0 && sessionId != 0 && lastRange.sessionId != sessionId))) lastRange = null;
        }
        count++;
        return true;
    }

    public synchronized int count() { return count; }

    /**
     * Quadro 0x33 que sustenta a AUTONOMIA: o último com autonomia válida (mesmo que um quadro mais novo tenha vindo com
     * sentinela); sem ele, o último 0x33 como veio (inválido => "valor inválido no quadro"). Sessão antiga ({@link #beginSession})
     * invalida a retenção. null = nunca chegou 0x33.
     */
    public synchronized Stamped latestRange() {
        Stamped cur = last[0];
        if (cur != null && cur.frame.second != null) return cur;
        Stamped r = lastRange;
        if (r != null && !(r.sessionId != 0 && r.sessionId < minSession)) return r;
        return cur;
    }

    /** Quadros idênticos ao anterior (renovaram a chegada sem mudar o valor). */
    public synchronized int duplicates() { return duplicates; }

    /** Último quadro do tipo (0x33/0x34/0x35) SEM prazo de validade; quem usa decide o que é atual/vencido. null = nunca chegou. */
    public synchronized Stamped latest(int type) {
        int i = type - NwdTripFrame.INSTANT;
        return i < 0 || i >= last.length ? null : last[i];
    }

    /** Serializa os últimos quadros REAIS (simulado nunca é gravado): "tipo,horaCivilMs,hex;..."; restaurado mantém a hora original. null = nada a gravar. */
    public synchronized String save() {
        StringBuilder b = new StringBuilder();
        for (Stamped s : last) {
            if (s == null || s.simulated) continue;
            if (b.length() > 0) b.append(';');
            b.append(s.frame.type).append(',').append(s.wallMs).append(',').append(s.frame.hex);
        }
        return b.length() == 0 ? null : b.toString();
    }

    /**
     * Restaura de {@link #save()} (formato "tipo,horaCivilMs,hex"; também o antigo, que é o mesmo) só em posições ainda vazias;
     * ignora lixo. O quadro volta RESTAURADO: idade = {@code nowWallMs} - hora gravada, convertida para a base monotônica agora;
     * hora gravada no futuro (relógio civil voltou) = descartado. @return quantos quadros voltaram.
     */
    public synchronized int restore(String saved, long nowWallMs) {
        if (saved == null || saved.isEmpty()) return 0;
        int n = 0;
        long nowMono = clock.nowMs();
        for (String part : saved.split(";")) {
            String[] f = part.split(",");
            if (f.length != 3) continue;
            try {
                long at = Long.parseLong(f[1]);
                NwdTripFrame fr = NwdTripFrame.parse(f[2]);
                if (fr == null || at <= 0 || at > nowWallMs || fr.type != Integer.parseInt(f[0])) continue;
                int i = fr.type - NwdTripFrame.INSTANT;
                if (last[i] != null) continue;
                last[i] = new Stamped(fr, nowMono - (nowWallMs - at), at, 0, false, true);
                n++;
            } catch (NumberFormatException ignored) {
                // entrada corrompida
            }
        }
        return n;
    }

    /** Esquece tudo (troca de fonte/teste). */
    public synchronized void clear() {
        java.util.Arrays.fill(last, null);
        lastRange = null;
        count = 0;
        duplicates = 0;
    }

    private NwdTripFrame fresh(int type) {
        Stamped s = latest(type);
        long age = s == null ? -1 : clock.nowMs() - s.atMs;
        return s != null && !s.restored && age >= 0 && age <= TTL_MS ? s.frame : null;
    }

    /**
     * Resumo bruto para a tela Viagem: só quadros AO VIVO (restaurado/vencido não entra); null sem quadro atual. O argumento é
     * ignorado (a idade é medida no relógio monotônico do store; mantido por compatibilidade com quem passa a hora civil).
     */
    public synchronized String summary(long ignored) { return summary(); }

    public synchronized String summary() {
        NwdTripFrame f = fresh(NwdTripFrame.INSTANT), a = fresh(NwdTripFrame.TRIP_A), b = fresh(NwdTripFrame.TRIP_B);
        if (f == null && a == null && b == null) return null;
        StringBuilder s = new StringBuilder("NWD (bruto):");
        if (f != null) s.append(" inst ").append(n(f.oil, 1)).append(" · auton ").append(n(f.second, 0));
        if (a != null) s.append(" · A ").append(n(a.oil, 1)).append('/').append(n(a.third, 0));
        if (b != null) s.append(" · B ").append(n(b.oil, 1)).append('/').append(n(b.third, 0));
        return s.toString();
    }

    private static String n(Float v, int dec) { return v == null ? "—" : BoardModel.formatDec(v, dec); }
}
