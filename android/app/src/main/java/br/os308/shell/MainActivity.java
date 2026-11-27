package br.os308.shell;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import br.os308.shell.core.Palette;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NotificationService;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.screens.AppsScreen;
import br.os308.shell.screens.AutoScreen;
import br.os308.shell.screens.BootOverlay;
import br.os308.shell.screens.DiagScreen;
import br.os308.shell.screens.EqScreen;
import br.os308.shell.screens.HomeScreen;
import br.os308.shell.screens.MusicScreen;
import br.os308.shell.screens.NavScreen;
import br.os308.shell.screens.NotificationsPanel;
import br.os308.shell.screens.QuickSettingsPanel;
import br.os308.shell.screens.SettingsScreen;
import br.os308.shell.screens.SplitScreen;
import br.os308.shell.screens.TripScreen;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.Icon;

/**
 * 308 Shell — atividade HOME única. Barra lateral (trilho) + barra de status + área de conteúdo + painéis.
 * Telas são Views construídas em código (leve para Allwinner T3 / 2 GB).
 */
public final class MainActivity extends Activity implements VehicleApi.Listener, NotificationService.Listener {
    private static boolean bootShown;

    private Prefs prefs;
    private Ui ui;
    private Palette pal;
    private final Map<String, Screen> screens = new LinkedHashMap<>();
    private final Map<String, LinearLayout> railItems = new LinkedHashMap<>();
    private FrameLayout content, overlay;
    private Screen current, panel;
    private String currentKey = "home";
    private TextView clock, date, outside, simBadge, notifCount;
    private boolean nightApplied;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            Date d = new Date();
            clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d));
            date.setText(new SimpleDateFormat("EEE, d MMM", new Locale("pt", "BR")).format(d));
            if (prefs.isNight() != nightApplied) recreate();   // modo automático dia/noite
            handler.postDelayed(this, 15_000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = new Prefs(this);
        nightApplied = prefs.isNight();
        pal = Palette.of(nightApplied);
        ui = new Ui(this, pal);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(pal.rail);
        getWindow().setNavigationBarColor(pal.rail);
        if (saved != null) currentKey = saved.getString("screen", "home");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(pal.bg);
        LinearLayout main = ui.row();
        main.setGravity(Gravity.NO_GRAVITY);
        main.addView(buildRail(), new LinearLayout.LayoutParams(ui.dp(104), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout right = ui.col();
        right.addView(buildStatusBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
        content = new FrameLayout(this);
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(16));
        right.addView(content, Ui.vweight(1));
        main.addView(right, Ui.weight(1));
        root.addView(main, Ui.fill());
        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0x99000000);
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> closePanel());
        root.addView(overlay, Ui.fill());
        setContentView(root);

        registerScreens();
        show(currentKey);
        if (!bootShown && saved == null) {
            bootShown = true;
            BootOverlay.show(this, root, ui);
        }
    }

    private void registerScreens() {
        screens.put("home", new HomeScreen(this, ui));
        screens.put("trip", new TripScreen(this, ui));
        screens.put("nav", new NavScreen(this, ui));
        screens.put("music", new MusicScreen(this, ui));
        screens.put("split", new SplitScreen(this, ui));
        screens.put("apps", new AppsScreen(this, ui));
        screens.put("auto", new AutoScreen(this, ui));
        screens.put("settings", new SettingsScreen(this, ui));
        screens.put("eq", new EqScreen(this, ui));
        screens.put("diag", new DiagScreen(this, ui));
    }

    private View buildRail() {
        LinearLayout rail = ui.col();
        rail.setBackgroundColor(pal.rail);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(0, ui.dp(10), 0, ui.dp(10));
        TextView logo = ui.text("308", 22, 0xFFFFFFFF, true);
        logo.setGravity(Gravity.CENTER);
        rail.addView(logo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(34)));
        Object[][] items = {
                {"home", "Início", Icon.Kind.HOME}, {"trip", "Carro", Icon.Kind.CAR}, {"nav", "Mapa", Icon.Kind.NAV},
                {"music", "Música", Icon.Kind.MUSIC}, {"split", "Dividida", Icon.Kind.SPLIT}, {"auto", "Auto", Icon.Kind.AUTO},
                {"apps", "Apps", Icon.Kind.APPS}, {"settings", "Ajustes", Icon.Kind.SETTINGS}};
        for (Object[] it : items) {
            final String key = (String) it[0];
            LinearLayout b = ui.col();
            b.setGravity(Gravity.CENTER);
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(new Icon((Icon.Kind) it[2], 0xFFB8C0CC));
            b.addView(iv, new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)));
            TextView t = ui.text((String) it[1], 12, 0xFFB8C0CC, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, ui.dp(3), 0, 0);
            b.addView(t);
            b.setClickable(true);
            b.setOnClickListener(v -> show(key));
            rail.addView(b, ui.margins(new LinearLayout.LayoutParams(ui.dp(88), 0, 1), 0, 2, 0, 2));
            railItems.put(key, b);
        }
        return rail;
    }

    private View buildStatusBar() {
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(20), 0, ui.dp(12), 0);
        clock = ui.text("--:--", 26, pal.text, true);
        bar.addView(clock);
        date = ui.label("");
        date.setPadding(ui.dp(12), ui.dp(6), 0, 0);
        bar.addView(date);
        simBadge = ui.chip("SIMULADO", 0xFFFFFFFF, 0xFF8E2DA8);
        simBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = ui.wrap();
        lp.leftMargin = ui.dp(16);
        bar.addView(simBadge, lp);
        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        outside = ui.text("", 18, pal.text, false);
        bar.addView(outside);
        bar.addView(iconButton(Icon.Kind.BELL, v -> openPanel(new NotificationsPanel(this, ui))), new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        notifCount = ui.chip("0", 0xFFFFFFFF, pal.accent);
        notifCount.setVisibility(View.GONE);
        bar.addView(notifCount);
        bar.addView(iconButton(Icon.Kind.QUICK, v -> openPanel(new QuickSettingsPanel(this, ui))), new LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)));
        return bar;
    }

    private View iconButton(Icon.Kind k, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(new Icon(k, pal.text));
        iv.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        iv.setClickable(true);
        iv.setOnClickListener(l);
        return iv;
    }

    public void show(String key) {
        Screen next = screens.get(key);
        if (next == null) return;
        if (current != null) current.onHide();
        content.removeAllViews();
        View v = next.view();
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        content.addView(v, Ui.fill());
        current = next;
        currentKey = key;
        for (Map.Entry<String, LinearLayout> e : railItems.entrySet()) {
            boolean on = e.getKey().equals(key) || (key.equals("eq") && e.getKey().equals("music")) || (key.equals("diag") && e.getKey().equals("trip"));
            e.getValue().setBackground(on ? ui.round(0xFF1F2733, 14) : null);
        }
        next.onShow();
        VehicleSnapshot s = VehicleApi.get().last();
        if (s != null) next.onVehicle(s);
    }

    public void openPanel(Screen p) {
        closePanel();
        panel = p;
        View v = p.view();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ui.dp(440), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        v.setClickable(true);
        overlay.addView(v, lp);
        overlay.setVisibility(View.VISIBLE);
        p.onShow();
    }

    public void closePanel() {
        if (panel != null) panel.onHide();
        panel = null;
        overlay.removeAllViews();
        overlay.setVisibility(View.GONE);
    }

    public Prefs prefs() { return prefs; }

    /** Reaplica tema (dia/noite) reconstruindo as telas. */
    public void applyTheme() { recreate(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        outside.setText(s.outsideTempC == null ? "" : Ui.fmt(s.outsideTempC, 0) + "°C  ");
        simBadge.setVisibility(s.simulated ? View.VISIBLE : View.GONE);
        if (current != null) current.onVehicle(s);
        if (panel != null) panel.onVehicle(s);
    }

    @Override
    public void onNotificationsChanged() {
        runOnUiThread(() -> {
            int n = NotificationService.items().size();
            notifCount.setText(String.valueOf(n));
            notifCount.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        VehicleApi.get().addListener(this);
        VehicleApi.get().start();
        MediaHub.get(this).start();
        ProjectionHub.get(this, prefs).active().onReturnedToShell();   // voltou de um receptor externo: estado dele é desconhecido
        NotificationService.addListener(this);
        onNotificationsChanged();
        handler.post(clockTick);
        if (current != null) current.onShow();
    }

    @Override
    protected void onPause() {
        super.onPause();
        VehicleApi.get().removeListener(this);
        NotificationService.removeListener(this);
        handler.removeCallbacks(clockTick);
        if (current != null) current.onHide();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("screen", currentKey);
    }

    @Override
    public void onBackPressed() {
        // HOME: "voltar" fecha painéis e retorna ao início, nunca sai do launcher
        if (panel != null) closePanel();
        else if (!"home".equals(currentKey)) show("home");
        else if (!BuildConfig.IS_LAUNCHER) finish();   // flavor eval: app comum, "voltar" sai
    }
}
