package br.os308.shell.vehicle;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Lista fechada de comandos permitidos ao adaptador ELM327 (ADR-004, somente leitura): AT de inicialização,
 * modo 01 dos PIDs que o {@link Obd2Decoder} conhece, os mapas de PIDs suportados (0100/0120/0140) e o modo 03
 * (LER códigos de falha). Todo o resto (04 APAGAR DTC, 08, 2F, 3B, 22, 10, 09/07/0A fora da chave ampliada, qualquer escrita, PIDs
 * proprietários) é recusado. Os 4 pedidos da BSI (ADR-026: 21 80, 35 C0 00 00 n 11, 21 C9, 21 C0) NÃO entram aqui: têm guarda
 * própria ({@link BsiGuard}) e esta continua recusando todos eles.
 * Fórmulas SAE J1979: confirmado. Comportamento em hardware: NÃO VERIFICADO.
 */
public final class ObdGuard {
    private ObdGuard() {}

    public static final String[] INIT_SEQUENCE = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT0", "ATSTC8", "ATSP0"};
    // ATAT0 + ATSTC8 (campo 2026-12-04): só do adaptador; desliga o tempo adaptativo e espera pela ECU (via BSI).
    // 0x7D = 500 ms (campo 12-04) era curto: log 0.5.3 (12-06) mostrou DATA em 400-700 ms e NO DATA chegando exatamente
    // no prazo de 500 ms, com rajadas que derrubavam a sessão. 0xC8 = 200 x 4 ms = 800 ms: ~100 ms de folga sobre o pior DATA
    // medido (700 ms); o custo é o NO DATA legítimo (PID não suportado) levar 800 ms em vez de 500 ms. Timeout do host: 2000 ms.
    /** PIDs do modo 01 consultados, em ordem crescente (os mesmos do decodificador). */
    public static final int[] POLL_PIDS = pollPids();
    /** Modo 03: leitura dos códigos de falha armazenados (somente leitura; o 04, que apaga, fica fora). */
    public static final String READ_DTC = "03";
    public static final Set<String> ALLOWED = allowed();

