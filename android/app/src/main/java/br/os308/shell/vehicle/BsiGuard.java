package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Guarda da leitura da BSI pela tomada de diagnóstico (ADR-026, D5). Lista FECHADA e escrita por extenso; qualquer outro
 * byte é recusado ANTES de sair ({@link ObdException.Blocked}). Esta guarda é independente da {@link ObdGuard} do motor:
 * a do motor continua recusando todos estes pedidos (teste em BsiReaderGuardTest).
 *
 * <p>Pedidos (ADR-026; endereço publicado 0x752 -> 0x652; NADA disto foi visto neste carro, NÃO VERIFICADO):
 * <ul>
 * <li>{@code 21 80}: identificação da BSI;</li>
 * <li>{@code 35 C0 00 00 n 11}: tabela com a posição de cada valor (n = contador do bloco, desde 01; faixa fechada abaixo);</li>
 * <li>{@code 21 C9}: medidas (tanque, óleo, água, revisão);</li>
 * <li>{@code 21 C0}: estado elétrico (tensão da bateria).</li>
 * </ul>
 * Recusados para sempre: 10, 14, 27, 2E, 30, 31, 32, 34, 3B e todo serviço fora desta lista (sessão de escrita, código de
 * segurança, acionar saída, limpar falha, gravar). Se o 21 só responder depois de abrir sessão (10): parar e decidir de novo.
 */
public final class BsiGuard {
    private BsiGuard() {}

    public static final String IDENT = "2180", MEASURES = "21C9", ELECTRIC = "21C0";
    /** Prefixo e sufixo do pedido de tabela; entre eles, 1 byte n. */
    static final String TABLE_PREFIX = "35C00000", TABLE_SUFFIX = "11";
    /** Faixa de n aceita (contador do bloco da tabela; teto do leitor). Quantos blocos o carro tem: NÃO VERIFICADO (F20/C37). */
    public static final int TABLE_N_MIN = 0x01, TABLE_N_MAX = 0x20;
    /** Endereços publicados (informação para o enlace; não usados pela guarda). */
    public static final int REQUEST_ID = 0x752, RESPONSE_ID = 0x652;

    /** Pedidos fixos, na ordem em que o leitor os usa (a tabela, com n variável, vem de {@link #tableRequest}). */
    public static final String[] FIXED_LIST = {IDENT, MEASURES, ELECTRIC};

    /** Serviços proibidos para sempre (ADR-026). Não são "ajuda": a guarda é lista fechada, isto só documenta e testa. */
    public static final int[] FORBIDDEN_SERVICES = {0x10, 0x14, 0x27, 0x2E, 0x30, 0x31, 0x32, 0x34, 0x3B};

    /** Pedido do bloco n da tabela; n fora da faixa lança {@link ObdException.Blocked}. */
    public static String tableRequest(int n) {
        if (n < TABLE_N_MIN || n > TABLE_N_MAX) throw new ObdException.Blocked("BSI: bloco de tabela fora da faixa fechada");
        return TABLE_PREFIX + String.format(Locale.ROOT, "%02X", n) + TABLE_SUFFIX;
    }

    /** Valida e normaliza (maiúsculas, sem espaços). Recusa tudo que não for um dos 4 pedidos da ADR-026. */
    public static String check(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) throw new ObdException.Blocked("BSI: pedido vazio");
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c < 32 || c > 126) throw new ObdException.Blocked("BSI: caracteres de controle no pedido");   // barra \r, \n e encadeados
        }
        String n = cmd.replace(" ", "").toUpperCase(Locale.ROOT);
        for (String ok : FIXED_LIST) if (ok.equals(n)) return n;
        if (isTable(n)) return n;
        throw new ObdException.Blocked("BSI: pedido fora da lista fechada da ADR-026");
    }

    private static boolean isTable(String n) {
        if (n.length() != TABLE_PREFIX.length() + 2 + TABLE_SUFFIX.length()) return false;
        if (!n.startsWith(TABLE_PREFIX) || !n.endsWith(TABLE_SUFFIX)) return false;
        String hex = n.substring(TABLE_PREFIX.length(), TABLE_PREFIX.length() + 2);
        for (int i = 0; i < 2; i++) if (Character.digit(hex.charAt(i), 16) < 0) return false;
        int v = Integer.parseInt(hex, 16);
        return v >= TABLE_N_MIN && v <= TABLE_N_MAX;
    }
}
