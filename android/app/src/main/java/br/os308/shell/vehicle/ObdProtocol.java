package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Leitura do protocolo OBD do ELM327 a partir da resposta do ATDPN (comando do ADAPTADOR, lista fechada). Lógica pura.
 * Formato do ELM327 (datasheet): em modo automático o ATDPN devolve "A" + dígito ("A6"); com protocolo fixo devolve só o dígito
 * ("6"); "A0"/"0" = automático e AINDA SEM protocolo determinado. Só 1..9 contam como identificado (A, B, C = SAE J1939/CAN
 * definido pelo usuário: não são fixáveis aqui). Qualquer outra coisa ("?", vazio, lixo, SEARCHING...) = não identificado.
 * Quando o protocolo vale: SÓ depois do primeiro DATA válido da ECU (campo 2026-12-06: o ATDPN logo após o reinit devolveu "A0" 21/21).
 */
public final class ObdProtocol {
    private ObdProtocol() { }

    /** "1".."9" se a resposta identifica o protocolo; senão null. */
    public static String identify(ElmSession.Reply r) {
        if (r == null || r.lines == null) return null;
        for (String ln : r.lines) {
            String t = ln.replace(" ", "").toUpperCase(Locale.ROOT);
            if (t.isEmpty()) continue;
            if (t.length() == 2 && t.charAt(0) == 'A' && isDigit19(t.charAt(1))) return t.substring(1);   // automático: A6
            if (t.length() == 1 && isDigit19(t.charAt(0))) return t;                                        // fixo: 6
            return null;                                                                                    // A0, 0, A, ?, lixo
        }
        return null;
    }

    private static boolean isDigit19(char c) { return c >= '1' && c <= '9'; }

    /** Falha que invalida um protocolo fixo: busca sem ECU ou erro de inicialização do barramento. */
    public static boolean isBusFailure(ElmSession.Reply r) {
        if (r == null) return false;
        if ("UNABLE TO CONNECT".equals(r.status)) return true;
        if (!"ERROR".equals(r.status)) return false;
        for (String ln : r.lines) if (ln.toUpperCase(Locale.ROOT).contains("BUS INIT")) return true;
        return false;
    }
}
