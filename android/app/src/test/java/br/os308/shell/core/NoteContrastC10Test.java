package br.os308.shell.core;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * C10: contraste WCAG (>= 4,5:1) do texto de notas e de estado sobre a cor REAL do cartão do tema padrão, dia e noite.
 * O cartão é translúcido e tem leve gradiente (noite): compõe-se sobre o fundo (topo/base + halo noturno ou faixa diurna)
 * e vale o PIOR caso entre as superfícies possíveis. Cálculo, não foto (fotos têm brilho e moiré).
 */
public class NoteContrastC10Test {
    private static final double MIN = 4.5;

    /** Composição source-over de {@code fg} (com alfa) sobre {@code bg} opaco. */
    static int over(int fg, int bg) {
        int a = fg >>> 24;
        int r = ((fg >> 16 & 0xFF) * a + (bg >> 16 & 0xFF) * (255 - a) + 127) / 255;
        int g = ((fg >> 8 & 0xFF) * a + (bg >> 8 & 0xFF) * (255 - a) + 127) / 255;
        int b = ((fg & 0xFF) * a + (bg & 0xFF) * (255 - a) + 127) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int lighten(int c) {   // mesmo critério de Ui.cardBg (noite: canto sup. esq. mais claro)
        int r = Math.min(255, (c >> 16 & 0xFF) + 22), g = Math.min(255, (c >> 8 & 0xFF) + 26), b = Math.min(255, (c & 0xFF) + 32);
        return (c & 0xFF000000) | r << 16 | g << 8 | b;
    }

    /** Superfícies possíveis sob uma nota de cartão: fundo (topo/base, com halo/faixa) e cartão (liso/clareado) sobre ele. */
    static int[] surfaces(Palette p) {
        int haloA = p.night ? (int) (70 * p.glowK) : 0;
        int[] grounds = {p.bgTop, p.bgBottom, 0, 0};
        grounds[2] = over(Palette.withAlpha(p.glow, haloA), p.bgTop);
        grounds[3] = p.night ? over(Palette.withAlpha(p.glow, haloA), p.bgBottom) : over(0x0A000000, p.bgBottom);   // dia: faixa preta a 10/255
        int[] out = new int[grounds.length * 3];
        int k = 0;
        for (int g : grounds) {
            out[k++] = g;
            out[k++] = over(p.surface, g);
            out[k++] = over(p.night ? lighten(p.surface) : p.surface, g);
        }
        return out;
    }

    static double worst(int fg, Palette p) {
        double w = Double.MAX_VALUE;
        for (int s : surfaces(p)) w = Math.min(w, ThemeSpec.contrast(fg, s));
        return w;
    }

    private static final java.util.List<String> TABLE = new java.util.ArrayList<>(), FAILS = new java.util.ArrayList<>();

    private static void check(String name, int fg, Palette p) {
        double w = worst(fg, p);
        String line = (p.night ? "noite " : "dia ") + name + " = " + String.format(java.util.Locale.ROOT, "%.2f", w) + ":1";
        TABLE.add(line);
        if (w < MIN) FAILS.add(line + " < " + MIN);
    }

    private static void done() {
        System.out.println("C10-TABELA " + TABLE);
        for (String s : FAILS) System.out.println("C10-FALHA " + s);
        assertTrue(FAILS.toString() + "\nTABELA " + TABLE, FAILS.isEmpty());
    }

    private static void all(Palette p) {
        check("text", p.text, p);
        check("textDim (notas 'vencido', 'sem fonte', 'não suportado')", p.textDim, p);
        check("warn (notas 'Estimado', 'restaurado', SIMULADO)", p.warn, p);
        check("ok", p.ok, p);
        check("bad", p.bad, p);
        check("accent (tag PID, origem)", p.accent, p);
        check("SIMULADO (MetricCard)", p.night ? br.os308.shell.widget.MetricCard.SIM_ON_DARK : br.os308.shell.widget.MetricCard.SIM_ON_LIGHT, p);
    }

    @Test public void noiteNotasContraste() { FAILS.clear(); TABLE.clear(); all(Palette.NIGHT); done(); }

    @Test public void diaNotasContraste() { FAILS.clear(); TABLE.clear(); all(Palette.DAY); done(); }

    @Test public void presetsDeAparenciaTambemPassam() {
        FAILS.clear(); TABLE.clear();
        for (String name : ThemeSpec.PRESETS) {
            ThemeSpec t = ThemeSpec.preset(name);
            all(Palette.of(t, true));
            all(Palette.of(t, false));
        }
        done();
    }

    @Test public void formulaWcagConhecida() {
        assertTrue(Math.abs(ThemeSpec.contrast(0xFF000000, 0xFFFFFFFF) - 21.0) < 0.01);
        assertTrue(Math.abs(ThemeSpec.contrast(0xFF777777, 0xFFFFFFFF) - 4.48) < 0.02);
    }
}
