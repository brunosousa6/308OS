package br.os308.shell.screens.diag;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.keys.KeyEventLog;
import br.os308.shell.keys.KeyEventReceiver;
import br.os308.shell.keys.WheelControl;
import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelProfileStore;
import br.os308.shell.keys.WheelRouteCoordinator.Decision;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.ScrollHint;

/**
 * Volante (WH-17): abas Botões, Aprender, Perfis e Diagnóstico. Botões e Perfis editam o
 * {@link WheelProfileStore}; Aprender usa a sessão de aprendizado e trava no modo condução (UX/01); Diagnóstico só lê.
 */
public final class WheelControlScreen extends Screen {
    private static final int TAB_BUTTONS = 0, TAB_LEARN = 1, TAB_PROFILES = 2, TAB_DIAG = 3;
    private static final String[] TAB_NAMES = {"Botões", "Aprender", "Perfis", "Diagnóstico"};
    private static final long CONFIRM_MS = 5000L;
    private static final int MAX_DIAG_ROWS = 20;

    private static final LogicalKey[] EDIT_KEYS = {LogicalKey.NEXT, LogicalKey.PREVIOUS, LogicalKey.PLAY_PAUSE,
            LogicalKey.PLAY, LogicalKey.PAUSE};
    private static final LogicalKey[] NATIVE_KEYS = {LogicalKey.VOLUME_UP, LogicalKey.VOLUME_DOWN, LogicalKey.MUTE,
            LogicalKey.CALL, LogicalKey.ENDCALL};
    private static final Role[] SOURCES = {Role.AA, Role.FM, Role.BT_NATIVE, Role.LOCAL};
    private static final String[] SOURCE_NAMES = {"AA", "Rádio FM", "Bluetooth", "Mídia local"};
    private static final String[] GESTURES = {WheelProfileStore.GESTURE_SHORT, WheelProfileStore.GESTURE_DOUBLE,
            WheelProfileStore.GESTURE_MULTI, WheelProfileStore.GESTURE_LONG};
    private static final String[] GESTURE_NAMES = {"Curto", "Duplo", "Múltiplo", "Longo"};
    /** Opções do seletor; índice 0 = sem vínculo próprio (ausente do perfil). */
    private static final String[] ACTIONS = {null, WheelProfileStore.ACTION_NONE, "NEXT", "PREVIOUS", "PLAY_PAUSE", "PLAY", "PAUSE"};

    private LinearLayout root;
    private LinearLayout content;
    private final TextView[] tabButtons = new TextView[4];
    private WheelLearnPanel learn;
    private int tab = TAB_BUTTONS;
    private int sourceIdx;
    private boolean shown;
    private Map<WheelProfileStore.BindingKey, String> draft;
    private String statusText = "";
    private boolean restoreArmed;
    private final Runnable disarm = () -> { restoreArmed = false; if (tab == TAB_PROFILES) renderTab(); };

    public WheelControlScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Volante"; }

