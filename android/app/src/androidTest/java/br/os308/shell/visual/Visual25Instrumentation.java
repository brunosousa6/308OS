package br.os308.shell.visual;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;

import br.os308.shell.core.Prefs;
import br.os308.shell.core.Profiles;
import br.os308.shell.core.Shortcuts;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.ThemeStore;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.vehicle.CallState;

/**
 * Ensaio visual do pacote Eval. A captura usa a superfície composta pelo Android
 * enquanto as fixtures estão ativas. O launcher não contém este runner.
 *
 * Execução por caso: am instrument -w -e case UI-07 <test-package>/br.os308.shell.visual.Visual25Instrumentation
 * Encerramento/restauro: am instrument -w -e case cleanup <test-package>/br.os308.shell.visual.Visual25Instrumentation
 */
public final class Visual25Instrumentation extends Instrumentation {
    private static final String TARGET = "br.os308.shell.eval";
    private static final String BACKUP_PREFS = "v4_visual_theme_backup";
    private static final String[] CASES = {
            "UI-01", "UI-02", "UI-03", "UI-04", "UI-05", "UI-06", "UI-07", "UI-08", "UI-09", "UI-10",
            "UI-11", "UI-12", "UI-13", "UI-14", "UI-15", "UI-16", "UI-17", "UI-18", "UI-19", "UI-20"
    };
    private static final String[] SAVED = {
            "theme", "theme_global", "json", "json_global", "shortcuts", "drive_block",
            "projection", "aa_mode", "aa_inverted", "aa_view", "drive", "radio_favs", "radio_favs_scoped",
            "c30_tank", "c30_canbox", "c30_diary"
    };

