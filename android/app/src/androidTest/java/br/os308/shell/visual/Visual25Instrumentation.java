package br.os308.shell.visual;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.TextView;

import br.os308.shell.core.Prefs;
import br.os308.shell.core.Profiles;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.ThemeStore;

/**
 * Runner de apresentação visual V3, separado do A4 de persistência. Prepara apenas o pacote .eval, com a
 * rota SIM_PANEL já existente; não injeta dados no launcher nem abre conexão real.
 *
 * Execução por caso: am instrument -w -e case UI-07 <test-package>/br.os308.shell.visual.Visual25Instrumentation
 * Encerramento/restauro: am instrument -w -e case cleanup <test-package>/br.os308.shell.visual.Visual25Instrumentation
 */
public final class Visual25Instrumentation extends Instrumentation {
    private static final String TARGET = "br.os308.shell.eval";
    private static final String BACKUP_PREFS = "v3_visual_theme_backup";
    private static final String[] CASES = {
            "UI-01", "UI-02", "UI-03", "UI-04", "UI-05", "UI-06", "UI-07", "UI-08", "UI-09", "UI-10",
            "UI-11", "UI-12", "UI-13", "UI-14", "UI-15", "UI-16", "UI-17", "UI-18", "UI-19", "UI-20"
    };
    private static final String[] SAVED = {
            "theme", "theme_global", "json", "json_global", "projection", "aa_mode", "aa_inverted", "aa_view"
    };

