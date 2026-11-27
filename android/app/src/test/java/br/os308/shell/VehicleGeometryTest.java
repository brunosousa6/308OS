package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Quality;
import br.os308.shell.vehicle.VehicleBodyState.Sector;
import br.os308.shell.vehicle.VehicleBodyState.Status;
import br.os308.shell.widget.VehicleGeometry;
import br.os308.shell.widget.VehiclePose;

import static br.os308.shell.widget.VehicleGeometry.*;

/** Geometria e pose do carro vetorial: puro Java, sem Canvas. */
public class VehicleGeometryTest {
    private static final Opening[] DOORS = {Opening.FRONT_LEFT, Opening.FRONT_RIGHT, Opening.REAR_LEFT, Opening.REAR_RIGHT};
    private static final float EPS = 1e-3f;

    @Test
    public void anguloIndicativoEntre45e55GrausEPortaFechadaSemRotacao() {
        for (Opening o : DOORS) {
            float max = Math.abs(angleDeg(o, 1f));
            assertTrue(o + " " + max, max >= 45f && max <= 55f);
            assertEquals(0f, angleDeg(o, 0f), EPS);
            assertEquals(max, Math.abs(angleDeg(o, 7f)), EPS);       // progresso é limitado a 1
            assertEquals(0f, angleDeg(o, -3f), EPS);
            assertTrue(Math.abs(angleDeg(o, 0.5f)) < max);
        }
        assertEquals(0f, angleDeg(Opening.HOOD, 1f), EPS);          // tampa e capô não giram: animação 2D de escala
        assertEquals(0f, angleDeg(Opening.TRUNK, 1f), EPS);
    }

    @Test
    public void sinalDaRotacaoLevaABordaLivreParaForaEMantemOPivoFixo() {
        float[] out = new float[2];
        for (Opening o : DOORS) {
            float hx = hingeX(o), hy = hingeY(o);
            rotateAbout(hx, hy, hx, hy, angleDeg(o, 1f), out);
            assertEquals(hx, out[0], EPS);                           // pivô na dobradiça não se move
            assertEquals(hy, out[1], EPS);

            float fx = hx, fy = hy + doorLength(o);                  // ponta livre (traseira)
            rotateAbout(fx, fy, hx, hy, angleDeg(o, 1f), out);
            if (o.isLeft()) assertTrue(o + " x=" + out[0], out[0] < hx - 10f);   // esquerda abre para a esquerda
            else assertTrue(o + " x=" + out[0], out[0] > hx + 10f);              // direita abre para a direita
            assertTrue(out[1] < fy);                                  // a ponta recua em direção à dobradiça (cos < 1)
            double d = Math.hypot(out[0] - hx, out[1] - hy);
            assertEquals(doorLength(o), d, 0.01);                     // rotação rígida
        }
    }

    @Test
    public void esquerdaEDireitaSaoEspelhadas() {
        assertEquals(CAR_W, hingeX(Opening.FRONT_LEFT) + hingeX(Opening.FRONT_RIGHT), EPS);
        assertEquals(CAR_W, hingeX(Opening.REAR_LEFT) + hingeX(Opening.REAR_RIGHT), EPS);
        assertEquals(hingeY(Opening.FRONT_LEFT), hingeY(Opening.FRONT_RIGHT), EPS);
        assertEquals(-rotationSign(Opening.FRONT_LEFT), rotationSign(Opening.FRONT_RIGHT), EPS);
        assertEquals(CAR_W, doorX0(Opening.FRONT_LEFT) + doorX1(Opening.FRONT_RIGHT), EPS);
        assertEquals(CAR_W, mirrorX0(Opening.FRONT_LEFT) + mirrorX1(Opening.FRONT_RIGHT), EPS);
    }

