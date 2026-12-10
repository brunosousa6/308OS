package br.os308.shell.screens;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.DailyEconomy;

/**
 * Modelo puro (sem Android) do gráfico de 7 barras diárias com linha de referência semanal (R2). Consome {@link DailyEconomy}
 * sem recalcular agregação: só converte para exibição. Regras:
 * <ul>
 * <li>Sempre 7 posições (D-6..D). Dia sem barra (sem viagem, só marcha lenta ou sem combustível válido) = {@code NaN}: lacuna,
 * nunca 0.</li>
 * <li>Unidade L/100 km ou km/L é só transformação de exibição ({@code km/L = 100 / L100}); a leitura do ECO não muda.</li>
 * <li>A linha de referência só existe com baseline válida; senão {@link #hasRef} é false e {@link #refText} explica.</li>
 * <li>Hoje é PARCIAL e fica marcado.</li>
 * </ul>
 */
final class DailyConsumptionModel {
    enum Unit { L100, KMPL }

    static final int N = DailyEconomy.DAYS;
    private static final String[] WEEKDAY = {"dom", "seg", "ter", "qua", "qui", "sex", "sáb"};

    /** Uma barra (ou lacuna). Campos prontos para desenho: o desenho não formata texto. */
    static final class Bar {
        /** Valor na unidade escolhida; NaN = sem barra. */
        float value = Float.NaN;
        boolean today;
        /** "qui 10". */
        String label = "";
        /** Motivo curto escrito no lugar da barra ("sem viagem"); "" quando há barra. */
        String sub = "";
        /** "hoje parcial" no dia de hoje; "" nos demais. */
        String tag = "";
        /** Texto sobre a barra ("9,9"); "" sem barra. */
        String valueText = "";
        /** Texto completo para seleção e acessibilidade. */
        String detail = "";

        boolean hasBar() { return !Float.isNaN(value); }
    }

    final Bar[] bars = new Bar[N];
    final Unit unit;
    final boolean hasRef;
    /** Valor da linha de referência na unidade escolhida; NaN sem referência. */
    final float refValue;
    /** "Média 7 dias: 9,9 km/L" ou "Sem referência semanal: motivo". */
    final String refText;
    /** Nota da baseline (exclusões/comparabilidade); "" se nada. */
    final String refNote;
    final String title;
    final String legend;
    /** Topo do eixo (> 0): maior entre barras e referência com folga; 1 sem dados. */
    final float axisMax;
    final boolean anyBar;
    /** Resumo acessível completo (título, legenda, referência, 7 dias). */
    final String summary;
    /** Igualdade de conteúdo: o gráfico não redesenha quando a chave é idêntica. */
    final String key;

    private DailyConsumptionModel(Unit unit, Bar[] b, boolean hasRef, float refValue, String refText, String refNote, TimeZone tz) {
        this.unit = unit;
        System.arraycopy(b, 0, bars, 0, N);
        this.hasRef = hasRef;
        this.refValue = refValue;
        this.refText = refText;
        this.refNote = refNote;
        String u = unitLabel(unit);
        title = "Consumo diário (" + u + ")";
        legend = unit == Unit.L100 ? "Menor L/100 km é melhor" : "Maior km/L é melhor";
        float mx = 0;
        boolean any = false;
        for (Bar x : bars) if (x.hasBar()) { any = true; if (x.value > mx) mx = x.value; }
        if (hasRef && refValue > mx) mx = refValue;
        anyBar = any;
        axisMax = mx <= 0 ? 1f : mx * 1.2f;
        StringBuilder s = new StringBuilder(title).append(". ").append(legend).append(". ").append(refText).append('.');
        if (!refNote.isEmpty()) s.append(' ').append(refNote);
        StringBuilder k = new StringBuilder(s);
        for (Bar x : bars) { s.append(' ').append(x.detail).append('.'); k.append('|').append(x.value).append(x.detail); }
        summary = s.toString();
        key = k.toString();
    }

    static String unitLabel(Unit u) { return u == Unit.L100 ? "L/100 km" : "km/L"; }

    /** Modelo para a série pronta de {@link DailyEconomy#build}. */
    static DailyConsumptionModel build(DailyEconomy e, Unit unit, TimeZone tz) {
        return e == null ? build(null, null, unit, tz) : build(e.days, e.baseline, unit, tz);
    }

