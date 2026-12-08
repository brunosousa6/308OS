package br.os308.shell.visual;

import android.content.res.Resources;
import android.graphics.Paint;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Sonda de geometria (FE-00): percorre a árvore de views; só roda no androidTest. Executar na thread principal. */
final class VisualProbe {
    private static final int MIN_DP = 48;
    private final float density;
    private final int screenW, screenH;
    private final JSONArray small = new JSONArray(), ellipsis = new JSONArray(), outside = new JSONArray(), unlabeled = new JSONArray();
    private int views, clickable;

    private VisualProbe(float density, int w, int h) { this.density = density; this.screenW = w; this.screenH = h; }

    static JSONObject run(View root, String caseId, float density, int w, int h) throws Exception {
        VisualProbe p = new VisualProbe(density, w, h);
        p.walk(root, false);
        JSONObject o = new JSONObject();
        o.put("case", caseId);
        o.put("screen_px", w + "x" + h);
        o.put("density", density);
        o.put("views", p.views);
        o.put("clickable_visible", p.clickable);
        JSONObject c = new JSONObject();
        c.put("small_touch_lt48dp", p.small.length());
        c.put("ellipsis_or_overflow", p.ellipsis.length());
        c.put("outside_1024x600", p.outside.length());
        c.put("clickable_without_label", p.unlabeled.length());
        o.put("counts", c);
        o.put("small_touch_lt48dp", p.small);
        o.put("ellipsis_or_overflow", p.ellipsis);
        o.put("outside_1024x600", p.outside);
        o.put("clickable_without_label", p.unlabeled);
        return o;
    }

    private void walk(View v, boolean inScroll) throws Exception {
        views++;
        boolean visible = v.isShown() && v.getWidth() > 0 && v.getHeight() > 0 && v.getAlpha() > 0f;
        boolean scrollHere = inScroll || v instanceof ScrollView || v instanceof HorizontalScrollView || v instanceof AbsListView;
        if (visible) {
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            boolean root = v.getParent() == null || !(v.getParent() instanceof View);
            boolean touch = v.isClickable() || (v.isFocusable() && v.isEnabled() && !(v instanceof ViewGroup));
            if (touch && !root) {
                clickable++;
                float wd = v.getWidth() / density, hd = v.getHeight() / density;
                if (wd < MIN_DP || hd < MIN_DP) small.put(describe(v, loc));
                CharSequence txt = v instanceof TextView ? ((TextView) v).getText() : null;
                boolean hasText = txt != null && txt.toString().trim().length() > 0;
                if (!hasText && !hasText(v.getContentDescription()) && !hasChildText(v)) unlabeled.put(describe(v, loc));
            }
            if (v instanceof TextView) {
                TextView tv = (TextView) v;
                if (textProblem(tv)) ellipsis.put(describe(v, loc));
            }
            if (!inScroll && !root && (loc[0] < 0 || loc[1] < 0 || loc[0] + v.getWidth() > screenW || loc[1] + v.getHeight() > screenH)) {
                outside.put(describe(v, loc));
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), scrollHere);
        }
    }

    private static boolean hasText(CharSequence s) { return s != null && s.toString().trim().length() > 0; }

    private static boolean hasChildText(View v) {
        if (v instanceof TextView) return hasText(((TextView) v).getText());
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.isShown() && (hasText(c.getContentDescription()) || hasChildText(c))) return true;
            }
        }
        return false;
    }

    private static boolean textProblem(TextView tv) {
        Layout l = tv.getLayout();
        CharSequence t = tv.getText();
        if (l == null || t == null || t.length() == 0) return false;
        for (int i = 0; i < l.getLineCount(); i++) if (l.getEllipsisCount(i) > 0) return true;
        int avail = tv.getWidth() - tv.getTotalPaddingLeft() - tv.getTotalPaddingRight();
        if (l.getLineCount() == 1 && avail > 0) {
            Paint p = tv.getPaint();
            return p.measureText(t, 0, t.length()) > avail + 1f;
        }
        return false;
    }

    private JSONObject describe(View v, int[] loc) throws Exception {
        JSONObject o = new JSONObject();
        o.put("class", v.getClass().getSimpleName());
        String id = "";
        if (v.getId() != View.NO_ID) {
            try { id = v.getResources().getResourceEntryName(v.getId()); } catch (Resources.NotFoundException e) { id = "#" + v.getId(); }
        }
        o.put("id", id);
        if (v instanceof TextView) o.put("text", trunc(((TextView) v).getText()));
        o.put("desc", trunc(v.getContentDescription()));
        if (v.getTag() != null) o.put("tag", trunc(String.valueOf(v.getTag())));
        o.put("icon", v instanceof ImageView);
        o.put("x_dp", r(loc[0] / density));
        o.put("y_dp", r(loc[1] / density));
        o.put("w_dp", r(v.getWidth() / density));
        o.put("h_dp", r(v.getHeight() / density));
        return o;
    }

    private static double r(float f) { return Math.round(f * 10f) / 10.0; }

    private static String trunc(CharSequence s) {
        if (s == null) return "";
        String t = s.toString().replace('\n', ' ');
        return t.length() > 40 ? t.substring(0, 40) : t;
    }
}
