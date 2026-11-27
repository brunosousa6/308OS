package br.os308.shell.widget;

import br.os308.shell.vehicle.VehicleBodyState.Level;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Sector;

/**
 * Geometria PURA (sem android.*) do carro vetorial, vista superior, frente para cima. Testável em JVM.
 *
 * Espaço do carro: unidades ~ centímetros, origem no canto superior esquerdo da caixa que inclui os retrovisores
 * (x para a direita, y para trás). Dimensões de referência Peugeot 308 hatch 2015 (T7): comprimento ~425,
 * largura ~182 (204 com retrovisores), entre-eixos 261. Tudo é ILUSTRATIVO: a abertura das portas é um ângulo
 * indicativo (45-55 graus), não uma medida física, e a vista não finge 3D.
 *
 * Perfis simétricos são pares {y, meia-largura}; polígonos/retângulos "à direita" usam meia-largura a partir de CX
 * e são espelhados para a esquerda pelo desenhista.
 */
public final class VehicleGeometry {
    private VehicleGeometry() {}

    public static final float CAR_W = 204f;
    public static final float CAR_L = 425f;
    public static final float CX = CAR_W / 2f;
    /** Meia-largura máxima da carroceria. */
    public static final float BODY_HW = 91f;

    /** Margem lateral: absorve a varredura das portas abertas (~78 unidades a 52 graus). */
    public static final float MARGIN_X = 80f;
    /** Margem vertical com luzes/sensores (feixes e arcos). */
    public static final float MARGIN_Y_FULL = 68f;
    /** Margem vertical no modo compacto (sem luzes/sensores). */
    public static final float MARGIN_Y_TIGHT = 12f;

    /** Camadas. */
    public static final int LAYER_SHADOW = 1;
    public static final int LAYER_LIGHTS = 2;
    public static final int LAYER_SENSORS = 4;
    public static final int LAYERS_FULL = LAYER_SHADOW | LAYER_LIGHTS | LAYER_SENSORS;
    public static final int LAYERS_COMPACT = LAYER_SHADOW;

    public static float marginY(int layers) {
        return (layers & (LAYER_LIGHTS | LAYER_SENSORS)) != 0 ? MARGIN_Y_FULL : MARGIN_Y_TIGHT;
    }

    public static float viewW() { return CAR_W + 2f * MARGIN_X; }

    public static float viewH(int layers) { return CAR_L + 2f * marginY(layers); }

    // ---------------------------------------------------------------- portas

    /** Comprimento (y) dos painéis das portas e posição das dobradiças (canto dianteiro externo). */
    private static final float FRONT_DOOR_Y0 = 130f, FRONT_DOOR_Y1 = 236f;
    private static final float REAR_DOOR_Y0 = 240f, REAR_DOOR_Y1 = 330f;
    /** Largura (x) do painel da porta, da borda externa da carroceria para dentro. */
    private static final float DOOR_DEPTH = 33f;
    private static final float HINGE_INSET = 2f;

    public static final float FRONT_DOOR_MAX_DEG = 52f;
    public static final float REAR_DOOR_MAX_DEG = 48f;

    private static float doorOuterX(Opening o) { return o.isLeft() ? CX - BODY_HW : CX + BODY_HW; }

    public static float doorY0(Opening o) { return isFrontDoor(o) ? FRONT_DOOR_Y0 : REAR_DOOR_Y0; }

    public static float doorY1(Opening o) { return isFrontDoor(o) ? FRONT_DOOR_Y1 : REAR_DOOR_Y1; }

    /** Borda esquerda (menor x) do painel da porta. */
    public static float doorX0(Opening o) { return o.isLeft() ? doorOuterX(o) : doorOuterX(o) - DOOR_DEPTH; }

    public static float doorX1(Opening o) { return o.isLeft() ? doorOuterX(o) + DOOR_DEPTH : doorOuterX(o); }

    public static boolean isFrontDoor(Opening o) { return o == Opening.FRONT_LEFT || o == Opening.FRONT_RIGHT; }

