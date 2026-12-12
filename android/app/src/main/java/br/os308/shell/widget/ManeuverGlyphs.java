package br.os308.shell.widget;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.navigation.NavigationSnapshot.Maneuver;

/**
 * Geometria pura (sem android.*) das setas de manobra, numa grade 0..100 (y para baixo). Cada seta é UM polígono fechado (corpo + ponta),
 * gerado por uma "tartaruga" (trecho reto + curva + ponta) e normalizado para caber em 84 unidades, centrado. As versões à direita são o
 * ESPELHO EXATO (x -> 100 - x) das da esquerda, por construção. UNKNOWN não tem seta; ROUNDABOUT tem só a haste de entrada (o anel é desenhado
 * pela view) e nenhuma ponta: o desenho não sugere a direção da saída.
 */
public final class ManeuverGlyphs {
    private ManeuverGlyphs() { }

    public static final float GRID = 100f;
    /** Anel da rotatória: centro, raio da linha central e espessura (unidades da grade). */
    public static final float RING_CX = 50f, RING_CY = 42f, RING_R = 24f, RING_W = 10f;

    private static final float STEM_HALF = 7f, HEAD_HALF = 20f, HEAD_LEN = 26f, FIT = 84f;
    private static final float[][] BODY = new float[Maneuver.values().length][];
    private static final float[][] GHOST = new float[Maneuver.values().length][];

    static {
                for (Maneuver left : new Maneuver[] {Maneuver.LEFT, Maneuver.SLIGHT_LEFT, Maneuver.SHARP_LEFT, Maneuver.UTURN_LEFT, Maneuver.EXIT_LEFT}) {
            float[] b;
            switch (left) {
                case LEFT: b = build(30, 90, 22, 14); break;
                case SLIGHT_LEFT: b = build(30, 40, 45, 20); break;
                case SHARP_LEFT: b = build(30, 125, 16, 12); break;
                case UTURN_LEFT: b = build(44, 180, 20, 22); break;
                default: b = build(18, 30, 45, 26); break;
            }
            float[][] both = normalize(b, ghostOf(left));
            BODY[left.ordinal()] = both[0];
            GHOST[left.ordinal()] = both[1];
            Maneuver right = mirrorOf(left);
            BODY[right.ordinal()] = mirror(both[0]);
            GHOST[right.ordinal()] = both[1] == null ? null : mirror(both[1]);
        }
        BODY[Maneuver.STRAIGHT.ordinal()] = normalize(build(36, 0, 0, 0), null)[0];
        // rotatória: só a haste de entrada, na parte de baixo do anel
        BODY[Maneuver.ROUNDABOUT.ordinal()] = new float[] {45f, 92f, 45f, 64f, 55f, 64f, 55f, 92f};
    }

    /** Pares x,y do contorno da seta (nunca null para manobras com desenho; null para UNKNOWN). */
    public static float[] body(Maneuver m) { return m == null ? null : BODY[m.ordinal()]; }

    /** Continuação reta esmaecida (só saídas); null nos demais. */
    public static float[] ghost(Maneuver m) { return m == null ? null : GHOST[m.ordinal()]; }

    public static boolean hasRing(Maneuver m) { return m == Maneuver.ROUNDABOUT; }

    /** Espelho exato no eixo vertical central da grade. */
    public static float[] mirror(float[] pts) {
        float[] r = new float[pts.length];
        for (int i = 0; i < pts.length; i += 2) {
            r[i] = GRID - pts[i];
            r[i + 1] = pts[i + 1];
        }
        return r;
    }

    public static Maneuver mirrorOf(Maneuver m) {
        switch (m) {
            case LEFT: return Maneuver.RIGHT;
            case SLIGHT_LEFT: return Maneuver.SLIGHT_RIGHT;
            case SHARP_LEFT: return Maneuver.SHARP_RIGHT;
            case UTURN_LEFT: return Maneuver.UTURN_RIGHT;
            case EXIT_LEFT: return Maneuver.EXIT_RIGHT;
            case RIGHT: return Maneuver.LEFT;
            case SLIGHT_RIGHT: return Maneuver.SLIGHT_LEFT;
            case SHARP_RIGHT: return Maneuver.SHARP_LEFT;
            case UTURN_RIGHT: return Maneuver.UTURN_LEFT;
            case EXIT_RIGHT: return Maneuver.EXIT_LEFT;
            default: return m;
        }
    }

    // ---------------------------------------------------------------- gerador

    private static float[] ghostOf(Maneuver m) {
        if (m != Maneuver.EXIT_LEFT) return null;
        // haste reta do ponto onde a saída se separa (depois de 18 unidades) até 44 unidades acima
        return new float[] {-STEM_HALF, -18f, STEM_HALF, -18f, STEM_HALF, -62f, -STEM_HALF, -62f};
    }

