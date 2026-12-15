package br.os308.shell.media;

import java.util.Arrays;

/**
 * Guarda PURO (sem android.*, testado na JVM) do ADR-008: lista de permissões por DESCRITOR + código de transação (ou ação
 * de broadcast) + ARGUMENTOS, com precondições lidas de um {@link Snapshot} de Settings.System. Padrão = RECUSAR.
 *
 * O que o link Binder e o envio de broadcast transmitem é exatamente o {@link Command} que o {@link Verdict} aprovado
 * carrega (o Verdict só é criado por {@link #check}); os argumentos checados são os enviados.
 *
 * Regras (ADR-008; descritores/tx confirmados no jadx, ver NWD_REVERSE_ENGINEERING §13):
 *  - BT  com.bt.BTFeature: tx 23 playControl(int 0 alternar, 1 pausar, 2 próxima, 3 anterior; 2/3 PROVÁVEIS) e tx 24
 *    isBTMusicPlaying (leitura). Precondições do 23: fonte==0, mcu_state==1, ré!=1, key_bt_state!=5, a2dp>=2; ≥300 ms.
 *  - EQ  com.nwd.setting.service.SettingFeature: tx 6 setAudioParam(int tipo, int valor) tipo em {0,1,2,5,7,12,13,17};
 *    tx 31 setDspAudio(byte banda 11..20, byte valor). Só com arm_ctrl_ic==1. Valores dentro das faixas de Settings.
 *  - Rádio  com.nwd.radio.service.RadioFeature: tx 3 seek, 4 search, 26 prefeb (int 0/1), 5 changeBand; e os broadcasts de
 *    pedido de frequência e de sintonia. SÓ com mcu_current_source==4. Sintonia por broadcast: só em FM conhecido (0..2),
 *    8750..10800.
 *  - Chave ausente/não numérica RECUSA (inclusive nas condições escritas como "diferente de"): decisão conservadora.
 * Qualquer outra combinação é recusada; nada de troca de fonte, volume/mudo, tx 8, registCallback, teclas, EMU.
 */
public final class NwdMediaGuard {
    public static final String DESC_BT = "com.bt.BTFeature";
    public static final String DESC_SETTING = "com.nwd.setting.service.SettingFeature";
    public static final String DESC_RADIO = "com.nwd.radio.service.RadioFeature";

    /** Pedido de leitura: faz a NWD reemitir a frequência (RadioConstant.java:7). Sem extras. */
    public static final String ACTION_RADIO_REQUEST_FREQ = "com.nwd.action.radiowidget_request_frequence";
    /** Sintonia (RadioConstant.java:11,16): extra int em unidades de 10 kHz. */
    public static final String ACTION_RADIO_SET_FREQ = "com.nwd.action.ACTION_SET_RADIO_FREQUENCE";
    public static final String EXTRA_RADIO_FREQ = "extra_radio_frequence";
    /** Pacote do receptor dinâmico dos dois broadcasts (serviço de rádio (com.nwd.radio.service):175-179). */
    public static final String RADIO_PACKAGE = "com.nwd.radio.service";

    /**
     * ADR-009: pedido de troca de fonte ao kernel da NWD, o mesmo que os apps NWD enviam
     * (KernelUtils.requestChangeSourceDirect: KernelConstant.java:73,142; SourceMgr.java:534-538). Extra byte.
     * Só 0 (Android/BT) e 4 (rádio). O kernel envia o quadro MCU 1/3 (efeito que a NWD já produz ao abrir rádio/BT).
     */
    public static final String ACTION_SOURCE = "com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE";
    public static final String EXTRA_SOURCE_ID = "extra_source_id";
    /** Pacote (não o processo "com.nwd.kernel.setting"): com o nome do processo o broadcast não chegava a ninguém (campo 2026-12-01). */
    public static final String KERNEL_PACKAGE = "com.nwd.kernel";
    public static final int SOURCE_ANDROID = 0, SOURCE_RADIO = 4;