    /** Pivô da dobradiça (x): na borda externa, ligeiramente para dentro. */
    public static float hingeX(Opening o) {
        return o.isLeft() ? doorOuterX(o) + HINGE_INSET : doorOuterX(o) - HINGE_INSET;
    }

    /** Pivô da dobradiça (y): borda dianteira da porta. A dobradiça da porta traseira fica à frente dela. */
    public static float hingeY(Opening o) { return doorY0(o); }

    /** Distância da dobradiça à borda livre (traseira) da porta. */
    public static float doorLength(Opening o) { return doorY1(o) - doorY0(o); }

    /** Ângulo máximo indicativo (graus, módulo). 0 para tampa e capô, que não giram (animação 2D de escala). */
    public static float maxAngleDeg(Opening o) {
        if (!o.isDoor()) return 0f;
        return isFrontDoor(o) ? FRONT_DOOR_MAX_DEG : REAR_DOOR_MAX_DEG;
    }

    /**
     * Sinal para Canvas.rotate (graus positivos = horário na tela). A borda livre fica ATRÁS da dobradiça (y maior);
     * horário a move para a ESQUERDA, portanto porta esquerda = +1 (abre para fora), direita = -1.
     */
    public static float rotationSign(Opening o) { return o.isLeft() ? 1f : -1f; }

    public static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

    /** Ângulo para Canvas.rotate dado o progresso 0..1 da abertura. */
    public static float angleDeg(Opening o, float progress) {
        return rotationSign(o) * maxAngleDeg(o) * clamp01(progress);
    }

    /** Equivalente puro de Canvas.rotate(deg, px, py) aplicado ao ponto (x, y); resultado em out[0], out[1]. */
    public static void rotateAbout(float x, float y, float px, float py, float deg, float[] out) {
        double r = Math.toRadians(deg);
        double c = Math.cos(r), s = Math.sin(r);
        double dx = x - px, dy = y - py;
        out[0] = (float) (px + dx * c - dy * s);
        out[1] = (float) (py + dx * s + dy * c);
    }

    /** Retrovisor (somente portas dianteiras): retângulo no espaço do carro, preso à porta (gira com ela). */
    public static boolean hasMirror(Opening o) { return isFrontDoor(o); }

    public static float mirrorX0(Opening o) { return o.isLeft() ? 0f : CAR_W - 14f; }

    public static float mirrorX1(Opening o) { return o.isLeft() ? 14f : CAR_W; }

    public static float mirrorY0(Opening o) { return doorY0(o) + 6f; }

    public static float mirrorY1(Opening o) { return doorY0(o) + 28f; }

    // ---------------------------------------------------------------- capô e tampa

    public static final float HOOD_HINGE_Y = 124f;   // borda traseira do capô (base do para-brisa)
    public static final float TRUNK_HINGE_Y = 292f;  // borda superior da tampa (fim do teto)
    /** Encurtamento de projeção na abertura total (animação 2D de escala sobre a dobradiça, sem 3D). */
    public static final float LID_FORESHORTEN = 0.50f;

    public static float lidHingeY(Opening o) { return o == Opening.HOOD ? HOOD_HINGE_Y : TRUNK_HINGE_Y; }

    /** Fator de escala em y sobre a dobradiça: 1 fechada, 1 - LID_FORESHORTEN totalmente aberta. */
    public static float lidScale(float progress) { return 1f - LID_FORESHORTEN * clamp01(progress); }

    // ---------------------------------------------------------------- perfis (y, meia-largura)

    public static final float[] BODY_PROFILE = {
            0, 44, 3, 56, 9, 70, 20, 81, 38, 88, 70, 91, 110, 91.5f, 200, 92, 300, 92, 340, 91, 372, 89, 395, 84, 410, 76, 420, 64, 425, 50};
    public static final float[] HOOD_PROFILE = {26, 56, 40, 62, 70, 68, 100, 70, HOOD_HINGE_Y, 70};
    public static final float[] WINDSHIELD_PROFILE = {126, 64, 150, 61, 172, 56};
    public static final float[] ROOF_PROFILE = {172, 56, 180, 58, 240, 58, 290, 55, 296, 54};
    public static final float[] REAR_GLASS_PROFILE = {298, 54, 312, 52, 336, 47};
    public static final float[] TAILGATE_PROFILE = {TRUNK_HINGE_Y, 58, 340, 66, 390, 72, 398, 72};

