package br.os308.shell.widget;

/**
 * Geometria PURA (sem android.graphics, testável na JVM) da folha do ECO Cockpit V3.
 *
 * <p>A folha é desenhada num quadro local com o eixo vertical (ponta em cima, base embaixo): cada lado é construído por ESPELHAMENTO exato do
 * outro, então a simetria é garantida. Depois o conjunto é inclinado {@link #TILT_DEG} graus (ponta para cima/direita) e normalizado: a caixa
 * da folha (contorno + cabo) fica CENTRADA na origem e QUADRADA, indo de -1 a +1. Com a inclinação de 45 graus a caixa é quadrada por simetria
 * (o espelho em torno do eixo troca x por y). O desenho em pixels usa UMA escala ({@link #scale}) pela MENOR dimensão: nunca estica pela
 * proporção do card.
 *
 * <p>Formato dos arrays: {@link #LEAF} = moveTo(x,y) + 4 cúbicas (6 floats cada: c1, c2, fim) + fecha; as duas primeiras cúbicas são o lado
 * direito (ponta -> base), então {@link #HALF_LEN} floats do início fecham a MEIA folha (o fechamento é a própria nervura). {@link #VEIN} =
 * moveTo + lineTo (cabo -> perto da ponta). {@link #BRANCHES} = 6 quadráticas (moveTo, controle, fim; 6 floats cada).
 */
final class EcoLeafGeometry {
    /** Inclinação da folha: ponta para o canto superior direito. 45 graus = caixa exatamente quadrada. */
    static final float TILT_DEG = 45f;
    /** Lado da caixa da folha em relação à MENOR dimensão do view. */
    static final float FILL = 0.70f;
    /** Floats de {@link #LEAF} que formam a meia folha (moveTo + 2 cúbicas). */
    static final int HALF_LEN = 14;

    /** Contorno: moveTo(tip) + 4 cúbicas (direita: ponta->largura, largura->base; esquerda espelhada de volta). 26 floats. */
    static final float[] LEAF;
    /** Nervura central: moveTo(cabo) + lineTo(perto da ponta). 4 floats. */
    static final float[] VEIN;
    /** Ramos: 3 pares (direita/esquerda), cada um moveTo + quadTo (6 floats). 36 floats. */
    static final float[] BRANCHES;
    /** Ponta do cabo (parte da caixa). */
    private static final float[] STEM_END;

    static {
        // quadro local: x p/ direita, y p/ baixo, ponta em (0,-1), base em (0,0.93)
        float[] right = {   // lado direito: P0 já é a ponta; só c1,c2,fim de cada cúbica
                0.20f, -0.70f, 0.52f, -0.38f, 0.54f, 0.08f,
                0.56f, 0.50f, 0.28f, 0.80f, 0.00f, 0.93f};
        float[] leaf = new float[26];
        leaf[0] = 0f;
        leaf[1] = -1f;
        System.arraycopy(right, 0, leaf, 2, 12);
        // lado esquerdo: cúbicas do direito percorridas ao contrário, com x negado (c1/c2 trocam de ordem)
        // base(0,0.93) -> c1(-0.28,0.80) c2(-0.56,0.50) fim(-0.54,0.08); depois c1(-0.52,-0.38) c2(-0.20,-0.70) fim(0,-1)
        float[] left = {
                -0.28f, 0.80f, -0.56f, 0.50f, -0.54f, 0.08f,
                -0.52f, -0.38f, -0.20f, -0.70f, 0.00f, -1.00f};
        System.arraycopy(left, 0, leaf, 14, 12);
        float[] vein = {0f, 1.12f, 0f, -0.58f};
        // ramos: início na nervura (y0), controle e fim sobem em direção à borda; lado esquerdo = x negado
        float[][] br = {   // y0, ctrlX, ctrlY, endX, endY
                {0.46f, 0.14f, 0.40f, 0.30f, 0.20f},
                {0.10f, 0.15f, 0.04f, 0.33f, -0.20f},
                {-0.22f, 0.10f, -0.28f, 0.21f, -0.46f}};
        float[] branches = new float[36];
        for (int i = 0; i < 3; i++) {
            for (int side = 0; side < 2; side++) {
                float sx = side == 0 ? 1f : -1f;
                int o = (i * 2 + side) * 6;
                branches[o] = 0f;
                branches[o + 1] = br[i][0];
                branches[o + 2] = sx * br[i][1];
                branches[o + 3] = br[i][2];
                branches[o + 4] = sx * br[i][3];
                branches[o + 5] = br[i][4];
            }
        }
        float[] stem = {0f, 1.12f};
        // inclina tudo; depois centra a caixa (contorno + cabo) e normaliza para meia-extensão 1
        tilt(leaf);
        tilt(vein);
        tilt(branches);
        tilt(stem);
        float[] b = rawBounds(leaf, stem);   // {minX, minY, maxX, maxY}
        float cx = (b[0] + b[2]) / 2f, cy = (b[1] + b[3]) / 2f;
        float half = Math.max(b[2] - b[0], b[3] - b[1]) / 2f;
        fit(leaf, cx, cy, half);
        fit(vein, cx, cy, half);
        fit(branches, cx, cy, half);
        fit(stem, cx, cy, half);
        LEAF = leaf;
        VEIN = vein;
        BRANCHES = branches;
        STEM_END = stem;
    }

