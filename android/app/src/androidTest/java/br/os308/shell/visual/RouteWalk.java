package br.os308.shell.visual;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import br.os308.shell.MainActivity;
import br.os308.shell.vehicle.VehicleApi;

/**
 * FE-05 (somente Eval/AVD): percorre todas as rotas registradas em MainActivity.screens (lidas por reflexão, pelo mapa real),
 * confere conteúdo visível, Back, painéis x ré (sim "rev=1", mesmo caminho do UI-16 reverse) e 20 alternâncias de abas.
 * Limite: exceção durante measure/layout/draw fora dos blocos try derruba o processo (reportado pelo am instrument como crash).
 */
final class RouteWalk {
    private static final String TARGET = "br.os308.shell.eval";

    private final Instrumentation inst;
    private final StringBuilder out;
    private int fails;

    RouteWalk(Instrumentation inst, StringBuilder out) { this.inst = inst; this.out = out; }

    int fails() { return fails; }

    private void pass(String s) { android.util.Log.i("RouteWalk", "PASS " + s); out.append("PASS  ").append(s).append('\n'); }
    private void fail(String s) { android.util.Log.i("RouteWalk", "FAIL " + s); fails++; out.append("FAIL  ").append(s).append('\n'); }
    private void info(String s) { android.util.Log.i("RouteWalk", "INFO " + s); out.append("INFO  ").append(s).append('\n'); }

    private static Object field(Object o, String name) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private void main(Runnable r) { inst.runOnMainSync(r); }

    private void settle(long ms) { inst.waitForIdleSync(); SystemClock.sleep(ms); inst.waitForIdleSync(); }

    /** Filhos visíveis com altura>0 dentro de content (descendentes) e diretos. */
    private static int[] visible(ViewGroup content) {
        int[] r = {0, 0};   // [diretos, descendentes]
        for (int i = 0; i < content.getChildCount(); i++) {
            View c = content.getChildAt(i);
            if (c.getVisibility() == View.VISIBLE && c.getHeight() > 0) r[0]++;
        }
        count(content, r);
        return r;
    }

