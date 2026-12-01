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
 * e rotação num anel interno fino com faixa vermelha. Sem animação contínua: só redesenha quando um valor muda
 * (1 Hz pela VehicleApi). Paints e retângulos alocados uma vez; nada é alocado em onDraw.
 * Valor null = sem leitura válida ("—"), nunca zero inventado.
 */
public final class DashGauge extends View {
    public static final float SPEED_MAX = 220f, RPM_MAX = 7000f, RPM_RED = 5500f;
    private static final float START = 135f, SWEEP = 270f;

    private final Paint track = stroke(), arc = stroke(), rpmTrack = stroke(), rpmArc = stroke(), redZone = stroke();
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), tickNum = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rpmText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outer = new RectF(), inner = new RectF();
    private final String[] tickLabels;
    private final int accent, bad, warn, dim;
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
        accent = p.accent;
        bad = p.bad;
        warn = p.warn;
        dim = p.textDim;
        track.setColor(p.line);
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

    public void setValues(Float speedKmh, Float rpmValue, String noteText) {
        String n = noteText == null ? "" : noteText;
        if (same(speed, speedKmh, 0.5f) && same(rpm, rpmValue, 10f) && n.equals(note)) return;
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
        float cx = getWidth() / 2f, cy = getHeight() / 2f + s * 0.04f;
        float sw = s * 0.055f, rOut = s / 2f - sw;
        float rIn = rOut - sw * 2.1f, swIn = sw * 0.45f;

        // velocidade: trilho, valor
        track.setStrokeWidth(sw);
        arc.setStrokeWidth(sw);
        outer.set(cx - rOut, cy - rOut, cx + rOut, cy + rOut);
        c.drawArc(outer, START, SWEEP, false, track);
        float fs = frac(speed, SPEED_MAX);
        if (speed != null && fs > 0f) {
            arc.setColor(accent);
            c.drawArc(outer, START, SWEEP * fs, false, arc);
        }

        // marcações (a cada 20 km/h) e números (a cada 40), por dentro do anel interno
        tick.setStrokeWidth(Math.max(1f, s * 0.006f));
        tickNum.setTextSize(s * 0.045f);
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
        float fr = frac(rpm, RPM_MAX);
        if (rpm != null && fr > 0f) {
            rpmArc.setColor(rpm >= RPM_RED ? bad : rpm >= RPM_RED - 1000 ? warn : accent);
            c.drawArc(inner, START, SWEEP * fr, false, rpmArc);
        }

        // centro: velocidade grande, unidade, rotação e nota de origem
        big.setTextSize(s * 0.24f);
        c.drawText(speedStr, cx, cy + s * 0.07f, big);
        small.setTextSize(s * 0.055f);
        c.drawText("km/h", cx, cy + s * 0.15f, small);
        rpmText.setTextSize(s * 0.065f);
        rpmText.setColor(rpm == null ? dim : rpm >= RPM_RED ? bad : accent);
        c.drawText(rpmStr, cx, cy + s * 0.27f, rpmText);
        if (!note.isEmpty()) {
            small.setTextSize(s * 0.04f);
            c.drawText(note, cx, cy + s * 0.36f, small);
        }
    }
}
