package br.os308.shell.vehicle;

/**
 * Grau de confiança POR VARIÁVEL dos quadros Raise (não por quadro: ser FD não confirma tudo). Fonte única:
 * {@code docs/research/RAISE_CAPTURE_ANALYSIS.md}, rubrica (linha 83: confirmado = &ge; 2 amostras de painel distintas, uma só
 * hipótese, unidade informada) aplicada à tabela de campo de 2026-12-06 (linhas 126-136). N = nº de valores de painel distintos
 * casados com o bruto. A tabela do doc marca como "confirmado" itens com N=1; aqui a rubrica vence (N=1 = PROVÁVEL) e a
 * divergência fica registrada para o arquiteto (decisão pendente: promover com N=1 ou exigir 2ª amostra).
 */
public final class RaiseConfidence {
    private RaiseConfidence() {}

    public enum Grade { CONFIRMED, PROBABLE, UNVERIFIED }

    /** Variável do quadro: tipo + posição do u16. */
    public enum Field {
        INST_OIL("0x33 u16[0] consumo instantâneo"),
        INST_RANGE("0x33 u16[1] autonomia"),
        INST_DIST("0x33 u16[2] distância (instantâneo)"),
        A_OIL("0x34 u16[0] consumo médio A"),
        A_SPEED("0x34 u16[1] velocidade média A"),
        A_KM("0x34 u16[2] distância A"),
        B_OIL("0x35 u16[0] consumo médio B"),
        B_SPEED("0x35 u16[1] velocidade média B"),
        B_KM("0x35 u16[2] distância B");

        public final String what;

        Field(String what) { this.what = what; }
    }

    /** Grau do VALOR decodificado (formato FD). O formato 2E experimental nunca passa de não verificado. */
    public static Grade grade(Field f, boolean fd) {
        if (!fd) return Grade.UNVERIFIED;
        switch (f) {
            case A_OIL: return Grade.CONFIRMED;          // 97 e 98 (10,3 km/L): 2 valores distintos, km/L = 1000/bruto
            case INST_OIL: return Grade.UNVERIFIED;      // nenhuma amostra fora da sentinela 0xFFFF (parado)
            case INST_DIST: return Grade.UNVERIFIED;     // só a sentinela 0x1999 foi vista
            default: return Grade.PROBABLE;              // N = 1 (autonomia 140; A 61 km / 50 km/h; B 1521 km / 161 / 21 km/h)
        }
    }

    /** Valores de painel distintos que sustentam o grau (0 = nenhum valor válido visto). */
    public static int samples(Field f, boolean fd) {
        if (!fd) return 0;
        switch (f) {
            case A_OIL: return 2;
            case INST_OIL: case INST_DIST: return 0;
            default: return 1;
        }
    }

    /** Grau do SENTINELA (valor que significa "indisponível"): 0xFFFF confirmado (painel "--"); 0x1999 provável. */
    public static Grade sentinelGrade(Field f, int raw) {
        if (raw == 0xFFFF) return f == Field.INST_OIL ? Grade.CONFIRMED : Grade.UNVERIFIED;   // visto só no consumo instantâneo
        if (raw == 0x1999) return f == Field.INST_DIST ? Grade.PROBABLE : Grade.UNVERIFIED;
        return Grade.UNVERIFIED;
    }

    public static Field fieldOf(int type, int slot) {
        switch (type) {
            case NwdTripFrame.INSTANT: return slot == 0 ? Field.INST_OIL : slot == 1 ? Field.INST_RANGE : Field.INST_DIST;
            case NwdTripFrame.TRIP_A: return slot == 0 ? Field.A_OIL : slot == 1 ? Field.A_SPEED : Field.A_KM;
            default: return slot == 0 ? Field.B_OIL : slot == 1 ? Field.B_SPEED : Field.B_KM;
        }
    }
}
