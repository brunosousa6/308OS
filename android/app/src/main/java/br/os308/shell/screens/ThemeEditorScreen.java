package br.os308.shell.screens;

import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.BrandPack;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Screen;
import br.os308.shell.core.ThemeSpec;
import br.os308.shell.core.ThemeStore;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.HeroMetrics;

/**
 * Editor do tema (Ajustes → Aparência): presets, cores (HSV + alfa), forma, textos, abas, cartões, métricas do hero e
 * logo, com pré-visualização ao vivo, "Aplicar", "Restaurar padrão" e Exportar/Importar theme.json. Edita uma CÓPIA;
 * só "Aplicar" grava e reconstrói o Shell. Ajustes continua acessível (engrenagem fixa) mesmo se o tema ocultar abas.
 */
public final class ThemeEditorScreen extends Screen {
    private ThemeSpec w;                 // cópia de trabalho
    private LinearLayout controls, previewBox;
    private TextView status;
    private String pickKey;              // cor em edição
    private final int[] hsvA = new int[4];
    private final java.util.Map<String, View> swatches = new java.util.HashMap<>();
    private final java.util.Map<String, TextView> hexLabels = new java.util.HashMap<>();

    public ThemeEditorScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Aparência"; }

    @Override
    protected View build() {
        w = host.theme().copy();
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        controls = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(controls);
        root.addView(sv, ui.margins(Ui.weight(1.5f), 0, 0, 12, 0));

        LinearLayout right = ui.col();
        previewBox = ui.col();
        right.addView(previewBox, ui.matchW());
        status = ui.text("", 14, ui.p.textDim, false);
        right.addView(status, ui.margins(ui.matchW(), 10, 8, 0, 0));
        LinearLayout r1 = ui.row();
        TextView apply = ui.button("Aplicar", true, v -> {
            ThemeStore.save(host.prefs(), w);
            host.applyTheme();
        });
        TextView reset = ui.button("Restaurar padrão", false, v -> {
            ThemeStore.reset(host.prefs());
            host.applyTheme();
        });
        LinearLayout r2 = ui.row();
        TextView exp = ui.button("Exportar", false, v -> export());
        TextView imp = ui.button("Importar", false, v -> importTheme());
        TextView[] bs = {apply, reset, exp, imp};
        for (TextView b : bs) { b.setMinHeight(ui.dp(64)); ui.scaleText(b, 16); b.setPadding(ui.dp(8), 0, ui.dp(8), 0); }
        r1.addView(apply, Ui.weight(1));
        r1.addView(reset, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        r2.addView(exp, Ui.weight(1));
        r2.addView(imp, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        right.addView(r1, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 6, 0, 0));
        right.addView(r2, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));
        ScrollView rsv = new ScrollView(ui.ctx());
        rsv.addView(right);
        root.addView(rsv, Ui.weight(1));
        rebuild();
        return root;
    }

    private void export() {
        List<String> ok = ThemeStore.export(host, w);
        status.setText(ok.isEmpty() ? "Falha ao exportar (sem diretório gravável)." : "Exportado em:\n" + join(ok));
    }

    private void importTheme() {
        ThemeSpec t = ThemeStore.importFrom(host);
        if (t == null) {
            status.setText("Nenhum theme.json válido em:\n" + join(dirNames()));
            return;
        }
        w = t;
        status.setText("Importado (" + t.problems.size() + " ajuste(s) corrigido(s)). Toque em Aplicar.");
        rebuild();
    }

