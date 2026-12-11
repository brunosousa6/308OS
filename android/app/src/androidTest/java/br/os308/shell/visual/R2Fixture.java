package br.os308.shell.visual;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripStats;

/**
 * R2: semana sintética (fixtures do pacote) injetada SÓ na memória das telas, por reflexão, dentro do APK de teste.
 * Motivo: DailyEconomy.build e EcoPolicy descartam viagens simulated=true por desenho; semear linhas simulated=false
 * no banco de laboratório rotularia dado inventado como real. Nada é gravado em banco algum, nada toca o serviço de viagens real.
 * A referência e a série diária NÃO vêm de DailyEconomy.build: são montadas aqui a partir do CSV do pacote.
 */
final class R2Fixture {
    private R2Fixture() { }

    static final class Row {
        int offset;
        String id;
        double km, liters, coverage;
    }

    static final class Week {
        final List<Row> rows = new ArrayList<>();
        double km, liters;
        String evidence = "";
    }

    /** Lê assets/semana_eco_sintetica.csv (cópia do pacote) e confere com o esperado do pacote (120 km / 12,07 L). */
    static Week load(Context testContext) throws Exception {
        Week w = new Week();
        try (InputStream in = testContext.getAssets().open("semana_eco_sintetica.csv");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String line = r.readLine();   // cabeçalho
            if (line == null || !line.startsWith("day_offset;fixture_id;")) throw new IllegalStateException("cabeçalho do CSV inesperado");
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] f = line.split(";");
                if (f.length < 8 || !"SIM".equals(f[7])) throw new IllegalStateException("linha sem marca apenas_teste=SIM: " + line);
                Row row = new Row();
                row.offset = Integer.parseInt(f[0]);
                row.id = f[1];
                row.km = Double.parseDouble(f[2]);
                row.liters = Double.parseDouble(f[3]);
                row.coverage = Double.parseDouble(f[4]);
                w.rows.add(row);
                w.km += row.km;
                w.liters += row.liters;
            }
        }
        double l100 = 100.0 * w.liters / w.km;
        if (Math.abs(w.km - 120.0) > 1e-9 || Math.abs(w.liters - 12.07) > 1e-9 || Math.abs(l100 - 10.058333333333334) > 1e-9) {
            throw new IllegalStateException("CSV diverge do esperado do pacote: km=" + w.km + " L=" + w.liters);
        }
        w.evidence = String.format(Locale.ROOT, "semana SIMULADA %d linhas, %.0f km, %.2f L, %.4f L/100 km, dia -4 ausente",
                w.rows.size(), w.km, w.liters, l100);
        return w;
    }

    /** Referência (7 dias completos anteriores): valores do CSV, mesma origem/calibração da viagem atual (estimado, não calibrado). */
    static DailyEconomy.Baseline baseline(Week w, long now, TimeZone tz) {
        DailyEconomy.Baseline b = new DailyEconomy.Baseline();
        b.valid = true;
        b.l100 = 100.0 * w.liters / w.km;
        b.kmPerL = w.km / w.liters;
        b.trips = w.rows.size();
        b.days = w.rows.size();
        b.km = w.km;
        b.liters = w.liters;
        b.excluded = 0;
        b.sourceLabel = "Estimado";
        b.basis = MyTrip.FuelBasis.ESTIMATED;
        b.calibrated = false;
        b.fromMs = dayStart(now, tz, -7);
        b.toMs = dayStart(now, tz, 0);
        b.policyVersion = 1;
        b.note = "FIXTURE SIMULADA (injetada pelo teste)";
        return b;
    }

    /** Referência semanal (WeekRef, construtor do pacote: a fixture reflete como nos demais campos) com os mesmos números do CSV. */
    static DailyEconomy.WeekRef weekRef(Week w, long now, TimeZone tz) throws Exception {
        Constructor<DailyEconomy.WeekRef> c = DailyEconomy.WeekRef.class.getDeclaredConstructor(int.class, double.class, double.class, Double.class, long.class, long.class);
        c.setAccessible(true);
        return c.newInstance(w.rows.size(), w.km, w.liters, Double.valueOf(w.km / w.liters), dayStart(now, tz, -7), dayStart(now, tz, 0));
    }

    /** Série de 7 barras = D-6..D (como DailyEconomy.build); linhas do CSV caem no dia local D+offset; hoje e dia -4 sem barra. */
    static DailyEconomy daily(Week w, long now, TimeZone tz) throws Exception {
        List<DailyEconomy.Day> days = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            DailyEconomy.Day d = new DailyEconomy.Day();
            d.dayStartMs = dayStart(now, tz, i - 7);
            d.today = i == 7;
            for (Row r : w.rows) {
                if (r.offset != i - 7) continue;
                d.trips = 1;
                d.tripsWithFuel = 1;
                d.km = r.km;
                d.liters = r.liters;
                d.l100 = 100.0 * r.liters / r.km;
                d.kmPerL = r.km / r.liters;
                d.costKnownBrl = null;      // o CSV não traz preço: custo ausente, nunca inventado
                d.tripsWithoutPrice = 1;
                d.coverage = r.coverage;
                d.confidence = TripStats.Confidence.LOW;
                d.sourceLabel = "Estimado";
            }
            days.add(d);
        }
        Constructor<DailyEconomy> c = DailyEconomy.class.getDeclaredConstructor(List.class, DailyEconomy.Baseline.class, int.class, DailyEconomy.WeekRef.class);
        c.setAccessible(true);
        return c.newInstance(Collections.unmodifiableList(days), baseline(w, now, tz), 0, weekRef(w, now, tz));
    }

    static long dayStart(long now, TimeZone tz, int dayOffset) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, dayOffset);
        return c.getTimeInMillis();
    }

    // ------------------------------------------------------------------ Home (referência ECO)

    /** SOMENTE pré-visualização do pior caso de largura/altura da Home V2: número de 3 dígitos, legendas longas e AA ao vivo (faixa de serviços alta). Thread principal. */
    static void forceHomeWorst(br.os308.shell.MainActivity host) throws Exception {
        Object home = screen(host, "home");
        set(home, "shown", false);                 // updateAutoState deixa de reverter o modo AA
        set(home, "metricIds", new String[0]);     // onVehicle deixa de reescrever as métricas
        android.widget.TextView[] mv = (android.widget.TextView[]) get(home, "mv");
        android.widget.TextView[] mt = (android.widget.TextView[]) get(home, "mt");
        mv[0].setText("188");
        mt[0].setText("SIMULADO");
        mv[1].setText("1.234");
        mt[1].setText("Autonomia · último valor · Carro · não verif.");
        mv[2].setText("108");
        mt[2].setText("Arrefecimento · último valor · Carro · não verif.");
        java.lang.reflect.Method m = home.getClass().getDeclaredMethod("applyAaWeights", boolean.class);
        m.setAccessible(true);
        m.invoke(home, true);
    }

    /** SOMENTE pré-visualização de cor/forma: aplica um modelo ECO FIXO (sem número real) e para o bind vivo (since = null). Thread principal. */
    static void forceEco(br.os308.shell.MainActivity host, String tone) throws Exception {
        Object home = screen(host, "home");
        set(home, "since", null);   // bindSinceStart sai cedo: o painel ECO deixa de ser reescrito pelos snapshots
        Class<?> mc = br.os308.shell.widget.EcoPanelPresenter.Model.class;
        Constructor<?> c = mc.getDeclaredConstructor(br.os308.shell.widget.EcoPanelPresenter.Shape.class, br.os308.shell.widget.EcoPanelPresenter.Tone.class,
                String.class, String.class, String.class, String.class);
        c.setAccessible(true);
        Object m;
        if ("GOOD".equals(tone)) m = c.newInstance(br.os308.shell.widget.EcoPanelPresenter.Shape.FULL, br.os308.shell.widget.EcoPanelPresenter.Tone.GOOD, "ECO+", "+12,4%", "Melhor que a semana", "SIMULADO · PREVIEW · base: 7 dias completos (5 dias)");
        else if ("NORMAL".equals(tone)) m = c.newInstance(br.os308.shell.widget.EcoPanelPresenter.Shape.HALF, br.os308.shell.widget.EcoPanelPresenter.Tone.NORMAL, "NORMAL", "+1,8%", "Na média da semana", "SIMULADO · PREVIEW · base: 7 dias completos (5 dias)");
        else m = c.newInstance(br.os308.shell.widget.EcoPanelPresenter.Shape.ALERT, br.os308.shell.widget.EcoPanelPresenter.Tone.WARN, "ALTO CONSUMO", "-22,7%", "Pior que a semana", "SIMULADO · PREVIEW · base: 7 dias completos (5 dias)");
        java.lang.reflect.Method bm = home.getClass().getDeclaredMethod("bindEcoModel", mc);
        bm.setAccessible(true);
        bm.invoke(home, m);
    }

    /** Injeta a referência na Home e zera a histerese de exibição: o próximo bind mostra o estado cru. Chamar na thread principal. */
    static String injectHomeBaseline(br.os308.shell.MainActivity host, Week w) throws Exception {
        Object home = screen(host, "home");
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        DailyEconomy.Baseline b = baseline(w, now, tz);
        long ver = MyTripService.get().repo().version();
        Calendar cal = Calendar.getInstance();
        int day = cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR);
        set(home, "baseline", weekRef(w, now, tz));
        set(home, "baseVer", ver);       // impede o refresh natural (só real) de sobrescrever a referência de teste
        set(home, "baseDay", day);
        int lv = br.os308.shell.vehicle.CalibrationLedger.version(host.prefs());
        set(home, "ledgerVer", lv);
        set(home, "ledger", br.os308.shell.vehicle.CalibrationLedger.entries(host.prefs()));
        set(home, "baseLedgerVer", lv);
        set(home, "baseBusy", false);
        Object display = get(home, "ecoDisplay");
        display.getClass().getMethod("reset").invoke(display);
        return "referência ECO injetada pelo teste: " + String.format(Locale.ROOT, "%.4f L/100 km", b.l100);
    }

    // ------------------------------------------------------------------ Viagens e Custos / 7 dias

    /** Troca a série diária carregada pela da fixture e refaz resumo + barras; rótulo SIMULADO no texto de tendência. Thread principal. */
    static String injectWeek(br.os308.shell.MainActivity host, Week w, boolean markSim) throws Exception {
        Object screen = screen(host, "tripcost");
        Object cur = get(screen, "cur");
        if (cur == null) throw new IllegalStateException("TripCostScreen ainda não carregou");
        set(cur, "daily", daily(w, System.currentTimeMillis(), TimeZone.getDefault()));
        Method bind = screen.getClass().getDeclaredMethod("bindWeek");
        bind.setAccessible(true);
        bind.invoke(screen);
        if (markSim) {
            TextView trend = (TextView) get(screen, "weekTrend");
            // O texto de produção para o modo Simulado diz "não há viagens simuladas"; contradiz a fixture. Mantém o texto do
            // modelo (já calculado) e só acrescenta o rótulo, SEM trocar de modo.
            Class<?> unitCls = Class.forName("br.os308.shell.screens.DailyConsumptionModel$Unit");
            Method ws = Class.forName("br.os308.shell.screens.TripCostModel").getDeclaredMethod("weekSummary", DailyEconomy.class, unitCls);
            ws.setAccessible(true);
            Object week = ws.invoke(null, getField(cur, "daily"), get(screen, "unit"));
            Field tf = week.getClass().getDeclaredField("trend");
            tf.setAccessible(true);
            String t = (String) tf.get(week);
            trend.setText("SIMULADO · fixture de teste injetada (não vem do banco) · " + t);
        }
        return "série de 7 dias injetada pelo teste";
    }

    static void selectBar(br.os308.shell.MainActivity host, int index) throws Exception {
        Object screen = screen(host, "tripcost");
        Object chart = get(screen, "dayChart");
        Method m = chart.getClass().getDeclaredMethod("select", int.class);
        m.setAccessible(true);
        m.invoke(chart, index);
        Method bind = screen.getClass().getDeclaredMethod("bindWeek");
        bind.setAccessible(true);
        bind.invoke(screen);   // atualiza o texto de detalhe da barra (weekDetail) a partir do modelo
    }

    // ------------------------------------------------------------------ reflexão

    static Object screen(br.os308.shell.MainActivity host, String key) throws Exception {
        Field f = br.os308.shell.MainActivity.class.getDeclaredField("screens");
        f.setAccessible(true);
        Object o = ((Map<?, ?>) f.get(host)).get(key);
        if (o == null) throw new IllegalStateException("tela ausente: " + key);
        return o;
    }

    private static Field field(Object o, String name) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(o.getClass().getName() + "." + name);
    }

    private static Object get(Object o, String name) throws Exception { return field(o, name).get(o); }
    private static Object getField(Object o, String name) throws Exception { return field(o, name).get(o); }
    private static long getLong(Object o, String name) throws Exception { return field(o, name).getLong(o); }

    private static void set(Object o, String name, Object v) throws Exception {
        Field f = field(o, name);
        Class<?> t = f.getType();
        if (t == long.class) f.setLong(o, ((Number) v).longValue());
        else if (t == int.class) f.setInt(o, ((Number) v).intValue());
        else if (t == boolean.class) f.setBoolean(o, (Boolean) v);
        else f.set(o, v);
    }

    /** Conta TextViews visíveis que contêm {@code needle} (diagnóstico de captura). */
    static boolean hasText(View view, String needle) {
        if (view.isShown() && view instanceof TextView && ((TextView) view).getText().toString().toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), needle)) return true;
        }
        return false;
    }

    static View root(Activity a) { return a.getWindow().getDecorView(); }
}