    /** {@code days} com mais de 7 itens usa os 7 últimos; com menos, completa à frente com lacunas sem data. */
    static DailyConsumptionModel build(List<DailyEconomy.Day> days, DailyEconomy.Baseline base, Unit unit, TimeZone tz) {
        if (unit == null) unit = Unit.KMPL;
        if (tz == null) tz = TimeZone.getDefault();
        Bar[] b = new Bar[N];
        int have = days == null ? 0 : Math.min(days.size(), N);
        int pad = N - have;
        for (int i = 0; i < N; i++) {
            b[i] = i < pad ? missing() : bar(days.get(days.size() - have + (i - pad)), unit, tz);
        }
        boolean hasRef = false;
        float refV = Float.NaN;
        String refText;
        String note = "";
        if (base != null && base.valid) {
            double v = display(base.l100, base.kmPerL, unit);
            if (!Double.isNaN(v)) { hasRef = true; refV = (float) v; }
            note = base.note == null ? "" : base.note;
        }
        if (hasRef) {
            refText = "Média 7 dias: " + fmt(refV, unit) + " " + unitLabel(unit);
        } else {
            String why = base != null && base.reason != null && !base.reason.isEmpty() ? base.reason : "dados insuficientes";
            refText = "Sem referência semanal: " + why;
        }
        return new DailyConsumptionModel(unit, b, hasRef, refV, refText, note, tz);
    }

    private static Bar missing() {
        Bar x = new Bar();
        x.label = "—";
        x.sub = "sem dado";
        x.detail = "dia sem dado";
        return x;
    }

    private static Bar bar(DailyEconomy.Day d, Unit unit, TimeZone tz) {
        Bar x = new Bar();
        x.today = d.today;
        x.tag = d.today ? "hoje parcial" : "";
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(d.dayStartMs);
        int dom = c.get(Calendar.DAY_OF_MONTH), mon = c.get(Calendar.MONTH) + 1;
        String wd = WEEKDAY[c.get(Calendar.DAY_OF_WEEK) - 1];
        x.label = wd + " " + dom;
        String date = wd + " " + two(dom) + "/" + two(mon) + (d.today ? " (hoje, parcial)" : "");
        if (d.hasBar()) {
            double v = display(d.l100, d.kmPerL, unit);
            if (!Double.isNaN(v)) x.value = (float) v;
        }
        if (x.hasBar()) {
            x.valueText = fmt(x.value, unit);
            StringBuilder s = new StringBuilder(date).append(": ").append(x.valueText).append(' ').append(unitLabel(unit))
                    .append(", ").append(BoardModel.formatDec(d.km, 1)).append(" km, ")
                    .append(BoardModel.formatDec(d.liters, 2)).append(" L, ")
                    .append(plural(d.tripsWithFuel, "viagem", "viagens")).append(" com combustível");
            if (d.trips > d.tripsWithFuel) s.append(" (de ").append(d.trips).append(")");
            s.append(", cobertura ").append(Math.round(Math.max(0, Math.min(1, d.coverage)) * 100)).append("%, origem ")
                    .append(d.sourceLabel == null ? "—" : d.sourceLabel).append(", ").append(cost(d));
            x.detail = s.toString();
        } else {
            String why;
            if (d.trips == 0) why = "sem viagem";
            else if (d.tripsWithFuel == 0) why = "sem combustível";
            else why = "sem km coberto";
            x.sub = why;
            x.detail = date + ": " + why + (d.trips > 0 ? " (" + plural(d.trips, "viagem", "viagens") + ")" : "");
        }
        return x;
    }

    /** Valor de exibição; NaN se nenhum valor utilizável. km/L preferido do DailyEconomy, senão 100/L100. */
    private static double display(Double l100, Double kmPerL, Unit unit) {
        boolean l = l100 != null && !l100.isNaN() && !l100.isInfinite() && l100 > 0;
        boolean k = kmPerL != null && !kmPerL.isNaN() && !kmPerL.isInfinite() && kmPerL > 0;
        if (unit == Unit.L100) return l ? l100 : k ? 100.0 / kmPerL : Double.NaN;
        return k ? kmPerL : l ? 100.0 / l100 : Double.NaN;
    }

    private static String cost(DailyEconomy.Day d) {
        if (d.costKnownBrl == null) return "custo sem preço";
        String v = "R$ " + BoardModel.formatDec(d.costKnownBrl, 2);
        if (d.costPartial) return "custo conhecido parcial " + v + " (" + plural(d.tripsWithoutPrice, "viagem sem preço", "viagens sem preço") + ")";
        return "custo conhecido " + v;
    }

    private static String fmt(double v, Unit unit) { return BoardModel.formatDec(v, 1); }

    private static String two(int v) { return v < 10 ? "0" + v : Integer.toString(v); }

    private static String plural(int n, String one, String many) { return n + " " + (n == 1 ? one : many); }

    // ---- geometria pura (testável sem Android) ----

    /** Índice da coluna (0..n-1) sob {@code x} dentro de [left,right); -1 fora. */
    static int slotAt(float x, float left, float right, int n) {
        if (n <= 0 || right <= left || x < left || x >= right) return -1;
        int i = (int) ((x - left) / ((right - left) / n));
        return i >= n ? n - 1 : i;
    }

    /** Altura em px da barra; 0 para NaN/negativo (a lacuna não é desenhada), limitada a {@code plotH}. */
    static float barHeight(float value, float axisMax, float plotH) {
        if (Float.isNaN(value) || value <= 0 || axisMax <= 0 || plotH <= 0) return 0;
        return Math.min(plotH, value / axisMax * plotH);
    }
}
