package br.os308.shell.vehicle;

/**
 * Mescla, POR CAMPO, os CarInfo recebidos do serviço CAN da NWD (somente leitura). Lógica pura (sem android.*).
 *
 * Por que existe: o serviço publica DOIS objetos CarInfo independentes de forma intercalada (confirmado no jadx:
 * {@code CanProtocalUtil.mCarInfo} do carcase, que só preenche mstrOuttemp, e o do protocolo comum Raise,
 * RaiseCommonCanProtocalUtil.java:39,53, vão por AbsSender.java:501 e :582 e são comparados com um ÚNICO AbsSender.mCarInfo,
 * :559-560/:611-614). Cada quadro de um objeto traz os campos do outro no valor inicial; um campo voltando ao inicial
 * NÃO significa que o valor foi zerado. Regra: guarda o último valor VÁLIDO por campo, com o instante do último quadro que
 * o confirmou (mesmo repetido), e declara o campo "desatualizado" após {@link #STALE_MS}. A origem (A = objeto do carcase,
 * B = objeto do protocolo comum) é só um rótulo PROVÁVEL para o dump: a correção da mescla NÃO depende dela.
 *
 * Valores em CarInfo já vêm escalados pela NWD (divisão inteira; RaiseCommonCanProtocalUtil.java:267-338). Aqui NENHUMA
 * escala nova é aplicada. Unidades não declaradas no código (consumo, odômetro, Trips, autonomia, velocidade média,
 * combustível) ficam como "bruto". Tudo "provável, não validado em campo" (sem dado cru da caixa; ver NWD_REVERSE_ENGINEERING §14).
 */
public final class NwdCarMerger {
    public static final long STALE_MS = NwdCanProvider.STALE_MS;
    /**
     * Validade da velocidade CAN para INTEGRAR DISTÂNCIA e para ser tratada como "atual" (DATA-01). Política conservadora
     * explícita: o serviço da NWD só publica CarInfo quando o objeto muda, então não há cadência medida da velocidade em campo.
     * PENDENTE DE CALIBRAÇÃO (medir a cadência real do sub-tipo 3 com a central ligada); até lá, 3 s = SNAPSHOT_MAX_AGE_MS
     * do BoardModel. Nunca reutilizar {@link #STALE_MS} (30 s, só exibição de campos lentos) para integrar.
     */
    public static final long SPEED_LIMIT_MS = 3_000;

    public static final int ORG_NONE = 0, ORG_CARCASE = 1, ORG_COMMON = 2;
    public static final int ST_ABSENT = 0, ST_FRESH = 1, ST_STALE = 2;

    // ---- catálogo (ordem de exibição)
    public static final int SPEED = 0, RPM = 1, COOLANT = 2, WATER = 3, OUTSIDE = 4, BATTERY = 5, HANDBRAKE = 6, ACC = 7,
            TURN_L = 8, TURN_R = 9, INST_OIL = 10, AVG_OIL = 11, OIL_UNIT = 12, ODO = 13, RANGE = 14, TRIP_A = 15,
            TRIP_B = 16, AVG_SPEED = 17, SPEED_UNIT = 18, FUEL = 19, BELT_D = 20, BELT_P = 21;
    public static final int COUNT = 22;

    /** Definição de um campo mesclado. {@code unit} vazio + {@code rawLabel} = valor bruto sem unidade declarada. */
    public static final class Def {
        public final String id, label, unit, source, note;
        public final boolean raw;
        public final int decimals;

        Def(String id, String label, String unit, boolean raw, int decimals, String source, String note) {
            this.id = id;
            this.label = label;
            this.unit = unit;
            this.raw = raw;
            this.decimals = decimals;
            this.source = source;
            this.note = note;
        }
    }