    private StringBuilder out;
    private boolean failed;
    private int failCount;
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
                cleanup(target);
                pass("preferências de tema do .eval restauradas");
            } else if ("trip-selftest".equals(id)) {
                info(VisualTripFixture.verify(target));
                pass("autoteste das fixtures de viagem");
            } else if ("FE-ROUTES".equals(id)) {
                if (target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getBoolean("active", false)) {
                    throw new IllegalStateException("snapshot pendente; execute case=cleanup");
                }
                try {
                    Scenario s = Scenario.find("FE-HOME");
                    prepareTheme(target, s);
                    info(VisualTripFixture.prepare(target, "trip-empty"));
                    Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            .putExtra("screen", "home").putExtra("sim", "base");
                    Activity first = startActivitySync(main);
                    if (first == null) throw new IllegalStateException("MainActivity não abriu");
                    waitForIdleSync();
                    SystemClock.sleep(650L);
                    RouteWalk walk = new RouteWalk(this, out);
                    walk.run((br.os308.shell.MainActivity) first);
                    failCount = walk.fails(); if (failCount > 0) failed = true;
                } finally {
                    cleanup(target);
                    pass("fixtures removidas e preferências restauradas");
                }
            } else if (id != null && NAV_CASES.containsKey(id)) {
                if (target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getBoolean("active", false)) {
                    throw new IllegalStateException("snapshot pendente; execute case=cleanup");
                }
                String shot = arguments.getString("shot");
                if (shot == null || !shot.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("shot inválido");
                try {
                    Scenario s = new Scenario(id, "home", true, 1f, false, false, false, false);
                    s.v2 = true;   // Home Cockpit V3
                    prepareTheme(target, s);
                    info(VisualTripFixture.prepare(target, "trip-empty"));
                    runNav(target, id, shot);
                } finally {
                    cleanup(target);
                    pass("fixtures removidas e preferências restauradas");
                }
            } else if (R2Case.find(id) != null) {
                R2Case c = R2Case.find(id);
                String shot = arguments.getString("shot");
                if (shot == null || !shot.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("shot inválido");
                if (target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getBoolean("active", false)) {
                    throw new IllegalStateException("snapshot pendente; execute case=cleanup");
                }
                try {
                    Scenario s = new Scenario(id, c.screen, c.night, 1f, false, false, false, false);
                    s.v2 = c.v2;
                    prepareTheme(target, s);
                    info(VisualTripFixture.prepare(target, c.trip));
                    runR2(target, c, shot);
                } finally {
                    cleanup(target);
                    pass("fixtures removidas e preferências restauradas");
                }
            } else if (C30Case.find(id) != null) {
                C30Case c = C30Case.find(id);
                String shot = arguments.getString("shot");
                if (shot == null || !shot.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("shot inválido");
                if (target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getBoolean("active", false)) {
                    throw new IllegalStateException("snapshot pendente; execute case=cleanup");
                }
                try {
                    Scenario s = new Scenario(id, c.screen, c.night, 1f, false, false, false, false);
                    s.v2 = c.v2;   // Cockpit V2 salvo = Home V3 (mesmo padrão dos casos R2)
                    prepareTheme(target, s);
                    info(VisualTripFixture.prepare(target, c.trip));
                    runC30(target, c, shot);
                } finally {
                    cleanup(target);
                    pass("fixtures removidas e preferências restauradas");
                }
            } else {
                Scenario s = Scenario.find(id);
                if (s == null) throw new IllegalArgumentException("case ausente/desconhecido; use UI-01..UI-20, R2-* ou cleanup");
                String shot = arguments.getString("shot");
                if (shot == null || !shot.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("shot inválido");
                if (target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getBoolean("active", false)) {
                    throw new IllegalStateException("snapshot pendente; execute case=cleanup");
                }
                try {
                    prepareTheme(target, s);
                    String trip = VisualTripFixture.prepare(target, id);
                    info(trip == null ? VisualTripFixture.prepare(target, "trip-empty") : trip);
                    launchScenario(target, s, shot);
                } finally {
                    cleanup(target);
                    pass("fixtures removidas e preferências restauradas");
                }
            }
        } catch (Throwable t) {
            failed = true;
            out.append("FAIL  ").append(android.util.Log.getStackTraceString(t)).append('\n');
        }
        Bundle result = new Bundle();
        result.putString(Instrumentation.REPORT_KEY_STREAMRESULT, "V4VISUAL fails=" + (failCount > 0 ? failCount : (failed ? 1 : 0)) + "\n" + out);
        finish(failed ? 1 : 0, result);
    }

    /** Casos da seta de navegação (vc48): id do caso -> cenário SIMULADO do DemoScenarios. */
    private static final java.util.Map<String, String> NAV_CASES = new java.util.HashMap<>();
    static {
        NAV_CASES.put("NAV-LEFT", br.os308.shell.core.DemoScenarios.NAV_LEFT);
        NAV_CASES.put("NAV-ROUNDABOUT", br.os308.shell.core.DemoScenarios.NAV_ROUNDABOUT);
        NAV_CASES.put("NAV-LONGROAD", br.os308.shell.core.DemoScenarios.NAV_LONGROAD);
        NAV_CASES.put("NAV-UNKNOWN", br.os308.shell.core.DemoScenarios.NAV_UNKNOWN);
    }

    private static br.os308.shell.widget.CockpitVehicleStage findStage(View v) {
        if (v instanceof br.os308.shell.widget.CockpitVehicleStage) return (br.os308.shell.widget.CockpitVehicleStage) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                br.os308.shell.widget.CockpitVehicleStage r = findStage(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void collectText(View v, java.util.List<TextView> out) {
        if (v instanceof TextView) out.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectText(g.getChildAt(i), out);
        }
    }

    private static int[] rect(View v) {
        int[] l = new int[2];
        v.getLocationOnScreen(l);
        return new int[] {l[0], l[1], l[0] + v.getWidth(), l[1] + v.getHeight()};
    }

    /**
     * Home V3 com orientação SIMULADA: mede (1) geometria do carro idêntica com e sem seta, (2) faixa dentro do palco, abaixo do cumprimento
     * e acima do painel de aberturas, (3) faixa acima do topo da imagem do carro (conta com a foto real do BrandPack), (4) textos sem corte
     * (rua longa DEVE terminar em reticências numa linha), (5) chip SIMULADO. Falha = exceção (vira FAIL no relatório).
     */
    private void runNav(Context target, String id, String shot) throws Exception {
        Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("screen", "home").putExtra("sim", "base");
        Activity first = startActivitySync(main);
        if (first == null) throw new IllegalStateException("MainActivity não abriu");
        waitForIdleSync();
        SystemClock.sleep(650L);
        waitBootOverlayGone(first);
        SystemClock.sleep(1500L);
        final br.os308.shell.widget.CockpitVehicleStage[] st = {null};
        final int[][] heroBefore = {null};
        runOnMainSync(() -> {
            st[0] = findStage(first.getWindow().getDecorView());
            if (st[0] != null) heroBefore[0] = rect(st[0].hero());
        });
        if (st[0] == null) throw new IllegalStateException("palco do carro (Home V3) não encontrado");
        try {
            final String scenario = NAV_CASES.get(id);
            checkedOnMain(() -> br.os308.shell.core.DemoScenarios.applyMemory(
                    br.os308.shell.core.DemoScenarios.plan(scenario, null, System.currentTimeMillis())));
            SystemClock.sleep(1200L);   // a Home reavalia pelo ouvinte do DemoState; transição de 280 ms termina
            waitForIdleSync();
            final int[][] r = new int[5][];
            final java.util.List<TextView> texts = new java.util.ArrayList<>();
            final boolean[] shownNav = {false};
            final float[] density = {1f};
            runOnMainSync(() -> {
                br.os308.shell.widget.CockpitVehicleStage s = st[0];
                density[0] = first.getResources().getDisplayMetrics().density;
                shownNav[0] = s.navView().getVisibility() == View.VISIBLE && s.navView().isShown();
                r[0] = rect(s.navView());
                r[1] = rect(s.statusView());
                r[2] = rect(s.greet);
                r[3] = rect(s.hero());
                r[4] = rect(s);
                collectText(s.navView(), texts);
            });
            if (!shownNav[0]) throw new IllegalStateException("faixa de orientação não está visível");
            if (!java.util.Arrays.equals(heroBefore[0], r[3])) {
                throw new IllegalStateException("geometria do carro mudou com a seta: " + java.util.Arrays.toString(heroBefore[0]) + " -> " + java.util.Arrays.toString(r[3]));
            }
            int[] nav = r[0];
            if (nav[1] < r[2][3]) throw new IllegalStateException("faixa cobre o cumprimento: topo=" + nav[1] + " cumprimento.fim=" + r[2][3]);
            if (nav[3] > r[1][1]) throw new IllegalStateException("faixa cobre o painel de aberturas: fim=" + nav[3] + " painel.topo=" + r[1][1]);
            if (nav[0] < r[4][0] || nav[2] > r[4][2]) throw new IllegalStateException("faixa vaza do palco horizontalmente");
            if (Math.abs((nav[3] - nav[1]) - Math.round(64 * density[0])) > 2) throw new IllegalStateException("faixa não tem ~64 dp: " + (nav[3] - nav[1]) + " px");
            // topo da imagem do carro: a mesma conta do PhotoCarView/Photo (fator 1,0 = pior caso, carro o mais alto possível)
            android.graphics.Bitmap bm = br.os308.shell.core.BrandPack.get().threeQuarter();
            if (bm == null) bm = br.os308.shell.core.BrandPack.get().home();
            if (bm != null) {
                float reserve = br.os308.shell.widget.CockpitVehicleStage.HERO_RESERVE_DP * density[0];
                float w = r[3][2] - r[3][0], h = r[3][3] - r[3][1] - reserve;
                float k = Math.min(w / bm.getWidth(), h / bm.getHeight());
                float top = r[3][1] + reserve + (h - bm.getHeight() * k) / 2f;
                if (nav[3] > top + 1f) throw new IllegalStateException("faixa cobre o carro: faixa.fim=" + nav[3] + " carro.topo>=" + top);
                info("carro.topo>=" + Math.round(top) + " px, faixa.fim=" + nav[3] + " px (folga " + Math.round(top - nav[3]) + ")");
            } else info("sem foto do carro no BrandPack: topo do carro não medido");
            int truncated = 0;
            for (TextView t : texts) {
                if (t.getVisibility() != View.VISIBLE || t.getText().length() == 0 || t.getLayout() == null) continue;
                int last = t.getLayout().getLineCount() - 1;
                boolean cut = t.getLayout().getEllipsisCount(last) > 0;
                if (t.getLineCount() > 1) throw new IllegalStateException("texto em mais de uma linha: " + t.getText());
                if (cut) truncated++;
                boolean road = "NAV-LONGROAD".equals(id) && t.getText().toString().startsWith("Avenida");
                if (cut && !road) throw new IllegalStateException("texto cortado: '" + t.getText() + "'");
                if (road && !cut) throw new IllegalStateException("rua longa não terminou em reticências: '" + t.getText() + "'");
            }
            info("textos da faixa: " + texts.size() + ", com reticências: " + truncated);
            boolean chip = false;
            for (TextView t : texts) if ("SIMULADO".contentEquals(t.getText()) && t.getVisibility() == View.VISIBLE) chip = true;
            if (!chip) throw new IllegalStateException("chip SIMULADO ausente");
            capture(target, shot);
            pass("captura nav 1024x600, SIMULADO, caso=" + id + ", faixa=" + (nav[2] - nav[0]) + "x" + (nav[3] - nav[1]) + " px");
        } finally {
            checkedOnMain(() -> br.os308.shell.core.DemoScenarios.applyMemory(
                    br.os308.shell.core.DemoScenarios.plan(br.os308.shell.core.DemoScenarios.CLEAR, null, System.currentTimeMillis())));
        }
    }

    private void prepareTheme(Context target, Scenario s) throws Exception {
        SharedPreferences backup = target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE);
        if (backup.getBoolean("active", false)) throw new IllegalStateException("snapshot de tema pendente; execute case=cleanup antes de novo caso");
        Prefs prefs = new Prefs(target);
        SharedPreferences raw = target.getSharedPreferences("os308", Context.MODE_PRIVATE);
        String profile = prefs.profiles().active().id;
        String scopedTheme = Profiles.scoped("theme", profile);
        String scopedJson = Profiles.scoped("theme_json", profile);
        SharedPreferences.Editor e = backup.edit().clear().putBoolean("active", true);
        saveValue(e, "theme", raw, scopedTheme);
        saveValue(e, "theme_global", raw, "theme");
        saveValue(e, "json", raw, scopedJson);
        saveValue(e, "json_global", raw, "theme_json");
        saveValue(e, "shortcuts", raw, Profiles.scoped(Shortcuts.KEY, profile));
        saveValue(e, "projection", raw, "projection_backend");
        saveValue(e, "aa_mode", raw, "aa_mode");
        saveValue(e, "aa_inverted", raw, "aa_split_inv");
        saveValue(e, "aa_view", raw, Prefs.KEY_AA_TC_VIEW);
        saveValue(e, "drive", raw, br.os308.shell.core.DriveMode.KEY_MODE);
        saveValue(e, "drive_block", raw, br.os308.shell.core.DriveMode.KEY_BLOCK_CONFIG);
        saveValue(e, "radio_favs", raw, "radio_favs");
        saveValue(e, "radio_favs_scoped", raw, Profiles.scoped("radio_favs", profile));
        // C30: chaves desligadas de fábrica (contrato 1.1.0 REV02). O caso liga a que precisa; o cleanup devolve o valor anterior.
        saveValue(e, "c30_tank", raw, Profiles.scoped(Prefs.KEY_TANK_ENABLED, profile));
        saveValue(e, "c30_canbox", raw, Profiles.scoped(Prefs.KEY_CANBOX_ENABLED, profile));
        saveValue(e, "c30_diary", raw, Profiles.scoped(Prefs.KEY_DIARY_HOME_ENABLED, profile));
        if (!e.commit()) throw new IllegalStateException("não salvou snapshot das preferências");

        prefs.setTheme(s.night ? Prefs.THEME_NIGHT : Prefs.THEME_DAY);
        prefs.setDriveMode(br.os308.shell.core.DriveMode.OFF);
        ThemeSpec spec = s.v2 ? ThemeSpec.cockpitV2() : s.customTabs ? ThemeSpec.preset("Âmbar") : ThemeSpec.defaults();
        spec.fontScale = s.fontScale;
        if (s.customTabs) {
            spec.tabs.clear();
            spec.tabs.add("home"); spec.tabs.add("trip"); spec.tabs.add("history"); spec.tabs.add("nav"); spec.tabs.add("music");
            prefs.setShortcuts(java.util.Arrays.asList("s:radio", "s:charts", "s:maint", "s:profiles"));
        }
        ThemeStore.save(prefs, spec);
        if ("UI-09".equals(s.id) || "UI-16".equals(s.id)) prefs.setAaMode("minimized");
        if ("FE-RADIO-EDIT".equals(s.id)) prefs.putString("radio_favs", "9810|;9990|;10170|");   // fixture só no Eval: 3 favoritas de laboratório (não são emissoras reais); restauradas no cleanup
        if ("UI-13".equals(s.id)) prefs.putBool(br.os308.shell.core.DriveMode.KEY_BLOCK_CONFIG, true);
        if (s.auto) {
            prefs.setAaMode(s.full ? "full" : "split");
            prefs.setAaSplitInverted(s.inverted);
            prefs.setAaTcView("UI-21".equals(s.id) ? "bordo" : "viagem");
        }
    }

    private void cleanup(Context target) throws Exception {
        try {
            checkedOnMain(AaRaiseVisualFixture::cleanup);
        } finally {
            try {
                VisualTripFixture.cleanup(target);
            } finally {
                restoreTheme(target);
            }
        }
    }

    private void checkedOnMain(MainAction action) throws Exception {
        java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<>(() -> {
            action.run();
            return null;
        });
        runOnMainSync(task);
        task.get();
    }

    private interface MainAction {
        void run() throws Exception;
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
        SharedPreferences backup = target.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE);
        if (!backup.getBoolean("active", false)) return;
        SharedPreferences raw = target.getSharedPreferences("os308", Context.MODE_PRIVATE);
        SharedPreferences.Editor e = raw.edit();
        for (String key : SAVED) restoreValue(e, backup, key);
        if (!e.commit()) throw new IllegalStateException("falha ao restaurar preferências de tema");
        if (!backup.edit().clear().commit()) throw new IllegalStateException("falha ao encerrar snapshot de tema");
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

    // ------------------------------------------------------------------ C30: livro de telas da 1.1.0 (captura no AVD, tudo SIMULADO)

    /**
     * Caso C30: abre a tela do caso no emulador, aplica só as fontes SIMULADAS que já existem no harness (fixture de
     * viagem, projeção AA em processo, replay da observação Raise, camada de demonstração) e confere os textos que a
     * tela promete ANTES da captura (gate funcional, como o expectEco do R2). Chaves desligadas de fábrica (tanque,
     * caixa CAN) são ligadas apenas dentro do caso; o cleanup devolve os valores anteriores.
     */
    private void runC30(Context target, C30Case c, String shot) throws Exception {
        Prefs prefs = new Prefs(target);
        if (c.tank != null) prefs.setTankEnabled(c.tank.booleanValue());
        if (c.canBox != null) prefs.setCanBoxEnabled(c.canBox.booleanValue());
        final SimProjection[] sim = {null};
        if (c.call != 0 || c.lanes) checkedOnMain(() -> sim[0] = installSimProjection());
        View badge = null;
        try {
            String art = c.demo != null ? demoArt(target) : null;   // capa de fixture: bitmap desenhado em código
            Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("screen", c.screen).putExtra("sim", c.sim);
            Activity first = startActivitySync(main);
            if (first == null) throw new IllegalStateException("MainActivity não abriu");
            waitForIdleSync();
            SystemClock.sleep(650L);
            waitBootOverlayGone(first);
            if (c.replay != null) {   // quadros FD SIMULADOS no livro da caixa CAN (a chave ligou só neste caso)
                final String fixture = c.replay;
                checkedOnMain(() -> {
                    br.os308.shell.vehicle.RaiseObservation.get().setBookEnabled(true);
                    br.os308.shell.vehicle.RaiseObservation.ReplayResult r =
                            br.os308.shell.vehicle.RaiseObservation.get().replay(fixture);
                    info(r.text);
                });
            }
            if (c.demo != null) {   // camada de mídia da demonstração (mesma fonte do Painel de simulação)
                final String demo = c.demo, artPath = art;
                checkedOnMain(() -> br.os308.shell.core.DemoScenarios.applyMemory(
                        br.os308.shell.core.DemoScenarios.plan(demo, artPath, System.currentTimeMillis())));
            }
            if (sim[0] != null) {   // eventos pela costura Binder real (EmbeddedAaProjection), motor em processo
                final EmbeddedAaProjection p = sim[0].projection;
                checkedOnMain(() -> p.onEngineMedia(br.os308.shell.core.DemoScenarios.TITLE,
                        br.os308.shell.core.DemoScenarios.ARTIST, br.os308.shell.core.DemoScenarios.DURATION_SEC, 83, 1));
                if (c.lanes) {   // manobra a 320 m (< 1 km: as faixas aparecem) + chegada/distância total do C20
                    checkedOnMain(() -> p.onEngineNavigationRich("Vire à esquerda", 320, "Av. República", 2, 2, 0));
                    checkedOnMain(() -> p.onEngineNavigationTrip("14:32", 128000, new int[] {1, 0x14, 5}));
                }
                if (c.call == 1) checkedOnMain(() -> sim[0].calls.update(CallState.RINGING, SystemClock.elapsedRealtime()));
                if (c.call == 2) checkedOnMain(() -> sim[0].calls.update(CallState.ACTIVE, SystemClock.elapsedRealtime()));
            }
            if ("notif".equals(c.panel)) clickBell(first);
            SystemClock.sleep(c.settle);
            waitForIdleSync();
            for (String t : c.need) needTextPartial(first, t);
            if (c.needAny != null) {
                boolean any = false;
                for (String t : c.needAny) if (findTextPartialMain(first, t) != null) { any = true; break; }
                if (!any) throw new IllegalStateException("nenhum texto esperado visível: " + java.util.Arrays.toString(c.needAny));
            }
            if (c.lanes) needLaneStrip(first);
            final int[] views = {0};
            final boolean[] simBadge = {false};
            runOnMainSync(() -> {
                views[0] = countViews(first.getWindow().getDecorView());
                simBadge[0] = containsText(first.getWindow().getDecorView(), "simulado")
                        || containsText(first.getWindow().getDecorView(), "simulação");
            });
            if (views[0] < 8) throw new IllegalStateException("tela não estabilizou; views=" + views[0]);
            if (!simBadge[0]) throw new IllegalStateException("selo de simulação não encontrado na tela");
            if (sim[0] != null) {   // faixa roxa por cima da captura, como o fixture AA/Raise
                badge = attachBadge(first, c.lanes ? "SIMULAÇÃO AVD · AA sintético (mídia, manobra, chegada e faixas)"
                        : "SIMULAÇÃO AVD · chamada Bluetooth sintética");
                SystemClock.sleep(350L);
                waitForIdleSync();
            }
            capture(target, shot);
            if ("1".equals(arguments.getString("probe"))) writeProbe(target, first, c.id, shot);
            pass("captura Android 1024x600, SIMULADO, caso=" + c.id + ", views=" + views[0]);
        } finally {
            if (badge != null) {
                final View b = badge;
                runOnMainSync(() -> { if (b.getParent() instanceof ViewGroup) ((ViewGroup) b.getParent()).removeView(b); });
            }
            if (c.demo != null) checkedOnMain(() -> br.os308.shell.core.DemoScenarios.applyMemory(
                    br.os308.shell.core.DemoScenarios.plan(br.os308.shell.core.DemoScenarios.CLEAR, null, System.currentTimeMillis())));
            if (sim[0] != null) {
                final SimProjection sp = sim[0];
                checkedOnMain(sp::undo);
            }
        }
    }

    /**
     * Motor Android Auto SIMULADO em processo (montagem idêntica à do AaRaiseVisualFixture): hub próprio por reflexão,
     * CallStateHub novo e costura Binder real. Só existe durante o caso; o undo devolve hub e roteador de mídia.
     * Exige a thread principal (mesma regra do fixture).
     */
    private SimProjection installSimProjection() throws Exception {
        ProjectionHub previousHub = ProjectionHub.peek();
        MediaCommandRouter router = MediaCommandRouter.shared();
        java.util.Map<?, ?> sinks = (java.util.Map<?, ?>) fieldRead(MediaCommandRouter.class, router, "sinks");
        MediaCommandRouter.Sink previousSink = (MediaCommandRouter.Sink) sinks.get(MediaCommand.Target.AA);
        Object previousProbe = fieldRead(MediaCommandRouter.class, router, "aaPlaying");
        CallStateHub calls = new CallStateHub(SystemClock::elapsedRealtime);
        VisualAaEngine engine = new VisualAaEngine(calls);
        EmbeddedAaProjection projection = new EmbeddedAaProjection(engine);
        fieldWrite(ProjectionHub.class, null, "instance", new ProjectionHub(SystemClock::elapsedRealtime, projection));
        engine.bind(projection);
        projection.onBound();
        engine.reportRunning(projection);
        info("projeção AA simulada em processo (captura de laboratório; nada sai do emulador)");
        return new SimProjection(calls, engine, projection, previousHub, router, previousSink, previousProbe);
    }

    /** Estado da projeção simulada para devolver no fim do caso (hub, roteador de mídia e motor). */
    private static final class SimProjection {
        final CallStateHub calls;
        final VisualAaEngine engine;
        final EmbeddedAaProjection projection;
        private final ProjectionHub previousHub;
        private final MediaCommandRouter router;
        private final MediaCommandRouter.Sink previousSink;
        private final Object previousProbe;

        SimProjection(CallStateHub calls, VisualAaEngine engine, EmbeddedAaProjection projection,
                      ProjectionHub previousHub, MediaCommandRouter router,
                      MediaCommandRouter.Sink previousSink, Object previousProbe) {
            this.calls = calls; this.engine = engine; this.projection = projection;
            this.previousHub = previousHub; this.router = router;
            this.previousSink = previousSink; this.previousProbe = previousProbe;
        }

        /** Desliga o motor simulado e devolve hub/roteador ao estado anterior (thread principal). */
        void undo() throws Exception {
            projection.disconnect();
            projection.onDeselected();
            fieldWrite(ProjectionHub.class, null, "instance", previousHub);
            router.setSink(MediaCommand.Target.AA, previousSink);
            fieldWrite(MediaCommandRouter.class, router, "aaPlaying", previousProbe);
            if (engine.bound()) throw new IllegalStateException("motor AA simulado não desligou");
        }
    }

    /**
     * Capa de FIXTURE da demonstração (mesma do Painel de simulação): bitmap 256x256 desenhado em código, gravado como
     * o :aa grava (cacheDir/aa_art/demo-&lt;chave&gt;.png). Falta de arquivo/caminho devolve null: o cenário segue
     * honesto, sem capa.
     */
    private static String demoArt(Context c) throws Exception {
        File dir = new File(c.getCacheDir(), "aa_art");
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) return null;
        String key = br.os308.shell.widget.AaMediaUi.trackKey(br.os308.shell.core.DemoScenarios.TITLE,
                br.os308.shell.core.DemoScenarios.ARTIST, br.os308.shell.core.DemoScenarios.DURATION_SEC);
        File f = new File(dir, "demo-" + key + ".png");
        if (!f.isFile() || f.length() == 0) {
            Bitmap bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
            pt.setShader(new android.graphics.LinearGradient(0, 0, 256, 256, 0xFF1F6FEB, 0xFF8E2DA8, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, 256, 256, pt);
            pt.setShader(null);
            pt.setColor(0x55FFFFFF);
            cv.drawCircle(128, 128, 84, pt);
            pt.setColor(0x88000000);
            cv.drawCircle(128, 128, 36, pt);
            pt.setColor(0xFFFFFFFF);
            cv.drawCircle(128, 128, 8, pt);
            File tmp = new File(dir, f.getName() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
            } finally {
                bmp.recycle();
            }
            if (!tmp.renameTo(f)) return null;
        }
        return f.getCanonicalPath();
    }

    /** Sino da barra superior: o ícone clicável de 58-68 dp mais à ESQUERDA no topo (V2 usa 60 dp; o clássico, 64). */
    private void clickBell(Activity a) throws Exception {
        final View[] bell = {null};
        runOnMainSync(() -> {
            java.util.ArrayList<View> icons = new java.util.ArrayList<>();
            collectTopIconsAny(a.getWindow().getDecorView(), icons);
            java.util.Collections.sort(icons, (x, y) -> {
                int[] la = new int[2], lb = new int[2];
                x.getLocationOnScreen(la);
                y.getLocationOnScreen(lb);
                return la[0] - lb[0];
            });
            if (!icons.isEmpty()) bell[0] = icons.get(0);
        });
        if (bell[0] == null) throw new IllegalStateException("sino não encontrado na barra superior");
        runOnMainSync(() -> bell[0].performClick());
        waitForIdleSync();
        SystemClock.sleep(500L);
    }

    /** Ícones clicáveis da barra superior (o guard do runner fixa 1024x600@160: 1 dp = 1 px). */
    private static void collectTopIconsAny(View v, java.util.List<View> out) {
        if (v instanceof ImageView && v.isShown() && v.isClickable() && v.getWidth() >= 58 && v.getWidth() <= 68) {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            if (loc[1] < 90) out.add(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTopIconsAny(g.getChildAt(i), out);
        }
    }

    /** Texto visível que CONTÉM o trecho (o gate do C30 trabalha com partes de frases, não strings inteiras). */
    private static TextView findTextPartial(View v, String needle) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (v.isShown() && t != null && t.toString().contains(needle)) return (TextView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView found = findTextPartial(g.getChildAt(i), needle);
                if (found != null) return found;
            }
        }
        return null;
    }

    private TextView findTextPartialMain(Activity a, String needle) {
        final TextView[] found = {null};
        runOnMainSync(() -> found[0] = findTextPartial(a.getWindow().getDecorView(), needle));
        return found[0];
    }

    private void needTextPartial(Activity a, String needle) throws Exception {
        if (findTextPartialMain(a, needle) == null) throw new IllegalStateException("texto visível ausente: " + needle);
    }

    /** C20: a faixa de orientação de via (LaneStripView) tem de estar visível na hierarquia. */
    private void needLaneStrip(Activity a) throws Exception {
        final boolean[] ok = {false};
        runOnMainSync(() -> ok[0] = findLaneStrip(a.getWindow().getDecorView()) != null);
        if (!ok[0]) throw new IllegalStateException("faixa de via (LaneStripView) não está visível");
    }

    private static br.os308.shell.widget.LaneStripView findLaneStrip(View v) {
        if (v instanceof br.os308.shell.widget.LaneStripView) {
            return v.isShown() && v.getVisibility() == View.VISIBLE ? (br.os308.shell.widget.LaneStripView) v : null;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                br.os308.shell.widget.LaneStripView found = findLaneStrip(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Selo por cima da captura (mesmo visual do fixture AA/Raise): faixa roxa no topo da janela. */
    private View attachBadge(Activity a, String label) {
        final View[] out = {null};
        runOnMainSync(() -> {
            TextView b = new TextView(a);
            b.setText(label);
            b.setTextSize(16);
            b.setTextColor(android.graphics.Color.WHITE);
            b.setBackgroundColor(0xFF70238A);
            b.setPadding(12, 5, 12, 5);
            b.setElevation(8f);
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.setMargins(8, 8, 8, 8);
            ((ViewGroup) a.getWindow().getDecorView()).addView(b, lp);
            out[0] = b;
        });
        return out[0];
    }

    private static Object fieldRead(Class<?> type, Object owner, String name) throws Exception {
        java.lang.reflect.Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static void fieldWrite(Class<?> type, Object owner, String name, Object value) throws Exception {
        java.lang.reflect.Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }

    /**
     * Quadros FD de laboratório para o livro da caixa CAN: os mesmos hex sintéticos do fixture AA/Raise; o último tem a
     * soma ERRADA de propósito (contada por tipo, nunca exibida como valor — aceite do C39).
     */
    private static final String CANBOX_REPLAY =
            "FD0E33FFFF008C199900000000007D\nFD093400610032003D0D\nFD093500A1001505F1EA\nFD093400610032003D0E";

    /**
     * Caso C30 (livro de telas da 1.1.0). Telas/abas de {@code MainActivity} sem caso nenhum, painel do sino, estados
     * novos da Home V3 (cartão de chamada, faixas/chegada, mídia de demonstração, abertura) e chaves desligadas de
     * fábrica (tanque, caixa CAN) — ligadas SÓ dentro do caso e devolvidas pelo cleanup. Só fontes que já existem.
     */
    private static final class C30Case {
        final String id, screen;
        String trip, sim;   // padrão no construtor; alguns casos trocam a fixture/simulação
        final boolean night, v2;
        Boolean tank;       // C36 (desligada de fábrica): TRUE/FALSE força o estado só no caso; null = não mexe
        Boolean canBox;     // C39/C40/C42 (desligada de fábrica): idem
        String replay;      // quadros FD SIMULADOS (RaiseObservation.replay) para a tela da caixa CAN; null = nenhum
        int call;           // 0 = sem chamada; 1 = RINGING (entrando); 2 = ACTIVE (em chamada), pela projeção simulada
        boolean lanes;      // C20: mídia + manobra + chegada/distância total + faixas, pela projeção simulada
        String demo;        // camada de mídia da demonstração (DemoScenarios), para a Home V3; null = nenhuma
        String panel;       // "notif" = abre o painel lateral do sino
        String[] need;      // textos que a tela DEVE mostrar (gate funcional; correspondência parcial)
        String[] needAny;    // idem, com "ao menos um deles"
        long settle = 900L; // espera extra após as ações, para animações e o tique de ~1 Hz das telas

        private C30Case(String id, String screen, boolean night) {
            this.id = id; this.screen = screen; this.night = night; this.v2 = true;   // Cockpit V2 salvo = Home V3
            this.trip = "trip-empty"; this.sim = "base";
        }

        private static C30Case plain(String id, String screen, boolean night, String... need) {
            C30Case c = new C30Case(id, screen, night);
            c.need = need;
            return c;
        }

        static C30Case find(String id) {
            if (id == null || !id.startsWith("C30-")) return null;
            switch (id) {
                // telas/abas sem caso nenhum (noite e dia, como pede o card C30)
                case "C30-NAVEGAR": return plain(id, "navapps", true, "Navegação");
                case "C30-NAVEGAR-DIA": return plain(id, "navapps", false, "Navegação");
                case "C30-APARENCIA": return plain(id, "theme", true, "Clássico:");
                case "C30-APARENCIA-DIA": return plain(id, "theme", false, "Clássico:");
                case "C30-ARQUIVOS": return plain(id, "player", true, "Atualizar");
                case "C30-ARQUIVOS-DIA": return plain(id, "player", false, "Atualizar");
                case "C30-PERFIS": return plain(id, "profiles", true, "Perfil ativo");
                case "C30-PERFIS-DIA": return plain(id, "profiles", false, "Perfil ativo");
                case "C30-VOLANTE": return volante(id, true);
                case "C30-VOLANTE-DIA": return volante(id, false);
                case "C30-CAIXAPRETA": return plain(id, "blackbox", true, "Incidentes");
                case "C30-CAIXAPRETA-DIA": return plain(id, "blackbox", false, "Incidentes");
                case "C30-RAIOX": return raiox(id, true);
                case "C30-RAIOX-DIA": return raiox(id, false);
                case "C30-ELETRICA": return plain(id, "elechealth", true, "Ciclo atual");
                case "C30-ELETRICA-DIA": return plain(id, "elechealth", false, "Ciclo atual");
                case "C30-DADOSBRUTOS": return plain(id, "bordoraw", true, "Carroceria (CAN da NWD)");
                case "C30-DADOSBRUTOS-DIA": return plain(id, "bordoraw", false, "Carroceria (CAN da NWD)");
                case "C30-ROM": return plain(id, "rom", true, "OBD-II por camadas");
                case "C30-ROM-DIA": return plain(id, "rom", false, "OBD-II por camadas");
                case "C30-SIMPAINEL": return plain(id, "simpanel", true, "Painel de simulação");
                case "C30-SIMPAINEL-DIA": return plain(id, "simpanel", false, "Painel de simulação");
                case "C30-CALIB": return plain(id, "calib", true, "Aplicar o fator");
                case "C30-CALIB-DIA": return plain(id, "calib", false, "Aplicar o fator");
                // caixa CAN (C39/C40/C42): chave desligada de fábrica; o caso decide o estado
                case "C30-CANBOX-OFF": {   // padrão de fábrica: a tela só avisa que está desligada
                    C30Case c = plain(id, "canbox", true, "Ligue em Ajustes");
                    c.canBox = Boolean.FALSE;
                    return c;
                }
                case "C30-CANBOX": {   // chave ligada, sem fonte de log: catálogo inteiro em "—", como o aceite do C39
                    C30Case c = plain(id, "canbox", true, "SEM FONTE AO VIVO");
                    c.canBox = Boolean.TRUE;
                    return c;
                }
                case "C30-CANBOX-DADOS": return canboxDados(id, true);
                case "C30-CANBOX-DADOS-DIA": return canboxDados(id, false);
                // painel com o tanque calculado (C36; desligado de fábrica): sem tanque cheio o cartão DIZ isso
                case "C30-TANQUE": return tanque(id, true);
                case "C30-TANQUE-DIA": return tanque(id, false);
                // painel lateral do sino (FE-QS cobre o de controles rápidos)
                case "C30-NOTIFICACOES": {
                    C30Case c = plain(id, "home", true, "Notificações", "Nenhum alerta de abertura nesta sessão");
                    c.panel = "notif";
                    return c;
                }
                // estados novos da Home V3 (Cockpit V3)
                case "C30-CALLCARD": {   // C19: chamada entrando, confirmada pelo Bluetooth simulado
                    C30Case c = plain(id, "home", true, "Chamada entrando", "Atender", "Recusar");
                    c.call = 1;
                    c.settle = 1600L;
                    return c;
                }
                case "C30-CALLCARD-ATIVA": {   // C19: chamada ativa (encerrar)
                    C30Case c = plain(id, "home", true, "Em chamada", "Encerrar");
                    c.call = 2;
                    c.settle = 1600L;
                    return c;
                }
                case "C30-LANES": {   // C20: chegada, distância total e faixas da manobra
                    C30Case c = plain(id, "home", true, "Chegada 14:32");
                    c.lanes = true;
                    c.settle = 1600L;
                    return c;
                }
                case "C30-COCKPITV3": {   // Home V3 com mídia de demonstração (capa de fixture)
                    C30Case c = plain(id, "home", true, "demonstração");
                    c.demo = br.os308.shell.core.DemoScenarios.AA_ART;
                    c.settle = 1600L;
                    return c;
                }
                case "C30-ABERTURA": {   // porta do motorista aberta, parado: popup de aberturas
                    C30Case c = plain(id, "home", true, "Porta do motorista");
                    c.sim = "base,fl=1";
                    c.settle = 1800L;
                    return c;
                }
                default: return null;
            }
        }

        private static C30Case volante(String id, boolean night) {
            C30Case c = plain(id, "wheelctl", night);
            c.needAny = new String[] {"Nenhuma decisão de volante ainda.", "Fonte:"};
            return c;
        }

        private static C30Case raiox(String id, boolean night) {   // com dado: viagem ABERTA da fixture R2
            C30Case c = plain(id, "tripxray", night, "Histórico de calibração");
            c.trip = "r2-full";
            return c;
        }

        private static C30Case canboxDados(String id, boolean night) {   // quadros sintéticos + um recusado (soma)
            C30Case c = plain(id, "canbox", night, "com quadro íntegro: 3", "soma errada (contada, nunca exibida): 1");
            c.canBox = Boolean.TRUE;
            c.replay = CANBOX_REPLAY;
            c.settle = 1600L;
            return c;
        }

        private static C30Case tanque(String id, boolean night) {   // chave C36 ligada só no caso
            C30Case c = plain(id, "bordo", night, "sem tanque cheio conhecido");
            c.tank = Boolean.TRUE;
            return c;
        }
    }

    /** R2: semana/ECO injetados só em memória (R2Fixture); nada vai ao banco real; selo SIMULADO exigido na hierarquia. */
    private void runR2(Context target, R2Case c, String shot) throws Exception {
        R2Fixture.Week week = R2Fixture.load(getContext());
        info(week.evidence);
        Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("screen", c.screen).putExtra("sim", c.sim);
        Activity first = startActivitySync(main);
        if (first == null) throw new IllegalStateException("MainActivity não abriu");
        br.os308.shell.MainActivity host = (br.os308.shell.MainActivity) first;
        waitForIdleSync();
        SystemClock.sleep(650L);
        waitBootOverlayGone(first);
        if (c.baseline) {
            final String[] ev = {null};
            checkedOnMain(() -> ev[0] = R2Fixture.injectHomeBaseline(host, week));
            info(ev[0]);
        }
        if (c.week) {
            clickVisible(first, "Simulado", null);   // modo Simulado: rótulo e lista vazia por desenho; a série vem do teste
            SystemClock.sleep(1800L);
            waitForIdleSync();
            if (c.l100) { clickVisible(first, "L/100 km", null); waitForIdleSync(); }
            final String[] ev = {null};
            checkedOnMain(() -> ev[0] = R2Fixture.injectWeek(host, week, true));
            info(ev[0]);
            if (c.select >= 0) checkedOnMain(() -> R2Fixture.selectBar(host, c.select));
            checkedOnMain(() -> R2Fixture.injectWeek(host, week, true));   // reaplica o rótulo SIMULADO sem perder a seleção
        }
        if (c.trips) {
            final String[] ev = {null};
            checkedOnMain(() -> ev[0] = R2Fixture.injectTrips(host));
            info(ev[0]);
            SystemClock.sleep(600L);
        }
        if (c.click != null) { clickPage(first, c.click); SystemClock.sleep(900L); waitForIdleSync(); }
        if (c.scroll) {
            runOnMainSync(() -> scrollToEnd(first.getWindow().getDecorView()));
            waitForIdleSync();
            SystemClock.sleep(500L);
        }
        waitForIdleSync();
        SystemClock.sleep(c.baseline || "home".equals(c.screen) ? 3200L : 900L);
        if ("home".equals(c.screen)) info(ecoText(host));
        if (c.worst) {
            checkedOnMain(() -> R2Fixture.forceHomeWorst(host));
            SystemClock.sleep(400L);
        }
        if (c.expectEco != null) {
            // gate funcional: o estado exibido é o que a REGRA REAL produziu (semana simulada x viagem simulada), nada forçado
            String shown = ecoState(host);
            if (!c.expectEco.equals(shown)) throw new IllegalStateException("ECO esperado " + c.expectEco + " pela regra real, exibido '" + shown + "' (" + ecoText(host) + ")");
            String head = ecoHeadline(host);
            if (!headlineMatches(shown, head)) throw new IllegalStateException("texto grande do ECO '" + head + "' incoerente com o estado " + shown + " (" + ecoText(host) + ")");
            info("ECO verificado pela regra real: " + shown + " -> '" + head + "'");
        }
        if (c.tone != null) {
            checkedOnMain(() -> R2Fixture.forceEco(host, c.tone));
            SystemClock.sleep(300L);
        }
        final boolean[] simBadge = {false};
        final int[] views = {0};
        runOnMainSync(() -> {
            simBadge[0] = containsText(first.getWindow().getDecorView(), "simulado") || containsText(first.getWindow().getDecorView(), "simulação");
            views[0] = countViews(first.getWindow().getDecorView());
        });
        if (views[0] < 8) throw new IllegalStateException("tela não estabilizou; views=" + views[0]);
        if (!simBadge[0]) throw new IllegalStateException("selo de simulação não encontrado na tela");
        capture(target, shot);
        // auditoria vc41: o caminho R2 nunca gravava a sonda (probe_counts null nos 39 casos do book)
        if ("1".equals(arguments.getString("probe"))) writeProbe(target, first, c.id, shot);
        pass("captura Android 1024x600, SIMULADO, caso=" + c.id + ", views=" + views[0]
                + (c.preview ? " [PREVIEW: não conta no gate funcional]" : c.expectEco != null ? " [ECO " + c.expectEco + " pela regra real]" : ""));
    }

    /** Espera (até ~6 s) a BootOverlay sair da hierarquia (textos de passo "Iniciando 308 System"/"308 Vehicle API"/"308 Media"/"308 Shell"). */
    private void waitBootOverlayGone(Activity a) throws Exception {
        long end = SystemClock.uptimeMillis() + 6000L;
        final boolean[] present = {true};
        while (present[0] && SystemClock.uptimeMillis() < end) {
            runOnMainSync(() -> present[0] = bootText(a.getWindow().getDecorView()));
            if (present[0]) SystemClock.sleep(200L);
        }
        waitForIdleSync();
        SystemClock.sleep(150L);
    }

    /** Clica a View clicável de texto exato com menor Y na tela (linha de abas), ignorando títulos de cartão. */
    private void clickPage(Activity a, String text) throws Exception {
        final View[] best = {null};
        runOnMainSync(() -> pickTab(a.getWindow().getDecorView(), text, best));
        if (best[0] == null) throw new IllegalStateException("aba clicável ausente: " + text);
        runOnMainSync(() -> best[0].performClick());
        waitForIdleSync();
    }

    private static void pickTab(View v, String text, View[] best) {
        if (v instanceof TextView && v.isShown() && v.isClickable() && text.contentEquals(((TextView) v).getText())) {
            int[] xy = new int[2], bx = new int[2];
            v.getLocationOnScreen(xy);
            if (best[0] != null) best[0].getLocationOnScreen(bx);
            if (best[0] == null || xy[1] < bx[1]) best[0] = v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) pickTab(g.getChildAt(i), text, best);
        }
    }

    private static boolean bootText(View v) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null) {
                String s = t.toString();
                if (s.equals("Iniciando 308 System") || s.equals("308 Vehicle API") || s.equals("308 Media") || s.equals("308 Shell")) return true;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (bootText(g.getChildAt(i))) return true;
        }
        return false;
    }

    private static boolean scrollToEnd(View v) {
        if (v instanceof android.widget.ScrollView && v.isShown()) {
            android.widget.ScrollView sv = (android.widget.ScrollView) v;
            View child = sv.getChildAt(0);
            if (child != null && child.getHeight() > sv.getHeight()) { sv.scrollTo(0, child.getHeight() - sv.getHeight()); return true; }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (scrollToEnd(g.getChildAt(i))) return true;
        }
        return false;
    }

    /** Estado ECO exibido na Home V3 ("MELHOR", "NA REFERÊNCIA", "PIOR"...; = EcoPanelPresenter.Model.state, depois da histerese); "" se indisponível. */
    private String ecoState(br.os308.shell.MainActivity host) {
        final String[] r = {""};
        try {
            runOnMainSync(() -> {
                try {
                    Object home = R2Fixture.screen(host, "home");
                    java.lang.reflect.Field a = home.getClass().getDeclaredField("ecoStateName");
                    a.setAccessible(true);
                    r[0] = String.valueOf(a.get(home));
                } catch (Throwable t) { r[0] = ""; }
            });
        } catch (Throwable t) { r[0] = ""; }
        return r[0];
    }

    /** Texto grande do ECO (headline: "8,4% melhor", "Na sua média", "6,2% pior"...) exibido na Home V3. */
    private String ecoHeadline(br.os308.shell.MainActivity host) {
        final String[] r = {""};
        try {
            runOnMainSync(() -> {
                try {
                    Object home = R2Fixture.screen(host, "home");
                    java.lang.reflect.Field a = home.getClass().getDeclaredField("ecoHeadline");
                    a.setAccessible(true);
                    r[0] = String.valueOf(((TextView) a.get(home)).getText());
                } catch (Throwable t) { r[0] = ""; }
            });
        } catch (Throwable t) { r[0] = ""; }
        return r[0];
    }

    /** O texto grande tem de ser coerente com o estado que a regra produziu (nunca "melhor" com estado PIOR). */
    static boolean headlineMatches(String state, String headline) {
        if ("MELHOR".equals(state)) return headline.endsWith("% melhor");
        if ("PIOR".equals(state)) return headline.endsWith("% pior");
        if ("NA REFERÊNCIA".equals(state)) return "Na sua média".equals(headline);
        return true;
    }

    private String ecoText(br.os308.shell.MainActivity host) {
        final String[] r = {"ECO: n/d"};
        try {
            runOnMainSync(() -> {
                try {
                    Object home = R2Fixture.screen(host, "home");
                    java.lang.reflect.Field a = home.getClass().getDeclaredField("ecoStateName");
                    java.lang.reflect.Field b = home.getClass().getDeclaredField("ecoHeadline");
                    java.lang.reflect.Field d = home.getClass().getDeclaredField("ecoOrigin");
                    a.setAccessible(true); b.setAccessible(true); d.setAccessible(true);
                    r[0] = "ECO: " + a.get(home) + " | " + ((TextView) b.get(home)).getText() + " | " + ((TextView) d.get(home)).getText();
                } catch (Throwable t) { r[0] = "ECO: indisponível (" + t.getClass().getSimpleName() + ")"; }
            });
        } catch (Throwable t) { r[0] = "ECO: falha " + t; }
        return r[0];
    }

    private void launchScenario(Context target, Scenario s, String shot) throws Exception {
        String variant = arguments.getString("variant");
        AaRaiseVisualFixture[] fixture = new AaRaiseVisualFixture[1];
        if (AaRaiseVisualFixture.supports(s.id)) {
            checkedOnMain(() -> fixture[0] = AaRaiseVisualFixture.install(s.id, variant));
        }
        String sim = "UI-16".equals(s.id) && "reverse".equals(variant) ? "base,rev=1" : "base";
        Intent main = new Intent().setClassName(TARGET, "br.os308.shell.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("screen", s.screen).putExtra("sim", sim);
        Activity first = startActivitySync(main);
        if (first == null) throw new IllegalStateException("MainActivity não abriu");
        waitForIdleSync();
        if (fixture[0] != null) checkedOnMain(() -> fixture[0].apply(first));
        waitForIdleSync();
        SystemClock.sleep(650L);
        waitBootOverlayGone(first);   // sem isto a captura saía com a abertura do app por cima
        if ("UI-06".equals(s.id)) clickVisible(first, "Viagem atual", null);
        if ("UI-05".equals(s.id) || "UI-12".equals(s.id) || "UI-17".equals(s.id)) clickVisible(first, "Histórico", null);
        if ("UI-13".equals(s.id)) {
            checkedOnMain(() -> verifyDrivingGate((br.os308.shell.MainActivity) first));
            clickVisible(first, "Conexões", null);
            pass("Ajustes bloqueados pelo modo condução, abertos após desativá-lo");
            // The Android Toast confirms the negative guard, then expires before recording the settings screen.
            SystemClock.sleep(1900L);
        }
        if (s.id.startsWith("G10-AUDIO-PROT")) { clickVisible(first, "Proteção e recuperação", null); SystemClock.sleep(500L); }
        if (s.id.startsWith("G10-AUDIO-STUDIO")) { clickVisible(first, "DSP digital", null); SystemClock.sleep(500L); clickVisible(first, "Estúdio 10 bandas", null); SystemClock.sleep(500L); }
        if ("FE-QS".equals(s.id)) clickQuickSettings(first);
        if ("FE-RADIO-EDIT".equals(s.id)) longClickVisible(first, br.os308.shell.media.RadioMath.fmText(9810));
        waitForIdleSync();
        try {
            if (fixture[0] != null) checkedOnMain(() -> fixture[0].verify(first));
        } finally {
            waitForIdleSync();
            SystemClock.sleep(450L);
            capture(target, shot);
            pass("captura Android 1024x600, SIMULADO, caso=" + s.id);
        }
        if ("1".equals(arguments.getString("probe"))) writeProbe(target, first, s.id, shot);
        final int[] viewCount = {0};
        final boolean[] simBadge = {false};
        runOnMainSync(() -> {
            View root = first.getWindow().getDecorView();
            viewCount[0] = countViews(root);
            simBadge[0] = containsText(root, "simulado") || containsText(root, "simulação");
        });
        if (viewCount[0] < 8) throw new IllegalStateException("tela não estabilizou; views=" + viewCount[0]);
        pass("MainActivity de produção renderizada; hierarquia com " + viewCount[0] + " views");
        if (!simBadge[0]) throw new IllegalStateException("selo de simulação não encontrado na tela");
        pass("selo de simulação encontrado na hierarquia");
    }

    private static void verifyDrivingGate(br.os308.shell.MainActivity host) {
        host.show("home");
        host.prefs().setDriveMode(br.os308.shell.core.DriveMode.ON);
        host.refreshDriveMode();
        host.show("settings");
        if (!host.driveActive() || containsText(host.getWindow().getDecorView(), "aparência")) {
            throw new IllegalStateException("modo condução não bloqueou Ajustes");
        }
        host.prefs().setDriveMode(br.os308.shell.core.DriveMode.OFF);
        host.refreshDriveMode();
        host.show("settings");
    }

    private void writeProbe(Context target, Activity activity, String id, String shot) throws Exception {
        final String[] json = {null};
        final Throwable[] err = {null};
        runOnMainSync(() -> {
            try {
                DisplayMetrics dm = new DisplayMetrics();
                activity.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
                json[0] = VisualProbe.run(activity.getWindow().getDecorView(), id, dm.density, dm.widthPixels, dm.heightPixels).toString();
            } catch (Throwable t) { err[0] = t; }
        });
        if (err[0] != null) throw new IllegalStateException("sonda falhou", err[0]);
        File file = new File(target.getCacheDir(), "v4-visual-" + shot + ".json");
        try (FileOutputStream o = new FileOutputStream(file)) { o.write(json[0].getBytes("UTF-8")); }
        pass("sonda de geometria gravada, caso=" + id);
    }

    /** FE-QS: o painel de configurações rápidas é o penúltimo botão 64dp da barra superior (sino, rápido, ajustes). */
    private void clickQuickSettings(Activity activity) throws Exception {
        final View[] hit = {null};
        runOnMainSync(() -> {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            collectTopIcons(activity.getWindow().getDecorView(), found, activity.getResources().getDisplayMetrics().density);
            java.util.Collections.sort(found, (a, b) -> {
                int[] la = new int[2], lb = new int[2];
                a.getLocationOnScreen(la); b.getLocationOnScreen(lb);
                return la[0] - lb[0];
            });
            if (found.size() >= 2) hit[0] = found.get(found.size() - 2);
        });
        if (hit[0] == null) throw new IllegalStateException("botão de configurações rápidas não encontrado");
        runOnMainSync(() -> hit[0].performClick());
        waitForIdleSync();
        SystemClock.sleep(400L);
    }

    private static void collectTopIcons(View v, java.util.List<View> out, float density) {
        if (v instanceof android.widget.ImageView && v.isShown() && v.isClickable() && Math.abs(v.getWidth() - 64 * density) < 2) {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            if (loc[1] < 90 * density) out.add(v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTopIcons(g.getChildAt(i), out, density);
        }
    }

    private void capture(Context target, String shot) throws Exception {
        Bitmap bitmap = getUiAutomation().takeScreenshot();
        if (bitmap == null) throw new IllegalStateException("Android não retornou a captura");
        File file = new File(target.getCacheDir(), "v4-visual-" + shot + ".png");
        try (FileOutputStream output = new FileOutputStream(file)) {
            if (bitmap.getWidth() != 1024 || bitmap.getHeight() != 600 || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IllegalStateException("falha ao gravar captura 1024x600");
            }
        } finally {
            bitmap.recycle();
        }
    }

    /** FE-RADIO-EDIT: toque longo numa favorita seleciona-a e mostra os botões de gerenciamento. */
    private void longClickVisible(Activity activity, String text) throws Exception {
        final View[][] match = {new View[0]};
        runOnMainSync(() -> {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            collectTextViews(activity.getWindow().getDecorView(), text, null, found);
            if (!found.isEmpty()) match[0] = found.toArray(new View[0]);
        });
        if (match[0].length == 0) throw new IllegalStateException("favorita ausente: " + text);
        runOnMainSync(() -> match[0][0].performLongClick());
        waitForIdleSync();
        SystemClock.sleep(400L);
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
        final String id, screen;
        final boolean night;
        final float fontScale;
        final boolean auto, full, inverted, customTabs;
        boolean v2;   // R2: salva o preset Cockpit V2 (sem isto o padrão do harness é o Clássico)
        Scenario(String id, String screen, boolean night, float fontScale, boolean auto, boolean full, boolean inverted, boolean customTabs) {
            this.id = id; this.screen = screen; this.night = night; this.fontScale = fontScale;
            this.auto = auto; this.full = full; this.inverted = inverted; this.customTabs = customTabs;
        }
        static Scenario find(String id) {
            if (id == null) return null;
            if (id.startsWith("G10-")) {   // ROM 0.9 G10: telas novas (Conexões, 308 Audio e páginas), noite × dia
                switch (id) {
                    case "G10-CONN": return new Scenario(id, "bluetooth", true, 1f, false, false, false, false);
                    case "G10-CONN-DAY": return new Scenario(id, "bluetooth", false, 1f, false, false, false, false);
                    case "G10-AUDIO": case "G10-AUDIO-PROT": case "G10-AUDIO-STUDIO": return new Scenario(id, "eq", true, 1f, false, false, false, false);
                    case "G10-AUDIO-DAY": case "G10-AUDIO-PROT-DAY": case "G10-AUDIO-STUDIO-DAY": return new Scenario(id, "eq", false, 1f, false, false, false, false);
                    default: return null;
                }
            }
            if (id.startsWith("FE-")) {   // FE-00: telas sem caso UI-xx (fixtures/selo SIMULADO inalterados)
                switch (id) {
                    case "FE-HOME": return new Scenario(id, "home", true, 1f, false, false, false, false);
                    case "FE-HOME-DAY": return new Scenario(id, "home", false, 1f, false, false, false, false);
                    case "FE-BORDO": return new Scenario(id, "bordo", true, 1f, false, false, false, false);
                    case "FE-AA-OFF": return new Scenario(id, "auto", true, 1f, false, false, false, false);
                    case "FE-MUSIC": return new Scenario(id, "music", true, 1f, false, false, false, false);
                    case "FE-RADIO": return new Scenario(id, "radio", true, 1f, false, false, false, false);
                    case "FE-RADIO-EDIT": return new Scenario(id, "radio", true, 1f, false, false, false, false);
                    case "FE-APPS": return new Scenario(id, "apps", true, 1f, false, false, false, false);
                    case "FE-SETTINGS": return new Scenario(id, "settings", true, 1f, false, false, false, false);
                    case "FE-QS": return new Scenario(id, "home", true, 1f, false, false, false, false);
                    default: return null;
                }
            }
            if ("UI-21".equals(id)) return new Scenario(id, "auto", true, 1f, true, false, false, false);   // V6 U1: coluna AA em "bordo"
            if ("UI-22".equals(id)) return new Scenario(id, "splitmedia", false, 1f, false, false, false, false);   // V6 U1: Dividido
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
                boolean night = "UI-02".equals(id) || "UI-04".equals(id) || "UI-06".equals(id) || "UI-08".equals(id)
                        || "UI-09".equals(id) || "UI-10".equals(id)
                        || "UI-11".equals(id) || "UI-15".equals(id) || "UI-16".equals(id) || "UI-17".equals(id);
                float scale = "UI-06".equals(id) || "UI-09".equals(id) || "UI-10".equals(id) || "UI-11".equals(id)
                        || "UI-12".equals(id) || "UI-13".equals(id) || "UI-14".equals(id) || "UI-15".equals(id)
                        || "UI-19".equals(id) ? 1.2f : 1f;
                boolean auto = id.equals("UI-03") || id.equals("UI-04") || id.equals("UI-10") || id.equals("UI-11") || id.equals("UI-15");
                boolean full = id.equals("UI-15");
                boolean inverted = id.equals("UI-11");
                boolean customTabs = id.equals("UI-20");
                return new Scenario(id, screen, night, scale, auto, full, inverted, customTabs);
            }
            return null;
        }
    }
}