    private EcoLeafGeometry() {}

    private static void tilt(float[] p) {
        double r = Math.toRadians(TILT_DEG);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        for (int i = 0; i + 1 < p.length; i += 2) {
            float x = p[i], y = p[i + 1];
            p[i] = x * c - y * s;
            p[i + 1] = x * s + y * c;
        }
    }

    private static void fit(float[] p, float cx, float cy, float half) {
        for (int i = 0; i + 1 < p.length; i += 2) {
            p[i] = (p[i] - cx) / half;
            p[i + 1] = (p[i + 1] - cy) / half;
        }
    }

    /** Caixa {minX, minY, maxX, maxY} da curva (amostrada) do contorno + o fim do cabo, no quadro dado. */
    private static float[] rawBounds(float[] leaf, float[] stemEnd) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        add(b, stemEnd[0], stemEnd[1]);
        float px = leaf[0], py = leaf[1];
        add(b, px, py);
        for (int s = 0; s < 4; s++) {
            int o = 2 + s * 6;
            for (int i = 1; i <= 64; i++) {
                float t = i / 64f, u = 1f - t;
                float x = u * u * u * px + 3 * u * u * t * leaf[o] + 3 * u * t * t * leaf[o + 2] + t * t * t * leaf[o + 4];
                float y = u * u * u * py + 3 * u * u * t * leaf[o + 1] + 3 * u * t * t * leaf[o + 3] + t * t * t * leaf[o + 5];
                add(b, x, y);
            }
            px = leaf[o + 4];
            py = leaf[o + 5];
        }
        return b;
    }

    private static void add(float[] b, float x, float y) {
        if (x < b[0]) b[0] = x;
        if (y < b[1]) b[1] = y;
        if (x > b[2]) b[2] = x;
        if (y > b[3]) b[3] = y;
    }

    /** Escala unidade -> pixel: UNIFORME pela menor dimensão (a folha nunca é esticada pela proporção do card). */
    static float scale(float w, float h) {
        return Math.min(w, h) * FILL / 2f;
    }

    /** Caixa da folha em pixels {left, top, right, bottom}, centrada em (w/2, h/2). Pura: usada pelo teste e útil ao desenho. */
    static float[] bounds(float w, float h) {
        float s = scale(w, h), cx = w / 2f, cy = h / 2f;
        float[] b = rawBounds(LEAF, STEM_END);
        return new float[] {cx + b[0] * s, cy + b[1] * s, cx + b[2] * s, cy + b[3] * s};
    }

    /** O que a folha mostra por forma: níveis de preenchimento (0..1) e traço tracejado. Só contorno = tudo 0. */
    static final class Style {
        /** Folha cheia (MELHOR). */
        final float full;
        /** Meia folha preenchida (NA MÉDIA). */
        final float half;
        /** Preenchimento suave (PIOR: âmbar sem alarmismo). */
        final float soft;
        /** Contorno tracejado (sem referência: ainda formando a média). */
        final boolean dashed;

        Style(float full, float half, float soft, boolean dashed) {
            this.full = full;
            this.half = half;
            this.soft = soft;
            this.dashed = dashed;
        }

        boolean outlineOnly() { return full == 0f && half == 0f && soft == 0f; }
    }

    private static final Style[] STYLES = {
            new Style(1f, 0f, 0f, false),     // FULL
            new Style(0f, 1f, 0f, false),     // HALF
            new Style(0f, 0f, 0.30f, false),  // ALERT
            new Style(0f, 0f, 0f, true),      // NEUTRAL
            new Style(0f, 0f, 0f, false)};    // WAITING

    /** Estilo da forma (a ordem de {@link EcoPanelPresenter.Shape} e de {@link EcoLeafView.Mode} é a mesma). */
    static Style style(EcoPanelPresenter.Shape s) {
        return STYLES[s.ordinal()];
    }
}