    /**
     * Música Bluetooth pelo caminho da própria NWD (BTManager.java:295-308 em com.bt.bc03): fonte 0 + tira o mudo do A2DP
     * + playControl. Só a fonte 0 deixava o A2DP mudo (a NWD muda ao sair do app BT). Só o comando 0 (tocar).
     * Validado em campo 2026-12-01 (changeSource type 3 + a2dp_setBtMusicMute false).
     */
    public static final String ACTION_A2DP_CONTROL = "com.nwd.ACTION_A2DP_CONTROL_COMMAND";
    public static final String EXTRA_A2DP_COMMAND = "extra_command";
    public static final String BT_PACKAGE = "com.bt.bc03";
    public static final int A2DP_PLAY = 0;
    public static final long SOURCE_MIN_INTERVAL_MS = 2000;

    public static final int FM_MIN = 8750, FM_MAX = 10800;
    public static final long BT_MIN_INTERVAL_MS = 300;
    public static final long RADIO_MIN_INTERVAL_MS = 400;
    public static final long EQ_MIN_INTERVAL_MS = 100;

    public enum Kind { BINDER, BROADCAST }

    public enum Code {
        OK, NOT_ALLOWED, BAD_ARGS, SOURCE_NOT_BT, SOURCE_NOT_RADIO, MCU_OFF, REVERSING, IN_CALL, A2DP_NOT_READY,
        ARM_IC, RANGE_UNKNOWN, OUT_OF_RANGE, TOO_FAST, BAND_NOT_FM, STATE_UNKNOWN
    }

    /** Estado lido de Settings.System (null = chave ausente ou não numérica). */
    public static final class Snapshot {
        public Integer currentSource, mcuState, backcarState, keyBtState, keyBtA2dpState, armCtrlIc;
        public Integer maxTrebleTenorBass, maxBalanceFader, dspMaxEq;
        /** Última banda vista em ACTION_SEND_RADIO_FREQUENCE_NEW (0..2 FM, 3..5 AM); null = desconhecida. */
        public Integer radioBand;
    }

    /** Pedido imutável: descritor/ação + tx + argumentos. Fábricas tipadas; {@link #binder}/{@link #broadcast} são crus. */
    public static final class Command {
        public final Kind kind;
        /** Descritor (BINDER) ou ação (BROADCAST). */
        public final String target;
        public final int tx;
        private final int[] args;
        /** Argumento de texto (ADR-013: número para discar, MAC para conectar); null = nenhum. */
        public final String str;

        private Command(Kind kind, String target, int tx, int[] args) { this(kind, target, tx, args, null); }

        private Command(Kind kind, String target, int tx, int[] args, String str) {
            this.kind = kind;
            this.target = target;
            this.tx = tx;
            this.args = args.clone();
            this.str = str;
        }

        public static Command binderStr(String descriptor, int tx, String str) { return new Command(Kind.BINDER, descriptor, tx, new int[0], str); }

        // ---- Bluetooth próprio (ADR-013; assinaturas confirmadas no proxy com.bt.BTFeature do jadx)
        public static Command btConnect(String mac) { return binderStr(DESC_BT, 4, mac); }
        public static Command btDisconnect() { return binder(DESC_BT, 5); }
        public static Command btDial(String number) { return binderStr(DESC_BT, 13, number); }
        public static Command btAnswer() { return binder(DESC_BT, 14); }
        public static Command btHangup() { return binder(DESC_BT, 15); }
        public static Command btIsHfpConnected() { return binder(DESC_BT, 35); }
        public static Command btConnectedDevice() { return binder(DESC_BT, 38); }
        public static Command btCallState() { return binder(DESC_BT, 52); }

        public static Command binder(String descriptor, int tx, int... args) { return new Command(Kind.BINDER, descriptor, tx, args); }

        public static Command broadcast(String action, int... extras) { return new Command(Kind.BROADCAST, action, 0, extras); }

