package br.os308.shell.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import br.os308.shell.core.Palette;

/**
 * Mostrador principal do computador de bordo: velocidade no arco externo (marcações a cada 20 km/h, números a cada 40)
 * e rotação num anel interno fino com faixa vermelha. O arco desliza até a nova leitura e para ({@link #ANIM_MS}):
 * sem animação contínua, só redesenha quando um valor muda (1 Hz pela VehicleApi). Paints e retângulos alocados uma vez; nada é alocado em onDraw.
 * Valor null = sem leitura válida ("—"), nunca zero inventado.
 */
public final class DashGauge extends View {
    public static final float SPEED_MAX = 220f, RPM_MAX = 7000f, RPM_RED = 5500f;
    private static final float START = 135f, SWEEP = 270f;
    private final float minText;   // nenhum texto do mostrador abaixo de 14 dp

    private final Paint track = stroke(), arc = stroke(), rpmTrack = stroke(), rpmArc = stroke(), redZone = stroke();
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), tickNum = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rpmText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outer = new RectF(), inner = new RectF();
    private final String[] tickLabels;
    private final Paint halo = stroke(), tip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int deep;
    private final int accent, bad, warn, dim, simColor;
    private Float speed, rpm;
    private String note = "", speedStr = "—", rpmStr = "— rpm";

    private static Paint stroke() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        return p;
    }

    public DashGauge(Context c, Palette p) {
        super(c);
        minText = 14 * c.getResources().getDisplayMetrics().density;
        accent = p.accent;
        simColor = p.dark ? MetricCard.SIM_ON_DARK : MetricCard.SIM_ON_LIGHT;
        bad = p.bad;
        warn = p.warn;
        dim = p.textDim;
        deep = 0xFF000000 | (accent >> 17 & 0x7F) << 16 | (accent >> 9 & 0x7F) << 8 | (accent & 0xFF);
        halo.setColor(Palette.withAlpha(p.glow, (int) (70 * p.glowK)));
        tip.setColor(0xFFFFFFFF);
        track.setColor(Palette.withAlpha(p.line, Palette.alpha(p.line) / 2));
        rpmTrack.setColor(p.line);
        redZone.setColor(p.bad);
        redZone.setAlpha(110);
        redZone.setStrokeCap(Paint.Cap.BUTT);
        tick.setColor(p.textDim);
        tick.setStrokeCap(Paint.Cap.ROUND);
        tickNum.setColor(p.textDim);
        tickNum.setTextAlign(Paint.Align.CENTER);
        big.setColor(p.text);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        small.setColor(p.textDim);
        small.setTextAlign(Paint.Align.CENTER);
        rpmText.setTextAlign(Paint.Align.CENTER);
        rpmText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int n = (int) (SPEED_MAX / 40) + 1;
        tickLabels = new String[n];
        for (int i = 0; i < n; i++) tickLabels[i] = String.valueOf(i * 40);
    }

    /** Fração 0..1 do arco para um valor (limitada). Pura: usada nos testes. */
    public static float frac(Float v, float max) {
        if (v == null || max <= 0) return 0f;
        return Math.max(0f, Math.min(1f, v / max));
    }

    /** Duração da transição entre leituras (~1 Hz). Curta: com o carro andando a leitura muda a cada segundo. */
    private static final long ANIM_MS = 300;
    private static final long SWEEP_MS = 1400;
    private final Anim anim = new Anim();

    /**
     * Estado do movimento dos arcos, sem Android (testado na JVM): diz quando é preciso desenhar e quando há quadro
     * seguinte. Variação pequena (abaixo de 2% da escala: tremor da marcha lenta) pula direto, em um único quadro.
     */
    static final class Anim {
        static final float STEP = 0.02f;
        float speedShown, rpmShown;
        private float speedFrom, rpmFrom, speedTo, rpmTo;
        private long animStart, sweepStart;
        private boolean moving, sweeping;

        /** Nova leitura (null = sem leitura, arco em zero). Pede um único redesenho; o laço, se houver, sai de {@link #needsFrame}. */
        void set(Float speed, Float rpm, long now) {
            float s = speed == null ? 0f : speed, r = rpm == null ? 0f : rpm;
            boolean small = Math.abs(s - speedShown) < SPEED_MAX * STEP && Math.abs(r - rpmShown) < RPM_MAX * STEP;
            if (speed == null) speedShown = speedFrom = 0f;   // leitura perdida: some na hora
            if (rpm == null) rpmShown = rpmFrom = 0f;
            speedTo = s;
            rpmTo = r;
            if (moving) return;   // já animando: só troca o alvo, sem reiniciar o relógio
            if (small || (s == speedShown && r == rpmShown)) {
                speedShown = s;
                rpmShown = r;
                return;
            }
            speedFrom = speedShown;
            rpmFrom = rpmShown;
            animStart = now;
            moving = true;
        }

        void sweep(long now) {
            sweepStart = now;
            sweeping = true;
        }

        /** Avança até {@code now}; devolve a fração da varredura de partida (0 fora dela). */
        float frame(long now) {
            if (moving) {
                float t = (now - animStart) / (float) ANIM_MS;
                speedShown = ease(speedFrom, speedTo, t);
                rpmShown = ease(rpmFrom, rpmTo, t);
                if (t >= 1f) moving = false;
            }
            if (!sweeping) return 0f;
            long e = now - sweepStart;
            if (e >= SWEEP_MS) sweeping = false;
            return DashGauge.sweepAt(e);
        }

        boolean needsFrame() { return moving || sweeping; }

        /** Encerra qualquer movimento já no valor final. */
        void stop() {
            speedShown = speedTo;
            rpmShown = rpmTo;
            moving = sweeping = false;
        }
    }

    /** Varredura de partida dos ponteiros (só os arcos; os números seguem a leitura). Termina sozinha. */
    public void sweep() {
        if (br.os308.shell.core.Motion.light()) return;
        anim.sweep(android.os.SystemClock.uptimeMillis());
        invalidate();
    }

    /** Tela escondida: nenhum quadro pendente, arcos no valor final. */
    public void stop() {
        if (!anim.needsFrame()) return;
        anim.stop();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    /** 0→1→0 ao longo da varredura; 0 fora dela. Pura: usada nos testes. */
    public static float sweepAt(long elapsedMs) {
        return elapsedMs < 0 || elapsedMs >= SWEEP_MS ? 0f : (float) Math.sin(Math.PI * elapsedMs / SWEEP_MS);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        arc.setShader(new android.graphics.LinearGradient(0, h, w, 0, deep, accent, android.graphics.Shader.TileMode.CLAMP));
    }

    /** Desaceleração (cúbica) de a até b; t limitado a 0..1. Só o arco anima: os números mostram a leitura exata. */
    public static float ease(float a, float b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        float u = 1f - t;
        return a + (b - a) * (1f - u * u * u);
    }

    public void setValues(Float speedKmh, Float rpmValue, String noteText) {
        String n = noteText == null ? "" : noteText;
        if (same(speed, speedKmh, 0.5f) && same(rpm, rpmValue, 10f) && n.equals(note)) return;
        anim.set(speedKmh, rpmValue, android.os.SystemClock.uptimeMillis());
        speed = speedKmh;
        rpm = rpmValue;
        note = n;
        speedStr = speedText(speedKmh);
        rpmStr = rpmText(rpmValue);
        invalidate();
    }

    /** Textos do centro (puros; testados): velocidade inteira, rotação arredondada a 10. */
    public static String speedText(Float v) { return v == null ? "—" : String.valueOf(Math.round(v)); }

    public static String rpmText(Float v) { return v == null ? "— rpm" : (Math.round(v / 10f) * 10) + " rpm"; }

    private static boolean same(Float a, Float b, float eps) {
        return a == null ? b == null : (b != null && Math.abs(a - b) < eps);
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        if (s <= 0) return;
        float sw0 = anim.frame(android.os.SystemClock.uptimeMillis());
        if (anim.needsFrame()) postInvalidateOnAnimation();
        float cx = getWidth() / 2f, cy = getHeight() / 2f + s * 0.04f;
        float sw = s * 0.055f, rOut = s / 2f - sw;
        float rIn = rOut - sw * 2.1f, swIn = sw * 0.45f;

        // velocidade: trilho, valor
        track.setStrokeWidth(sw);
        arc.setStrokeWidth(sw);
        outer.set(cx - rOut, cy - rOut, cx + rOut, cy + rOut);
        c.drawArc(outer, START, SWEEP, false, track);
        float fs = Math.max(sw0, Math.max(0f, Math.min(1f, anim.speedShown / SPEED_MAX)));
        if (fs > 0f) {
            halo.setStrokeWidth(sw * 1.75f);
            c.drawArc(outer, START, SWEEP * fs, false, halo);
            c.drawArc(outer, START, SWEEP * fs, false, arc);
            double e = Math.toRadians(START + SWEEP * fs);
            c.drawCircle(cx + rOut * (float) Math.cos(e), cy + rOut * (float) Math.sin(e), sw * 0.38f, tip);
        }

        // marcações (a cada 20 km/h) e números (a cada 40), por dentro do anel interno
        tick.setStrokeWidth(Math.max(1f, s * 0.006f));
        tickNum.setTextSize(Math.max(s * 0.045f, minText));
        float t0 = rIn - swIn * 1.6f, t1 = t0 - s * 0.025f, tLong = t0 - s * 0.04f, tNum = t0 - s * 0.085f;
        for (int k = 0; k <= SPEED_MAX / 20; k++) {
            double a = Math.toRadians(START + SWEEP * (k * 20f / SPEED_MAX));
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean major = k % 2 == 0;
            float e = major ? tLong : t1;
            c.drawLine(cx + cos * t0, cy + sin * t0, cx + cos * e, cy + sin * e, tick);
            if (major) c.drawText(tickLabels[k / 2], cx + cos * tNum, cy + sin * tNum + tickNum.getTextSize() * 0.35f, tickNum);
        }

        // rotação: anel interno fino, faixa vermelha a partir de RPM_RED
        rpmTrack.setStrokeWidth(swIn);
        rpmArc.setStrokeWidth(swIn);
        redZone.setStrokeWidth(swIn);
        inner.set(cx - rIn, cy - rIn, cx + rIn, cy + rIn);
        c.drawArc(inner, START, SWEEP, false, rpmTrack);
        float redStart = SWEEP * (RPM_RED / RPM_MAX);
        c.drawArc(inner, START + redStart, SWEEP - redStart, false, redZone);
        float fr = Math.max(sw0, Math.max(0f, Math.min(1f, anim.rpmShown / RPM_MAX)));
        if (fr > 0f) {
            rpmArc.setColor(rpm == null ? accent : rpm >= RPM_RED ? bad : rpm >= RPM_RED - 1000 ? warn : accent);
            c.drawArc(inner, START, SWEEP * fr, false, rpmArc);
        }

        // centro: velocidade grande, unidade, rotação e nota de origem
        big.setTextSize(s * 0.24f);
        c.drawText(speedStr, cx, cy + s * 0.07f, big);
        small.setTextSize(Math.max(s * 0.055f, minText));
        c.drawText("km/h", cx, cy + s * 0.15f, small);
        rpmText.setTextSize(s * 0.065f);
        rpmText.setColor(rpm == null ? dim : rpm >= RPM_RED ? bad : accent);
        c.drawText(rpmStr, cx, cy + s * 0.27f, rpmText);
        if (!note.isEmpty()) {
            small.setTextSize(Math.max(s * 0.04f, minText));
            int noteColor = small.getColor();
            if (note.startsWith("SIMULADO")) small.setColor(simColor);
            c.drawText(note, cx, cy + s * 0.36f, small);
            small.setColor(noteColor);
        }
    }
}