    private List<String> dirNames() {
        List<String> l = new java.util.ArrayList<>();
        for (java.io.File f : ThemeStore.dirs(host)) l.add(new java.io.File(f, ThemeStore.FILE).getPath());
        return l;
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() > 0 ? "\n" : "").append(s);
        return b.toString();
    }

    private LinearLayout section(String title) {
        LinearLayout c = ui.card();
        c.addView(ui.title(title));
        controls.addView(c, ui.margins(ui.matchW(), 0, 0, 0, 10));
        return c;
    }

    private void rebuild() {
        controls.removeAllViews();
        swatches.clear();
        hexLabels.clear();
        preview();

        if (host.theme().isCockpitV2()) cockpitColors();

        LinearLayout pre = section("Presets");
        LinearLayout pr = ui.row();
        for (String name : ThemeSpec.PRESETS) {
            TextView b = ui.button(name, name.equals(w.name), v -> { w = ThemeSpec.preset(name); pickKey = null; rebuild(); });
            b.setMinHeight(ui.dp(64));
            ui.scaleText(b, 16);
            pr.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        pre.addView(pr, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));

        // Layout da Início: troca de um toque, sem tocar nas demais preferências do tema (V04: V2 -> Clássico -> V2 sem perda)
        LinearLayout lay = section("Layout da Início");
        lay.addView(ui.label("Clássico: foto grande à esquerda e cartões à direita. Cockpit V2: painel instrumental (velocímetro, ECO, DESDE A PARTIDA e serviços). A troca é imediata e reversível; atalhos, abas e cores do tema são mantidos."));
        LinearLayout lr = ui.row();
        String[][] opts = {{ThemeSpec.LAYOUT_CLASSIC, "Clássico"}, {ThemeSpec.LAYOUT_V2, "Cockpit V2"}};
        for (String[] o : opts) {
            TextView b = ui.button(o[1], o[0].equals(w.layout), v -> {
                if (o[0].equals(host.theme().layout)) return;
                ThemeSpec cur = host.theme().copy();   // só o layout muda; edições pendentes do editor não são aplicadas
                cur.layout = o[0];
                ThemeStore.save(host.prefs(), cur);
                host.applyTheme();
            });
            b.setMinHeight(ui.dp(64));
            ui.scaleText(b, 16);
            lr.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        lay.addView(lr, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));

        boolean night = ui.p.night;
        LinearLayout col = section("Cores (" + (night ? "noite" : "dia") + ")");
        col.addView(ui.label("Toque numa cor para editar. O modo dia/noite segue o tema atual do Shell."));
        for (String k : ThemeSpec.COLOR_KEYS) col.addView(colorRow(k, night), ui.margins(ui.matchW(), 0, 6, 0, 0));
        if (pickKey != null) col.addView(picker(night), ui.margins(ui.matchW(), 0, 10, 0, 0));

        LinearLayout sh = section("Forma e fonte");
        sh.addView(slider("Raio dos cantos (dp)", 6, 32, w.radiusDp, v -> { w.radiusDp = v; preview(); }));
        sh.addView(slider("Espessura da borda (0,1 dp)", 0, 30, Math.round(w.borderDp * 10), v -> { w.borderDp = v / 10f; preview(); }));
        sh.addView(slider("Intensidade do brilho (%)", 0, 100, Math.round(w.glow * 100), v -> { w.glow = v / 100f; preview(); }));
        sh.addView(slider("Escala da fonte (%)", 85, 120, Math.round(w.fontScale * 100), v -> { w.fontScale = v / 100f; preview(); }));

        LinearLayout tx = section("Textos");
        String[][] fields = {{"brand", "Marca (barra superior)"}, {"home_title", "Título do Início"}, {"car_title", "Título de Veículo"},
                {"split_title", "Título da tela dividida"}, {"sim_label", "Rótulo de simulação"}};
        for (String[] f : fields) tx.addView(textField(f[0], f[1]), ui.margins(ui.matchW(), 0, 6, 0, 0));

        LinearLayout tb = section("Abas da navegação (Ajustes fica sempre na engrenagem)");
        for (String id : ThemeSpec.TAB_IDS) tb.addView(orderRow(w.tabs, id, tabName(id), ThemeSpec.TAB_IDS, ThemeSpec.MAX_TABS), ui.margins(ui.matchW(), 0, 4, 0, 0));

        LinearLayout cd = section("Cartões do Início (só no Clássico)");
        for (String id : ThemeSpec.HOME_CARDS) cd.addView(orderRow(w.homeCards, id, cardName(id), ThemeSpec.HOME_CARDS, 3), ui.margins(ui.matchW(), 0, 4, 0, 0));
        LinearLayout cs = section("Cartões da tela dividida (Mapa)");
        for (String id : ThemeSpec.SPLIT_CARDS) cs.addView(orderRow(w.splitCards, id, cardName(id), ThemeSpec.SPLIT_CARDS, 3), ui.margins(ui.matchW(), 0, 4, 0, 0));

        LinearLayout hm = section("Métricas do hero (só no Clássico; toque para trocar)");
        LinearLayout hr = ui.row();
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView b = ui.button(HeroMetrics.label(w.heroMetrics.get(i)), false, v -> cycleMetric(idx));
            b.setMinHeight(ui.dp(64));
            ui.scaleText(b, 15);
            hr.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        hm.addView(hr, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));

        LinearLayout lg = section("Logo e pacote de marca");
        lg.addView(toggle("Logo na barra superior", w.logoTopbar, b -> w.logoTopbar = b));
        lg.addView(toggle("Logo na abertura", w.logoBoot, b -> w.logoBoot = b));
        lg.addView(toggle("Logo no Sobre", w.logoAbout, b -> w.logoAbout = b));
        lg.addView(toggle("Logo no Início", w.logoHome, b -> w.logoHome = b));
        BrandPack bp = BrandPack.get();
        lg.addView(ui.label("Pacote de marca local: " + (bp.hasPhotos() ? "fotos encontradas" : "sem fotos (desenho neutro)") + " · " + (bp.logo() != null ? "logo ok" : "sem logo")
                + " · " + (bp.bytes() / 1024) + " KB em bitmaps\nPasta: " + brandDir()), ui.margins(ui.matchW(), 6, 6, 0, 0));
    }

    /** Cor do cockpit: um toque aplica na hora e mantém o layout, as abas e os textos (os presets voltariam ao Clássico). */
    private void cockpitColors() {
        LinearLayout c = section("Cor do cockpit");
        LinearLayout r = ui.row();
        String cur = host.theme().cockpitColor();
        for (String name : ThemeSpec.COCKPIT_COLORS) {
            TextView b = ui.button(name, false, v -> {
                if (name.equals(host.theme().cockpitColor())) return;
                ThemeSpec t = host.theme().copy();   // edições pendentes do editor não são aplicadas
                t.tintCockpit(name);
                ThemeStore.save(host.prefs(), t);
                host.applyTheme();
            });
            int sw = ThemeSpec.cockpitSwatch(name);
            boolean on = name.equals(cur);
            b.setMinHeight(ui.dp(64));
            ui.scaleText(b, 16);
            b.setTextColor(on ? ThemeSpec.contrast(sw, 0xFF000000) >= ThemeSpec.contrast(sw, 0xFFFFFFFF) ? 0xFF10151C : 0xFFFFFFFF : sw);
            b.setBackground(ui.cardBg(on ? sw : Palette.withAlpha(sw, 0x24)));
            b.setContentDescription("Cor do cockpit: " + name + (on ? ", em uso" : ""));
            r.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
        }
        c.addView(r, ui.margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 8, 0, 0));
    }

    private String brandDir() {
        List<java.io.File> d = BrandPack.dirs(host);
        return d.isEmpty() ? "-" : d.get(0).getPath();
    }

    private static String tabName(String id) {
        switch (id) {
            case "home": return "Início";
            case "history": return "Viagens";
            case "trip": return "Carro";
            case "nav": return "Mapa";
            case "music": return "Mídia";
            case "apps": return "Apps";
            case "auto": return "Android Auto";
            case "eq": return "Som";
            case "diag": return "Diagnóstico";
            default: return "Ajustes";
        }
    }

    private static String cardName(String id) {
        switch (id) {
            case "nav": return "Mapa";
            case "media": return "Mídia";
            case "auto": return "Android Auto";
            case "map": return "Mapa";
            default: return "Carro";
        }
    }

    private void cycleMetric(int idx) {
        List<String> all = java.util.Arrays.asList(ThemeSpec.METRICS);
        String cur = w.heroMetrics.get(idx);
        int i = all.indexOf(cur);
        for (int k = 1; k <= all.size(); k++) {
            String next = all.get((i + k) % all.size());
            if (!w.heroMetrics.contains(next)) { w.heroMetrics.set(idx, next); break; }
        }
        rebuild();
    }

    // ------------------------------------------------------------------ pré-visualização ao vivo
    private void preview() {
        previewBox.removeAllViews();
        Palette p = Palette.of(w, ui.p.night);
        Ui pu = new Ui(ui.ctx(), p, w);
        LinearLayout c = pu.card();
        c.setBackground(pu.cardBg(Palette.withAlpha(p.bgTop, 255)));
        LinearLayout inner = pu.card();
        inner.addView(pu.text(w.text("home_title"), 26, p.text, true));
        inner.addView(pu.text(w.text("sim_label"), 15, p.textDim, false));
        inner.addView(pu.text("Porta do motorista aberta", 15, p.warn, true), pu.margins(pu.matchW(), 0, 6, 0, 0));
        LinearLayout row = pu.row();
        TextView ok = pu.chip("OK", 0xFFFFFFFF, p.ok);
        TextView bad = pu.chip("Alerta", 0xFFFFFFFF, p.bad);
        row.addView(ok);
        row.addView(bad, pu.margins(pu.wrap(), 8, 0, 0, 0));
        inner.addView(row, pu.margins(pu.matchW(), 0, 8, 0, 0));
        TextView b = pu.button("Navegar", true, null);
        b.setMinHeight(pu.dp(64));
        inner.addView(b, pu.margins(pu.matchW(), 0, 10, 0, 0));
        c.addView(inner);
        c.setPadding(pu.dp(10), pu.dp(10), pu.dp(10), pu.dp(10));
        previewBox.addView(c, ui.matchW());
    }

    // ------------------------------------------------------------------ cores
    private View colorRow(String key, boolean night) {
        LinearLayout r = ui.row();
        r.setClickable(true);
        r.setOnClickListener(v -> { pickKey = key.equals(pickKey) ? null : key; rebuild(); });
        View sw = new View(ui.ctx());
        sw.setBackground(ui.cardBg(w.colors(night).get(key)));
        r.addView(sw, new LinearLayout.LayoutParams(ui.dp(56), ui.dp(30)));
        TextView t = ui.text(colorName(key) + "   " + ThemeSpec.colorString(w.colors(night).get(key)), 16, key.equals(pickKey) ? ui.p.accent : ui.p.text, key.equals(pickKey));
        t.setPadding(ui.dp(14), 0, 0, 0);
        r.addView(t);
        swatches.put(key, sw);
        hexLabels.put(key, t);
        return r;
    }

    private static String colorName(String k) {
        switch (k) {
            case "bg_top": return "Fundo (topo)";
            case "bg_bottom": return "Fundo (base)";
            case "card": return "Cartão";
            case "border": return "Borda";
            case "text": return "Texto";
            case "text_dim": return "Texto secundário";
            case "accent": return "Destaque";
            case "accent_text": return "Texto sobre destaque";
            case "warn": return "Alerta (laranja)";
            case "ok": return "OK";
            case "bad": return "Erro";
            case "glow": return "Brilho";
            default: return "Barras";
        }
    }

    private View picker(boolean night) {
        LinearLayout box = ui.col();
        int c = w.colors(night).get(pickKey);
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsvA[0] = Math.round(hsv[0]);
        hsvA[1] = Math.round(hsv[1] * 100);
        hsvA[2] = Math.round(hsv[2] * 100);
        hsvA[3] = c >>> 24;
        String[] names = {"Matiz", "Saturação", "Brilho (valor)", "Opacidade"};
        int[] max = {360, 100, 100, 255};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            box.addView(slider(names[i], 0, max[i], hsvA[i], v -> {
                hsvA[idx] = v;
                int col = Color.HSVToColor(hsvA[3], new float[] {hsvA[0] % 360, hsvA[1] / 100f, hsvA[2] / 100f});
                w.colors(night).put(pickKey, col);
                if (swatches.get(pickKey) != null) swatches.get(pickKey).setBackground(ui.cardBg(col));   // lista acompanha o seletor
                if (hexLabels.get(pickKey) != null) hexLabels.get(pickKey).setText(colorName(pickKey) + "   " + ThemeSpec.colorString(col));
                preview();
            }));
        }
        box.addView(ui.button("Fechar seletor", false, v -> { pickKey = null; rebuild(); }), ui.margins(ui.matchW(), 0, 6, 0, 0));
        return box;
    }

    // ------------------------------------------------------------------ controles genéricos
    private interface IntSink { void set(int v); }

    private interface BoolSink { void set(boolean b); }

    private View slider(String label, int min, int max, int value, IntSink sink) {
        LinearLayout box = ui.col();
        final TextView t = ui.label(label + ": " + value);
        box.addView(t);
        SeekBar sb = new SeekBar(ui.ctx());
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setMinimumHeight(ui.dp(64));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                t.setText(label + ": " + (p + min));
                if (fromUser) sink.set(p + min);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sb, ui.matchW());
        box.setPadding(0, ui.dp(4), 0, ui.dp(2));
        return box;
    }

    private View textField(String key, String label) {
        LinearLayout box = ui.col();
        box.addView(ui.label(label));
        EditText e = new EditText(ui.ctx());
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setTextColor(ui.p.text);
        ui.scaleText(e, 17);
        e.setText(w.text(key));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String v = s.toString().trim();
                if (!v.isEmpty()) w.texts.put(key, v.length() > 40 ? v.substring(0, 40) : v);   // vazio é ignorado: o rótulo de simulação nunca some
                preview();
            }
        });
        box.addView(e, ui.matchW());
        return box;
    }

    private View toggle(String label, boolean on, BoolSink sink) {
        final boolean[] v = {on};
        TextView b = ui.button(label + ": " + (on ? "ligado" : "desligado"), on, null);
        b.setMinHeight(ui.dp(64));
        ui.scaleText(b, 15);
        b.setOnClickListener(x -> {
            v[0] = !v[0];
            sink.set(v[0]);
            b.setText(label + ": " + (v[0] ? "ligado" : "desligado"));
            b.setBackground(v[0] ? ui.round(ui.p.accent, 14) : ui.cardBg(ui.p.surface2));
            b.setTextColor(v[0] ? ui.p.accentText : ui.p.text);
        });
        LinearLayout.LayoutParams lp = ui.matchW();
        lp.topMargin = ui.dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    /** Linha de ordem/visibilidade: nome · ▲ ▼ · liga/desliga (regras em ThemeSpec.move/toggle). */
    private View orderRow(List<String> list, String id, String name, String[] allowed, int max) {
        LinearLayout r = ui.row();
        boolean on = list.contains(id);
        TextView n = ui.text((on ? (list.indexOf(id) + 1) + ".  " : "–  ") + name, 16, on ? ui.p.text : ui.p.textDim, on);
        r.addView(n, Ui.weight(1));
        TextView up = ui.button("▲", false, v -> { if (ThemeSpec.move(list, id, -1)) rebuild(); });
        TextView dn = ui.button("▼", false, v -> { if (ThemeSpec.move(list, id, 1)) rebuild(); });
        TextView tg = ui.button(on ? "Ocultar" : "Mostrar", on, v -> {
            if (ThemeSpec.toggle(list, id, allowed, max)) rebuild();
            else status.setText("Não é possível: mínimo 1 item, máximo " + max + ".");
        });
        for (TextView b : new TextView[] {up, dn, tg}) { b.setMinHeight(ui.dp(64)); ui.scaleText(b, 14); b.setPadding(ui.dp(10), 0, ui.dp(10), 0); }
        up.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        dn.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        r.addView(up, ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 0, 0, 6, 0));
        r.addView(dn, ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 0, 0, 6, 0));
        r.addView(tg, new LinearLayout.LayoutParams(ui.dp(104), ui.dp(64)));
        return r;
    }
}
