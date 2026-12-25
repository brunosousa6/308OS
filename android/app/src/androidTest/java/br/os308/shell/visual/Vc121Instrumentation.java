package br.os308.shell.visual;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.vehicle.TripPurge;
import br.os308.shell.vehicle.TripRepository;
import br.os308.shell.widget.AaTripColumn;
import br.os308.shell.widget.Icon;

/**
 * vc121, só no .eval do emulador: desenha os botões que ficam sobre o vídeo do Android Auto em fundos claro, escuro e de mapa, e
 * exercita o "Apagar histórico" com toques de verdade sobre um repositório sintético EM MEMÓRIA (o banco não é tocado).
 */
public final class Vc121Instrumentation extends Instrumentation {
    private final StringBuilder out = new StringBuilder();
    private final List<List<String>> deleted = new ArrayList<>();
    private final List<MyTrip> trips = new ArrayList<>();
    private MainActivity a;
    private boolean failed;

    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    @Override public void onStart() {
        super.onStart();
        Field repo = null;
        Object before = null;
        try {
            if (!"br.os308.shell.eval".equals(getTargetContext().getPackageName())) throw new IllegalStateException("alvo recusado");
            a = (MainActivity) startActivitySync(new Intent().setClassName("br.os308.shell.eval", "br.os308.shell.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("screen", "home").putExtra("sim", "base,speed=0"));
            SystemClock.sleep(6000);   // passa a abertura e a contagem de 4 s do modo condução
            buttons();
            repo = MyTripService.class.getDeclaredField("repo");
            repo.setAccessible(true);
            before = repo.get(MyTripService.get());
            for (int i = 0; i < 3; i++) {
                MyTrip t = new MyTrip();
                t.id = "sintetica-" + i;
                t.startMs = System.currentTimeMillis() - (i + 2) * 3_600_000L;
                t.endMs = t.startMs + 1_200_000L;
                t.closed = true;
                t.distKm = 10 + i;
                trips.add(t);
            }
            repo.set(MyTripService.get(), Proxy.newProxyInstance(TripRepository.class.getClassLoader(), new Class<?>[] {TripRepository.class}, (p, m, args) -> {
                switch (m.getName()) {
                    case "listClosed": synchronized (trips) { return new ArrayList<>(trips); }
                    case "listOpen": case "segments": return new ArrayList<>();
                    case "get": synchronized (trips) { for (MyTrip t : trips) if (t.id.equals(args[0])) return t; } return null;
                    case "deleteClosed":
                        @SuppressWarnings("unchecked") List<String> ids = new ArrayList<>((List<String>) args[0]);
                        synchronized (trips) { deleted.add(ids); trips.removeIf(t -> ids.contains(t.id)); }
                        return TripPurge.Result.done(ids.size(), ids.size());
                    case "version": return (long) deleted.size() + 1;
                    case "healthy": case "commit": return true;
                    case "exists": return false;
                    case "hashCode": return 1;
                    case "equals": return p == args[0];
                    case "toString": return "memória";
                    default: return null;
                }
            }));
            Field disk = MyTripService.class.getDeclaredField("persistent");
            disk.setAccessible(true);
            boolean was = disk.getBoolean(MyTripService.get());
            disk.setBoolean(MyTripService.get(), false);   // memória: a cópia de segurança do banco não se aplica
            try { purge(); } finally { disk.setBoolean(MyTripService.get(), was); }
        } catch (Throwable t) {
            failed = true;
            out.append("ERRO ").append(android.util.Log.getStackTraceString(t));
        } finally {
            try { if (repo != null) repo.set(MyTripService.get(), before); } catch (Exception e) { failed = true; out.append(e); }
        }
        Bundle r = new Bundle();
        r.putString("stream", "\n" + out + (failed ? "\nFALHOU" : "\nTUDO OK") + "\n");
        finish(failed ? 1 : Activity.RESULT_OK, r);
    }

    private void check(String what, boolean ok) { out.append(ok ? "ok    " : "FALHA ").append(what).append('\n'); failed |= !ok; }

    // ------------------------------------------------------------------ apagar histórico

    private void purge() throws Exception {
        View p = open();
        shot("purge");
        View ok = find(p, "Apagar");
        press(ok, 300);
        check("soltar cedo não apaga", deleted.isEmpty());
        if (find(p, "Cancelar") == null || !p.isShown()) p = open();
        press(find(root(), "Cancelar"), 60);
        SystemClock.sleep(500);
        check("Cancelar fecha e não apaga", deleted.isEmpty() && find(root(), "Cancelar") == null);
        open();
        sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
        SystemClock.sleep(500);
        check("Voltar fecha e não apaga", deleted.isEmpty() && find(root(), "Cancelar") == null);
        open();
        sim("base,speed=40");
        press(find(root(), "Apagar"), 1500);
        SystemClock.sleep(600);
        check("andando: segurar não apaga", deleted.isEmpty());
        sim("base,speed=0");
        SystemClock.sleep(6000);
        synchronized (trips) {   // uma simulada na lista: nunca entra no plano
            MyTrip s = new MyTrip();
            s.id = "simulada";
            s.startMs = System.currentTimeMillis() - 9 * 3_600_000L;
            s.endMs = s.startMs + 60_000L;
            s.closed = true;
            s.simulated = true;
            trips.add(s);
        }
        View q = open();
        press(find(q, "Apagar também as cópias de segurança"), 60);
        press(find(root(), "Apagar"), 1500);
        SystemClock.sleep(1500);
        check("segurar até o fim apaga uma vez", deleted.size() == 1);
        check("apaga só o plano (3 reais, simulada fica): " + deleted, deleted.size() == 1 && deleted.get(0).size() == 3 && !deleted.get(0).contains("simulada"));
        Object h = history();
        Field copies = h.getClass().getDeclaredField("undoDelCopies");
        copies.setAccessible(true);
        check("interruptor das cópias respeitado", copies.getBoolean(h));
        shot("purge_fim");
        Method undo = h.getClass().getDeclaredMethod("undoPurge");   // antes dos 30 s: a exclusão das cópias é cancelada
        undo.setAccessible(true);
        runOnMainSync(() -> { try { undo.invoke(h); } catch (Exception e) { failed = true; out.append(e); } });
        SystemClock.sleep(500);
    }

    private Object history() throws Exception {
        Field f = MainActivity.class.getDeclaredField("screens");
        f.setAccessible(true);
        return ((Map<?, ?>) f.get(a)).get("history");
    }

    private View open() throws Exception {
        runOnMainSync(() -> a.show("history"));
        SystemClock.sleep(900);
        Object h = history();
        Method m = h.getClass().getDeclaredMethod("confirmPlan", TripPurge.Spec.class);
        m.setAccessible(true);
        runOnMainSync(() -> { try { m.invoke(h, new TripPurge.Spec()); } catch (Exception e) { throw new IllegalStateException(e); } });
        SystemClock.sleep(900);
        if (find(root(), "Cancelar") == null) throw new IllegalStateException("o popup não abriu");
        return root();
    }

    /** Direto no labIntent: um startActivity pausaria a tela e fecharia o popup que está sendo testado. */
    private void sim(String s) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod("labIntent", Intent.class);
        m.setAccessible(true);
        runOnMainSync(() -> { try { m.invoke(a, new Intent().putExtra("sim", s)); } catch (Exception e) { throw new IllegalStateException(e); } });
        SystemClock.sleep(1500);
    }

    private View root() { return a.getWindow().getDecorView(); }

    private static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) {
            View f = find(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    private void press(View v, long ms) {
        if (v == null) throw new IllegalStateException("botão ausente");
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        float x = at[0] + v.getWidth() / 2f, y = at[1] + v.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        sendPointerSync(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        SystemClock.sleep(ms);
        sendPointerSync(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
        SystemClock.sleep(250);
    }

    // ------------------------------------------------------------------ desenho

    private void buttons() {
        final FrameLayout[] box = new FrameLayout[1];
        runOnMainSync(() -> {
            Ui ui;
            try {
                Field f = MainActivity.class.getDeclaredField("ui");
                f.setAccessible(true);
                ui = (Ui) f.get(a);
            } catch (Exception e) { throw new IllegalStateException(e); }
            FrameLayout all = new FrameLayout(a);
            LinearLayout cols = ui.row();
            for (int k = 0; k < 3; k++) {
                final int kind = k;
                FrameLayout bg = new FrameLayout(a) {
                    @Override protected void dispatchDraw(Canvas c) {
                        c.drawColor(kind == 0 ? 0xFFFFFFFF : kind == 1 ? 0xFF000000 : 0xFFE8EAED);
                        if (kind == 2) {
                            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                            for (int i = 0; i < 9; i++) {
                                p.setColor(i % 3 == 0 ? 0xFFFBC02D : i % 3 == 1 ? 0xFFFFFFFF : 0xFFA5D6A7);
                                p.setStrokeWidth(8 + 6 * (i % 4));
                                c.drawLine(0, i * 80, getWidth(), i * 60 + 90, p);
                                c.drawLine(i * 50, 0, i * 35 + 40, getHeight(), p);
                            }
                        }
                        super.dispatchDraw(c);
                    }
                };
                LinearLayout fab = ui.col();
                fab.addView(ui.videoButton(Icon.Kind.SPLIT, "Dividir", v -> { }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(56)));
                fab.addView(ui.videoButton(Icon.Kind.DOWN, "Minimizar", v -> { }), ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(56)), 0, 14, 0, 0));
                bg.addView(fab, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                cols.addView(bg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            AaTripColumn col = new AaTripColumn(ui, new AaTripColumn.Actions() {
                @Override public void swap() { }
                @Override public void expand() { }
                @Override public void minimize() { }
            }, null);
            try {
                Field v = AaTripColumn.class.getDeclaredField("view");
                v.setAccessible(true);
                cols.addView((View) v.get(col), new LinearLayout.LayoutParams(ui.dp(330), ViewGroup.LayoutParams.MATCH_PARENT));
            } catch (Exception e) { throw new IllegalStateException(e); }
            col.update(System.currentTimeMillis());
            all.addView(cols, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            all.setElevation(ui.dp(60));
            a.addContentView(all, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            box[0] = all;
        });
        SystemClock.sleep(700);
        shot("video");
        View opts = null;
        for (String s : new String[] {"Minha viagem", "Viagem", "Computador", "Motor"}) if (opts == null) opts = find(box[0], s);
        if (opts != null) { press(opts, 60); SystemClock.sleep(500); shot("menu"); }
        runOnMainSync(() -> ((ViewGroup) box[0].getParent()).removeView(box[0]));
    }

    private void shot(String name) {
        Bitmap b = getUiAutomation().takeScreenshot();
        File f = new File(a.getExternalFilesDir(null), "vc121_" + name + ".png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            out.append("imagem ").append(f.getName()).append('\n');
        } catch (Exception e) { failed = true; out.append(e); }
    }
}