    @Override
    protected View build() {
        root = ui.col();
        root.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        LinearLayout tabs = ui.row();
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView b = ui.button(TAB_NAMES[i], i == tab, v -> selectTab(idx));
            ui.scaleText(b, 16);
            b.setPadding(ui.dp(8), b.getPaddingTop(), ui.dp(8), b.getPaddingBottom());
            tabButtons[i] = b;
            tabs.addView(b, ui.margins(w(1), 0, 0, i == 3 ? 0 : 8, 0));
        }
        root.addView(tabs, ui.margins(new LinearLayout.LayoutParams(-1, -2), 0, 0, 0, 8));
        TextView seal = ui.chip("Longo e múltiplo aguardam homologação no carro (WH-22)", ui.p.bg, ui.p.warn);
        seal.setTextSize(12);
        root.addView(seal, ui.margins(ui.wrap(), 0, 0, 0, 8));
        content = ui.col();
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(content);
        root.addView(ScrollHint.wrap(ui, sv), Ui.vweight(1));
        learn = new WheelLearnPanel(ui, host::driveActive);
        renderTab();
        return root;
    }

    private void selectTab(int idx) {
        if (idx == tab) return;
        if (tab == TAB_LEARN && learn != null) learn.onHide();
        tab = idx;
        restoreArmed = false;
        for (int i = 0; i < tabButtons.length; i++) ui.setPrimary(tabButtons[i], i == tab);
        renderTab();
    }

    @Override public void onShow() {
        shown = true;
        if (content != null) renderTab();
    }

    @Override public void onHide() {
        shown = false;
        if (learn != null) learn.onHide();
        if (root != null) root.removeCallbacks(disarm);
    }

    @Override public void onVehicle(VehicleSnapshot s) {
        if (content == null) return;
        if (tab == TAB_DIAG) renderTab();   // decisões recentes a ~1 Hz
        else if (tab == TAB_LEARN) learn.onDrive(host.driveActive());   // UX/01: trava ao dirigir
    }

    private static LinearLayout.LayoutParams w(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    private WheelProfileStore store() {
        WheelControl w = WheelControl.get();
        return w == null ? null : w.profileStore();
    }

    private void renderTab() {
        if (content == null) return;
        content.removeAllViews();
        WheelProfileStore st = store();
        if (st == null && tab != TAB_LEARN) {
            content.addView(ui.body("Volante não inicializado: sem perfil para exibir."));
            return;
        }
        switch (tab) {
            case TAB_BUTTONS: renderButtons(st); break;
            case TAB_LEARN:
                content.addView(learn.view(), ui.matchW());
                if (shown) learn.onShow();
                break;
            case TAB_PROFILES: renderProfiles(st); break;
            default: renderDiag(); break;
        }
    }

    // ---------------------------------------------------------------- Botões

    private void ensureDraft(WheelProfileStore st) {
        if (draft == null) draft = new LinkedHashMap<>(st.current().bindings);
    }

    private boolean dirty(WheelProfileStore st) {
        return draft != null && !draft.equals(st.current().bindings);
    }

    private void renderButtons(WheelProfileStore st) {
        ensureDraft(st);
        LinearLayout src = ui.row();
        src.addView(ui.label("Fonte:"), ui.margins(ui.wrap(), 0, 0, 10, 0));
        for (int i = 0; i < SOURCES.length; i++) {
            final int idx = i;
            TextView b = ui.button(SOURCE_NAMES[i], i == sourceIdx, v -> { sourceIdx = idx; renderTab(); });
            ui.scaleText(b, 15);
            src.addView(b, ui.margins(ui.wrap(), 0, 0, 8, 0));
        }
        content.addView(src, ui.margins(ui.matchW(), 0, 0, 0, 8));
        if (SOURCES[sourceIdx] == Role.FM || SOURCES[sourceIdx] == Role.BT_NATIVE) {
            content.addView(ui.label("Nesta fonte o rádio/Bluetooth nativo mantém as teclas (NATIVE_MEDIA_OWNER); o vínculo é só guardado."),
                    ui.margins(ui.matchW(), 0, 0, 0, 8));
        }
        content.addView(headerRow(), ui.margins(ui.matchW(), 0, 0, 0, 4));
        for (LogicalKey k : EDIT_KEYS) content.addView(keyRow(k), ui.margins(ui.matchW(), 0, 0, 0, 6));
        for (LogicalKey k : NATIVE_KEYS) content.addView(lockedRow(k), ui.margins(ui.matchW(), 0, 0, 0, 6));

        LinearLayout act = ui.row();
        boolean d = dirty(st);
        TextView save = ui.button(d ? "Salvar perfil" : "Sem alterações", d, v -> saveDraft());
        save.setEnabled(d);
        TextView discard = ui.button("Descartar", false, v -> { draft = null; statusText = "Alterações descartadas."; renderTab(); });
        discard.setEnabled(d);
        act.addView(save, ui.margins(ui.wrap(), 0, 4, 12, 0));
        act.addView(discard, ui.margins(ui.wrap(), 0, 4, 12, 0));
        content.addView(act, ui.matchW());
        if (!statusText.isEmpty()) content.addView(ui.label(statusText), ui.margins(ui.matchW(), 0, 6, 0, 0));
    }

    private View headerRow() {
        LinearLayout r = ui.row();
        r.addView(cellLabel("Botão", 1.3f));
        for (String g : GESTURE_NAMES) r.addView(cellLabel(g, 1f), ui.margins(w(1f), 3, 0, 3, 0));
        return r;
    }

    private TextView cellLabel(String s, float w) {
        TextView t = ui.label(s);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(w(w));
        return t;
    }

    private View keyRow(LogicalKey k) {
        LinearLayout r = ui.row();
        TextView name = ui.body(WheelLearnPanel.label(k));
        name.setLayoutParams(w(1.3f));
        r.addView(name);
        for (int g = 0; g < GESTURES.length; g++) {
            final WheelProfileStore.BindingKey bk = new WheelProfileStore.BindingKey(k, GESTURES[g], SOURCES[sourceIdx]);
            final boolean dbl = GESTURES[g].equals(WheelProfileStore.GESTURE_DOUBLE);
            final TextView cell = ui.button(actionText(draft.get(bk), dbl), false, null);
            ui.scaleText(cell, 14);
            cell.setMinHeight(ui.dp(48));
            cell.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
            cell.setOnClickListener(v -> { cycle(bk); renderTab(); });
            r.addView(cell, ui.margins(w(1f), 3, 0, 3, 0));
        }
        return r;
    }

    private View lockedRow(LogicalKey k) {
        LinearLayout r = ui.row();
        TextView name = ui.body(WheelLearnPanel.label(k));
        name.setLayoutParams(w(1.3f));
        r.addView(name);
        TextView seal = ui.chip("nativo · não remapeável", ui.p.textDim, ui.p.surface2);
        seal.setGravity(Gravity.CENTER);
        seal.setMinHeight(ui.dp(48));
        r.addView(seal, w(4f));
        return r;
    }

    private static String actionText(String action, boolean dbl) {
        if (action == null) return dbl ? "= curto" : "—";
        switch (action) {
            case WheelProfileStore.ACTION_NONE: return "Nenhuma";
            case "NEXT": return "Próxima";
            case "PREVIOUS": return "Anterior";
            case "PLAY_PAUSE": return "Play/Pausa";
            case "PLAY": return "Play";
            case "PAUSE": return "Pausa";
            default: return action;
        }
    }

    private void cycle(WheelProfileStore.BindingKey bk) {
        String cur = draft.get(bk);
        int idx = 0;
        for (int i = 0; i < ACTIONS.length; i++) {
            if (ACTIONS[i] == null ? cur == null : ACTIONS[i].equals(cur)) { idx = i; break; }
        }
        String next = ACTIONS[(idx + 1) % ACTIONS.length];
        if (next == null) draft.remove(bk); else draft.put(bk, next);
    }

    private void saveDraft() {
        WheelProfileStore st = store();
        if (st == null || draft == null) return;
        try {
            WheelProfileStore.Profile p = st.save(draft);
            draft = null;
            statusText = "Perfil salvo: versão " + p.version + ".";
        } catch (IllegalArgumentException e) {
            statusText = "Recusado: " + e.getMessage();
        }
        renderTab();
    }

    // ---------------------------------------------------------------- Perfis

    private void renderProfiles(WheelProfileStore st) {
        content.addView(ui.title("Versão atual: " + st.currentVersion()), ui.margins(ui.matchW(), 0, 0, 0, 6));
        content.addView(ui.label("Vínculos no perfil: " + st.current().bindings.size()), ui.margins(ui.matchW(), 0, 0, 0, 6));
        if (st.lastLoadError() != null) {
            content.addView(ui.chip("Perfil salvo inválido, usando o original: " + st.lastLoadError(), ui.p.bg, ui.p.bad),
                    ui.margins(ui.wrap(), 0, 0, 0, 8));
        }
        if (dirty(st)) {
            content.addView(ui.label("Há alterações não salvas na aba Botões; voltar a uma versão as descarta."),
                    ui.margins(ui.matchW(), 0, 0, 0, 8));
        }
        content.addView(ui.body("Histórico (até " + WheelProfileStore.MAX_HISTORY + " versões anteriores)"),
                ui.margins(ui.matchW(), 0, 4, 0, 6));
        List<Integer> hist = st.availableRollbackVersions();
        if (hist.isEmpty()) content.addView(ui.label("Nenhuma versão anterior."), ui.margins(ui.matchW(), 0, 0, 0, 8));
        for (Integer v : hist) {
            final int version = v.intValue();
            LinearLayout r = ui.row();
            TextView t = ui.body("Versão " + version);
            t.setLayoutParams(w(1f));
            r.addView(t);
            r.addView(ui.button("Voltar a esta", false, x -> {
                WheelProfileStore s2 = store();
                boolean ok = s2 != null && s2.rollback(version);
                draft = null;
                statusText = ok ? "Voltou para a versão " + version + "." : "Versão " + version + " indisponível.";
                renderTab();
            }), ui.wrap());
            content.addView(r, ui.margins(ui.matchW(), 0, 0, 0, 6));
        }
        TextView restore = ui.button(restoreArmed ? "Toque de novo para confirmar (5 s)" : "Restaurar original",
                restoreArmed, v -> onRestoreTap());
        content.addView(restore, ui.margins(ui.wrap(), 0, 12, 0, 6));
        content.addView(ui.label("Original = comportamento vc102 (AA, toque curto). A versão atual vai para o histórico."),
                ui.matchW());
        if (!statusText.isEmpty()) content.addView(ui.label(statusText), ui.margins(ui.matchW(), 0, 8, 0, 0));
    }

    private void onRestoreTap() {
        WheelProfileStore st = store();
        if (st == null) return;
        if (!restoreArmed) {
            restoreArmed = true;
            root.removeCallbacks(disarm);
            root.postDelayed(disarm, CONFIRM_MS);
            renderTab();
            return;
        }
        root.removeCallbacks(disarm);
        restoreArmed = false;
        WheelProfileStore.Profile p = st.restoreFactory();
        draft = null;
        statusText = "Original restaurado como versão " + p.version + ".";
        renderTab();
    }

    // ------------------------------------------------------------ Diagnóstico

    private void renderDiag() {
        content.addView(ui.label(DiagFormat.bridgeState(host.prefs().getBool("wheel_typed_bridge", true)) + " · "
                + DiagFormat.WHEEL_TWO_TAPS_NOTE), ui.margins(ui.matchW(), 0, 0, 0, 8));
        List<Decision> all = WheelControl.recentDecisions();
        Map<String, Integer> drops = new LinkedHashMap<>();
        for (Decision d : all) {
            if (d.motivoDescarte != null) {
                Integer n = drops.get(d.motivoDescarte);
                drops.put(d.motivoDescarte, n == null ? 1 : n + 1);
            }
        }
        KeyEventLog log = KeyEventReceiver.log();
        StringBuilder c = new StringBuilder("Decisões: ").append(all.size()).append(" · descartes por motivo:");
        if (drops.isEmpty()) c.append(" nenhum");
        for (Map.Entry<String, Integer> e : drops.entrySet()) c.append(' ').append(e.getKey()).append('=').append(e.getValue());
        if (log != null) c.append(" · eventos: ").append(log.total()).append(" · descartados por taxa: ").append(log.rateDropped());
        content.addView(ui.body(c.toString()), ui.margins(ui.matchW(), 0, 0, 0, 8));

        TextView export = ui.button("Exportar JSON", false, v -> exportJson());
        content.addView(export, ui.margins(ui.wrap(), 0, 0, 0, 8));
        if (!statusText.isEmpty()) content.addView(ui.label(statusText), ui.margins(ui.matchW(), 0, 0, 0, 8));

        if (all.isEmpty()) {
            content.addView(ui.label("Nenhuma decisão de volante ainda."));
            return;
        }
        content.addView(ui.label("origem · tecla · gesto → destino · latência · motivo · provenance"), ui.margins(ui.matchW(), 0, 0, 0, 4));
        int from = Math.max(0, all.size() - MAX_DIAG_ROWS);
        for (int i = all.size() - 1; i >= from; i--) {
            content.addView(ui.body(row(all.get(i))), ui.margins(ui.matchW(), 0, 0, 0, 3));
        }
    }

    private static String row(Decision d) {
        return d.origem + " · " + d.logicalKey + " · " + d.gesto.type + " → " + d.destino + " · "
                + d.latenciaMs + " ms · " + (d.motivoDescarte == null ? "-" : d.motivoDescarte)
                + " · " + d.gesto.firstEvent.provenance;   // UX/01: FIELD vs REPLAY
    }

    private static String toJson(List<Decision> all) {
        StringBuilder b = new StringBuilder("{\"schema\":\"wheel_diag/1\",\"decisions\":[");
        for (int i = 0; i < all.size(); i++) {
            Decision d = all.get(i);
            if (i > 0) b.append(',');
            b.append("{\"origem\":\"").append(d.origem).append("\",\"tecla\":\"").append(d.logicalKey)
                    .append("\",\"gesto\":\"").append(d.gesto.type).append("\",\"destino\":\"").append(d.destino)
                    .append("\",\"latenciaMs\":").append(d.latenciaMs).append(",\"motivo\":")
                    .append(d.motivoDescarte == null ? "null" : "\"" + d.motivoDescarte + "\"")
                    .append(",\"provenance\":\"").append(d.gesto.firstEvent.provenance).append("\"}");
        }
        return b.append("]}").toString();
    }

    private void exportJson() {
        final String json = toJson(WheelControl.recentDecisions());
        statusText = "Exportando…";
        renderTab();
        new Thread(() -> {
            String msg;
            try {
                File folder = host.getExternalFilesDir("exports");
                if (folder == null) throw new IOException("Armazenamento externo indisponível");
                File f = new File(folder, "wheel_diag_" + SystemClock.elapsedRealtime() + ".json");
                FileOutputStream out = new FileOutputStream(f);
                try {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                    out.getFD().sync();
                } finally {
                    out.close();
                }
                msg = "Exportado para " + f.getAbsolutePath();
            } catch (IOException | SecurityException e) {
                msg = "Falha na exportação: " + e.getMessage();
            }
            final String result = msg;
            host.runOnUiThread(() -> { statusText = result; if (shown && tab == TAB_DIAG) renderTab(); });
        }, "308-exportar-volante").start();
    }
}