        public static Command btPlayControl(int arg) { return binder(DESC_BT, 23, arg); }
        public static Command btIsMusicPlaying() { return binder(DESC_BT, 24); }
        public static Command eqSetAudioParam(int type, int value) { return binder(DESC_SETTING, 6, type, value); }
        public static Command eqSetDsp(int band, int value) { return binder(DESC_SETTING, 31, band, value); }
        public static Command radioSeek(boolean up) { return binder(DESC_RADIO, 3, up ? 1 : 0); }
        public static Command radioSearch(boolean up) { return binder(DESC_RADIO, 4, up ? 1 : 0); }
        public static Command radioChangeBand() { return binder(DESC_RADIO, 5); }
        public static Command radioPrefab(boolean next) { return binder(DESC_RADIO, 26, next ? 1 : 0); }
        public static Command radioSetFrequency(int freq10khz) { return broadcast(ACTION_RADIO_SET_FREQ, freq10khz); }
        public static Command radioRequestFrequency() { return broadcast(ACTION_RADIO_REQUEST_FREQ); }
        /** ADR-009: 0 = Android/BT, 4 = rádio. */
        public static Command changeSource(int sourceId) { return broadcast(ACTION_SOURCE, sourceId); }
        /** Fonte Bluetooth + tirar mudo + tocar (caminho da NWD). */
        public static Command btMusicPlay() { return broadcast(ACTION_A2DP_CONTROL, A2DP_PLAY); }

        public int argCount() { return args.length; }

        public int arg(int i) { return args[i]; }

        public int[] args() { return args.clone(); }

        @Override public String toString() {
            return kind + " " + target + (kind == Kind.BINDER ? " tx" + tx : "") + Arrays.toString(args) + (str == null ? "" : " \"" + mask(str) + "\"");
        }
    }

    /** Decisão. Só {@link #check} a cria; o link/transmissor exige {@link #allowed}. */
    public static final class Verdict {
        public final boolean allowed;
        public final Code code;
        /** Motivo em pt-BR, mostrável ao usuário (recusa) ou rótulo do comando (aprovado). */
        public final String reason;
        public final Command command;
        /** Layout do Parcel (BINDER): 'I' = writeInt, 'B' = writeByte, 'S' = writeString(str), 'D' = BTDevice(str = MAC); "" = sem argumentos. */
        public final String layout;
        /** Família: 'B' BT, 'R' rádio, 'E' EQ; ' ' = nenhuma. */
        public final char family;

        private Verdict(boolean allowed, Code code, String reason, Command command, String layout, char family) {
            this.allowed = allowed;
            this.code = code;
            this.reason = reason;
            this.command = command;
            this.layout = layout;
            this.family = family;
        }

        private static Verdict no(Code c, String why, Command cmd) { return new Verdict(false, c, why, cmd, null, ' '); }

        private static Verdict ok(Command cmd, String layout, char family, String label) {
            return new Verdict(true, Code.OK, label, cmd, layout, family);
        }
    }

    private long lastBt = Long.MIN_VALUE / 2, lastRadio = Long.MIN_VALUE / 2, lastReq = Long.MIN_VALUE / 2, lastEq = Long.MIN_VALUE / 2;

    /** Verifica um pedido. Aprovado: registra o instante (intervalo mínimo por família). Recusado: não registra. */
    public synchronized Verdict check(Command c, Snapshot s, long nowMs) {
        if (c == null || s == null) return Verdict.no(Code.NOT_ALLOWED, "pedido inválido", c);
        if (c.kind == Kind.BINDER) {
            if (DESC_BT.equals(c.target)) return checkBt(c, s, nowMs);
            if (DESC_SETTING.equals(c.target)) return checkEq(c, s, nowMs);
            if (DESC_RADIO.equals(c.target)) return checkRadioBinder(c, s, nowMs);
            return Verdict.no(Code.NOT_ALLOWED, "serviço fora da lista", c);
        }
        if (ACTION_RADIO_REQUEST_FREQ.equals(c.target)) return checkRadioRequest(c, s, nowMs);
        if (ACTION_RADIO_SET_FREQ.equals(c.target)) return checkRadioTune(c, s, nowMs);
        if (ACTION_SOURCE.equals(c.target)) return checkSource(c, s, nowMs);
        if (ACTION_A2DP_CONTROL.equals(c.target)) return checkBtMusic(c, s, nowMs);
        return Verdict.no(Code.NOT_ALLOWED, "ação fora da lista", c);
    }

