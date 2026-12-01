package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plano de consulta do OBD. Puro (testado na JVM).
 *
 * <p>Conjunto básico ({@link #CORE}, paridade com toolkit/obd_elm.py POLL_PIDS) a cada ciclo, menos:
 * <ul>
 *   <li>os que o carro declara NÃO suportados (0100/0120/0140), quando a declaração é conhecida;</li>
 *   <li>os que NUNCA responderam nesta conexão depois de {@link #NEVER_MISSES} ciclos com a ECU viva (algum outro PID
 *   respondeu no mesmo ciclo). Ficam fora e são testados de novo a cada {@link #REPROBE_CYCLES} ciclos. Em campo
 *   (2026-12-01, 308) 0110/012F/0142/0146 nunca responderam e 012F/0142/0146 custavam ~2 s de TIMEOUT cada. Um PID
 *   que já respondeu alguma vez nunca é silenciado, nem os {@link #PROTECTED}.</li>
 * </ul>
 *
 * <p>Extras só entram se o carro os declarar suportados: os "rápidos" (MAP, avanço, correções de combustível) a cada
 * ciclo e os "lentos" (status, tempo de motor, distâncias, pressão atmosférica, etanol, óleo) um por ciclo, em rodízio.
 */
public final class ObdPollPlan {
    /** Conjunto básico (paridade com toolkit/obd_elm.py POLL_PIDS). */
    public static final int[] CORE = {0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x2F, 0x42, 0x46};
    public static final int[] FAST = {0x06, 0x07, 0x0B, 0x0E};
    public static final int[] SLOW = {0x01, 0x52, 0x5C, 0x1F, 0x33, 0x21, 0x31};
    /**
     * Ciclos com a ECU viva e sem resposta até silenciar um PID básico que nunca respondeu. Logs de campo (2026-12-01):
     * PIDs bons erraram até 3 vezes antes da 1ª resposta (010F: 3, 010C: 2); 10 deixa folga para o NO DATA/TIMEOUT
     * intermitente (~35%: 0,35^10 ≈ 3e-5).
     */
    public static final int NEVER_MISSES = 10;
    /** Nunca silenciados: temp. do motor (só o OBD a entrega), rotação e velocidade. */
    public static final int[] PROTECTED = {0x05, 0x0C, 0x0D};
    /** Um PID silenciado volta a ser testado a cada N ciclos. */
    public static final int REPROBE_CYCLES = 30;

    private final List<Integer> fast = new ArrayList<>(), slow = new ArrayList<>();
    private Set<Integer> supported;
    private int next;

    private final Set<Integer> everAnswered = new HashSet<>();
    private final Map<Integer, Integer> misses = new HashMap<>();
    private final Map<Integer, Integer> mutedUntil = new HashMap<>();
    private int cycle;

    /** supported null = desconhecido (nenhum extra; o conjunto básico inteiro). */
    public ObdPollPlan(Set<Integer> supported) { setSupported(supported); }

    /** Declaração de suporte da conexão atual (null ou vazio = desconhecido). Mantém o aprendizado de silêncio. */
    public void setSupported(Set<Integer> sup) {
        supported = sup == null || sup.isEmpty() ? null : new HashSet<>(sup);
        fast.clear();
        slow.clear();
        if (supported == null) return;
        for (int p : FAST) if (supported.contains(p)) fast.add(p);
        for (int p : SLOW) if (supported.contains(p)) slow.add(p);
        if (!slow.isEmpty()) next %= slow.size();
    }

    /**
     * Esquece suporte e silêncios. O provider NÃO chama isto nas quedas do SPP (em campo o link cai a cada ~30 s e o
     * carro é o mesmo): o aprendizado vive enquanto o provider existir (trocar o adaptador em Ajustes cria outro).
     */
    public void resetConnection() {
        setSupported(null);
        everAnswered.clear();
        misses.clear();
        mutedUntil.clear();
        cycle = 0;
    }

    public boolean hasExtras() { return !fast.isEmpty() || !slow.isEmpty(); }

    /** PIDs básicos deste ciclo (avança o contador de ciclos). */
    public List<Integer> coreForCycle() {
        cycle++;
        List<Integer> out = new ArrayList<>();
        for (int p : CORE) {
            if (supported != null && !supported.contains(p)) continue;
            Integer until = mutedUntil.get(p);
            if (until != null) {
                if (cycle < until) continue;
                mutedUntil.put(p, cycle + REPROBE_CYCLES);   // nova tentativa agora; se falhar fica fora outra vez
            }
            out.add(p);
        }
        return out;
    }

    /** Resultado do conjunto básico no ciclo. Sem nenhum PID respondido (ECU dormindo, link caído) nada é aprendido. */
    public void recordCore(Set<Integer> answered, Set<Integer> missed) {
        if (answered == null || answered.isEmpty()) return;
        for (int p : answered) {
            everAnswered.add(p);
            misses.remove(p);
            mutedUntil.remove(p);
        }
        if (missed == null) return;
        for (int p : missed) {
            if (everAnswered.contains(p) || mutedUntil.containsKey(p) || isProtected(p)) continue;
            int n = (misses.containsKey(p) ? misses.get(p) : 0) + 1;
            if (n >= NEVER_MISSES) {
                misses.remove(p);
                mutedUntil.put(p, cycle + REPROBE_CYCLES);
            } else {
                misses.put(p, n);
            }
        }
    }

    /** PIDs básicos silenciados agora (para o Diagnóstico). */
    public Set<Integer> muted() { return new HashSet<>(mutedUntil.keySet()); }

    /** Extras deste ciclo: todos os rápidos suportados + 1 lento (rodízio). */
    public List<Integer> extrasForCycle() {
        List<Integer> out = new ArrayList<>(fast);
        if (!slow.isEmpty()) {
            out.add(slow.get(next % slow.size()));
            next = (next + 1) % slow.size();
        }
        return out;
    }

    public static boolean isProtected(int pid) {
        for (int p : PROTECTED) if (p == pid) return true;
        return false;
    }

    public static boolean isCore(int pid) {
        for (int p : CORE) if (p == pid) return true;
        return false;
    }
}
