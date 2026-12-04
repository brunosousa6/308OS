package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Resultado de uma leitura de diagnóstico (OBD ampliado / ECU PSA): estado honesto (nunca "sucesso" falso), NRC das
 * respostas negativas (7F xx NRC) e utilitários de hexadecimal estritos. Somente leitura; EXPERIMENTAL.
 */
public final class DiagResult {
    public enum Status { OK, NRC, NO_DATA, TIMEOUT, MALFORMED, ERROR, RATE_LIMITED, UNSUPPORTED }

    public final Status status;
    /** Código da resposta negativa (só em NRC), senão -1. */
    public final int nrc;
    /** Texto de apoio (motivo / valor decodificado). */
    public final String text;
    /** Códigos de falha (modos 03/07/0A) quando houver. */
    public final List<String> codes;
    /** Dados brutos em hex (leituras de LID) ou null. */
    public final String hex;

    private DiagResult(Status st, int nrc, String text, List<String> codes, String hex) {
        this.status = st;
        this.nrc = nrc;
        this.text = text;
        this.codes = codes == null ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<>(codes));
        this.hex = hex;
    }

    public static DiagResult ok(String text, List<String> codes, String hex) { return new DiagResult(Status.OK, -1, text, codes, hex); }
    public static DiagResult of(Status st, String text) { return new DiagResult(st, -1, text, null, null); }
    public static DiagResult nrc(int code) { return new DiagResult(Status.NRC, code, nrcName(code), null, null); }

    public boolean isOk() { return status == Status.OK; }

    /** NRC 0x11/0x12/0x31: serviço/subfunção/parâmetro não suportado (não insistir). */
    public boolean isNotSupported() { return status == Status.NRC && (nrc == 0x11 || nrc == 0x12 || nrc == 0x31 || nrc == 0x7F || nrc == 0x7E); }

    /** NRC 0x78: a ECU vai responder depois (nunca reenviar para "acelerar"). */
    public boolean isPending() { return status == Status.NRC && nrc == 0x78; }

    /** Nomes dos NRC genéricos da ISO 14229 / ISO 15031-5 (confirmado, padrão); os demais não são inventados. */
    public static String nrcName(int c) {
        String n;
        switch (c) {
            case 0x10: n = "rejeição geral"; break;
            case 0x11: n = "serviço não suportado"; break;
            case 0x12: n = "subfunção não suportada"; break;
            case 0x13: n = "tamanho/formato incorreto"; break;
            case 0x21: n = "ocupado, repetir depois"; break;
            case 0x22: n = "condições incorretas"; break;
            case 0x31: n = "fora de faixa / PID não suportado"; break;
            case 0x33: n = "acesso negado"; break;
            case 0x78: n = "resposta pendente"; break;
            case 0x7E: n = "subfunção não suportada na sessão"; break;
            case 0x7F: n = "serviço não suportado na sessão"; break;
            default: n = "não documentado"; break;
        }
        return String.format(Locale.ROOT, "NRC 0x%02X (%s)", c, n);
    }

    @Override public String toString() { return status + (nrc >= 0 ? " nrc=" + nrc : "") + (text != null ? " " + text : ""); }

    // ---------------------------------------------------------------- hex estrito

    /**
     * Agrupa as linhas da resposta do ELM em mensagens de bytes. Linhas "0:", "1:" (quadros CAN) formam UMA mensagem;
     * a linha de tamanho (3 dígitos hex) é descartada; cada linha simples é uma mensagem. Qualquer token que não seja
     * hexadecimal par = resposta malformada: devolve null.
     */
    public static List<int[]> messages(List<String> lines) {
        List<int[]> out = new ArrayList<>();
        List<Integer> frame = null;
        for (String raw : lines) {
            if (raw == null) return null;
            String ln = raw.trim().toUpperCase(Locale.ROOT);
            boolean prefixed = ln.length() >= 2 && ln.charAt(1) == ':' && Character.digit(ln.charAt(0), 16) >= 0;
            if (prefixed) ln = ln.substring(2);
            ln = ln.replace(" ", "");
            if (!prefixed && ln.length() == 3 && ln.matches("[0-9A-F]{3}")) continue;   // cabeçalho de tamanho do ELM
            if (ln.isEmpty() || ln.length() % 2 != 0 || !ln.matches("[0-9A-F]+")) return null;
            if (prefixed) {
                if (frame == null) frame = new ArrayList<>();
            } else if (frame != null) {
                out.add(toArray(frame));
                frame = null;
            }
            List<Integer> target = prefixed ? frame : new ArrayList<Integer>();
            for (int i = 0; i < ln.length(); i += 2) target.add(Integer.parseInt(ln.substring(i, i + 2), 16));
            if (!prefixed) out.add(toArray(target));
        }
        if (frame != null) out.add(toArray(frame));
        return out;
    }

    private static int[] toArray(List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    public static String hex(int[] b, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to && i < b.length; i++) sb.append(sb.length() == 0 ? "" : " ").append(String.format(Locale.ROOT, "%02X", b[i]));
        return sb.toString();
    }
}