    @Test
    public void portasTemPivosIndependentesENaoSeSobrepoem() {
        assertTrue(doorY1(Opening.FRONT_LEFT) <= doorY0(Opening.REAR_LEFT));
        assertTrue(hingeY(Opening.REAR_LEFT) > hingeY(Opening.FRONT_LEFT));
        assertTrue(hingeY(Opening.FRONT_LEFT) > HOOD_HINGE_Y);       // portas atrás da base do para-brisa
        assertTrue(doorY1(Opening.REAR_LEFT) < CAR_L);
        // dobradiça da porta dianteira fica na borda dianteira; retrovisor só nas dianteiras
        assertTrue(hasMirror(Opening.FRONT_LEFT) && hasMirror(Opening.FRONT_RIGHT));
        assertFalse(hasMirror(Opening.REAR_LEFT) || hasMirror(Opening.TRUNK));
    }

    @Test
    public void varreduraMaximaDasPortasCabeNaMargemLateral() {
        float[] out = new float[2];
        for (Opening o : DOORS) {
            float hx = hingeX(o), hy = hingeY(o), a = angleDeg(o, 1f);
            float[][] pts = {
                    {doorX0(o), doorY0(o)}, {doorX1(o), doorY0(o)}, {doorX0(o), doorY1(o)}, {doorX1(o), doorY1(o)},
                    {mirrorX0(o), mirrorY0(o)}, {mirrorX0(o), mirrorY1(o)}};
            for (float[] p : pts) {
                rotateAbout(p[0], p[1], hx, hy, a, out);
                assertTrue(o + " x=" + out[0], out[0] >= -MARGIN_X && out[0] <= CAR_W + MARGIN_X);
            }
        }
    }

    @Test
    public void tampaECapoEncurtamSobreADobradicaSemRotacao3D() {
        assertEquals(1f, lidScale(0f), EPS);
        assertEquals(1f - LID_FORESHORTEN, lidScale(1f), EPS);
        assertEquals(1f - LID_FORESHORTEN, lidScale(5f), EPS);
        assertTrue(lidScale(0.3f) > lidScale(0.6f));
        assertTrue(lidScale(1f) > 0.3f);                              // nunca some
        assertEquals(HOOD_HINGE_Y, lidHingeY(Opening.HOOD), EPS);
        assertEquals(TRUNK_HINGE_Y, lidHingeY(Opening.TRUNK), EPS);
        assertTrue(HOOD_HINGE_Y < TRUNK_HINGE_Y);
    }

    @Test
    public void margensEProporcaoPorCamada() {
        assertTrue(viewH(LAYERS_FULL) > viewH(LAYERS_COMPACT));
        assertEquals(viewW(), CAR_W + 2 * MARGIN_X, EPS);
        assertEquals(CAR_L + 2 * MARGIN_Y_FULL, viewH(LAYER_SENSORS), EPS);
        assertEquals(CAR_L + 2 * MARGIN_Y_TIGHT, viewH(LAYERS_COMPACT), EPS);
        // arcos mais externos cabem na margem vertical completa
        float rmax = RING_RADII[RING_RADII.length - 1] + 4f;
        assertTrue(rmax - FRONT_ARC_CY <= MARGIN_Y_FULL);
        assertTrue(REAR_ARC_CY + rmax - CAR_L <= MARGIN_Y_FULL);
        assertTrue(BEAM_LEN <= MARGIN_Y_FULL);
        assertTrue(396f + REVERSE_GLOW_LEN + 20f <= CAR_L + MARGIN_Y_FULL);
    }

    @Test
    public void luzesFicamDentroDoContornoDaCarroceria() {
        float[][] rects = {FRONT_TURN_RECT, TAIL_CLUSTER_RECT, REAR_TURN_RECT, BRAKE_RECT, REVERSE_RECT};
        for (float[] r : rects) {
            assertTrue(r[2] <= bodyHw(r[1]) && r[2] <= bodyHw(r[3]));
            assertTrue(r[0] < r[2] && r[1] < r[3]);
        }
        for (int i = 0; i < HEADLIGHT_POLY.length; i += 2)
            assertTrue("farol " + i, HEADLIGHT_POLY[i] <= bodyHw(HEADLIGHT_POLY[i + 1]));
    }