    private static void count(ViewGroup g, int[] r) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isShown() && c.getHeight() > 0 && c.getWidth() > 0) r[1]++;
            if (c instanceof ViewGroup) count((ViewGroup) c, r);
        }
    }

    private String state(MainActivity a) throws Exception {
        final String[] s = {null};
        final Object[] ref = {null, null};
        main(() -> {
            try {
                ref[0] = field(a, "currentKey");
                ref[1] = field(a, "panel");
            } catch (Exception e) { s[0] = "erro reflexão " + e; }
        });
        return s[0] != null ? s[0] : "key=" + ref[0] + " panel=" + (ref[1] == null ? "null" : ref[1].getClass().getSimpleName());
    }

    @SuppressWarnings("unchecked")
    void run(MainActivity a) throws Exception {
        final Object[] keysBox = {null};
        main(() -> { try { keysBox[0] = new ArrayList<>(((Map<String, Object>) field(a, "screens")).keySet()); } catch (Exception e) { keysBox[0] = e; } });
        if (!(keysBox[0] instanceof List)) { fail("não leu screens por reflexão: " + keysBox[0]); return; }
        List<String> keys = (List<String>) keysBox[0];
        info("rotas registradas (mapa real): " + keys.size() + " " + keys);
        final ViewGroup content = (ViewGroup) field(a, "content");
        int visited = 0, routeFails = 0;
        for (String key : keys) {
            android.util.Log.i("RouteWalk", "-> " + key);
            final Throwable[] err = {null};
            main(() -> { try { a.show(key); } catch (Throwable t) { err[0] = t; } });
            settle(450L);
            visited++;
            if (err[0] != null) { routeFails++; fail("rota " + key + ": exceção em show: " + android.util.Log.getStackTraceString(err[0])); continue; }
            final int[][] vis = {null};
            final String[] cur = {null};
            main(() -> { vis[0] = visible(content); try { cur[0] = String.valueOf(field(a, "currentKey")); } catch (Exception e) { cur[0] = "?"; } });
            boolean ok = key.equals(cur[0]) && vis[0][0] > 0 && vis[0][1] > 0;
            if (!ok) {
                routeFails++;
                fail("rota " + key + ": currentKey=" + cur[0] + " filhosVisiveisDiretos=" + vis[0][0] + " descendentesVisiveis=" + vis[0][1]
                        + (key.equals(cur[0]) ? "" : " (show não aplicou; bloqueio condução/alias?)"));
            } else {
                pass("rota " + key + " visível (diretos=" + vis[0][0] + ", descendentes=" + vis[0][1] + ")");
            }
            if (a.isFinishing() || a.isDestroyed()) { fail("rota " + key + ": Activity encerrada"); return; }
            // Back: de uma tela != home deve voltar ao home (regra existente), sem fechar a Activity. No home o Eval fecha por desenho.
            if ("home".equals(key)) { info("rota home: Back não exercitado (flavor eval sai por desenho)"); continue; }
            err[0] = null;
            main(() -> { try { a.onBackPressed(); } catch (Throwable t) { err[0] = t; } });
            settle(350L);
            if (err[0] != null) { routeFails++; fail("back em " + key + ": exceção " + android.util.Log.getStackTraceString(err[0])); continue; }
            if (a.isFinishing() || a.isDestroyed()) { routeFails++; fail("back em " + key + " fechou a Activity"); return; }
            final int[][] v2 = {null};
            final String[] cur2 = {null};
            main(() -> { v2[0] = visible(content); try { cur2[0] = String.valueOf(field(a, "currentKey")); } catch (Exception e) { cur2[0] = "?"; } });
            if ("home".equals(cur2[0]) && v2[0][0] > 0 && v2[0][1] > 0) {
                pass("back em " + key + " -> home válido (descendentes=" + v2[0][1] + ")");
            } else {
                routeFails++;
                fail("back em " + key + " não voltou ao home em 1 toque: currentKey=" + cur2[0] + " descendentes=" + v2[0][1]);
                // detecção de loop: até 3 toques adicionais
                for (int i = 0; i < 3 && !"home".equals(cur2[0]); i++) {
                    main(() -> { try { a.onBackPressed(); } catch (Throwable t) { /* registrado abaixo pelo estado */ } });
                    settle(300L);
                    final String[] c3 = {null};
                    main(() -> { try { c3[0] = String.valueOf(field(a, "currentKey")); } catch (Exception e) { c3[0] = "?"; } });
                    cur2[0] = c3[0];
                }
                info("após toques extras de Back: currentKey=" + cur2[0] + (a.isFinishing() ? " (Activity encerrada)" : ""));
            }
        }
        if (routeFails == 0) pass("GRUPO rotas: " + visited + "/" + keys.size() + " rotas OK (visível + Back)");
        else fail("GRUPO rotas: " + routeFails + " falha(s) em " + visited + " rotas");

        panelsVsReverse(a);
        toggles(a);
    }

    private View icon(MainActivity a, int fromEnd) {
        final View[] hit = {null};
        main(() -> {
            ArrayList<View> found = new ArrayList<>();
            collectTopIcons(a.getWindow().getDecorView(), found, a.getResources().getDisplayMetrics().density);
            Collections.sort(found, (x, y) -> {
                int[] lx = new int[2], ly = new int[2];
                x.getLocationOnScreen(lx); y.getLocationOnScreen(ly);
                return lx[0] - ly[0];
            });
            if (found.size() >= fromEnd) hit[0] = found.get(found.size() - fromEnd);
        });
        return hit[0];
    }

    private static void collectTopIcons(View v, List<View> out, float density) {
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

    private boolean panelOpen(MainActivity a) throws Exception {
        final Object[] r = {null};
        main(() -> { try { r[0] = field(a, "panel"); } catch (Exception e) { r[0] = e; } });
        if (r[0] instanceof Exception) throw (Exception) r[0];
        final boolean[] shown = {false};
        main(() -> { try { shown[0] = ((View) field(a, "overlay")).getVisibility() == View.VISIBLE; } catch (Exception e) { /* mantém false */ } });
        return r[0] != null && shown[0];
    }

    /** Mesmo efeito do labIntent (sim=...): fonte manual SIMULADA + refreshNow; startActivitySync não retorna com a Activity já em primeiro plano. */
    private Activity sim(MainActivity a, String script) {
        main(() -> {
            br.os308.shell.vehicle.ManualSimSource m = VehicleApi.get().manual();
            if (m == null) return;
            VehicleApi.get().select(br.os308.shell.vehicle.ManualSimSource.ID);
            br.os308.shell.vehicle.SimCommands.apply(m, script);
            VehicleApi.get().refreshNow();
        });
        settle(900L);
        return a;
    }

    private void panelsVsReverse(MainActivity a) throws Exception {
        int before = fails;
        main(() -> a.show("home"));
        settle(350L);
        String[] names = {"Notificações", "Rápidas"};
        int[] fromEnd = {3, 2};   // sino, rápidas, ajustes (ordenados por x)
        for (int i = 0; i < 2; i++) {
            Activity back = sim(a, "base,rev=0");
            if (back != a) { fail("painéis x ré: sim devolveu outra instância de Activity"); return; }
            View btn = icon(a, fromEnd[i]);
            if (btn == null) { fail("painel " + names[i] + ": botão do topo não encontrado"); continue; }
            main(btn::performClick);
            settle(500L);
            if (!panelOpen(a)) { fail("painel " + names[i] + " não abriu (" + state(a) + ")"); continue; }
            pass("painel " + names[i] + " aberto");
            sim(a, "base,rev=1");
            if (panelOpen(a)) fail("painel " + names[i] + " continuou aberto com ré confirmada (" + state(a) + ")");
            else pass("painel " + names[i] + " fechou com ré (sim base,rev=1)");
            // com ré ativa, abrir de novo deve ser recusado
            main(btn::performClick);
            settle(400L);
            if (panelOpen(a)) { fail("painel " + names[i] + " abriu durante a ré"); main(() -> a.closePanel()); settle(200L); }
            else pass("painel " + names[i] + " recusado durante a ré");
        }
        // Back com painel aberto fecha só o painel (sem ré)
        sim(a, "base,rev=0");
        View bell = icon(a, 3);
        if (bell != null) {
            main(bell::performClick);
            settle(400L);
            boolean open = panelOpen(a);
            main(() -> a.onBackPressed());
            settle(300L);
            if (open && !panelOpen(a) && !a.isFinishing()) pass("Back com painel aberto fecha só o painel");
            else fail("Back com painel: abriu=" + open + " aindaAberto=" + panelOpen(a) + " finishing=" + a.isFinishing());
        }
        sim(a, "base,rev=0");
        if (fails == before) pass("GRUPO painéis x ré OK");
        else fail("GRUPO painéis x ré com falhas");
    }

    private static Map<String, Integer> sizes(Object o) {
        Map<String, Integer> m = new TreeMap<>();
        if (o == null) return m;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v instanceof Collection) m.put(c.getSimpleName() + "." + f.getName(), ((Collection<?>) v).size());
                    else if (v instanceof Map) m.put(c.getSimpleName() + "." + f.getName(), ((Map<?, ?>) v).size());
                } catch (Throwable ignored) { /* campo inacessível: ignora */ }
            }
        }
        return m;
    }

    private void toggles(MainActivity a) throws Exception {
        int before = fails;
        String[] seq = {"home", "auto", "music", "settings"};
        Object api = VehicleApi.get();
        final Map<String, Integer>[] pre = new Map[1];
        final int[] threadsPre = {0};
        main(() -> { a.show("home"); });
        settle(500L);
        main(() -> { pre[0] = sizes(api); threadsPre[0] = Thread.getAllStackTraces().size(); });
        for (int i = 0; i < 20; i++) {
            final String key = seq[i % seq.length];
            final Throwable[] err = {null};
            main(() -> { try { a.show(key); } catch (Throwable t) { err[0] = t; } });
            inst.waitForIdleSync();
            SystemClock.sleep(120L);
            if (err[0] != null) { fail("alternância " + i + " -> " + key + ": " + android.util.Log.getStackTraceString(err[0])); return; }
            if (a.isFinishing() || a.isDestroyed()) { fail("alternância " + i + ": Activity encerrada"); return; }
        }
        main(() -> a.show("home"));
        settle(500L);
        final Map<String, Integer>[] post = new Map[1];
        final int[] threadsPost = {0};
        main(() -> { post[0] = sizes(api); threadsPost[0] = Thread.getAllStackTraces().size(); });
        pass("20 alternâncias home/auto/music/settings sem exceção nem fechamento");
        for (Map.Entry<String, Integer> e : pre[0].entrySet()) {
            Integer p = post[0].get(e.getKey());
            if (p != null && p > e.getValue()) {
                if (e.getKey().toLowerCase(java.util.Locale.ROOT).contains("listener")) fail("VehicleApi " + e.getKey() + " cresceu " + e.getValue() + " -> " + p);
                else info("VehicleApi " + e.getKey() + " cresceu " + e.getValue() + " -> " + p + " (não é listener)");
            }
        }
        info("contadores observáveis: coleções do VehicleApi " + pre[0] + " -> " + post[0]);
        info("threads vivas " + threadsPre[0] + " -> " + threadsPost[0]);
        if (threadsPost[0] > threadsPre[0] + 5) fail("threads cresceram >5 após 20 alternâncias: " + threadsPre[0] + " -> " + threadsPost[0]);
        info("LIMITE: só VehicleApi (listeners) e contagem de threads são observáveis; timers/Handlers de telas e MediaHub não têm contador");
        if (fails == before) pass("GRUPO alternâncias OK");
        else fail("GRUPO alternâncias com falhas");
    }
}
