package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.DemoScenarios;
import br.os308.shell.core.DemoState;
import br.os308.shell.core.Motion;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.DemoTripState;
import br.os308.shell.vehicle.ManualSimSource;
import br.os308.shell.vehicle.SimCommands;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Painel de simulação MANUAL (somente flavor eval; BuildConfig.SIM_PANEL). Alimenta a MESMA Vehicle API usada em
 * produção, pela fonte {@link ManualSimSource} (sempre SIMULADO, rótulo persistente). Não aciona hardware e não
 * escreve em carro/MCU. Cada toque força uma leitura imediata (VehicleApi.refreshNow) para o popup reagir já.
 */
public final class SimPanelScreen extends Screen {
    private interface TriSetter { void set(Boolean v); }

    private TextView state;
    private final Integer[] sensors = new Integer[8];
    private final TextView[] sensorBtn = new TextView[8];

    public SimPanelScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Painel SIMULADO"; }

    private ManualSimSource src() { return VehicleApi.get().manual(); }

    /** Garante que a fonte manual está ativa antes de qualquer alteração. */
    private ManualSimSource use() {
        ManualSimSource m = src();
        if (m != null && VehicleApi.get().active() != m) VehicleApi.get().select(ManualSimSource.ID);
        return m;
    }

    private void done() {
        VehicleApi.get().refreshNow();
        refreshState();
    }

    private void refreshState() {
        boolean on = src() != null && VehicleApi.get().active() == src();
        state.setText(on ? "Fonte ativa: simulação manual (SIMULADO). Mudanças entram na Vehicle API."
                : "Fonte ativa: " + VehicleApi.get().active().description() + ". Toque em qualquer controle (ou em Ativar) para usar a simulação manual.");
    }

    private TextView btn(String label, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        b.setMinHeight(ui.dp(44));
        b.setTextSize(15);
        return b;
    }

    /** Linha rótulo + [Ligar][Desligar][?]; "?" = valor desconhecido/indisponível (nunca fechado/apagado). */
    private LinearLayout tri(String label, String on, String off, TriSetter set) {
        LinearLayout r = ui.row();
        TextView l = ui.text(label, 17, ui.p.text, false);
        r.addView(l, Ui.weight(1.4f));
        r.addView(btn(on, v -> { use(); set.set(Boolean.TRUE); done(); }), ui.margins(Ui.weight(1), 0, 0, 6, 0));
        r.addView(btn(off, v -> { use(); set.set(Boolean.FALSE); done(); }), ui.margins(Ui.weight(1), 0, 0, 6, 0));
        r.addView(btn("?", v -> { use(); set.set(null); done(); }), ui.margins(new LinearLayout.LayoutParams(ui.dp(52), ViewGroupLP.WRAP), 0, 0, 0, 0));
        return r;
    }

