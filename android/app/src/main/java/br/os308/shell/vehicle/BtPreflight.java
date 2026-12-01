package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Checagens antes do connect() RFCOMM (puro, sem android.*). Na K2001N o Bluetooth real é a pilha GOC
 * (gocsdk_xr829): o framework encaminha o RFCOMM para ela (confirmado com o TouchScan em 2026-12-01), mas
 * isEnabled()/getBondState() podem vir de uma camada que discorda. Por isso só "sem adaptador" bloqueia; o resto
 * vira aviso, o connect() é tentado e os avisos entram na mensagem de erro se ele falhar.
 * Nada aqui liga o Bluetooth ou pareia (só leitura de estado).
 */
public final class BtPreflight {
    private BtPreflight() { }

    public static final class Result {
        public final String fatal;              // != null: não tentar conectar
        public final List<String> warnings;

        Result(String fatal, List<String> warnings) {
            this.fatal = fatal;
            this.warnings = Collections.unmodifiableList(warnings);
        }

        /** "" sem avisos; senão "avisos: a; b". */
        public String summary() {
            if (warnings.isEmpty()) return "";
            StringBuilder b = new StringBuilder("avisos: ");
            for (int i = 0; i < warnings.size(); i++) {
                if (i > 0) b.append("; ");
                b.append(warnings.get(i));
            }
            return b.toString();
        }
    }

    public static Result evaluate(boolean hasAdapter, boolean enabled, boolean bondStateBonded, boolean inBondedList) {
        List<String> w = new ArrayList<>();
        if (!hasAdapter) return new Result("este aparelho nao tem Bluetooth", w);
        if (!enabled) w.add("Bluetooth do sistema aparece desligado (o 308 OS nao o altera)");
        if (!bondStateBonded && inBondedList) w.add("getBondState discorda da lista de pareados");
        else if (!bondStateBonded) w.add("adaptador nao consta como pareado: parear pelo menu Bluetooth da central");
        return new Result(null, w);
    }
}
