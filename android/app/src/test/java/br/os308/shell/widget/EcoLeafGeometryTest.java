package br.os308.shell.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Geometria pura da folha ECO V3: simétrica, centrada, caixa quadrada e escala uniforme pela menor dimensão (sem android.graphics). */
public class EcoLeafGeometryTest {
    private static final float[][] SIZES = {{40, 40}, {64, 64}, {120, 80}, {80, 120}};
    private static final float EPS = 1e-3f;

    @Test public void caixaQuadradaCentradaEUniformeEmTodosOsTamanhos() {
        for (float[] sz : SIZES) {
            float w = sz[0], h = sz[1], min = Math.min(w, h);
            float[] b = EcoLeafGeometry.bounds(w, h);
            String tag = w + "x" + h;
            assertEquals(tag + " quadrada", b[2] - b[0], b[3] - b[1], EPS);
            assertEquals(tag + " lado = FILL x menor dimensão", EcoLeafGeometry.FILL * min, b[2] - b[0], EPS);
            assertEquals(tag + " centro x", w / 2f, (b[0] + b[2]) / 2f, EPS);
            assertEquals(tag + " centro y", h / 2f, (b[1] + b[3]) / 2f, EPS);
            assertEquals(tag + " margem esquerda = direita", b[0], w - b[2], EPS);
            assertEquals(tag + " margem topo = base", b[1], h - b[3], EPS);
            // cabe na menor dimensão
            assertTrue(tag, b[0] >= (w - min) / 2f - EPS && b[2] <= (w + min) / 2f + EPS);
            assertTrue(tag, b[1] >= (h - min) / 2f - EPS && b[3] <= (h + min) / 2f + EPS);
        }
    }

    @Test public void mesmaFolhaEmQualquerProporcaoDoCard() {
        float side = EcoLeafGeometry.bounds(80, 80)[2] - EcoLeafGeometry.bounds(80, 80)[0];
        for (float[] sz : new float[][] {{80, 120}, {120, 80}, {80, 200}, {300, 80}}) {
            float[] b = EcoLeafGeometry.bounds(sz[0], sz[1]);
            assertEquals(sz[0] + "x" + sz[1], side, b[2] - b[0], EPS);
            assertEquals(sz[0] + "x" + sz[1], side, b[3] - b[1], EPS);
        }
        assertEquals(EcoLeafGeometry.scale(120, 80), EcoLeafGeometry.scale(80, 120), 0f);
        assertEquals(EcoLeafGeometry.scale(80, 80), EcoLeafGeometry.scale(80, 120), 0f);
    }

    /** Espelho em torno do eixo da folha (inclinação de 45 graus: (x,y) -> (-y,-x)). */
    private static boolean hasMirror(float[] pts, int count, float x, float y) {
        for (int i = 0; i < count; i += 2) {
            if (Math.abs(pts[i] - (-y)) < 1e-4f && Math.abs(pts[i + 1] - (-x)) < 1e-4f) return true;
        }
        return false;
    }

    @Test public void contornoERamosSaoSimetricosEmTornoDoEixo() {
        float[] l = EcoLeafGeometry.LEAF;
        for (int i = 0; i < l.length; i += 2) assertTrue("ponto " + i, hasMirror(l, l.length, l[i], l[i + 1]));
        float[] br = EcoLeafGeometry.BRANCHES;
        for (int i = 0; i < br.length; i += 2) assertTrue("ramo " + i, hasMirror(br, br.length, br[i], br[i + 1]));
    }