    private LinearLayout numRow(String label, String[] names, final Float[] values, boolean rpm) {
        LinearLayout r = ui.row();
        r.addView(ui.text(label, 17, ui.p.text, false), Ui.weight(1.6f));
        for (int i = 0; i < names.length; i++) {
            final Float v = values[i];
            r.addView(btn(names[i], x -> {
                ManualSimSource m = use();
                if (m != null) { if (rpm) m.setRpm(v); else m.setSpeedKmh(v); }
                done();
            }), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        }
        return r;
    }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        LinearLayout head = ui.row();
        head.addView(ui.title("Painel de simulação"), Ui.weight(1));
        head.addView(ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8));
        left.addView(head, ui.matchW());
        state = ui.label("");
        left.addView(state, ui.margins(ui.matchW(), 0, 4, 0, 6));
        LinearLayout act = ui.row();
        act.addView(btn("Ativar manual", v -> { use(); done(); }), ui.margins(Ui.weight(1), 0, 0, 6, 0));
        act.addView(btn("Linha de base", v -> {
            ManualSimSource m = use();
            if (m != null) m.baseline();
            for (int i = 0; i < 8; i++) { sensors[i] = 0; sensorText(i); }
            done();
        }), ui.margins(Ui.weight(1), 0, 0, 6, 0));
        act.addView(btn("Reset", v -> {
            ManualSimSource m = use();
            if (m != null) m.reset();
            for (int i = 0; i < 8; i++) { sensors[i] = null; sensorText(i); }
            done();
        }), Ui.weight(1));
        left.addView(act, ui.matchW());
        buildDemoSection(left);
        left.addView(ui.title("Aberturas"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        ManualSimSource.Door[] doors = ManualSimSource.Door.values();
        for (ManualSimSource.Door d : doors) {
            String name = Opening.values()[d.ordinal()].label;
            left.addView(tri(name, "Abrir", "Fechar", v -> { ManualSimSource m = src(); if (m != null) m.setDoor(d, v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        }
        left.addView(tri("Tampa traseira", "Abrir", "Fechar", v -> { ManualSimSource m = src(); if (m != null) m.setTailgate(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(tri("Capô", "Abrir", "Fechar", v -> { ManualSimSource m = src(); if (m != null) m.setHood(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(tri("Todas as portas", "Abrir", "Fechar", v -> { ManualSimSource m = src(); if (m != null) m.setAllDoors(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(tri("Todas (portas+tampa+capô)", "Abrir", "Fechar", v -> { ManualSimSource m = src(); if (m != null) m.setAllOpenings(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        ScrollView sl = new ScrollView(ui.ctx());
        sl.addView(left);
        root.addView(sl, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout right = ui.card();
        right.addView(ui.title("Luzes"));
        right.addView(tri("Faróis", "Ligar", "Apagar", v -> { ManualSimSource m = src(); if (m != null) m.setHeadlights(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(tri("Seta esquerda", "Ligar", "Apagar", v -> { ManualSimSource m = src(); if (m != null) m.setTurnLeft(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(tri("Seta direita", "Ligar", "Apagar", v -> { ManualSimSource m = src(); if (m != null) m.setTurnRight(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.title("Dinâmica"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        right.addView(numRow("Velocidade", new String[] {"0", "5", "30", "60", "?"}, new Float[] {0f, 5f, 30f, 60f, null}, false), ui.matchW());
        right.addView(numRow("RPM", new String[] {"0", "800", "2500", "?"}, new Float[] {0f, 800f, 2500f, null}, true), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(tri("Ré", "Ativa", "Inativa", v -> { ManualSimSource m = src(); if (m != null) m.setReverse(v); }), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.title("Sensores (nível; toque cicla ?→0→1→2→3→4)"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        String[] names = {"F1", "F2", "F3", "F4", "T1", "T2", "T3", "T4"};
        LinearLayout sr1 = ui.row(), sr2 = ui.row();
        for (int i = 0; i < 8; i++) {
            final int idx = i;
            sensorBtn[i] = btn("", v -> cycle(idx));
            sensorText(i, names[i]);
            (i < 4 ? sr1 : sr2).addView(sensorBtn[i], ui.margins(Ui.weight(1), 0, 0, 4, 0));
        }
        right.addView(sr1, ui.matchW());
        right.addView(sr2, ui.margins(ui.matchW(), 0, 4, 0, 0));
        LinearLayout all = ui.row();
        all.addView(ui.text("Todos", 17, ui.p.text, false), Ui.weight(1.2f));
        String[] an = {"0", "1", "2", "3", "4", "?"};
        for (String a : an) {
            all.addView(btn(a, v -> {
                Integer lv = "?".equals(a) ? null : Integer.valueOf(a);
                ManualSimSource m = use();
                if (m != null) m.setAllParking(lv);
                for (int i = 0; i < 8; i++) { sensors[i] = lv; sensorText(i); }
                done();
            }), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        }
        right.addView(all, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.title("Falhas de dados"), ui.margins(ui.matchW(), 0, 12, 0, 4));
        LinearLayout f = ui.row();
        f.addView(btn("Perda de comunicação", v -> toggleLoss()), ui.margins(Ui.weight(1), 0, 0, 6, 0));
        f.addView(btn("Dados stale", v -> toggleStale()), Ui.weight(1));
        right.addView(f, ui.matchW());
        right.addView(ui.label("Somente laboratório (eval). Nada é escrito no carro; o rótulo SIMULADO é permanente."), ui.margins(ui.matchW(), 0, 10, 0, 0));
        ScrollView sr = new ScrollView(ui.ctx());
        sr.addView(right);
        root.addView(sr, Ui.weight(1));
        return root;
    }

    // ---- Cenários de demonstração (Cockpit V3): tudo SIMULADO, só em memória; nunca grava banco real -----------------------------

    private TextView demoState;

    private void buildDemoSection(LinearLayout left) {
        LinearLayout head = ui.row();
        head.addView(ui.title("Cenários de demonstração"), Ui.weight(1));
        head.addView(ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8));
        left.addView(head, ui.margins(ui.matchW(), 0, 12, 0, 4));
        demoState = ui.label("");
        left.addView(demoState, ui.margins(ui.matchW(), 0, 0, 0, 4));
        LinearLayout row = null;
        for (int i = 0; i < DemoScenarios.ALL.length; i++) {
            final String id = DemoScenarios.ALL[i];
            if (i % 2 == 0) {
                row = ui.row();
                left.addView(row, ui.margins(ui.matchW(), 0, 0, 0, 4));
            }
            TextView b = btn(DemoScenarios.label(id), v -> runDemo(id));
            b.setMinHeight(ui.dp(48));
            b.setMinWidth(ui.dp(48));
            row.addView(b, ui.margins(Ui.weight(1), 0, 0, 4, 0));
        }
        left.addView(ui.label("Split AA: precisa da projeção Android Auto conectada; no AVD abre a tela Auto com a viagem simulada preparada."),
                ui.margins(ui.matchW(), 0, 4, 0, 0));
        refreshDemoState();
    }

    private void refreshDemoState() {
        if (demoState == null) return;
        demoState.setText(DemoState.active() || DemoTripState.active()
                ? "Demonstração ativa (SIMULADO): " + DemoState.scenario() + (DemoState.lightMotion() ? " · modo leve" : "")
                : "Nenhuma demonstração ativa. Cada botão muda só a sua parte; combine à vontade.");
    }

    /** Aplica o cenário: memória (mídia/leve/viagem), veículo simulado (SimCommands) e, se pedido, abre outra tela. */
    private void runDemo(String id) {
        if (DemoScenarios.AA_ART.equals(id) || DemoScenarios.PLAYING.equals(id) || DemoScenarios.PAUSED.equals(id)) {
            ensureFixtureArt(path -> applyDemo(DemoScenarios.plan(id, path, System.currentTimeMillis())));
        } else {
            applyDemo(DemoScenarios.plan(id, null, System.currentTimeMillis()));
        }
    }

    private void applyDemo(DemoScenarios.Plan p) {
        if (p == null) return;
        DemoScenarios.applyMemory(p);
        ManualSimSource m = src();
        if (p.clear) {
            if (m != null) m.reset();
            Motion.setLight(host.prefs().lightEffects());   // volta à preferência real do usuário, não a "false"
        } else if (p.setLight) {
            Motion.setLight(p.light);
        }
        if (!p.clear && p.sim != null && m != null) {
            use();
            SimCommands.apply(m, p.sim);
        }
        VehicleApi.get().refreshNow();
        refreshState();
        refreshDemoState();
        if (p.openScreen != null) host.show(p.openScreen);
    }

    private interface PathCb { void done(String path); }

    /**
     * Capa de FIXTURE: bitmap 256x256 desenhado em código (gradiente e formas; não é capa de artista real), gravado como o :aa grava:
     * cacheDir/aa_art/&lt;hash&gt;.png (nome por hash da chave da faixa, nunca o título), via arquivo temporário + rename. Fora da thread principal.
     * Se falhar, devolve null e o cenário vira "sem capa" (honesto).
     */
    private void ensureFixtureArt(final PathCb cb) {
        final android.content.Context c = ui.ctx();
        new Thread(() -> {
            String path = null;
            try {
                java.io.File dir = new java.io.File(c.getCacheDir(), "aa_art");
                if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new java.io.IOException("sem aa_art");
                String key = br.os308.shell.widget.AaMediaUi.trackKey(DemoScenarios.TITLE, DemoScenarios.ARTIST, DemoScenarios.DURATION_SEC);
                java.io.File f = new java.io.File(dir, "demo-" + key + ".png");
                if (!f.isFile() || f.length() == 0) {
                    android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
                    android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    pt.setShader(new android.graphics.LinearGradient(0, 0, 256, 256, 0xFF1F6FEB, 0xFF8E2DA8, android.graphics.Shader.TileMode.CLAMP));
                    cv.drawRect(0, 0, 256, 256, pt);
                    pt.setShader(null);
                    pt.setColor(0x55FFFFFF);
                    cv.drawCircle(128, 128, 84, pt);
                    pt.setColor(0x88000000);
                    cv.drawCircle(128, 128, 36, pt);
                    pt.setColor(0xFFFFFFFF);
                    cv.drawCircle(128, 128, 8, pt);
                    java.io.File tmp = new java.io.File(dir, f.getName() + ".tmp");
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
                    }
                    bmp.recycle();
                    if (!tmp.renameTo(f)) throw new java.io.IOException("rename");
                }
                path = f.getCanonicalPath();
            } catch (java.io.IOException | RuntimeException e) {
                path = null;
            }
            final String result = path;
            host.runOnUiThread(() -> cb.done(result));
        }, "demo-fixture-art").start();
    }

    private static final String[] SNAMES ={"F1", "F2", "F3", "F4", "T1", "T2", "T3", "T4"};

    private void sensorText(int i) { sensorText(i, SNAMES[i]); }

    private void sensorText(int i, String name) {
        if (sensorBtn[i] != null) sensorBtn[i].setText(name + ": " + (sensors[i] == null ? "?" : String.valueOf(sensors[i])));
    }

    private void cycle(int i) {
        Integer next = sensors[i] == null ? Integer.valueOf(0) : (sensors[i] >= VehicleSnapshot.Parking.MAX_LEVEL ? null : Integer.valueOf(sensors[i] + 1));
        sensors[i] = next;
        sensorText(i);
        ManualSimSource m = use();
        if (m != null) m.setParking(ManualSimSource.Sector.values()[i], next);
        done();
    }

    private void toggleLoss() {
        ManualSimSource m = use();
        if (m != null) m.setCommLoss(!m.isCommLoss());
        done();
    }

    private void toggleStale() {
        ManualSimSource m = use();
        if (m != null) m.setStale(!m.isStale());
        done();
    }

    @Override public void onShow() { refreshState(); }

    private static final class ViewGroupLP { static final int WRAP = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; }
}
