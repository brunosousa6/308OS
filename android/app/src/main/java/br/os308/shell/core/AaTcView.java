package br.os308.shell.core;

/**
 * Coluna do Android Auto dividido ({@code aa_tc_view}): "viagem" (Minha viagem, padrão), "bordo" (Computador original) ou "motor" (OBD).
 * Migração ÚNICA (Cockpit V3): a preferência antiga (qualquer valor, inclusive ausente) vira "viagem" uma vez, marcada por
 * {@code aa_tc_rev=1}; depois disso a escolha manual é respeitada. Lógica pura sobre {@link KeyValueStore.Writable} (testável na JVM).
 */
public final class AaTcView {
    public static final String KEY = "aa_tc_view", KEY_REV = "aa_tc_rev";
    public static final int REV = 1;
    public static final String VIAGEM = "viagem", BORDO = "bordo", MOTOR = "motor";

    private AaTcView() { }

    /** Valor efetivo; aplica a migração (uma vez) antes de ler. */
    public static String read(KeyValueStore.Writable s) {
        if (s.getInt(KEY_REV, 0) < REV) {
            s.putString(KEY, VIAGEM);
            s.putInt(KEY_REV, REV);
        }
        return sanitize(s.getString(KEY, VIAGEM));
    }

    /** Escolha manual: grava o valor e já marca a revisão (nada a migrar depois). */
    public static void write(KeyValueStore.Writable s, String v) {
        s.putInt(KEY_REV, REV);
        s.putString(KEY, sanitize(v));
    }

    /** Qualquer valor desconhecido ou nulo vale "viagem" (padrão). */
    public static String sanitize(String v) { return MOTOR.equals(v) || BORDO.equals(v) ? v : VIAGEM; }
}