    @Test
    public void portasFicamDentroDaLarguraDaCarroceria() {
        for (Opening o : DOORS) {
            float outer = o.isLeft() ? CX - doorX0(o) : doorX1(o) - CX;
            assertTrue(outer <= bodyHw(doorY0(o)) + EPS && outer <= bodyHw(doorY1(o)) + EPS);
        }
    }

    @Test
    public void perfisSaoValidos() {
        float[][] profiles = {BODY_PROFILE, HOOD_PROFILE, WINDSHIELD_PROFILE, ROOF_PROFILE, REAR_GLASS_PROFILE, TAILGATE_PROFILE};
        for (float[] p : profiles) {
            assertEquals(0, p.length % 2);
            for (int i = 2; i < p.length; i += 2) assertTrue(p[i] > p[i - 2]);   // y estritamente crescente
            for (int i = 1; i < p.length; i += 2) assertTrue(p[i] > 0 && p[i] <= BODY_HW + 1f);
        }
        assertEquals(0f, BODY_PROFILE[0], EPS);
        assertEquals(CAR_L, BODY_PROFILE[BODY_PROFILE.length - 2], EPS);
    }

    @Test
    public void setoresDeSensorCobremSemidiscosSemSobreporENiveisNaoViramMetros() {
        for (Sector s : Sector.values()) {
            float a = sectorStartDeg(s);
            float b = a + SECTOR_SWEEP;
            if (s.isFront()) assertTrue(a >= 180f && b <= 360f);
            else assertTrue(a >= 0f && b <= 180f);
        }
        for (int i = 0; i < 3; i++) {
            assertTrue(sectorStartDeg(Sector.values()[i]) + SECTOR_SWEEP < sectorStartDeg(Sector.values()[i + 1]));
            assertTrue(sectorStartDeg(Sector.values()[4 + i]) > sectorStartDeg(Sector.values()[5 + i]) + SECTOR_SWEEP);
        }
        assertEquals(0, litRings(Level.UNKNOWN));                      // desconhecido NÃO acende nada (nem "livre")
        assertEquals(0, litRings(Level.NONE));
        assertEquals(1, litRings(Level.FAR));
        assertEquals(2, litRings(Level.MID));
        assertEquals(3, litRings(Level.NEAR));
        assertEquals(3, litRings(Level.CRITICAL));
    }

    @Test
    public void toqueMapeiaZonas() {
        assertEquals(Opening.HOOD, hitTest(CX, 60f));
        assertEquals(Opening.FRONT_LEFT, hitTest(30f, 180f));
        assertEquals(Opening.FRONT_RIGHT, hitTest(CAR_W - 30f, 180f));
        assertEquals(Opening.REAR_LEFT, hitTest(30f, 290f));
        assertEquals(Opening.REAR_RIGHT, hitTest(CAR_W - 30f, 290f));
        assertEquals(Opening.TRUNK, hitTest(CX, 370f));
        assertNull(hitTest(-5f, 100f));
        assertNull(hitTest(CX, CAR_L + 20f));
        assertNull(hitTest(5f, 5f));
    }

    // ---------------------------------------------------------------- pose

    private static VehicleBodyState st(Opening open, Opening unknown) {
        VehicleBodyState.Builder b = VehicleBodyState.builder();
        for (Opening o : Opening.values()) b.opening(o, Status.CLOSED);
        if (open != null) b.opening(open, Status.OPEN);
        if (unknown != null) b.opening(unknown, Status.UNKNOWN, Quality.NO_DATA);
        return b.build();
    }