    private static final String RC = "RaiseCommonCanProtocalUtil.java:";
    private static final Def[] DEFS = {
        new Def("speed_kmh", "Velocidade", "km/h", false, 0, RC + "269 (sub 3, d1-2 LE16/100)", "km/h provável; pode vir do GPS (AbsSender.java:546-552)"),
        new Def("rpm", "Rotação", "rpm", false, 0, RC + "331 (sub 10, d1-2 LE16/4)", "provável; -1 = nunca recebido"),
        new Def("coolant_c", "Temp. líquido", "°C", false, 0, RC + "326 (sub 9, d3-40)", "°C provável; 0 e -40 = sem dado"),
        new Def("water_c", "Temp. água (bruto)", "°C", false, 0, RC + "324 (sub 9, d1-40)", "mesmo critério do líquido"),
        new Def("outside_c", "Temp. externa", "°C", false, 1, RC + "325 (sub 9, d2-40, texto)", "texto 'NN℃'; -40 = sem dado"),
        new Def("battery_v", "Tensão bateria", "V", false, 0, RC + "336 (sub 11, d1-2 LE16/1000)", "divisão inteira: volts inteiros"),
        new Def("parking_brake", "Freio de mão", "", false, 0, RC + "302 (sub 6, d1 bit0)", "NÃO CONFIÁVEL: 0 com o freio puxado (campo 2026-12-01)"),
        new Def("acc_on", "ACC", "", false, 0, RC + "300 (sub 6, d1 bit3)", "0 só vale com sub 6 no mesmo quadro"),
        new Def("turn_left", "Seta esquerda", "", false, 0, RC + "248-263 (sub 1, d1 bit4)", "lado físico não verificado"),
        new Def("turn_right", "Seta direita", "", false, 0, RC + "248-263 (sub 1, d1 bit3)", "lado físico não verificado"),
        new Def("instant_oil", "Consumo instantâneo", "", true, 1, RC + "307 (sub 7, d1-2 LE16/10)", "unidade não declarada (código na linha abaixo)"),
        new Def("avg_oil", "Consumo médio", "", true, 1, RC + "308 (sub 7, d3-4 LE16/10)", "unidade não declarada"),
        new Def("oil_unit", "Código unid. consumo", "", true, 0, RC + "309 (sub 7, d5)", "código sem mapeamento conhecido"),
        new Def("odometer", "Odômetro", "", true, 0, RC + "276 (sub 4, d1-3 LE24, cru)", "unidade não declarada; 0 = sem dado"),
        new Def("range", "Autonomia (mCanDriverMileage)", "", true, 1, RC + "277 (sub 4, d4-5 LE16/10)", "pelo nome; unidade não declarada"),
        new Def("trip_a", "Trip A distância", "", true, 1, RC + "278 (sub 4, d6-8 LE24/10)", "só distância; unidade não declarada"),
        new Def("trip_b", "Trip B distância", "", true, 1, RC + "279 (sub 4, d9-11 LE24/10)", "só distância; unidade não declarada"),
        new Def("avg_speed", "Velocidade média", "", true, 0, RC + "270 (sub 3, d3-4 LE16/100)", "unidade no código abaixo; sem mapeamento"),
        new Def("speed_unit", "Campo mSpeedUnit (não é unidade)", "", true, 0, RC + "271 (sub 3, d5)", "oscila de -120 a 125 em movimento (campo 2026-12-01); significado desconhecido"),
        new Def("fuel", "Combustível (mOilSurplus)", "", true, 0, "nenhum analisador Peugeot o grava", "esperado ausente"),
        new Def("belt_driver", "Cinto motorista", "", true, 0, RC + "298 (sub 6, d1 bit5)", "0/1 bruto; sentido do bit não verificado"),
        new Def("belt_pass", "Cinto passageiro", "", true, 0, RC + "299 (sub 6, d1 bit4)", "0/1 bruto; sentido do bit não verificado"),
    };

    public static Def def(int i) { return DEFS[i]; }

    // ---- estado (escrito em thread de Binder, lido na principal)
    private final Object[] val = new Object[COUNT];
    /** Instante da última OBSERVAÇÃO do campo (renovação por evidência; ver {@link #onCarInfo}). */
    private final long[] at = new long[COUNT];
    /** Instante do último quadro que apenas CARREGOU o campo (sem evidência de nova observação): só diagnóstico. */
    private final long[] rx = new long[COUNT];
    /** Assinatura do grupo do campo no último quadro de cada origem (campos "gated"); null = origem ainda sem quadro. */
    private final Object[][] lastSig = new Object[3][];
    private final int[] org = new int[COUNT];
    private final Object[][] lastRaw = new Object[3][];
    /** RECEPÇÃO: instante do último quadro em ordem da origem (só diagnóstico/dump; nunca prova observação). */
    private final long[] lastAt = new long[3];
    /** EVIDÊNCIA: instante do último quadro da origem que renovou a velocidade (a 'ancora' do critério c). Quadro recusado não a move. */
    private final long[] evAt = {NO_EVIDENCE, NO_EVIDENCE, NO_EVIDENCE};
    private static final long NO_EVIDENCE = Long.MIN_VALUE / 4;
    /** Campo guardado mas ainda sem prova de aquisição (1ª entrega após clear/rebind pode ser cache do serviço): retido, não atual. */
    private final boolean[] unconfirmed = new boolean[COUNT];
    private int generation;
    private int outOfOrder;
    /** Renovações da velocidade por critério: (a) sem valor/1º quadro diferente, (b) grupo mudou, (c) quadro idêntico com fluxo vivo. */
    private int renewA, renewB, renewC, renewRejectedLate;
    private final int[] frames = new int[3];
    private final MonoClock clock;

