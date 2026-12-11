package br.os308.shell.visual;

import android.content.res.Resources;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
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
import java.util.ArrayList;

/** Sonda de geometria (FE-00): percorre a árvore de views; só roda no androidTest. Executar na thread principal. */
final class VisualProbe {
    private static final int MIN_DP = 48;
    private final float density;
    private final int screenW, screenH;
    private final JSONArray small = new JSONArray(), ellipsis = new JSONArray(), outside = new JSONArray(), unlabeled = new JSONArray(), overlap = new JSONArray();
    /** Itens visíveis (texto ou interativo) para o teste de sobreposição, com o retângulo REAL ocupado na tela. */
    private final ArrayList<Item> items = new ArrayList<>();
    private int views, clickable;

    private static final class Item {
        final View view;
        final Rect rect;
        final boolean text;
        Item(View v, Rect r, boolean text) { view = v; rect = r; this.text = text; }
    }

    private VisualProbe(float density, int w, int h) { this.density = density; this.screenW = w; this.screenH = h; }

    static JSONObject run(View root, String caseId, float density, int w, int h) throws Exception {
        VisualProbe p = new VisualProbe(density, w, h);
        p.walk(root, false);
        p.findOverlaps();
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
        c.put("overlap", p.overlap.length());
        o.put("counts", c);
        o.put("small_touch_lt48dp", p.small);
        o.put("ellipsis_or_overflow", p.ellipsis);
        o.put("outside_1024x600", p.outside);
        o.put("clickable_without_label", p.unlabeled);
        o.put("overlap", p.overlap);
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
            if (!root) collect(v, loc, touch);
            if (!inScroll && !root && (loc[0] < 0 || loc[1] < 0 || loc[0] + v.getWidth() > screenW || loc[1] + v.getHeight() > screenH)) {
                outside.put(describe(v, loc));
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), scrollHere);
        }
    }

    // ---- sobreposição (seção 6.4): textos/interativos visíveis que se cobrem; pai/filho e o selo SIMULADO são ignorados ----------

    /** Interseção mínima (px) nos dois eixos: bordas que apenas encostam, ou 1-2 px de antialias, não contam. */
    private static final int MIN_OVERLAP_PX = 3;

    private void collect(View v, int[] loc, boolean touch) {
        boolean text = v instanceof TextView && hasText(((TextView) v).getText());
        if (!text && !touch) return;
        if (text && isSeal((TextView) v)) return;
        Rect r = text ? textRect((TextView) v, loc) : new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
        Rect vis = new Rect();
        if (!v.getGlobalVisibleRect(vis)) return;       // totalmente fora da janela/rolagem
        if (!r.intersect(vis) || r.width() <= 0 || r.height() <= 0) return;
        items.add(new Item(v, r, text));
    }

    /** O selo SIMULADO (chip da faixa/barra) fica por cima do conteúdo de propósito. */
    private static boolean isSeal(TextView tv) {
        return tv.getText().toString().trim().toUpperCase(java.util.Locale.ROOT).startsWith("SIMULADO");
    }

    /** Retângulo da TINTA do texto (largura da linha mais larga, alinhada pela gravidade), não da caixa inteira da view. */
    private static Rect textRect(TextView tv, int[] loc) {
        int l = loc[0] + tv.getCompoundPaddingLeft(), t = loc[1] + tv.getCompoundPaddingTop();
        int r = loc[0] + tv.getWidth() - tv.getCompoundPaddingRight(), b = loc[1] + tv.getHeight() - tv.getCompoundPaddingBottom();
        Layout lay = tv.getLayout();
        if (lay == null || r <= l || b <= t) return new Rect(l, t, Math.max(l, r), Math.max(t, b));
        float w = 0;
        for (int i = 0; i < lay.getLineCount(); i++) w = Math.max(w, lay.getLineWidth(i));
        int tw = Math.min(r - l, (int) Math.ceil(w)), th = Math.min(b - t, lay.getHeight());
        int g = tv.getGravity();
        int hg = g & Gravity.HORIZONTAL_GRAVITY_MASK, vg = g & Gravity.VERTICAL_GRAVITY_MASK;
        int x = l, y = t;
        if (hg == Gravity.CENTER_HORIZONTAL) x = l + (r - l - tw) / 2;
        else if (hg == Gravity.RIGHT || hg == Gravity.END) x = r - tw;
        if (vg == Gravity.CENTER_VERTICAL) y = t + (b - t - th) / 2;
        else if (vg == Gravity.BOTTOM) y = b - th;
        return new Rect(x, y, x + tw, y + th);
    }

    private static boolean related(View a, View b) {
        for (android.view.ViewParent p = a.getParent(); p != null; p = p.getParent()) if (p == b) return true;
        for (android.view.ViewParent p = b.getParent(); p != null; p = p.getParent()) if (p == a) return true;
        return false;
    }

    /**
     * Pares (texto|interativo) cujas áreas visíveis se cruzam por ao menos MIN_OVERLAP_PX nos dois eixos. Texto x texto e
     * interativo x interativo sempre contam; texto x interativo só quando o interativo é folha (um cartão clicável com texto POR CIMA
     * é composição normal, não colisão). Ancestral/descendente são ignorados.
     */
    private void findOverlaps() throws Exception {
        for (int i = 0; i < items.size(); i++) {
            Item a = items.get(i);
            for (int j = i + 1; j < items.size(); j++) {
                Item b = items.get(j);
                if (related(a.view, b.view)) continue;
                if (a.text != b.text && ((!a.text && a.view instanceof ViewGroup) || (!b.text && b.view instanceof ViewGroup))) continue;
                int ox = Math.min(a.rect.right, b.rect.right) - Math.max(a.rect.left, b.rect.left);
                int oy = Math.min(a.rect.bottom, b.rect.bottom) - Math.max(a.rect.top, b.rect.top);
                if (ox < MIN_OVERLAP_PX || oy < MIN_OVERLAP_PX) continue;
                JSONObject o = new JSONObject();
                int[] la = new int[2], lb = new int[2];
                a.view.getLocationOnScreen(la);
                b.view.getLocationOnScreen(lb);
                o.put("a", describe(a.view, la));
                o.put("b", describe(b.view, lb));
                o.put("overlap_px", ox + "x" + oy);
                overlap.put(o);
            }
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