    /**
     * Gera a seta que curva para a ESQUERDA (o outro sentido é espelho).
     * @param first  trecho reto inicial
     * @param turn   graus da curva (0 = sem curva)
     * @param radius raio da curva
     * @param last   trecho reto depois da curva (STRAIGHT usa 0 e a ponta direto)
     */
    private static float[] build(float first, float turn, float radius, float last) {
        List<float[]> c = new ArrayList<>();
        float x = 0f, y = 0f, th = (float) (-Math.PI / 2);
        c.add(new float[] {x, y});
        float[] p = line(c, x, y, th, first);
        x = p[0];
        y = p[1];
        if (turn > 0f) {
            float rad = (float) Math.toRadians(turn);
            float cx = x + radius * (float) Math.cos(th - Math.PI / 2), cy = y + radius * (float) Math.sin(th - Math.PI / 2);
            int steps = Math.max(2, (int) Math.ceil(turn / 6f));
            for (int i = 1; i <= steps; i++) {
                float t2 = th - rad * i / steps;
                add(c, cx - radius * (float) Math.cos(t2 - Math.PI / 2), cy - radius * (float) Math.sin(t2 - Math.PI / 2));
            }
            th -= rad;
            float[] e = c.get(c.size() - 1);
            p = line(c, e[0], e[1], th, last);
        }
        int n = c.size();
        float[] L = new float[2 * n], R = new float[2 * n];
        for (int i = 0; i < n; i++) {
            float[] a = c.get(Math.max(0, i - 1)), b = c.get(Math.min(n - 1, i + 1));
            float tx = b[0] - a[0], ty = b[1] - a[1], len = (float) Math.hypot(tx, ty);
            tx /= len;
            ty /= len;
            float[] q = c.get(i);
            L[2 * i] = q[0] + STEM_HALF * ty;        // esquerda do rumo = (ty, -tx)
            L[2 * i + 1] = q[1] - STEM_HALF * tx;
            R[2 * i] = q[0] - STEM_HALF * ty;
            R[2 * i + 1] = q[1] + STEM_HALF * tx;
        }
        float[] e = c.get(n - 1), s = c.get(n - 2);
        float dx = e[0] - s[0], dy = e[1] - s[1], dl = (float) Math.hypot(dx, dy);
        dx /= dl;
        dy /= dl;
        float[] out = new float[2 * (2 * n + 3)];
        int k = 0;
        for (int i = 0; i < n; i++) { out[k++] = L[2 * i]; out[k++] = L[2 * i + 1]; }
        out[k++] = e[0] + HEAD_HALF * dy;
        out[k++] = e[1] - HEAD_HALF * dx;
        out[k++] = e[0] + HEAD_LEN * dx;
        out[k++] = e[1] + HEAD_LEN * dy;
        out[k++] = e[0] - HEAD_HALF * dy;
        out[k++] = e[1] + HEAD_HALF * dx;
        for (int i = n - 1; i >= 0; i--) { out[k++] = R[2 * i]; out[k++] = R[2 * i + 1]; }
        return out;
    }

    private static float[] line(List<float[]> c, float x, float y, float th, float len) {
        if (len <= 0f) return new float[] {x, y};
        int steps = Math.max(1, (int) Math.ceil(len / 8f));
        for (int i = 1; i <= steps; i++) add(c, x + (float) Math.cos(th) * len * i / steps, y + (float) Math.sin(th) * len * i / steps);
        return new float[] {x + (float) Math.cos(th) * len, y + (float) Math.sin(th) * len};
    }

    private static void add(List<float[]> c, float x, float y) {
        float[] l = c.get(c.size() - 1);
        if (Math.hypot(x - l[0], y - l[1]) > 0.01) c.add(new float[] {x, y});
    }

    /** Escala uniforme para caber em FIT unidades e centraliza o conjunto (corpo + haste esmaecida) na grade. */
    private static float[][] normalize(float[] body, float[] ghost) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] a : new float[][] {body, ghost}) {
            if (a == null) continue;
            for (int i = 0; i < a.length; i += 2) {
                minX = Math.min(minX, a[i]);
                maxX = Math.max(maxX, a[i]);
                minY = Math.min(minY, a[i + 1]);
                maxY = Math.max(maxY, a[i + 1]);
            }
        }
        float k = FIT / Math.max(maxX - minX, maxY - minY);
        float ox = GRID / 2f - k * (minX + maxX) / 2f, oy = GRID / 2f - k * (minY + maxY) / 2f;
        return new float[][] {apply(body, k, ox, oy), ghost == null ? null : apply(ghost, k, ox, oy)};
    }

    private static float[] apply(float[] a, float k, float ox, float oy) {
        float[] r = new float[a.length];
        for (int i = 0; i < a.length; i += 2) {
            r[i] = a[i] * k + ox;
            r[i + 1] = a[i + 1] * k + oy;
        }
        return r;
    }
}