    /** Relógio padrão = {@link MonoClock#ELAPSED} (conta o sono): receivedAtMs tem de vir da mesma base (contrato C1). */
    public NwdCarMerger() { this(MonoClock.ELAPSED); }

    public NwdCarMerger(MonoClock clock) { this.clock = clock == null ? MonoClock.ELAPSED : clock; }

    /** Destino das linhas de mudança (logcat); null = desligado. */
    public interface LogSink { void line(String text); }

    private volatile LogSink sink;
    private final StringBuilder pending = new StringBuilder();
    private long lastEmitMs = Long.MIN_VALUE / 2;
    private static final int MAX_PENDING = 420;

    public void setLogSink(LogSink s) {
        sink = s;
        if (s == null) synchronized (this) { pending.setLength(0); }
    }

    public synchronized void clear() {
        java.util.Arrays.fill(val, null);
        java.util.Arrays.fill(at, 0L);
        java.util.Arrays.fill(rx, 0L);
        java.util.Arrays.fill(lastSig, null);
        java.util.Arrays.fill(org, 0);
        java.util.Arrays.fill(lastRaw, null);
        java.util.Arrays.fill(lastAt, 0L);
        renewA = renewB = renewC = renewRejectedLate = 0;
        outOfOrder = 0;
        java.util.Arrays.fill(evAt, NO_EVIDENCE);
        java.util.Arrays.fill(unconfirmed, false);
        generation++;
        java.util.Arrays.fill(frames, 0);
        pending.setLength(0);
    }

