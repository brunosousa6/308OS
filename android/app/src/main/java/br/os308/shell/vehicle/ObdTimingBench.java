package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Ensaio de campo do tempo de resposta do ELM (só no APK TESTE, uma vez por processo). Medido em 22/12: AT responde em ~42 ms e todo
 * PID leva ~400 ms ou mais, com ou sem dado, mesmo com 010C1. Compara ajustes DO ADAPTADOR com a mesma leitura 010C e restaura o
 * padrão no fim. Nada novo é enviado ao carro.
 */
final class ObdTimingBench {
    static final String[] RESTORE = {"ATAT0", "ATSTC8"};
    static final String[][] CONFIGS = {{"ATAT0", "ATSTC8"}, {"ATAT0", "ATST32"}, {"ATAT0", "ATST19"}, {"ATAT1", "ATSTC8"}, {"ATAT2", "ATSTC8"}};
    static final Set<String> COMMANDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList("ATAT0", "ATAT1", "ATAT2", "ATSTC8", "ATST32", "ATST19")));
    static final int READS = 5;

    private ObdTimingBench() { }

    /** Uma linha por ajuste: "ATAT1 ATSTC8: 120 118 ... DATA=5/5". {@code stop} (chamada) interrompe entre comandos. */
    static List<String> run(ElmSession s, ElmTransport t, BooleanSupplier stop) {
        List<String> out = new ArrayList<>();
        t.setTimingBench(true);
        try {
            for (String[] cfg : CONFIGS) {
                StringBuilder sb = new StringBuilder(cfg[0] + " " + cfg[1] + ":");
                for (String c : cfg) if (!"OK".equals(s.send(c).status)) sb.append(' ').append(c).append("=recusado");
                int ok = 0;
                for (int i = 0; i < READS; i++) {
                    if (stop.getAsBoolean()) return out;
                    ElmSession.Reply r = s.send("010C");
                    sb.append(' ').append(r.latencyMs);
                    if ("DATA".equals(r.status)) ok++;
                }
                out.add(sb.append(" DATA=").append(ok).append('/').append(READS).toString());
            }
        } catch (ObdException.Timeout ex) {
            out.add("interrompido: " + ex.getMessage());
        } finally {
            try {
                for (String c : RESTORE) s.send(c);
            } catch (ObdException.Timeout ex) {
                out.add("restauração sem resposta");
            } finally {
                t.setTimingBench(false);
            }
        }
        return out;
    }
}