    // ---------------------------------------------------------------- rodas

    public static final float FRONT_AXLE_Y = 90f, REAR_AXLE_Y = 351f;
    public static final float TIRE_LEN = 63f, TIRE_W = 22f;
    /** Borda externa do pneu (esquerda): 7 unidades para fora da carroceria, só para ficar visível na vista superior. */
    public static final float TIRE_OUTER_X = 4f;
    /** Largura da faixa de aro (16 pol.) na face externa. */
    public static final float RIM_W = 6f;

    // ---------------------------------------------------------------- luzes (meia-largura hw a partir de CX; espelhar)

    /** Faróis: polígono {hw, y}. */
    public static final float[] HEADLIGHT_POLY = {52, 26, 74, 30, 86, 40, 87, 54, 78, 58, 60, 46, 52, 36};
    /** Seta dianteira: retângulo {hwMin, y0, hwMax, y1}. */
    public static final float[] FRONT_TURN_RECT = {74, 44, 86, 54};
    /** Conjunto da lanterna traseira e subdivisões (retângulos {hwMin, y0, hwMax, y1}). */
    public static final float[] TAIL_CLUSTER_RECT = {48, 372, 82, 396};
    public static final float[] REAR_TURN_RECT = {70, 372, 82, 396};
    public static final float[] BRAKE_RECT = {58, 372, 70, 396};
    public static final float[] REVERSE_RECT = {48, 372, 58, 396};
    /** Alcance do feixe dos faróis (para fora do para-choque, y negativo). */
    public static final float BEAM_LEN = 50f;
    public static final float REVERSE_GLOW_LEN = 36f;

    // ---------------------------------------------------------------- sensores

    public static final float FRONT_ARC_CY = 8f, REAR_ARC_CY = 417f;
    public static final float[] RING_RADII = {34f, 50f, 66f};
    public static final float SECTOR_SWEEP = 41f;

    /** Ângulo inicial (graus, convenção de Canvas.drawArc: 0 = direita, horário) do setor. */
    public static float sectorStartDeg(Sector s) {
        int k = s.ordinal();
        if (s.isFront()) return 180f + 45f * k + 2f;          // 4 setores no semicírculo superior, esquerda -> direita
        return 135f - 45f * (k - 4) + 2f;                       // semicírculo inferior, esquerda -> direita
    }

    public static float sectorCenterY(Sector s) { return s.isFront() ? FRONT_ARC_CY : REAR_ARC_CY; }

    /** Anéis acesos (0..3) por nível. UNKNOWN e NONE acendem zero; o desenhista distingue os dois (tracejado vs vazio). */
    public static int litRings(Level l) {
        switch (l) {
            case FAR: return 1;
            case MID: return 2;
            case NEAR:
            case CRITICAL: return 3;
            default: return 0;
        }
    }

    // ---------------------------------------------------------------- toque

    /** Abertura sob o ponto (x, y) em espaço do carro, ou null. Zonas: capô, 4 portas por lado, tampa. */
    public static Opening hitTest(float x, float y) {
        if (y < 0f || y > CAR_L || x < 0f || x > CAR_W) return null;
        if (y < FRONT_DOOR_Y0) return x > CX - 70f && x < CX + 70f && y >= 14f ? Opening.HOOD : null;
        boolean left = x < CX;
        if (y < REAR_DOOR_Y0 - 2f) return left ? Opening.FRONT_LEFT : Opening.FRONT_RIGHT;
        if (y < REAR_DOOR_Y1 + 2f) return left ? Opening.REAR_LEFT : Opening.REAR_RIGHT;
        return x > CX - 74f && x < CX + 74f && y <= 402f ? Opening.TRUNK : null;
    }
}