    /** Mesmas travas da troca de fonte (ligada, sem ré, sem chamada, ≥ 2 s); só "tocar". Pode ser repetido na fonte 0. */
    private Verdict checkBtMusic(Command c, Snapshot s, long now) {
        if (c.argCount() != 1 || c.arg(0) != A2DP_PLAY) return Verdict.no(Code.NOT_ALLOWED, "comando A2DP fora da lista (só tocar)", c);
        if (s.mcuState == null || s.backcarState == null || s.keyBtState == null) {
            return Verdict.no(Code.STATE_UNKNOWN, "estado da central indisponível (Settings)", c);
        }
        if (!eq(s.mcuState, 1)) return Verdict.no(Code.MCU_OFF, "central em espera", c);
        if (eq(s.backcarState, 1)) return Verdict.no(Code.REVERSING, "marcha à ré engatada", c);
        if (eq(s.keyBtState, 5) || eq(s.keyBtState, 3) || eq(s.keyBtState, 4)) return Verdict.no(Code.IN_CALL, "em chamada", c);
        if (now - lastSource < SOURCE_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (troca de fonte muito rápida)", c);
        lastSource = now;
        return Verdict.ok(c, null, 'S', "fonte: música Bluetooth");
    }

    private long lastSource = Long.MIN_VALUE / 2;

    /** ADR-009: troca de fonte só para 0/4, central ligada, sem ré, sem chamada; ≥ 2 s entre pedidos. */
    private Verdict checkSource(Command c, Snapshot s, long now) {
        if (c.argCount() != 1) return Verdict.no(Code.BAD_ARGS, "troca de fonte exige um destino", c);
        int to = c.arg(0);
        if (to != SOURCE_ANDROID && to != SOURCE_RADIO) return Verdict.no(Code.NOT_ALLOWED, "fonte " + to + " fora da lista (só 0 e 4)", c);
        if (s.currentSource == null || s.mcuState == null || s.backcarState == null || s.keyBtState == null) {
            return Verdict.no(Code.STATE_UNKNOWN, "estado da central indisponível (Settings)", c);
        }
        if (eq(s.currentSource, to)) return Verdict.no(Code.BAD_ARGS, "já é a fonte atual", c);
        if (!eq(s.mcuState, 1)) return Verdict.no(Code.MCU_OFF, "central em espera", c);
        if (eq(s.backcarState, 1)) return Verdict.no(Code.REVERSING, "marcha à ré engatada", c);
        if (eq(s.keyBtState, 5) || eq(s.keyBtState, 3) || eq(s.keyBtState, 4)) return Verdict.no(Code.IN_CALL, "em chamada", c);
        if (now - lastSource < SOURCE_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (troca de fonte muito rápida)", c);
        lastSource = now;
        return Verdict.ok(c, null, 'S', to == SOURCE_RADIO ? "fonte: rádio" : "fonte: Android/Bluetooth");
    }

    private static boolean eq(Integer v, int x) { return v != null && v.intValue() == x; }

    private static final java.util.regex.Pattern MAC = java.util.regex.Pattern.compile("^[0-9A-F]{12}$");   // forma da NWD (BtAddr.canonical)
    private static final java.util.regex.Pattern DIAL = java.util.regex.Pattern.compile("^[0-9+*#]{1,20}$");

    /** Mostra só os 2 últimos octetos / 4 últimos dígitos (log e toString). */
    static String mask(String v) {
        if (v == null) return "";
        return v.length() <= 5 ? "…" : "…" + v.substring(v.length() - 5);
    }

    private static boolean inCall(Snapshot s) { return eq(s.keyBtState, 3) || eq(s.keyBtState, 4) || eq(s.keyBtState, 5); }

    /** ADR-013: tela de Bluetooth própria. Leituras livres; ações com precondições e intervalo mínimo. */
    private Verdict checkBtOwn(Command c, Snapshot s, long now) {
        boolean read = c.tx == 35 || c.tx == 38 || c.tx == 52;
        if (read) {
            return c.argCount() == 0 && c.str == null ? Verdict.ok(c, "", 'B', "estado do Bluetooth")
                    : Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        }
        if (c.argCount() != 0) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        if (s.mcuState == null || s.keyBtState == null) return Verdict.no(Code.STATE_UNKNOWN, "estado da central indisponível (Settings)", c);
        if (!eq(s.mcuState, 1)) return Verdict.no(Code.MCU_OFF, "central em espera", c);
        String layout, label;
        switch (c.tx) {
            case 4:
                if (c.str == null || !MAC.matcher(c.str).matches()) return Verdict.no(Code.BAD_ARGS, "endereço Bluetooth inválido", c);
                if (inCall(s)) return Verdict.no(Code.IN_CALL, "em chamada", c);
                layout = "D"; label = "conectar " + mask(c.str); break;
            case 5:
                if (c.str != null) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
                if (inCall(s)) return Verdict.no(Code.IN_CALL, "em chamada", c);
                layout = ""; label = "desconectar"; break;
            case 13:
                if (c.str == null || !DIAL.matcher(c.str).matches()) return Verdict.no(Code.BAD_ARGS, "número inválido", c);
                if (inCall(s)) return Verdict.no(Code.IN_CALL, "já em chamada", c);
                layout = "S"; label = "ligar para " + mask(c.str); break;
            case 14:
            case 15:
                if (c.str != null) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
                if (!inCall(s)) return Verdict.no(Code.BAD_ARGS, "nenhuma chamada", c);
                layout = ""; label = c.tx == 14 ? "atender" : "desligar"; break;
            default:
                return Verdict.no(Code.NOT_ALLOWED, "chamada BT fora da lista (tx " + c.tx + ")", c);
        }
        if (now - lastBt < BT_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (comandos muito rápidos)", c);
        lastBt = now;
        return Verdict.ok(c, layout, 'B', label);
    }

    private Verdict checkBt(Command c, Snapshot s, long now) {
        if (c.tx == 4 || c.tx == 5 || c.tx == 13 || c.tx == 14 || c.tx == 15 || c.tx == 35 || c.tx == 38 || c.tx == 52) return checkBtOwn(c, s, now);
        if (c.str != null) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        if (c.tx == 24) {
            return c.argCount() == 0 ? Verdict.ok(c, "", 'B', "estado do player BT")
                    : Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        }
        if (c.tx != 23) return Verdict.no(Code.NOT_ALLOWED, "chamada BT fora da lista (tx " + c.tx + ")", c);
        if (c.argCount() != 1 || c.arg(0) < 0 || c.arg(0) > 3) return Verdict.no(Code.BAD_ARGS, "comando BT inválido", c);
        if (s.currentSource == null || s.mcuState == null || s.backcarState == null || s.keyBtState == null || s.keyBtA2dpState == null) {
            return Verdict.no(Code.STATE_UNKNOWN, "estado da central indisponível (Settings)", c);
        }
        if (!eq(s.currentSource, 0)) return Verdict.no(Code.SOURCE_NOT_BT, "fonte não é Bluetooth/Android", c);
        if (!eq(s.mcuState, 1)) return Verdict.no(Code.MCU_OFF, "central em espera", c);
        if (eq(s.backcarState, 1)) return Verdict.no(Code.REVERSING, "marcha à ré engatada", c);
        if (eq(s.keyBtState, 5)) return Verdict.no(Code.IN_CALL, "em chamada", c);
        if (s.keyBtA2dpState.intValue() < 2) return Verdict.no(Code.A2DP_NOT_READY, "Bluetooth de mídia não conectado", c);
        if (now - lastBt < BT_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (comandos muito rápidos)", c);
        lastBt = now;
        return Verdict.ok(c, "I", 'B', btLabel(c.arg(0)));
    }

    private static String btLabel(int a) {
        switch (a) {
            case 0: return "play/pausa";
            case 1: return "pausa";
            case 2: return "próxima";
            default: return "anterior";
        }
    }

    // ---- Equalizador

    /** Tipos de tx 6 permitidos (ADR-008): 0 agudos, 1 médios, 2 graves, 5 preset, 7 grave pesado, 12 fader, 13 balanço, 17 loudness. */
    public static boolean eqTypeAllowed(int t) {
        return t == 0 || t == 1 || t == 2 || t == 5 || t == 7 || t == 12 || t == 13 || t == 17;
    }

    /** null = EQ liberado pelas precondições gerais; senão o motivo (arm_ctrl_ic != 1). */
    public static String eqBlockReason(Snapshot s) {
        if (s == null || s.armCtrlIc == null) return "arm_ctrl_ic não lido";
        if (s.armCtrlIc.intValue() != 1) return "EQ da central não é controlado pelo ARM (arm_ctrl_ic != 1)";
        return null;
    }

    /** Valor máximo da faixa do tipo (0..max), ou -1 se a faixa não foi lida/é inválida. */
    public static int eqMax(int type, Snapshot s) {
        switch (type) {
            case 0: case 1: case 2: case 7: return sane(s.maxTrebleTenorBass);
            case 12: case 13: return sane(s.maxBalanceFader);
            case 5: return 5;
            case 17: return 1;
            default: return -1;
        }
    }

    private static int sane(Integer v) { return v == null || v.intValue() < 1 || v.intValue() > 100 ? -1 : v.intValue(); }

    private Verdict checkEq(Command c, Snapshot s, long now) {
        if (c.tx == 7) return checkAudioRead(c, s);
        if (c.tx != 6 && c.tx != 31) return Verdict.no(Code.NOT_ALLOWED, "chamada de áudio fora da lista (tx " + c.tx + ")", c);
        if (c.argCount() != 2) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        int a = c.arg(0), v = c.arg(1);
        if (c.tx == 6 && !eqTypeAllowed(a)) return Verdict.no(Code.NOT_ALLOWED, "tipo de áudio " + a + " fora da lista", c);
        if (c.tx == 31 && (a < 11 || a > 20)) return Verdict.no(Code.NOT_ALLOWED, "banda DSP " + a + " fora de 11..20", c);
        String block = eqBlockReason(s);
        if (block != null) return Verdict.no(Code.ARM_IC, block, c);
        int max;
        if (c.tx == 6) {
            max = eqMax(a, s);
            if (max < 0) return Verdict.no(Code.RANGE_UNKNOWN, "faixa do ajuste não lida (mcu_max_*)", c);
        } else {
            max = sane(s.dspMaxEq);
            if (max < 0) return Verdict.no(Code.RANGE_UNKNOWN, "faixa do EQ de bandas não lida (dsp_max_eq)", c);
        }
        if (v < 0 || v > max) return Verdict.no(Code.OUT_OF_RANGE, "valor " + v + " fora de 0.." + max, c);
        if (now - lastEq < EQ_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (ajustes muito rápidos)", c);
        lastEq = now;
        return Verdict.ok(c, c.tx == 6 ? "II" : "BB", 'E', c.tx == 6 ? "ajuste de áudio " + a : "banda " + a);
    }

    /** ADR-020: getAudioParam, com lista própria e sem consumir o intervalo dos ajustes. */
    private Verdict checkAudioRead(Command c, Snapshot s) {
        if (c.argCount() != 1 || c.str != null) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
        int type = c.arg(0);
        switch (type) {
            case 0: case 1: case 2: case 5: case 12: case 13: case 17:
                break;
            default:
                return Verdict.no(Code.NOT_ALLOWED, "tipo de áudio " + type + " fora da lista de leitura", c);
        }
        if (s.mcuState == null || s.backcarState == null || s.keyBtState == null) {
            return Verdict.no(Code.STATE_UNKNOWN, "estado da central indisponível (Settings)", c);
        }
        if (!eq(s.mcuState, 1)) return Verdict.no(Code.MCU_OFF, "central em espera", c);
        if (eq(s.backcarState, 1)) return Verdict.no(Code.REVERSING, "marcha à ré engatada", c);
        if (inCall(s)) return Verdict.no(Code.IN_CALL, "em chamada", c);
        return Verdict.ok(c, "I", ' ', "leitura de áudio " + type);
    }

    // ---- Rádio

    private Verdict radioSource(Command c, Snapshot s) {
        if (s.currentSource == null) return Verdict.no(Code.STATE_UNKNOWN, "fonte de áudio não lida", c);
        if (!eq(s.currentSource, 4)) return Verdict.no(Code.SOURCE_NOT_RADIO, "fonte não é rádio", c);
        return null;
    }

    private Verdict checkRadioBinder(Command c, Snapshot s, long now) {
        String layout;
        switch (c.tx) {
            case 3: case 4: case 26:
                if (c.argCount() != 1 || (c.arg(0) != 0 && c.arg(0) != 1)) return Verdict.no(Code.BAD_ARGS, "argumento de rádio inválido", c);
                layout = "I";
                break;
            case 5:
                if (c.argCount() != 0) return Verdict.no(Code.BAD_ARGS, "argumentos inválidos", c);
                layout = "";
                break;
            default:
                return Verdict.no(Code.NOT_ALLOWED, "chamada de rádio fora da lista (tx " + c.tx + ")", c);
        }
        Verdict r = radioSource(c, s);
        if (r != null) return r;
        if (now - lastRadio < RADIO_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (comandos muito rápidos)", c);
        lastRadio = now;
        return Verdict.ok(c, layout, 'R', c.tx == 3 ? "sintonia" : c.tx == 4 ? "busca" : c.tx == 5 ? "banda" : "predefinida");
    }

    private Verdict checkRadioRequest(Command c, Snapshot s, long now) {
        if (c.argCount() != 0) return Verdict.no(Code.BAD_ARGS, "pedido de frequência sem extras", c);
        Verdict r = radioSource(c, s);
        if (r != null) return r;
        if (now - lastReq < RADIO_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (pedidos muito rápidos)", c);
        lastReq = now;
        return Verdict.ok(c, null, 'R', "leitura da frequência");
    }

    private Verdict checkRadioTune(Command c, Snapshot s, long now) {
        if (c.argCount() != 1) return Verdict.no(Code.BAD_ARGS, "sintonia exige uma frequência", c);
        int f = c.arg(0);
        if (f < FM_MIN || f > FM_MAX) return Verdict.no(Code.OUT_OF_RANGE, "frequência fora de FM 87,50..108,00", c);
        Verdict r = radioSource(c, s);
        if (r != null) return r;
        if (s.radioBand == null || s.radioBand.intValue() < 0 || s.radioBand.intValue() > 2) {
            return Verdict.no(Code.BAND_NOT_FM, "banda FM não confirmada (aguarde a frequência da NWD)", c);
        }
        if (now - lastRadio < RADIO_MIN_INTERVAL_MS) return Verdict.no(Code.TOO_FAST, "aguarde (comandos muito rápidos)", c);
        lastRadio = now;
        return Verdict.ok(c, null, 'R', "sintonia direta");
    }
}