    // ---- decodificação por campo (valor válido ou null)
    static Float finitePositive(float v, boolean allowZero) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return null;
        return (allowZero ? v >= 0f : v > 0f) ? Float.valueOf(v) : null;
    }

    static Object extract(int i, NwdCarInfo c) {
        switch (i) {
            case SPEED: return NwdCanDecode.speedKmh(c.instantanSpeed);
            case RPM: return NwdCanDecode.rpm(c.engineSpeed);
            case COOLANT: return NwdCanDecode.coolantC(c.coolantTemp);
            case WATER: return NwdCanDecode.coolantC(c.waterTemp);
            case OUTSIDE: {
                Float f = NwdCanDecode.outsideC(c.outTempText);
                return f != null && f.floatValue() == -40f ? null : f;       // -40 = byte 0 (sem dado), não -40 °C
            }
            case BATTERY: return NwdCanDecode.batteryV(c.batteryVoltage);
            case HANDBRAKE: return NwdCanDecode.flag01(c.handbrake);
            case ACC:
                // sub 6 grava cintos, ACC, farol, freio de mão e marcha JUNTOS (:295-304): freio de mão != -1 prova que o
                // sub 6 já chegou neste objeto, então ACC=0 é valor real; sem isso 0 é o padrão não inicializado.
                if (c.accStatus == 1) return Boolean.TRUE;
                return c.accStatus == 0 && c.handbrake != -1 ? Boolean.FALSE : null;
            case TURN_L: return NwdCanDecode.flag01(c.leftTurnSignal);
            case TURN_R: return NwdCanDecode.flag01(c.rightTurnSignal);
            case INST_OIL: return finitePositive(c.instantanOil, true);
            case AVG_OIL: return finitePositive(c.averageOil, true);
            case OIL_UNIT: return finitePositive(c.instantanOil, true) != null ? (Object) Integer.valueOf(c.oilConsumptionUnit) : null;
            case ODO: return c.drivingMile > 0 ? (Object) Float.valueOf(c.drivingMile) : null;   // <= 0 = inválido (AbsSender.java:526)
            case RANGE: return c.canDriverMileage >= 0 ? (Object) Float.valueOf(c.canDriverMileage) : null;
            case TRIP_A: return finitePositive(c.tripAMile, true);
            case TRIP_B: return finitePositive(c.tripBMile, true);
            case AVG_SPEED: return c.equallySpeed >= 0 && c.equallySpeed <= NwdCanDecode.SPEED_MAX_KMH ? (Object) Float.valueOf(c.equallySpeed) : null;
            case SPEED_UNIT: return c.equallySpeed >= 0 && c.equallySpeed <= NwdCanDecode.SPEED_MAX_KMH ? (Object) Integer.valueOf(c.speedUnit) : null;
            case FUEL: return finitePositive(c.oilSurplus, true);
            case BELT_D: return c.safetyBelt == 0 || c.safetyBelt == 1 ? (Object) Integer.valueOf(c.safetyBelt) : null;
            case BELT_P: return c.frontRightSafetyBelt == 0 || c.frontRightSafetyBelt == 1 ? (Object) Integer.valueOf(c.frontRightSafetyBelt) : null;
            default: return null;
        }
    }

    /**
     * Rótulo PROVÁVEL da origem: objeto do carcase (só mstrOuttemp preenchido; todo o resto no padrão do construtor) ou do
     * protocolo comum (qualquer outro campo diferente do padrão). Não afeta a mescla. Velocidade, rotação e odômetro são
     * IGNORADOS na classificação: o AbsSender os copia/substitui no objeto do carcase antes de publicar (mCom*, :518-529;
     * velocidade do GPS, :546-552, inclusive 0 que não é o padrão -1), então ele nunca é "tudo no padrão" em campo.
     */
    private static final boolean[] IGNORED_FOR_ORIGIN = new boolean[NwdCarInfoParser.fieldCount()];

    static {
        for (String n : new String[]{"mstrOuttemp", "mInstantanSpeed", "mEngineSpeed", "mDrivingMile"}) {
            IGNORED_FOR_ORIGIN[NwdCarInfoParser.indexOf(n)] = true;
        }
    }

    public static int originOf(NwdCarInfo c) {
        if (c.raw != null) {
            for (int i = 0; i < c.raw.length; i++) {
                if (!IGNORED_FOR_ORIGIN[i] && !NwdCarInfoParser.isCtorDefault(i, c.raw[i])) return ORG_COMMON;
            }
            return ORG_CARCASE;
        }
        boolean blank = c.coolantTemp == 0f && c.batteryVoltage == -1f
                && c.handbrake == -1 && c.leftTurnSignal == -1 && c.rightTurnSignal == -1 && c.accStatus == 0
                && c.doorOpen == 0 && c.gear == 0 && c.tempUnit == 0 && c.speedUnit == 0
                && c.canDriverMileage == -1 && c.equallySpeed == -1 && c.tripAMile == -1f && c.tripBMile == -1f
                && c.instantanOil == -1f && c.averageOil == -1f && c.oilSurplus == -1f && c.waterTemp == 0f
                && c.safetyBelt == -1 && c.frontRightSafetyBelt == -1 && c.bigLamps == -1 && c.oilConsumptionUnit == 0;
        return blank ? ORG_CARCASE : ORG_COMMON;
    }

    /**
     * Campos cuja renovação exige EVIDÊNCIA de nova observação (DATA-01). Hoje só a velocidade (a única integrada em distância):
     * campos lentos (odômetro, Trips, temperaturas, tensão) e por evento (ACC, setas, cintos, freio) mantêm a semântica
     * "o carro confirmou o último valor", porque o serviço só publica na mudança e estes podem ficar horas constantes.
     * RPM é candidato a entrar aqui depois da calibração de cadência (não integra nada, então não entrou).
     */
    static boolean gated(int i) { return i == SPEED; }

    /** Renovações da velocidade pelo critério (a), (b) e (c) e reentregas idênticas após silêncio recusadas (diagnóstico). */
    public synchronized int renewalsA() { return renewA; }
    public synchronized int renewalsB() { return renewB; }
    public synchronized int renewalsC() { return renewC; }
    public synchronized int renewalsRejectedLate() { return renewRejectedLate; }
    /** Quadros recebidos fora de ordem (não alteram o estado da origem; diagnóstico). */
    public synchronized int outOfOrderFrames() { return outOfOrder; }
    /** Geração do merger: sobe a cada {@link #clear()} (ativação, queda do vínculo). Amostras de gerações antigas não valem. */
    public synchronized int generation() { return generation; }

    /** Limite de idade do campo para valer como atual: velocidade = {@link #SPEED_LIMIT_MS}; demais = {@link #STALE_MS}. */
    public static long limitMs(int i) { return i == SPEED ? SPEED_LIMIT_MS : STALE_MS; }

    /**
     * Assinatura do grupo de CAN (sub-tipo 3) do qual a velocidade faz parte: velocidade, velocidade média e mSpeedUnit chegam
     * no mesmo quadro CAN (RaiseCommonCanProtocalUtil.java:269-271). Mudou = o sub-tipo 3 foi recebido de novo.
     */
    private static Object[] sigOf(int i, NwdCarInfo c) {
        // V3-03: só a velocidade instantânea. Média/unidade mudando isoladamente NÃO prova nova aquisição dela.
        return new Object[]{Integer.valueOf(c.instantanSpeed)};
    }

    /**
     * Incorpora um CarInfo (thread de Binder). Instante antigo demais (fora de ordem) não regride o campo.
     * {@code c.receivedAtMs} está na linha do tempo MONOTÔNICA ({@link MonoClock}): o relógio de parede pode recuar
     * (NTP/GPS) e então todo quadro novo pareceria "antigo" e seria descartado, com o dado antigo passando por atual.
     *
     * <p>DATA-01 - rejuvenescimento: um quadro com o campo não nulo NÃO prova que o campo foi observado de novo (o objeto do
     * carcase leva velocidade/rotação/odômetro COPIADOS pelo AbsSender, e um quadro disparado por porta/ACC/temperatura leva o
     * valor antigo dos demais). Para os campos {@link #gated}, o instante só renova (e o valor só é aceito) quando há evidência:
     * (a) o campo ainda não tinha valor (ou é o 1º quadro da origem e o valor difere do guardado), (b) o grupo do campo (velocidade, velocidade média, mSpeedUnit) mudou em relação ao
     * quadro anterior da MESMA origem, ou (c) o quadro repete por inteiro o anterior da mesma origem E esse anterior chegou há no máximo
     * {@link #SPEED_LIMIT_MS} (fluxo vivo republicando; reentrega idêntica após silêncio maior NÃO renova). LIMITE: como o serviço só publica na mudança, velocidade constante com todo o resto
     * mudando (rotação) não se distingue de "outro campo mudou" e envelhece depois de {@link #SPEED_LIMIT_MS}; o OBD cobre.
     * Quadros sem {@code raw} (testes) só têm o critério (a)/(b); o (c) exige o bruto.
     */
    public void onCarInfo(NwdCarInfo c) {
        if (c == null) return;
        boolean probeSpeed = false, probeSlow = false;
        synchronized (this) {
            int o = originOf(c);
            logChanges(c, o);
            // ordem: quadro mais velho que o último da origem NÃO mexe no estado da origem (nem prepara renovação futura)
            boolean ooo = frames[o] > 0 && c.receivedAtMs < lastAt[o];
            if (ooo) outOfOrder++;
            boolean repeat = !ooo && c.raw != null && lastRaw[o] != null && java.util.Arrays.equals(c.raw, lastRaw[o]);
            // (c) só vale com o fluxo vivo: a ÚLTIMA EVIDÊNCIA (não a última recepção) da MESMA origem foi há <= SPEED_LIMIT_MS.
            // Quadro recusado atualiza só a recepção (lastAt): reentrega após silêncio, 1ª ou 2ª, nunca renova.
                        // valor ainda NÃO confirmado (1ª entrega após clear/rebind) só se confirma por MUDANÇA do grupo: repetição idêntica, 2ª ou 3ª, é cache
            // V3-03: repetição integral NUNCA é evidência (cache contínuo a cada 1 s seria "vivo" para sempre). Sem sinal confiável
            // de aquisição na API NWD, velocidade constante expira desde a última mudança real e o fallback válido (OBD) entra.
            boolean repeatLive = false;
            boolean repeatLate = repeat;
            Object[] sig = sigOf(SPEED, c), prevSig = lastSig[o];
            boolean first = prevSig == null, sigChanged = !ooo && !first && !java.util.Arrays.equals(sig, prevSig);
            if (!ooo) {
                lastSig[o] = sig;
                lastRaw[o] = c.raw;
                lastAt[o] = c.receivedAtMs;
            }
            frames[o]++;
            boolean evidence = false;
            boolean anchors;
            for (int i = 0; i < COUNT; i++) {
                Object v = extract(i, c);
                if (v == null) continue;
                if (val[i] != null && c.receivedAtMs < at[i]) continue;
                if (gated(i) && val[i] != null && (ooo || !(repeatLive || (first ? !v.equals(val[i]) : sigChanged)))) {
                    if (c.receivedAtMs > rx[i]) rx[i] = c.receivedAtMs;   // carregou o campo, sem nova observação: não renova
                    if (repeatLate) renewRejectedLate++;
                    continue;
                }
                anchors = true;
                if (gated(i)) {   // contadores de diagnóstico (precedência a > b > c)
                    if (val[i] == null) { renewA++; unconfirmed[i] = true; anchors = false; }   // aquisição desconhecida: pode ser cache; NÃO ancora evAt
                    else if (first && !v.equals(val[i])) { renewA++; unconfirmed[i] = false; }
                    else if (sigChanged) { renewB++; unconfirmed[i] = false; }
                    else { renewC++; unconfirmed[i] = false; }
                    evidence = anchors;
                }
                val[i] = v;
                at[i] = c.receivedAtMs;
                rx[i] = c.receivedAtMs;
                org[i] = o;
                if (i == SPEED) probeSpeed = true;
                else if (i == OUTSIDE) probeSlow = true;
            }
            if (evidence && !ooo) evAt[o] = c.receivedAtMs;
        }
        if (CanLatencyProbe.on) CanLatencyProbe.get().onMerge(c.receivedAtMs, clock.nowMs(), probeSpeed, probeSlow);   // CAN-01 T1-A
        flushLog(c.receivedAtMs);
    }

    // ---- consulta
    /** Observação de um campo: estado, valor (só FRESH ou STALE), idade e origem do último quadro que o confirmou. */
    public static final class Obs {
        public final int state, origin;
        public final Object value;
        /** Idade da última OBSERVAÇÃO (monotônica), não do último quadro que carregou o campo. */
        public final long ageMs;
        /** Idade do último quadro que carregou o campo (diagnóstico; &lt;= ageMs; -1 = sem valor). */
        public final long carriedAgeMs;
        /** Limite de idade deste campo para valer como atual. */
        public final long limitMs;
        /** Valor guardado sem prova de aquisição (1ª entrega após clear/rebind): nunca FRESH; tratar como retido. */
        public final boolean unconfirmed;

        Obs(int state, Object value, long ageMs, int origin) { this(state, value, ageMs, origin, ageMs, STALE_MS, false); }

        Obs(int state, Object value, long ageMs, int origin, long carriedAgeMs, long limitMs, boolean unconfirmed) {
            this.unconfirmed = unconfirmed;
            this.state = state;
            this.value = value;
            this.ageMs = ageMs;
            this.origin = origin;
            this.carriedAgeMs = carriedAgeMs;
            this.limitMs = limitMs;
        }
    }

    /** Igual a {@link #observeAt} com o relógio monotônico do merger (o parâmetro de parede é ignorado: não serve para idade). */
    public Obs observe(int i, long ignoredWallMs) { return observeAt(i, clock.nowMs()); }

    /** {@code monoNowMs} na mesma linha do tempo de {@code receivedAtMs} (MonoClock). */
    public synchronized Obs observeAt(int i, long monoNowMs) {
        if (val[i] == null) return new Obs(ST_ABSENT, null, 0, ORG_NONE);
        long age = Math.max(0, monoNowMs - at[i]);
        return new Obs(age > limitMs(i) || unconfirmed[i] ? ST_STALE : ST_FRESH, val[i], age, org[i], Math.max(0, monoNowMs - rx[i]), limitMs(i), unconfirmed[i]);
    }

    /** Valor só quando atual (nunca republica valor desatualizado); null caso contrário. */
    public synchronized Object freshAt(int i, long monoNowMs) {
        return val[i] != null && !unconfirmed[i] && monoNowMs - at[i] <= limitMs(i) ? val[i] : null;
    }

    public synchronized Float freshFloatAt(int i, long monoNowMs) {
        Object o = freshAt(i, monoNowMs);
        return o instanceof Float ? (Float) o : null;
    }

    public synchronized Boolean freshBoolAt(int i, long monoNowMs) {
        Object o = freshAt(i, monoNowMs);
        return o instanceof Boolean ? (Boolean) o : null;
    }

    public synchronized Integer freshIntAt(int i, long monoNowMs) {
        Object o = freshAt(i, monoNowMs);
        return o instanceof Integer ? (Integer) o : null;
    }

    /** Há valor guardado (atual ou desatualizado) para o campo? */
    public synchronized boolean has(int i) { return val[i] != null; }

    public synchronized int frameCount(int origin) { return frames[origin]; }

    public static String originName(int o) {
        return o == ORG_CARCASE ? "A (objeto do carcase, provável)" : o == ORG_COMMON ? "B (protocolo comum, provável)" : "—";
    }

    // ---- texto
    public static String formatValue(Def d, Object v) {
        if (v == null) return "—";
        if (v instanceof Boolean) return ((Boolean) v) ? "sim" : "não";
        if (v instanceof Integer) return String.valueOf(v);
        float f = (Float) v;
        if (d.decimals == 0) return String.valueOf(Math.round(f));
        return String.format(java.util.Locale.US, "%." + d.decimals + "f", f);
    }

    public static String ageText(long ageMs) {
        long s = ageMs / 1000;
        return s < 60 ? s + " s" : (s / 60) + " min " + (s % 60) + " s";
    }

    private static String rawText(Object v) {
        return v == null ? "null" : v instanceof String ? "\"" + v + "\"" : String.valueOf(v);
    }

    /**
     * Dump bruto do último CarInfo de cada origem: TODOS os 142 campos na ordem do Parcel, com a idade. Campos no padrão do
     * construtor ficam omitidos a menos que {@code showDefaults} (a contagem é sempre informada). Dado REAL do serviço
     * (nunca simulado); sem decodificação nem filtro de sentinela.
     */
    public String dump(long ignoredWallMs, boolean showDefaults) { return dumpAt(clock.nowMs(), showDefaults); }

    public synchronized String dumpAt(long monoNowMs, boolean showDefaults) {
        StringBuilder b = new StringBuilder();
        for (int o = ORG_CARCASE; o <= ORG_COMMON; o++) {
            b.append("Origem ").append(originName(o)).append(": ");
            if (frames[o] == 0) {
                b.append("nenhum quadro\n");
                continue;
            }
            b.append(frames[o]).append(" quadro(s), último há ").append(ageText(Math.max(0, monoNowMs - lastAt[o]))).append('\n');
            Object[] r = lastRaw[o];
            if (r == null) {
                b.append("  (sem bruto completo: quadro montado só com campos tipados)\n");
                continue;
            }
            int hidden = 0;
            for (int i = 0; i < r.length; i++) {
                boolean def = NwdCarInfoParser.isCtorDefault(i, r[i]);
                if (def && !showDefaults) { hidden++; continue; }
                b.append("  [").append(i).append("] ").append(NwdCarInfoParser.fieldName(i)).append('=').append(rawText(r[i]));
                if (def) b.append(" (padrão)");
                b.append('\n');
            }
            if (hidden > 0) b.append("  (").append(hidden).append(" campos no padrão omitidos)\n");
        }
        return b.toString().trim();
    }

    // ---- log de mudanças (no máximo 1 linha por segundo)
    private void logChanges(NwdCarInfo c, int o) {
        if (sink == null) return;
        Object[] cur = c.raw, prev = lastRaw[o];
        if (cur == null) return;
        boolean first = prev == null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cur.length; i++) {
            boolean changed = first ? !NwdCarInfoParser.isCtorDefault(i, cur[i])
                    : !(cur[i] == null ? prev[i] == null : cur[i].equals(prev[i]));
            if (!changed) continue;
            b.append(' ').append(NwdCarInfoParser.fieldName(i)).append('=');
            if (!first) b.append(rawText(prev[i])).append('>');
            b.append(rawText(cur[i]));
        }
        if (b.length() == 0) return;
        if (pending.length() < MAX_PENDING) {
            pending.append(o == ORG_CARCASE ? " [A]" : " [B]").append(first ? " ini" : "").append(b);
        }
    }

    /** Emite as mudanças acumuladas se já passou 1 s desde a última linha (chamado a cada quadro e a cada leitura de 1 Hz). */
    public void flushLog(long nowMs) {
        LogSink s = sink;
        if (s == null) return;
        String line;
        synchronized (this) {
            if (pending.length() == 0 || nowMs - lastEmitMs < 1000) return;
            line = pending.length() > MAX_PENDING ? pending.substring(0, MAX_PENDING) + " …" : pending.toString();
            pending.setLength(0);
            lastEmitMs = nowMs;
        }
        s.line("t=" + nowMs + line);
    }
}
