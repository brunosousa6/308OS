package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Leitura dos códigos de falha do ABS (ADR-029), SÓ LEITURA e lista fechada própria; a {@link ObdGuard} continua recusando tudo isto.
 * Só roda a pedido explícito ({@link #request}), com o carro parado, e antes de transmitir escuta o CAN dos pinos 6/14.
 * Endereços do PSA-RE 67f7581 (ABS 6AD/68D; BSI 752/652 só como controle): NÃO VERIFICADOS neste carro até a primeira resposta.
 * Apagar (14), abrir sessão (10/81), segurança (27), atuadores e escrita não existem aqui.
 */
public final class AbsProbe {
    static final String IDENT = "2180", READ_ALL = "17FF00", LISTEN = "ATMA";
    static final long REQUEST_TTL_MS = 60 * 60_000L, LISTEN_MS = 1500, PARKED_MS = 3000, CAN_ALIVE_MS = 10 * 60_000L;
    private static final String[] ABS = {"6AD", "68D"}, BSI = {"752", "652"};
    static final Set<String> COMMANDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("ATSP6", "ATSP8", LISTEN,
            "ATSH6AD", "ATCRA68D", "ATFCSH6AD", "ATSH752", "ATCRA652", "ATFCSH752", "ATFCSD300000", "ATFCSM1", IDENT, READ_ALL)));

    private static volatile long requestedAt = Long.MIN_VALUE;

    private AbsProbe() { }

    /** Pede uma leitura; vale por {@link #REQUEST_TTL_MS}, à espera de o carro parar. */
    public static void request(long nowMono) { requestedAt = nowMono; }

    static boolean pending(long nowMono) {
        long at = requestedAt;
        return at != Long.MIN_VALUE && nowMono - at >= 0 && nowMono - at < REQUEST_TTL_MS;
    }

    /**
     * Parado: 010D = 0 desde {@code zeroSince} por {@link #PARKED_MS}, sem CAN acima de zero depois disso. Exige ter visto o CAN
     * acusar movimento há pouco: é ele que interrompe a leitura na arrancada, então CAN mudo desde sempre = não começa.
     */
    static boolean mayStart(long zeroSince, long canMovingAt, long now) {
        return canMovingAt != Long.MIN_VALUE && canMovingAt < zeroSince && now - canMovingAt <= CAN_ALIVE_MS && now - zeroSince >= PARKED_MS;
    }

    /** {@code parked} é conferido antes de CADA comando; falso interrompe sem enviar mais nada e o pedido fica para a próxima parada. */
    static List<String> run(ElmSession s, ElmTransport t, BooleanSupplier parked) {
        List<String> out = new ArrayList<>();
        long asked = requestedAt;
        requestedAt = Long.MIN_VALUE;
        t.setAbsProbe(true);
        try {
            boolean bus = false;
            if (accepted(send(s, "ATSP6", parked)))                    // OBD padrão, já liberado: diz se alguém confirma quadros em 6/14
                out.add("controle 0100 a 500 kbps: " + send(s, "0100", parked).lines);
            for (String c : new String[]{"ATSP6", "ATSP8"}) {          // CAN de 11 bits a 500 e a 250 kbps: só escuta
                if (!accepted(send(s, c, parked))) { out.add("adaptador recusou " + c); continue; }
                if (!parked.getAsBoolean()) throw new Moving();
                String heard = s.listen(LISTEN_MS);
                out.add("escuta " + c + ": " + (heard.length() > 160 ? heard.substring(0, 160) + "…" : heard).replace('\r', '|'));
                if (hasFrames(heard)) { bus = true; break; }
            }
            if (!bus) { out.add("RESULTADO sem quadros CAN nos pinos 6/14; nada foi pedido ao ABS"); return out; }
            int[] id = ask(s, ABS, IDENT, parked, out);
            if (id == null) {
                boolean bsi = ask(s, BSI, IDENT, parked, out) != null;
                out.add("RESULTADO ABS mudo; BSI " + (bsi ? "respondeu" : "muda"));
                return out;
            }
            List<String> f = faults(ask(s, ABS, READ_ALL, parked, out));
            if (f == null) out.add("RESULTADO ABS respondeu, lista de códigos inválida ou recusada");
            else out.add("RESULTADO " + f.size() + " código(s) no ABS " + f);
        } catch (Moving ex) {
            requestedAt = asked;
            out.add("interrompido: carro em movimento; tenta de novo na próxima parada");
        } catch (ObdException.Timeout ex) {
            out.add("RESULTADO interrompido, sem conclusão sobre o ABS: " + ex.getMessage());
        } finally {
            t.setAbsProbe(false);
        }
        return out;
    }

    private static final class Moving extends RuntimeException { }

    private static ElmSession.Reply send(ElmSession s, String cmd, BooleanSupplier parked) {
        if (!parked.getAsBoolean()) throw new Moving();
        return s.send(cmd, 5000, 0);
    }

    /** O clone deste carro responde OK e pode emendar "SEARCHING... UNABLE TO CONNECT" (campo 22/12): vale a primeira linha. */
    private static boolean accepted(ElmSession.Reply r) { return !r.lines.isEmpty() && r.lines.get(0).equalsIgnoreCase("OK"); }

    private static int[] ask(ElmSession s, String[] node, String cmd, BooleanSupplier parked, List<String> out) {
        for (String c : new String[]{"ATSH" + node[0], "ATCRA" + node[1], "ATFCSH" + node[0], "ATFCSD300000", "ATFCSM1"}) {
            if (accepted(send(s, c, parked))) continue;
            out.add("adaptador recusou " + c);
            if (c.startsWith("ATSH") || c.startsWith("ATCRA")) return null;
        }
        ElmSession.Reply r = send(s, cmd, parked);
        out.add(node[0] + " " + cmd + ": " + r.lines);
        return payload(r.lines);
    }

    static boolean hasFrames(String heard) {
        for (String l : heard.split("[\r\n>]+")) if (l.replace(" ", "").matches("([0-9A-F]{2}){2,8}")) return true;
        return false;
    }

    /** Remonta a resposta do ELM (um quadro, ou tamanho + "0:", "1:"...). null = não é hexadecimal. "7F xx 78" (pendente) é pulado. */
    static int[] payload(List<String> lines) {
        StringBuilder hex = new StringBuilder();
        int len = -1;
        for (String raw : lines) {
            String l = raw.replace(" ", "").toUpperCase(Locale.ROOT);
            if (l.matches("[0-9A-F]:([0-9A-F]{2})+")) hex.append(l.substring(2));
            else if (l.matches("[0-9A-F]{3}")) len = Integer.parseInt(l, 16);
            else if (l.matches("([0-9A-F]{2})+") && !l.matches("7F[0-9A-F]{2}78")) hex.append(l);
        }
        int n = hex.length() / 2;
        if (n == 0 || len > n) return null;       // vazio ou truncado
        if (len >= 0) n = len;
        int[] r = new int[n];
        for (int i = 0; i < n; i++) r[i] = Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return r;
    }

    /** "57 n [HI LO ESTADO]..." em texto; null = resposta recusada, truncada ou de outro serviço (NUNCA vira "sem falhas"). */
    static List<String> faults(int[] d) {
        if (d == null || d.length < 2 || d[0] != 0x57 || d.length < 2 + 3 * d[1]) return null;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < d[1]; i++) {
            int hi = d[2 + 3 * i], lo = d[3 + 3 * i], st = d[4 + 3 * i];
            String w = wheel(hi << 8 | lo);
            out.add(String.format(Locale.ROOT, "%c%X%X%02X estado=%02X%s", "PCBU".charAt(hi >> 6), hi >> 4 & 3, hi & 15, lo, st,
                    w == null ? "" : " roda " + w));
        }
        return out;
    }

    /** Roda do sensor, pelos catálogos MK70/MK60/MK100 do PSA-RE; null = outro código. */
    static String wheel(int raw) {
        switch (raw) {
            case 0x5320: case 0x5321: return "dianteira esquerda";
            case 0x5325: case 0x5326: return "traseira esquerda";
            case 0x5330: case 0x5331: return "dianteira direita";
            case 0x5335: case 0x5336: return "traseira direita";
            default: return null;
        }
    }
}
