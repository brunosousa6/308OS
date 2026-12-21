package br.os308.shell.screens;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Shortcuts;
import br.os308.shell.core.Ui;
import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPresence;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.StateLine;

/** Menu de aplicativos (todos os apps com LAUNCHER). Ícones carregados em segundo plano. */
public final class AppsScreen extends Screen {
    private GridLayout grid;
    private StateLine state;
    private boolean loaded;
    private TextView autoSub;
    private final UsbPresence.Listener usbListener = m -> updateAuto();
    private final Runnable usbAttach = () -> UsbPresence.get(host).attach(usbListener);   // leitura passiva da lista USB (atalho Android Auto)

    public AppsScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Aplicativos"; }

    @Override
    protected View build() {
        ScrollView sv = new ScrollView(ui.ctx());
        grid = new GridLayout(ui.ctx());
        grid.setColumnCount(5);
        sv.addView(grid);
        android.widget.FrameLayout fl = new android.widget.FrameLayout(ui.ctx());
        fl.addView(br.os308.shell.widget.ScrollHint.wrap(ui, sv), Ui.fill());
        grid.setPadding(0, 0, 0, ui.dp(40));
        state = StateLine.of(ui, StateLine.Variant.LOADING, null, null);
        fl.addView(state, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return fl;
    }

    @Override
    public void onShow() {
        grid.postDelayed(usbAttach, br.os308.shell.core.Motion.AFTER_SWITCH_MS);   // F18: IPC fora do quadro da troca
        if (loaded) return;
        loaded = true;
        final PackageManager pm = host.getPackageManager();
        final int px = ui.dp(64);
        new Thread(() -> {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            final List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            Collections.sort(list, new ResolveInfo.DisplayNameComparator(pm));
            for (int k = 0; k < list.size(); k++)   // Play Store logo após o Android Auto
                if ("com.android.vending".equals(list.get(k).activityInfo.packageName)) { list.add(0, list.remove(k)); break; }
            final CharSequence[] labels = new CharSequence[list.size()];
            final android.graphics.drawable.Drawable[] icons = new android.graphics.drawable.Drawable[list.size()];
            for (int k = 0; k < list.size(); k++) {
                labels[k] = list.get(k).loadLabel(pm);
                icons[k] = AppIcons.load(pm, list.get(k), px);
            }
            host.runOnUiThread(() -> {
                int cell = (grid.getWidth() > 0 ? grid.getWidth() : ui.dp(960)) / 5;
                GridLayout.LayoutParams alp = new GridLayout.LayoutParams();
                alp.width = cell - ui.dp(12);
                alp.setMargins(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
                alp.setGravity(Gravity.FILL_VERTICAL);
                grid.addView(autoTile(), alp);   // atalho integrado; a entrada crua do HUR abaixo é omitida (mesma ação)
                for (int k = 0; k < list.size(); k++) {
                    final ResolveInfo ri = list.get(k);
                    if (ri.activityInfo.packageName.equals(host.getPackageName()) || ri.activityInfo.packageName.equals(Apps.HUR)) continue;
                    LinearLayout t = ui.col();
                    t.setGravity(Gravity.CENTER);
                    t.setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(12));
                    ImageView iv = new ImageView(ui.ctx());
                    iv.setImageDrawable(icons[k]);
                    t.addView(iv, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
                    TextView tv = ui.text(labels[k], 14, ui.p.text, false);
                    tv.setGravity(Gravity.CENTER);
                    tv.setMaxLines(2);
                    t.addView(tv, ui.margins(ui.matchW(), 0, 8, 0, 0));
                    style(t);
                    t.setClickable(true);
                    t.setOnClickListener(v -> Apps.start(host, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)));
                    t.setOnLongClickListener(v -> { pinShortcut(ri.activityInfo.packageName); return true; });   // segurar = fixar na Início
                    GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                    lp.width = cell - ui.dp(12);
                    lp.setMargins(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
                    lp.setGravity(Gravity.FILL_VERTICAL);
                    grid.addView(t, lp);
                }
                int shown = grid.getChildCount() - 1;   // sem o atalho do Android Auto
                if (shown <= 0) state.set(StateLine.Variant.EMPTY, "Nenhum aplicativo", "Nenhum app com ícone de lançador instalado");
                else state.setVisibility(View.GONE);
                br.os308.shell.core.Motion.enter(grid, 0, 0);
            });
        }, "apps-loader").start();
    }

    /** "Android Auto": abre o Headunit Reloaded pela activity de launcher; sem o app, texto honesto e toque inofensivo. */
    private View autoTile() {
        LinearLayout t = ui.col();
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(6), ui.dp(12), ui.dp(6), ui.dp(12));
        ImageView iv = new ImageView(ui.ctx());
        iv.setImageDrawable(new Icon(Icon.Kind.AUTO, ui.p.accent));
        iv.setBackground(ui.round(br.os308.shell.core.Palette.withAlpha(ui.p.accent, 34), 14));   // mesmo formato de tile dos ícones dos apps
        iv.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        t.addView(iv, new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        TextView tv = ui.text("Android Auto", 14, ui.p.text, true);
        tv.setGravity(Gravity.CENTER);
        t.addView(tv, ui.margins(ui.matchW(), 0, 8, 0, 0));
        autoSub = ui.label("");
        autoSub.setTextSize(13);
        autoSub.setGravity(Gravity.CENTER);
        autoSub.setMaxLines(2);
        t.addView(autoSub, ui.matchW());
        style(t);
        t.setClickable(true);
        t.setOnClickListener(v -> host.show("auto"));   // campo 2026-12-04: abrir o HUR roubava o USB do motor embutido
        updateAuto();
        return t;
    }

    /** Segurar um app o fixa nos atalhos da Início (máx. {@link Shortcuts#MAX}); a edição completa fica em Ajustes. */
    private void pinShortcut(String pkg) {
        java.util.List<String> cur = host.prefs().shortcuts();
        String id = Shortcuts.appId(pkg);
        String msg;
        if (cur.contains(id)) msg = "Já está nos atalhos da Início";
        else if (cur.size() >= Shortcuts.MAX) msg = "Atalhos cheios (máx. " + Shortcuts.MAX + "): remova um em Ajustes";
        else { host.prefs().setShortcuts(Shortcuts.add(cur, id)); msg = "Fixado nos atalhos da Início"; }
        android.widget.Toast.makeText(host, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void style(LinearLayout t) {
        t.setBackground(ui.cardBg(ui.p.surface));
        Ui.press(t);
    }

    private void updateAuto() {
        if (autoSub != null) autoSub.setText(UsbPhone.subtitle(Apps.installed(host, Apps.HUR), UsbPresence.get(host).mode()));
    }

    @Override public void onHide() {
        grid.removeCallbacks(usbAttach);
        UsbPresence.get(host).detach(usbListener);
    }
}