    /**
     * Diagnóstico AMPLIADO (experimental; chave "obd_ext_diag", DESLIGADA por padrão): protocolo atual (ATDPN), modo 09
     * PIDs 00/04/0A (suportados, ID de calibração, nome da ECU; o VIN, 0902, fica de fora), modo 07 (DTC pendentes) e
     * modo 0A (DTC permanentes). Todos de LEITURA (SAE J1979: confirmado); comportamento em hardware: NÃO VERIFICADO.
     * Fora de {@link #ALLOWED}: só passam em {@link #check(String, boolean)} com extended=true.
     */
    public static final String[] EXTENDED_LIST = {"ATDPN", "0900", "0904", "090A", "07", "0A"};
    public static final Set<String> EXTENDED = Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(EXTENDED_LIST)));

    /**
     * Protocolo FIXO experimental (decisão para o arquiteto, 2026-12-06): só ATSP1..ATSP9 (seleção de protocolo DO ADAPTADOR;
     * não envia nada ao veículo, não é escrita OBD). Fora de {@link #ALLOWED} e fora de {@link #EXTENDED}: só passam em
     * {@link #check(String, boolean, boolean)} com fixedProto=true, que o provedor liga apenas com a chave experimental
     * "obd_fixed_proto" (DESLIGADA por padrão) e depois de 3 confirmações do mesmo protocolo. ATSPA..C (CAN definido pelo
     * usuário), ATSPAn (automático com preferência) e qualquer outro AT continuam recusados. Comportamento em hardware: NÃO VERIFICADO.
     */
    public static final String[] FIXED_PROTO_LIST = {"ATSP1", "ATSP2", "ATSP3", "ATSP4", "ATSP5", "ATSP6", "ATSP7", "ATSP8", "ATSP9"};
    public static final Set<String> FIXED_PROTO = Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(FIXED_PROTO_LIST)));

    /**
     * Tempo adaptativo do ELM (experimental, R3): único comando extra é ATAT1 (configuração DO ADAPTADOR; não envia nada ao veículo).
     * Fora de {@link #ALLOWED}: só passa em {@link #check(String, boolean, boolean, boolean)} com timingTrial=true, que o provedor liga
     * apenas com a chave "obd_adaptive_timing_trial" (DESLIGADA por padrão). ATAT2, ATWS, ATPC etc. seguem recusados mesmo com a flag.
     * Se ATAT1 melhora ou não um clone no 308: NÃO VERIFICADO (exige A/B em campo).
     */
    public static final String ADAPTIVE_TIMING_TRIAL_CMD = "ATAT1";

    private static int[] pollPids() {
        int n = 0;
        for (int p = 0; p < 256; p++) if (Obd2Decoder.pidLen(p) > 0) n++;
        int[] r = new int[n];
        int i = 0;
        for (int p = 0; p < 256; p++) if (Obd2Decoder.pidLen(p) > 0) r[i++] = p;
        return r;
    }

    private static Set<String> allowed() {
        Set<String> s = new HashSet<>();
        Collections.addAll(s, INIT_SEQUENCE);
        for (int p : POLL_PIDS) s.add(cmdFor(p));
        for (int p : Obd2Decoder.SUPPORT_PIDS) s.add(cmdFor(p));
        s.add(READ_DTC);
        s.add("ATDPN"); // só do adaptador (protocolo atual); nunca modo de diagnóstico do veículo
        return Collections.unmodifiableSet(s);
    }

    public static String cmdFor(int pid) { return String.format(Locale.ROOT, "01%02X", pid); }

    /**
     * Forma "uma resposta" do ELM327 (ex.: 010C1): o dígito final é instrução para o ADAPTADOR, que devolve o prompt na 1ª resposta;
     * o quadro que vai ao carro é o mesmo 010C. Só para PIDs de leitura contínua já permitidos (nunca 0100/0120..., AT ou outros modos).
     */
    static String oneReply(String norm) {
        for (int p : POLL_PIDS) if (cmdFor(p).equals(norm)) return norm + "1";
        return null;
    }

    static boolean isOneReply(String norm) {
        return norm.length() == 5 && norm.endsWith("1") && oneReply(norm.substring(0, 4)) != null;
    }

    /** Valida e normaliza (maiúsculas, sem espaços). Lança {@link ObdException.Blocked} se não permitido. */
    public static String check(String cmd) { return check(cmd, false); }

    /** Com extended=true também aceita {@link #EXTENDED}; a limpeza (04), 08, 2F, 3B, 22, 10, escrita etc. seguem recusadas. */
    public static String check(String cmd, boolean extended) { return check(cmd, extended, false); }

    /** Com fixedProto=true também aceita {@link #FIXED_PROTO} (ATSP1..ATSP9); o resto como em {@link #check(String, boolean)}. */
    public static String check(String cmd, boolean extended, boolean fixedProto) { return check(cmd, extended, fixedProto, false); }

    /** Com timingTrial=true também aceita ATAT1 (e só ele); a sanitização é a mesma das outras sobrecargas. */
    public static String check(String cmd, boolean extended, boolean fixedProto, boolean timingTrial) {
        if (cmd == null || cmd.trim().isEmpty()) throw new ObdException.Blocked("comando vazio/invalido: " + cmd);
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c < 32 || c > 126) // barra \r, \n e comandos encadeados
                throw new ObdException.Blocked("caracteres de controle no comando");
        }
        String norm = cmd.replace(" ", "").toUpperCase(Locale.ROOT);
        boolean allowed = ALLOWED.contains(norm) || (extended && EXTENDED.contains(norm)) || (fixedProto && FIXED_PROTO.contains(norm))
                || (timingTrial && ADAPTIVE_TIMING_TRIAL_CMD.equals(norm));
        if (!allowed) throw new ObdException.Blocked("comando OBD nao permitido (somente leitura, modo 01): " + cmd);
        return norm;
    }
}