    @Test
    public void poseMapeiaEstadoParaAnguloEDestaque() {
        VehiclePose p = new VehiclePose();
        assertTrue(p.settled());
        assertTrue(p.setTargets(st(Opening.FRONT_LEFT, null)));
        assertFalse(p.settled());
        p.setFraction(0f);
        assertEquals(0f, p.angleDeg(Opening.FRONT_LEFT), EPS);
        p.setFraction(0.5f);
        assertEquals(0.5f * VehicleGeometry.FRONT_DOOR_MAX_DEG, p.angleDeg(Opening.FRONT_LEFT), EPS);
        assertEquals(0.5f, p.highlight(Opening.FRONT_LEFT), EPS);
        p.setFraction(1f);
        assertEquals(VehicleGeometry.FRONT_DOOR_MAX_DEG, p.angleDeg(Opening.FRONT_LEFT), EPS);
        assertEquals(0f, p.angleDeg(Opening.FRONT_RIGHT), EPS);       // combinação: só a esquerda
        assertEquals(1f, p.lidScale(Opening.FRONT_LEFT), EPS);        // portas não têm escala de tampa
        p.snap();
        assertTrue(p.settled());
    }

    @Test
    public void poseSuportaCombinacoesSimultaneasETampaCapo() {
        VehiclePose p = new VehiclePose();
        VehicleBodyState.Builder b = VehicleBodyState.builder();
        for (Opening o : Opening.values()) b.opening(o, Status.CLOSED);
        b.opening(Opening.FRONT_LEFT, Status.OPEN).opening(Opening.REAR_RIGHT, Status.OPEN)
                .opening(Opening.HOOD, Status.OPEN).opening(Opening.TRUNK, Status.OPEN);
        p.setTargets(b.build());
        p.setFraction(1f);
        assertTrue(p.angleDeg(Opening.FRONT_LEFT) > 0f);              // esquerda: positivo
        assertTrue(p.angleDeg(Opening.REAR_RIGHT) < 0f);              // direita: negativo
        assertEquals(0f, p.angleDeg(Opening.FRONT_RIGHT), EPS);
        assertEquals(1f - LID_FORESHORTEN, p.lidScale(Opening.HOOD), EPS);
        assertEquals(1f - LID_FORESHORTEN, p.lidScale(Opening.TRUNK), EPS);
    }

    @Test
    public void poseDesconhecidoNaoAbreENaoContaComoAlvoDeAbertura() {
        VehiclePose p = new VehiclePose();
        assertFalse(p.wouldChange(st(null, Opening.FRONT_LEFT)));     // tudo no alvo 0: nada a animar
        assertFalse(p.setTargets(st(null, Opening.FRONT_LEFT)));
        assertEquals(0f, p.target(Opening.FRONT_LEFT), EPS);
        // aberta com qualidade ruim vale desconhecido: alvo 0, não "aberta"
        VehicleBodyState.Builder b = VehicleBodyState.builder();
        for (Opening o : Opening.values()) b.opening(o, Status.CLOSED);
        b.opening(Opening.TRUNK, Status.OPEN, Quality.STALE);
        assertFalse(p.wouldChange(b.build()));
    }

    @Test
    public void poseReiniciaAPartirDaPoseAtualNaMudancaDeAlvo() {
        VehiclePose p = new VehiclePose();
        p.setTargets(st(Opening.REAR_LEFT, null));
        p.setFraction(0.6f);
        float mid = p.progress(Opening.REAR_LEFT);
        assertEquals(0.6f, mid, EPS);
        assertTrue(p.setTargets(st(null, null)));                     // fechou no meio da abertura
        p.setFraction(0f);
        assertEquals(mid, p.progress(Opening.REAR_LEFT), EPS);        // continua de onde estava (sem salto)
        p.setFraction(1f);
        assertEquals(0f, p.progress(Opening.REAR_LEFT), EPS);
        assertFalse(p.setTargets(st(null, null)));                    // mesmo alvo: sem trabalho
    }

    /** Meia-largura da carroceria interpolada linearmente no perfil (limite conservador para a checagem). */
    private static float bodyHw(float y) {
        float[] p = BODY_PROFILE;
        for (int i = 2; i < p.length; i += 2) {
            if (y <= p[i]) {
                float t = (y - p[i - 2]) / (p[i] - p[i - 2]);
                return p[i - 1] + (p[i + 1] - p[i - 1]) * t;
            }
        }
        return p[p.length - 1];
    }
}
