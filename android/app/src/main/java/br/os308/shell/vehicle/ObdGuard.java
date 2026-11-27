package br.os308.shell.vehicle;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Lista fechada de comandos permitidos ao adaptador ELM327 (ADR-004, somente leitura). Mesma lista de
 * toolkit/obd_elm.py: AT de inicialização + modo 01 dos PIDs que o {@link Obd2Decoder} conhece.
 * Todo o resto (04 apagar DTC, 08, 2F, 3B, 22, 10, qualquer escrita, PIDs proprietários) é recusado.
 * Fórmulas SAE J1979: confirmado. Comportamento em hardware: NÃO VERIFICADO.
 */
public final class ObdGuard {
    private ObdGuard() {}

    public static final String[] INIT_SEQUENCE = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"};
    /** PIDs do modo 01 consultados, em ordem crescente (os mesmos do decodificador). */
    public static final int[] POLL_PIDS = pollPids();
    public static final Set<String> ALLOWED = allowed();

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
        return Collections.unmodifiableSet(s);
    }

    public static String cmdFor(int pid) { return String.format(Locale.ROOT, "01%02X", pid); }

    /** Valida e normaliza (maiúsculas, sem espaços). Lança {@link ObdException.Blocked} se não permitido. */
    public static String check(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) throw new ObdException.Blocked("comando vazio/invalido: " + cmd);
        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);
            if (c < 32 || c > 126) // barra \r, \n e comandos encadeados
                throw new ObdException.Blocked("caracteres de controle no comando");
        }
        String norm = cmd.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!ALLOWED.contains(norm)) throw new ObdException.Blocked("comando OBD nao permitido (somente leitura, modo 01): " + cmd);
        return norm;
    }
}
