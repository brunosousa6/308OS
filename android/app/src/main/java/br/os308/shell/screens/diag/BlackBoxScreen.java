package br.os308.shell.screens.diag;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.diagnostics.BlackBoxStorage;
import br.os308.shell.diagnostics.CrashLog;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.widget.AskPanel;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.ScrollHint;

/** Consulta local da coleta persistente. Todas as leituras e alterações de arquivos vão ao worker. */
public final class BlackBoxScreen extends Screen {
    private static final int TIMELINE_LIMIT = 12;
    private static final long MIB = 1024L * 1024;
    private TextView usage, status;
    private LinearLayout rows, detail, crashes;
    private boolean shown, loading;
    private String selected;
    private AskPanel askPanel;

    public BlackBoxScreen(MainActivity host, Ui ui) { super(host, ui); }

    /** Painel de confirmação próprio (C35): criado na primeira pergunta; recriado junto com a tela (tema). */
    private AskPanel askPanel() {
        if (askPanel == null) askPanel = new AskPanel(host, ui);
        return askPanel;
    }

    @Override public String title() { return "Caixa-preta"; }

    /** Ícone com rótulo acessível e alvo de 48 dp para os atalhos. */
    public static TextView failureChip(MainActivity host, Ui ui) {
        TextView chip = Ui.labelIcon(ui.chip("⚠", ui.dimOnChip(), ui.p.surface2), "Registrar falha");
        Ui.minTouch(chip, ui.ctx());
        chip.setGravity(Gravity.CENTER);
        ui.scaleText(chip, 16);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> requestFailure(host,
                message -> host.notice(message)));
        return chip;
    }

    /** Marca o momento da falha e avisa na tela (Controles rápidos e Início clássica). */
    public static void markFailure(MainActivity host) { requestFailure(host, host::notice); }

    private static void requestFailure(MainActivity host, Consumer<String> feedback) {
        DiagnosticsHub hub = DiagnosticsHub.peek();
        if (hub != null && hub.reversing()) return;
        boolean queued = DiagnosticsHub.registerFailure(ok -> host.runOnUiThread(() -> {
            DiagnosticsHub current = DiagnosticsHub.peek();
            if (!host.isDestroyed() && current != null && !current.reversing()) {
                feedback.accept(ok ? "Falha registrada. Coleta de até 60 s após o registro."
                        : "Registro indisponível agora. Aguarde um minuto ou verifique o armazenamento.");
            }
        }));
        if (!queued) feedback.accept("Caixa-preta indisponível agora.");
    }

    @Override protected View build() {
        LinearLayout side = ui.card();
        side.addView(ui.section("Registro"), ui.matchW());
        side.addView(ui.button("Registrar falha", true, v -> requestFailure(host, message -> {
            status.setText(message);
            load();
        })), ui.margins(ui.matchW(), 0, 10, 0, 0));
        status = ui.label("");
        ui.scaleText(status, 15);
        side.addView(status, ui.margins(ui.matchW(), 0, 6, 0, 0));
        side.addView(ui.section("Coleta"), ui.margins(ui.matchW(), 0, 10, 0, 6));
        final DiagnosticsHub hub = DiagnosticsHub.peek();
        final Ui.ToggleRow[] consent = new Ui.ToggleRow[1];
        consent[0] = ui.toggleRow("Permitir detalhes técnicos", null, hub != null && hub.consent(), v -> {
            if (hub == null) return;
            hub.setConsent(!consent[0].on());
            consent[0].set(hub.consent());
        });
        consent[0].view.setEnabled(hub != null);
        consent[0].view.setAlpha(hub != null ? 1f : 0.4f);
        side.addView(consent[0].view, ui.matchW());
        usage = ui.label("");
        side.addView(usage, ui.margins(ui.matchW(), 0, 6, 0, 8));
        side.addView(ui.label("A coleta básica guarda horários e tipos de eventos. A opção inclui detalhes técnicos redigidos nos incidentes locais. "
                + "A exportação contém horários, tipos e fontes. Áudio, vídeo, contatos e mensagens ficam fora da coleta."), ui.matchW());

        LinearLayout list = ui.card();
        list.addView(ui.section("Incidentes"), ui.margins(ui.matchW(), 0, 0, 0, 6));
        rows = ui.col();
        list.addView(rows, ui.matchW());
        detail = ui.col();
        list.addView(detail, ui.matchW());

        list.addView(ui.section("Fechamentos do app"), ui.margins(ui.matchW(), 0, 14, 0, 6));
        crashes = ui.col();
        list.addView(crashes, ui.matchW());

        LinearLayout body = ui.row();
        body.setGravity(Gravity.TOP);
        body.addView(side, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        body.addView(list, ui.margins(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f), 12, 0, 0, 0));
        ScrollView scroll = new ScrollView(ui.ctx());
        scroll.setFillViewport(true);
        scroll.addView(body);
        return ScrollHint.wrap(ui, scroll);
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            load();
            rows.postDelayed(this, 2_000L);
        }
    };

    @Override public void onShow() { shown = true; refresh.run(); loadCrashes(); }

    /** Lista lida fora da thread principal; tocar abre os detalhes num popup. */
    private void loadCrashes() {
        new Thread(() -> {
            List<CrashLog.Entry> all = CrashLog.list();
            host.runOnUiThread(() -> {
                if (!shown) return;
                crashes.removeAllViews();
                if (all.isEmpty()) crashes.addView(ui.label("Nenhum fechamento registrado."), ui.matchW());
                for (int i = 0; i < Math.min(all.size(), 5); i++) {
                    CrashLog.Entry e = all.get(i);
                    crashes.addView(ui.menuRow(date(e.atMs) + " · " + e.title, v -> showCrash(e)), ui.matchW());
                }
            });
        }, "crash-list").start();
    }

    private void showCrash(CrashLog.Entry e) {
        if (host.driveActive()) return;
        TextView t = ui.label(e.text.substring(Math.min(e.text.length(), e.title.length())).trim());   // o título do popup já é a primeira linha
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        ScrollView s = new ScrollView(ui.ctx());
        s.addView(t);
        LinearLayout box = ui.col();
        box.addView(s, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(230)));
        askPanel().ask(e.title, date(e.atMs), "Registrar falha", "Fechar", box, false, () -> markFailure(host));
    }
    @Override public void onHide() { shown = false; rows.removeCallbacks(refresh); if (askPanel != null) askPanel.dismiss(); }   // C35: painel não sobrevive à tela

    private void load() {
        DiagnosticsHub hub = DiagnosticsHub.peek();
        if (hub == null || loading) return;
        loading = true;
        hub.onIo(() -> {
            List<Entry> entries = entries(hub);
            long normal = bytesIn(new File(hub.root(), "normal"));
            long incidents = 0;
            for (Entry entry : entries) incidents += entry.bytes;
            final String disk = String.format(Locale.getDefault(), "Normal %.1f / %d MiB   ·   Incidentes %.1f / %d MiB",
                    normal / (double) MIB, BlackBoxStorage.MAX_NORMAL_BYTES / MIB,
                    incidents / (double) MIB, BlackBoxStorage.MAX_INCIDENT_BYTES / MIB);
            host.runOnUiThread(() -> {
                loading = false;
                if (!shown) return;
                Ui.setTextIfChanged(usage, disk);
                updateRows(entries);
            });
        });
    }

    private void updateRows(List<Entry> entries) {
        if (entries.isEmpty()) {
            if (rows.getChildCount() == 0 || rows.getChildAt(0).getTag() != null) {
                rows.removeAllViews();
                rows.addView(ui.empty(Icon.Kind.BOX, "Nenhum incidente registrado.",
                        "Toque em Registrar falha quando algo der errado."), ui.matchW());
            }
        } else {
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                TextView row;
                if (i >= rows.getChildCount() || !entry.id.equals(rows.getChildAt(i).getTag())) {
                    if (i < rows.getChildCount()) rows.removeViewAt(i);
                    row = ui.button("", false, v -> showDetail(entry.id));
                    row.setTag(entry.id);
                    rows.addView(row, i, ui.margins(ui.matchW(), 0, 3, 0, 3));
                } else {
                    row = (TextView) rows.getChildAt(i);
                }
                Ui.setTextIfChanged(row, date(entry.wall) + " · " + triggerName(entry.trigger) + " · " + statusName(entry.status)
                        + String.format(Locale.getDefault(), " · %.1f KiB", entry.bytes / 1024.0));
            }
            while (rows.getChildCount() > entries.size()) rows.removeViewAt(rows.getChildCount() - 1);
        }
    }

    private boolean allowed(DiagnosticsHub hub) { return !host.driveActive() && !hub.reversing(); }

    private void showDetail(String id) {
        DiagnosticsHub hub = DiagnosticsHub.peek();
        if (hub == null || !allowed(hub)) return;
        selected = id;
        hub.onIo(() -> {
            Entry entry = find(hub, id);
            String timeline = entry == null ? "" : timeline(entry);
            host.runOnUiThread(() -> {
                if (!shown || !id.equals(selected) || !allowed(hub)) return;
                detail.removeAllViews();
                if (entry == null) {
                    status.setText("Incidente indisponível.");
                    load();
                    return;
                }
                detail.addView(ui.section(triggerName(entry.trigger) + " · " + statusName(entry.status)), ui.margins(ui.matchW(), 0, 12, 0, 6));
                detail.addView(ui.body("Provável correlação\n" + entry.correlation()), ui.matchW());
                detail.addView(ui.details("Linha do tempo (técnico)", () -> {
                    TextView t = ui.label("Gatilho " + entry.trigger + " · estado " + entry.status + "\n" + timeline);
                    t.setTypeface(android.graphics.Typeface.MONOSPACE);
                    return t;
                }), ui.matchW());
                LinearLayout actions = ui.row();
                TextView export = ui.button("Exportar ZIP", false, v -> export(hub, id));
                export.setEnabled(!"corrupt".equals(entry.status));
                actions.addView(export, Ui.weight(1));
                TextView remove = ui.button("Apagar", false, v -> confirmDelete(hub, id));
                remove.setEnabled(!"open".equals(entry.status));
                actions.addView(remove, ui.margins(Ui.weight(1), 8, 0, 0, 0));
                detail.addView(actions, ui.matchW());
                detail.post(() -> {
                    if (shown && allowed(hub) && id.equals(selected)) {
                        detail.requestRectangleOnScreen(new android.graphics.Rect(0, 0, detail.getWidth(), detail.getHeight()), false);
                    }
                });
            });
        });
    }

    /** Apagar é a ação que NÃO volta: o painel próprio exige "segure para confirmar" (C35). */
    private void confirmDelete(DiagnosticsHub hub, String id) {
        if (!allowed(hub)) return;
        askPanel().ask("Apagar incidente", "O incidente sai do armazenamento local e não dá para desfazer.",
                "Apagar", "Cancelar", null, true, () -> {
                    if (!allowed(hub)) return;
                    hub.onIo(() -> {
                        Entry entry = find(hub, id);
                        boolean deleted = entry != null && !hub.reversing()
                                && !"open".equals(entry.status) && delete(entry);
                        host.runOnUiThread(() -> {
                            if (!shown) return;
                            if (deleted && id.equals(selected)) {
                                detail.removeAllViews();
                                selected = null;
                            }
                            status.setText(deleted ? "Incidente apagado." : "Não foi possível apagar o incidente.");
                            load();
                        });
                    });
                });
    }

    private void export(DiagnosticsHub hub, String id) {
        if (!allowed(hub)) return;
        status.setText("Exportando…");
        hub.onIo(() -> {
            File result = null;
            try {
                Entry entry = find(hub, id);
                if (entry != null && !hub.reversing() && !"corrupt".equals(entry.status)) {
                    File dir = host.getExternalFilesDir("exports");
                    if (dir != null) result = exportZip(dir, entry);
                }
            } catch (Exception ignored) {
                // A mensagem de falha não inclui caminhos internos nem detalhes da exceção.
            }
            File zip = result;
            host.runOnUiThread(() -> {
                if (shown) status.setText(zip == null ? "Falha ao exportar." : "Exportado para " + zip.getAbsolutePath());
            });
        });
    }

    private static List<Entry> entries(DiagnosticsHub hub) {
        List<Entry> result = new ArrayList<>();
        for (BlackBoxStorage.IncidentSummary item : hub.storage().listIncidents()) {
            if (!item.id.matches("[A-Za-z0-9_-]{1,100}")) continue;
            File dir = new File(new File(hub.root(), "incidents"), item.id);
            JSONObject meta = new JSONObject();
            try (BufferedReader input = reader(new File(dir, "meta.json"))) {
                String metadata = input.readLine();
                if (metadata != null) meta = new JSONObject(metadata);
            } catch (IOException | JSONException ignored) { }
            result.add(0, new Entry(dir, item, meta));
        }
        return result;
    }

    private static Entry find(DiagnosticsHub hub, String id) {
        for (Entry entry : entries(hub)) {
            if (entry.id.equals(id)) return entry;
        }
        return null;
    }

    private static final class Entry {
        final File dir;
        final String id, trigger, status, hypothesis;
        final long wall, bytes;

        Entry(File dir, BlackBoxStorage.IncidentSummary item, JSONObject meta) {
            this.dir = dir;
            id = item.id;
            status = "COMPLETE".equals(item.status) ? "closed" : item.status.toLowerCase(Locale.ROOT);
            String value = meta.optString("trigger", "");
            trigger = value.matches("[A-Z][A-Z0-9_]{0,39}") ? value : "Gatilho indisponível";
            wall = meta.optLong("triggerWallMs", meta.optLong("createdAt", dir.lastModified()));
            bytes = bytesIn(dir);
            hypothesis = meta.optString("hypothesis", "");
        }

        String correlation() {
            String prefix = "Correlação temporal: ";
            int end = hypothesis.indexOf(". ", prefix.length());
            if ("BT_STACK_RESTART".equals(trigger)) {
                return "O adaptador Bluetooth desligou e voltou a ligar. A identidade do processo não foi observada.";
            }
            if ("UNEXPECTED_REBOOT".equals(trigger)) {
                return "Uma captura ficou aberta até a próxima inicialização do Shell.";
            }
            if (hypothesis.startsWith(prefix) && end > 0) return hypothesis.substring(prefix.length(), end) + ".";
            return "Sem correlação temporal nas regras avaliadas.";
        }

        File post() {
            File closed = new File(dir, "post.jsonl");
            return closed.isFile() ? closed : new File(dir, "post.jsonl.part");
        }
    }

    private static long bytesIn(File dir) {
        long bytes = 0;
        File[] files = dir.listFiles();
        if (files != null) for (File file : files) if (file.isFile()) bytes += file.length();
        return bytes;
    }

    private static boolean delete(Entry entry) {
        File[] files = entry.dir.listFiles();
        if (files == null) return false;
        for (File file : files) if (!file.isFile()) return false;
        // A renomeação retira a entrada da lista de uma vez. O boot limpa sobras se a exclusão falhar.
        File retired = new File(entry.dir.getParentFile(), ".evicting-" + UUID.randomUUID());
        if (!entry.dir.renameTo(retired)) return false;
        for (File file : files) {
            if (!new File(retired, file.getName()).delete()) return false;
        }
        return retired.delete();
    }

    private static BufferedReader reader(File file) throws IOException {
        return new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
    }

    private static String timeline(Entry entry) {
        StringBuilder out = new StringBuilder();
        appendTimeline(out, new File(entry.dir, "pre.jsonl"), "Antes", true);
        appendTimeline(out, entry.post(), "Depois", false);
        return out.length() == 0 ? "Sem eventos disponíveis." : out.toString();
    }

    private static void appendTimeline(StringBuilder out, File file, String phase, boolean trailing) {
        java.util.ArrayDeque<JSONObject> recent = new java.util.ArrayDeque<>();
        int count = 0;
        try (BufferedReader input = reader(file)) {
            String line;
            while ((line = input.readLine()) != null) {
                try {
                    JSONObject event = new JSONObject(line);
                    count++;
                    if (recent.size() < TIMELINE_LIMIT) recent.addLast(event);
                    else if (trailing) {
                        recent.removeFirst();
                        recent.addLast(event);
                    }
                } catch (JSONException ignored) { }
            }
        } catch (IOException ignored) { }
        if (count == 0) return;
        out.append(phase).append(" (").append(count).append(")\n");
        for (JSONObject event : recent) {
            out.append(date(event.optLong("wallMs"))).append(" · ")
                    .append(identifier(event.optString("type"), "EVENTO")).append('\n');
        }
        if (count > recent.size()) out.append("… ").append(count - recent.size()).append(" evento(s) omitido(s)\n");
    }

    private static String statusName(String status) {
        switch (status) {
            case "closed": return "encerrado";
            case "open": return "em coleta";
            case "corrupt": return "corrompido";
            case "interrupted": return "interrompido";
            default: return "estado desconhecido";
        }
    }

    private static String triggerName(String trigger) {
        switch (trigger) {
            case "MANUAL": return "Falha registrada por você";
            case "OBD_TIMEOUT": return "OBD sem resposta";
            case "BT_DISCONNECTED": return "Bluetooth desconectado";
            case "BT_STACK_RESTART": return "Bluetooth reiniciado";
            case "AA_DISCONNECTED": return "Android Auto desconectado";
            case "LOW_VOLTAGE": return "Tensão baixa";
            case "HIGH_VOLTAGE": return "Tensão alta";
            case "WHEEL_DOUBLE_TAP": return "Toque duplo no volante";
            case "UNEXPECTED_REBOOT": return "Reinício inesperado";
            case "KIT_STALE": return "Módulo do kit parou de responder";
            case "KIT_DIVERGED": return "Kit e leitura de hoje discordam";
            case "CAN_AGE": return "Dados do carro (CAN) pararam";
            case "OBD_AGE": return "Dados do OBD pararam";
            case "SPP_STALE": return "Bluetooth do OBD sem dados";
            case "AUDIO_BOOT_FAIL": return "Som não iniciou";
            case "INTENT_GUARDED": return "Pedido externo recusado";
            default: return trigger;   // "Gatilho indisponível" e gatilhos novos aparecem como vieram
        }
    }

    private static String date(long wall) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(new Date(wall));
    }

    private static String identifier(String value, String fallback) {
        return value.matches("[A-Za-z_][A-Za-z0-9_.-]{0,63}") ? value : fallback;
    }

    private static File exportZip(File dir, Entry entry) throws Exception {
        SimpleDateFormat timestamps = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT);
        timestamps.setTimeZone(TimeZone.getTimeZone("UTC"));
        String name = "308OS_blackbox_" + timestamps.format(new Date()) + "_" + entry.id;
        File part = File.createTempFile("blackbox-", ".part", dir);
        File target = new File(dir, name + ".zip");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(part))) {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                zip.putNextEntry(new ZipEntry("events.jsonl"));
                int count = writeEvents(zip, digest, new File(entry.dir, "pre.jsonl"), entry.id, 0);
                count = writeEvents(zip, digest, entry.post(), entry.id, count);
                zip.closeEntry();
                StringBuilder sha = new StringBuilder();
                for (byte value : digest.digest()) sha.append(String.format(Locale.ROOT, "%02x", value & 0xff));
                JSONObject manifest = new JSONObject().put("formato", "308os-blackbox/1")
                        .put("incidentId", entry.id).put("trigger", entry.trigger)
                        .put("status", entry.status).put("triggerWallMs", entry.wall)
                        .put("count", count).put("sha256", sha.toString());
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            return part.renameTo(target) ? target : null;
        } finally {
            if (part.exists()) part.delete();
        }
    }

    private static int writeEvents(ZipOutputStream zip, MessageDigest digest, File file,
                                   String id, int count) throws IOException, JSONException {
        try (BufferedReader input = reader(file)) {
            String line;
            while ((line = input.readLine()) != null) {
                JSONObject event = new JSONObject(line);
                // O formato local anterior não informa a qualidade. Conserva a incerteza no export.
                String quality = event.optString("quality");
                if (!quality.matches("LIVE|STALE|SIMULATED|UNAVAILABLE")) quality = "UNAVAILABLE";
                JSONObject exported = new JSONObject().put("schema", 1).put("eventId", id + "-" + ++count)
                        .put("monoMs", Math.max(0, event.getLong("monoMs"))).put("wallMs", event.getLong("wallMs"))
                        .put("type", identifier(event.optString("type"), "EVENTO"))
                        .put("source", identifier(event.optString("source"), "tecnico"))
                        .put("quality", quality);
                byte[] bytes = (exported.toString() + "\n").getBytes(StandardCharsets.UTF_8);
                zip.write(bytes);
                digest.update(bytes);
            }
        }
        return count;
    }
}