    private StringBuilder out;
    private boolean failed;
    private Bundle arguments;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        this.arguments = arguments == null ? Bundle.EMPTY : new Bundle(arguments);
        start();
    }

    @Override public void onStart() {
        super.onStart();
        out = new StringBuilder();
        String id = arguments.getString("case");
        try {
            Context target = getTargetContext();
            if (!TARGET.equals(target.getPackageName())) throw new IllegalStateException("alvo recusado: " + target.getPackageName());
            assertLabTarget();
            if ("cleanup".equals(id)) {
                restoreTheme(target);
                pass("preferências de tema do .eval restauradas");
            } else {
                Scenario s = Scenario.find(id);
                if (s == null) throw new IllegalArgumentException("case ausente/desconhecido; use UI-01..UI-20 ou cleanup");
                prepareTheme(target, s);
                launchScenario(target, s);
                info(id + " navegação preparada em " + s.screen + "; fonte manual SIMULADA mantida explícita");
                info("resultado não aprova o cenário da matriz; faltam fixtures específicas listadas abaixo");
                info("capturar somente depois do retorno do runner; screenshot é evidência visual, não valida hardware");
                info("limitações deste fixture: " + s.limit);
            }
        } catch (Throwable t) {
            failed = true;
            out.append("FAIL  ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append('\n');
        }
        Bundle result = new Bundle();
        result.putString(Instrumentation.REPORT_KEY_STREAMRESULT, "V3VISUAL fails=" + (failed ? 1 : 0) + "\n" + out);
        finish(failed ? 1 : 0, result);
    }

    private void prepareTheme(Context target, Scenario s) throws Exception {
        SharedPreferences backup = getContext().getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE);
        if (backup.getBoolean("active", false)) throw new IllegalStateException("snapshot de tema pendente; execute case=cleanup antes de novo caso");
        Prefs prefs = new Prefs(target);
        SharedPreferences raw = target.getSharedPreferences("os308", Context.MODE_PRIVATE);
        String scopedTheme = Profiles.scoped("theme", prefs.profiles().active().id);
        String scopedJson = Profiles.scoped("theme_json", prefs.profiles().active().id);
        SharedPreferences.Editor e = backup.edit().clear().putBoolean("active", true);
        saveValue(e, "theme", raw, scopedTheme);
        saveValue(e, "theme_global", raw, "theme");
        saveValue(e, "json", raw, scopedJson);
        saveValue(e, "json_global", raw, "theme_json");
        saveValue(e, "projection", raw, "projection_backend");
        saveValue(e, "aa_mode", raw, "aa_mode");
        saveValue(e, "aa_inverted", raw, "aa_split_inv");
        saveValue(e, "aa_view", raw, Prefs.KEY_AA_TC_VIEW);
        if (!e.commit()) throw new IllegalStateException("não salvou snapshot das preferências");

        prefs.setTheme(s.night ? Prefs.THEME_NIGHT : Prefs.THEME_DAY);
        ThemeSpec spec = ThemeStore.load(prefs);
        spec.fontScale = s.fontScale;
        if (s.customTabs) {
            spec.tabs.clear();
            spec.tabs.add("home"); spec.tabs.add("trip"); spec.tabs.add("history"); spec.tabs.add("nav"); spec.tabs.add("music");
        }
        ThemeStore.save(prefs, spec);
        if (s.auto) {
            prefs.setAaMode(s.full ? "full" : "split");
            prefs.setAaSplitInverted(s.inverted);
            prefs.setAaTcView("viagem");
            br.os308.shell.projection.ProjectionHub.remember(prefs, br.os308.shell.projection.SimulatedProjection.ID);
        }
    }

    private void assertLabTarget() throws Exception {
        if (Build.VERSION.SDK_INT != 25) throw new IllegalStateException("API alvo deve ser 25; atual=" + Build.VERSION.SDK_INT);
        String qemu = systemProperty("ro.kernel.qemu");
        String device = systemProperty("ro.product.device").toLowerCase(java.util.Locale.ROOT);
        String hardware = systemProperty("ro.hardware").toLowerCase(java.util.Locale.ROOT);
        if (!"1".equals(qemu) || device.contains("k2001") || device.contains("t3-") || device.contains("sun8i")
                || hardware.contains("k2001") || hardware.contains("t3-") || hardware.contains("sun8i")) {
            throw new IllegalStateException("alvo não comprovado como emulador API25; qemu=" + qemu + " device=" + device + " hardware=" + hardware);
        }
        WindowManager wm = (WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        if (dm.widthPixels != 1024 || dm.heightPixels != 600 || dm.densityDpi != 160) {
            throw new IllegalStateException("display esperado 1024x600@160; observado=" + dm.widthPixels + "x" + dm.heightPixels + "@" + dm.densityDpi);
        }
        info("alvo confirmado: API25, qemu=1, " + dm.widthPixels + "x" + dm.heightPixels + "@" + dm.densityDpi);
    }

    private static String systemProperty(String name) throws Exception {
        Class<?> cls = Class.forName("android.os.SystemProperties");
        java.lang.reflect.Method get = cls.getMethod("get", String.class, String.class);
        return (String) get.invoke(null, name, "");
    }

    private static void saveValue(SharedPreferences.Editor backup, String name, SharedPreferences source, String key) {
        backup.putString(name + ".key", key).putBoolean(name + ".present", source.contains(key));
        Object value = source.getAll().get(key);
        if (value instanceof String) backup.putString(name + ".value", (String) value);
        else if (value instanceof Boolean) backup.putBoolean(name + ".bool", (Boolean) value);
        else if (value instanceof Integer) backup.putInt(name + ".int", (Integer) value);
        else if (value instanceof Long) backup.putLong(name + ".long", (Long) value);
        else if (value instanceof Float) backup.putFloat(name + ".float", (Float) value);
    }

    private void restoreTheme(Context target) {
        SharedPreferences backup = getContext().getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE);
        if (!backup.getBoolean("active", false)) throw new IllegalStateException("nenhum snapshot de tema para restaurar");
        SharedPreferences raw = target.getSharedPreferences("os308", Context.MODE_PRIVATE);
        String savedProjection = backup.getBoolean("projection.present", false)
                ? backup.getString("projection.value", "") : "";
        SharedPreferences.Editor e = raw.edit();
        for (String key : SAVED) restoreValue(e, backup, key);
        if (!e.commit()) throw new IllegalStateException("falha ao restaurar preferências de tema");
        Prefs prefs = new Prefs(target);
        prefs.applyAaMode();
        br.os308.shell.projection.AaModeController.get().onSessionEnded();
        br.os308.shell.vehicle.VehicleApi.get().select(prefs.vehicleSource());
        br.os308.shell.projection.ProjectionHub hub = br.os308.shell.projection.ProjectionHub.peek();
        if (hub != null && (savedProjection.isEmpty() || !hub.select(savedProjection))) hub.selectBest();
        backup.edit().clear().commit();
    }

    private static void restoreValue(SharedPreferences.Editor e, SharedPreferences backup, String name) {
        String key = backup.getString(name + ".key", null);
        if (key == null) return;
        if (!backup.getBoolean(name + ".present", false)) { e.remove(key); return; }
        if (backup.contains(name + ".value")) e.putString(key, backup.getString(name + ".value", ""));
        else if (backup.contains(name + ".bool")) e.putBoolean(key, backup.getBoolean(name + ".bool", false));
        else if (backup.contains(name + ".int")) e.putInt(key, backup.getInt(name + ".int", 0));
        else if (backup.contains(name + ".long")) e.putLong(key, backup.getLong(name + ".long", 0));
        else if (backup.contains(name + ".float")) e.putFloat(key, backup.getFloat(name + ".float", 0));
    }

    private void launchScenario(Context target, Scenario s) throws Exception {
        Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Activity first = startActivitySync(main);
        if (first == null) throw new IllegalStateException("MainActivity não abriu");
        waitForIdleSync();
        Intent route = new Intent(main).putExtra("screen", s.screen).putExtra("sim", s.simCommands)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivitySync(route);
        waitForIdleSync();
        SystemClock.sleep(650L);
        if ("UI-06".equals(s.id)) clickVisible(first, "Viagem atual", null);
        if ("UI-05".equals(s.id) || "UI-12".equals(s.id) || "UI-17".equals(s.id)) clickVisible(first, "Histórico", null);
        if ("UI-13".equals(s.id)) clickVisible(first, "Conexões", null);
        if (s.auto) prepareAuto(first, s);
        waitForIdleSync();
        final int[] viewCount = {0};
        final boolean[] simBadge = {false};
        first.runOnUiThread(() -> {
            View root = first.getWindow().getDecorView();
            viewCount[0] = countViews(root);
            simBadge[0] = containsText(root, "simulado");
        });
        waitForIdleSync();
        if (viewCount[0] < 8) throw new IllegalStateException("tela não estabilizou; views=" + viewCount[0]);
        pass("MainActivity de produção renderizada; hierarquia com " + viewCount[0] + " views");
        if (!simBadge[0]) throw new IllegalStateException("selo SIMULADO não encontrado na tela");
        pass("selo SIMULADO visível");
    }

    private void prepareAuto(Activity activity, Scenario scenario) throws Exception {
        clickIfVisible(activity, "Desconectar");
        clickVisible(activity, "Simulado", null);
        clickVisible(activity, "Conectar", null);
        SystemClock.sleep(2400L);
        info("backend Auto SIMULADO conectado; não desenha a Surface/coluna AA, então UI-03/04/10/11/15 não são aprováveis");
    }

    private void clickVisible(Activity activity, String text, String requiredTag) throws Exception {
        final View[][] match = {new View[0]};
        runOnMainSync(() -> {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            collectTextViews(activity.getWindow().getDecorView(), text, requiredTag, found);
            if (!found.isEmpty()) match[0] = found.toArray(new View[0]);
        });
        if (match[0].length == 0) throw new IllegalStateException("ação visível ausente: " + text + (requiredTag == null ? "" : "/" + requiredTag));
        View target = match[0][match[0].length - 1];
        runOnMainSync(() -> target.performClick());
        waitForIdleSync();
    }

    private void clickIfVisible(Activity activity, String text) throws Exception {
        final View[][] match = {new View[0]};
        runOnMainSync(() -> {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            collectTextViews(activity.getWindow().getDecorView(), text, null, found);
            if (!found.isEmpty()) match[0] = found.toArray(new View[0]);
        });
        if (match[0].length > 0) {
            View target = match[0][match[0].length - 1];
            runOnMainSync(() -> target.performClick());
            waitForIdleSync();
        }
    }

    private static void collectTextViews(View view, String text, String requiredTag, java.util.List<View> found) {
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            Object tag = tv.getTag();
            if (tv.isShown() && text.contentEquals(tv.getText()) && (requiredTag == null || requiredTag.equals(tag))) found.add(view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectTextViews(group.getChildAt(i), text, requiredTag, found);
        }
    }

    private static boolean containsText(View view, String needle) {
        if (view.isShown() && view instanceof TextView && ((TextView) view).getText() != null
                && ((TextView) view).getText().toString().toLowerCase(java.util.Locale.ROOT).contains(needle)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (containsText(group.getChildAt(i), needle)) return true;
        }
        return false;
    }

    private static int countViews(View view) {
        int count = 1;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) count += countViews(group.getChildAt(i));
        }
        return count;
    }

    private void pass(String s) { out.append("PASS  ").append(s).append('\n'); }
    private void info(String s) { out.append("INFO  ").append(s).append('\n'); }

    private static final class Scenario {
        final String id, screen, limit;
        final boolean night;
        final float fontScale;
        final boolean auto, full, inverted, customTabs;
        final String simCommands;
        Scenario(String id, String screen, boolean night, float fontScale, String limit, boolean auto, boolean full, boolean inverted, boolean customTabs) {
            this.id = id; this.screen = screen; this.night = night; this.fontScale = fontScale; this.limit = limit;
            this.auto = auto; this.full = full; this.inverted = inverted; this.customTabs = customTabs;
            this.simCommands = id.equals("UI-16") ? "base,rev=1" : "base";
        }
        static Scenario find(String id) {
            if (id == null) return null;
            for (String candidate : CASES) if (candidate.equals(id)) {
                String screen;
                switch (id) {
                    case "UI-01": case "UI-02": case "UI-09": case "UI-16": case "UI-20": screen = "home"; break;
                    case "UI-03": case "UI-04": case "UI-10": case "UI-11": case "UI-15": screen = "auto"; break;
                    case "UI-05": case "UI-06": case "UI-12": case "UI-17": screen = "history"; break;
                    case "UI-18": case "UI-19": screen = "tripab"; break;
                    case "UI-13": case "UI-07": case "UI-08": screen = "settings"; break;
                    case "UI-14": screen = "eq"; break;
                    default: return null;
                }
                boolean night = "UI-02".equals(id) || "UI-04".equals(id) || "UI-09".equals(id) || "UI-10".equals(id)
                        || "UI-11".equals(id) || "UI-15".equals(id) || "UI-16".equals(id) || "UI-17".equals(id);
                float scale = "UI-06".equals(id) || "UI-09".equals(id) || "UI-10".equals(id) || "UI-11".equals(id)
                        || "UI-12".equals(id) || "UI-13".equals(id) || "UI-14".equals(id) || "UI-15".equals(id)
                        || "UI-19".equals(id) ? 1.2f : 1f;
                boolean auto = id.equals("UI-03") || id.equals("UI-04") || id.equals("UI-10") || id.equals("UI-11") || id.equals("UI-15");
                boolean full = id.equals("UI-15");
                boolean inverted = id.equals("UI-11");
                boolean customTabs = id.equals("UI-20");
                String limit = isDataFixture(id)
                        ? "não cria dados MyTrip, erro SQLite, Raise, chamada nem vídeo; a área Auto usa apenas o backend de conexão SIMULADO"
                        : "dados de veículo vêm do ManualSimSource, sempre SIMULADO; sem prova de hardware";
                return new Scenario(id, screen, night, scale, limit, auto, full, inverted, customTabs);
            }
            return null;
        }
        private static boolean isDataFixture(String id) {
            return id.equals("UI-01") || id.equals("UI-03") || id.equals("UI-04") || id.equals("UI-05") || id.equals("UI-06")
                    || id.equals("UI-09") || id.equals("UI-10") || id.equals("UI-11") || id.equals("UI-12") || id.equals("UI-15")
                    || id.equals("UI-16") || id.equals("UI-17") || id.equals("UI-18") || id.equals("UI-19") || id.equals("UI-20");
        }
    }
}
