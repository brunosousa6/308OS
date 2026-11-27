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
import br.os308.shell.core.Ui;

/** Menu de aplicativos (todos os apps com LAUNCHER). Ícones carregados em segundo plano. */
public final class AppsScreen extends Screen {
    private GridLayout grid;
    private boolean loaded;

    public AppsScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Aplicativos"; }

    @Override
    protected View build() {
        ScrollView sv = new ScrollView(ui.ctx());
        grid = new GridLayout(ui.ctx());
        grid.setColumnCount(6);
        sv.addView(grid);
        return sv;
    }

    @Override
    public void onShow() {
        if (loaded) return;
        loaded = true;
        final PackageManager pm = host.getPackageManager();
        new Thread(() -> {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            final List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            Collections.sort(list, new ResolveInfo.DisplayNameComparator(pm));
            final CharSequence[] labels = new CharSequence[list.size()];
            final android.graphics.drawable.Drawable[] icons = new android.graphics.drawable.Drawable[list.size()];
            for (int k = 0; k < list.size(); k++) {
                labels[k] = list.get(k).loadLabel(pm);
                icons[k] = list.get(k).loadIcon(pm);
            }
            host.runOnUiThread(() -> {
                int cell = (grid.getWidth() > 0 ? grid.getWidth() : ui.dp(880)) / 6;
                for (int k = 0; k < list.size(); k++) {
                    final ResolveInfo ri = list.get(k);
                    if (ri.activityInfo.packageName.equals(host.getPackageName())) continue;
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
                    t.setClickable(true);
                    t.setOnClickListener(v -> Apps.start(host, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)));
                    GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                    lp.width = cell;
                    grid.addView(t, lp);
                }
            });
        }, "apps-loader").start();
    }
}