    @Test public void nervuraCentralEstaNoEixoENaPontaParaCimaADireita() {
        float[] v = EcoLeafGeometry.VEIN;
        for (int i = 0; i < v.length; i += 2) assertEquals("nervura sobre o eixo (x + y = 0)", 0f, v[i] + v[i + 1], 1e-4f);
        float[] l = EcoLeafGeometry.LEAF;
        float tipX = l[0], tipY = l[1], baseX = l[2 + 10], baseY = l[2 + 11];   // fim da 2ª cúbica = base
        assertTrue("ponta à direita da base", tipX > baseX);
        assertTrue("ponta acima da base", tipY < baseY);
        // nervura vai do cabo (perto da base) até perto da ponta, sem alcançá-la
        float stemAlong = (v[0] - v[1]) / 1.41421356f, endAlong = (v[2] - v[3]) / 1.41421356f, tipAlong = (tipX - tipY) / 1.41421356f;
        assertTrue("nervura segue do cabo para a ponta", endAlong > stemAlong);
        assertTrue("nervura para antes da ponta", endAlong < tipAlong);
        assertEquals("meia folha = moveTo + 2 cúbicas", 14, EcoLeafGeometry.HALF_LEN);
        assertEquals("contorno = moveTo + 4 cúbicas", 26, l.length);
    }

    @Test public void formaEOrganicaNaoUmaCunha() {
        // largura máxima perpendicular ao eixo / comprimento ao longo do eixo: folha esguia mas larga o bastante (0,4 a 0,7)
        float[] l = EcoLeafGeometry.LEAF;
        float minAlong = Float.MAX_VALUE, maxAlong = -Float.MAX_VALUE, maxAcross = 0f;
        for (int s = 0; s < 4; s++) {
            int o = 2 + s * 6;
            float px = s == 0 ? l[0] : l[o - 2], py = s == 0 ? l[1] : l[o - 1];
            for (int i = 0; i <= 32; i++) {
                float t = i / 32f, u = 1f - t;
                float x = u * u * u * px + 3 * u * u * t * l[o] + 3 * u * t * t * l[o + 2] + t * t * t * l[o + 4];
                float y = u * u * u * py + 3 * u * u * t * l[o + 1] + 3 * u * t * t * l[o + 3] + t * t * t * l[o + 5];
                float along = (x - y) / 1.41421356f, across = (x + y) / 1.41421356f;
                minAlong = Math.min(minAlong, along);
                maxAlong = Math.max(maxAlong, along);
                maxAcross = Math.max(maxAcross, Math.abs(across));
            }
        }
        float ratio = 2f * maxAcross / (maxAlong - minAlong);
        assertTrue("razão largura/comprimento " + ratio, ratio > 0.4f && ratio < 0.7f);
    }

    @Test public void estilosPorFormaDistinguemOEstadoSemDependerDaCor() {
        EcoLeafGeometry.Style full = EcoLeafGeometry.style(EcoPanelPresenter.Shape.FULL);
        EcoLeafGeometry.Style half = EcoLeafGeometry.style(EcoPanelPresenter.Shape.HALF);
        EcoLeafGeometry.Style alert = EcoLeafGeometry.style(EcoPanelPresenter.Shape.ALERT);
        EcoLeafGeometry.Style neutral = EcoLeafGeometry.style(EcoPanelPresenter.Shape.NEUTRAL);
        EcoLeafGeometry.Style waiting = EcoLeafGeometry.style(EcoPanelPresenter.Shape.WAITING);
        assertEquals(1f, full.full, 0f);
        assertEquals(1f, half.half, 0f);
        assertEquals(0f, half.full, 0f);
        assertTrue(alert.soft > 0f && alert.soft < 0.5f);   // âmbar suave, sem alarme
        assertEquals(0f, alert.full, 0f);
        assertTrue(neutral.outlineOnly() && neutral.dashed);
        assertTrue(waiting.outlineOnly() && !waiting.dashed);
        assertFalse(full.outlineOnly() || half.outlineOnly() || alert.outlineOnly());
        // os nomes dos enums casam (a Home usa Mode.valueOf(shape.name()))
        assertEquals(EcoPanelPresenter.Shape.values().length, EcoLeafView.Mode.values().length);
        for (EcoPanelPresenter.Shape s : EcoPanelPresenter.Shape.values()) assertEquals(s.name(), EcoLeafView.Mode.valueOf(s.name()).name());
    }
}
