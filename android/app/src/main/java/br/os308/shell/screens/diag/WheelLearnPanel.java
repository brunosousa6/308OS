package br.os308.shell.screens.diag;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import br.os308.shell.core.Ui;
import br.os308.shell.keys.KeyEventLog;
import br.os308.shell.keys.KeyEventReceiver;
import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelLearnSession;

/**
 * Aba "Aprender" do Volante: assistente sobre {@link WheelLearnSession}. Lê os eventos NWD já registrados
 * em {@link KeyEventLog} (só FIRST, só leitura). O resultado fica na tela; esta aba não grava mapa de teclas.
 * Travado no modo condução (UX/01): nada é aprendido com o veículo em movimento.
 */
final class WheelLearnPanel {
    private static final long TICK_MS = 300L;
    private static final List<LogicalKey> BUTTONS = Arrays.asList(
            LogicalKey.NEXT, LogicalKey.PREVIOUS, LogicalKey.PLAY_PAUSE, LogicalKey.PLAY, LogicalKey.PAUSE);

    private final Ui ui;
    private final BooleanSupplier drive;
    private final LinearLayout root;
    private final LinearLayout body;
    private WheelLearnSession session;
    private long lastSeq;
    private boolean ticking;
    private String summary;
    private boolean lastRenderDrive;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            ticking = false;
            if (session == null) return;
            poll();
            render();
            schedule();
        }
    };

    WheelLearnPanel(Ui ui, BooleanSupplier drive) {
        this.ui = ui;
        this.drive = Objects.requireNonNull(drive, "drive");
        root = ui.col();
        body = ui.col();
        root.addView(body, ui.matchW());
        render();
    }

    View view() { return root; }

    /** Modo condução mudou (~1 Hz com a aba visível): reexibe só quando o estado travado/destravado mudou. */
    void onDrive(boolean active) {
        if (active != lastRenderDrive) render();
    }

    /** A aba ficou visível: retoma o relógio do assistente. */
    void onShow() { render(); schedule(); }

    /** A aba saiu de vista: para o relógio (a sessão continua, o timeout é medido pelo relógio real). */
    void onHide() {
        root.removeCallbacks(tick);
        ticking = false;
    }

    private void schedule() {
        if (ticking || session == null || !isActive()) return;
        ticking = true;
        root.postDelayed(tick, TICK_MS);
    }

    private boolean isActive() {
        WheelLearnSession.State st = session.state();
        return st != WheelLearnSession.State.COMPLETED && st != WheelLearnSession.State.CANCELLED;
    }

    private void start() {
        session = new WheelLearnSession(BUTTONS, SystemClock::elapsedRealtime);
        summary = null;
        lastSeq = currentSeq();
        render();
        schedule();
    }

    private static long currentSeq() {
        KeyEventLog log = KeyEventReceiver.log();
        if (log == null) return 0L;
        List<KeyEventLog.Record> all = log.snapshot();
        return all.isEmpty() ? 0L : all.get(all.size() - 1).seq;
    }

    private void poll() {
        session.checkTimeout();
        KeyEventLog log = KeyEventReceiver.log();
        if (log == null) return;
        List<KeyEventLog.Record> all = log.snapshot();
        if (drive.getAsBoolean()) {   // UX/01: dirigindo, nada é aprendido; eventos observados são descartados
            if (!all.isEmpty()) lastSeq = Math.max(lastSeq, all.get(all.size() - 1).seq);
            return;
        }
        for (KeyEventLog.Record r : all) {
            if (r.seq <= lastSeq) continue;
            lastSeq = r.seq;
            if (r.phase != KeyEventLog.Record.Phase.FIRST) continue;
            Integer code = parse(r.codeText);
            if (code == null) continue;
            session.onNwdEvent(code.intValue(), parse(r.typeText));
        }
    }

    private static Integer parse(String s) {
        if (s == null) return null;
        int colon = s.lastIndexOf(':');   // KeyEventAdapter.text(): "Byte:14" / "Integer:2"
        if (colon >= 0) s = s.substring(colon + 1);
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void render() {
        boolean driving = drive.getAsBoolean();
        lastRenderDrive = driving;
        body.removeAllViews();
        if (session == null) {
            addText("Aprender teclas do volante", true);
            addText("Para cada botão: pressione, depois pressione de novo para confirmar. Cada passo espera 10 s; "
                    + "depois você pode tentar de novo ou pular. Volume, mudo e telefone são nativos e ficam de fora.", false);
            if (summary != null) addText(summary, false);
            if (KeyEventReceiver.log() == null) {
                addText("Receptor de teclas não iniciado: sem eventos para aprender.", false);
            }
            if (driving) addText("Modo condução ativo: o assistente espera o veículo parado.", false);
            TextView start = ui.button("Iniciar", !driving, v -> start());
            start.setEnabled(!driving);
            addActions(start);
            return;
        }
        WheelLearnSession.State st = session.state();
        addText("Passo " + Math.min(session.currentIndex() + 1, session.totalButtons()) + " de "
                + session.totalButtons() + " · " + (session.currentButton() == null ? "fim" : label(session.currentButton())), true);
        addText(stateMessage(st), false);
        if (driving) {
            // UX/01: trava ao dirigir; parado, os botões voltam e nada foi aprendido em movimento.
            addText("Modo condução ativo: assistente travado; pare o veículo para continuar.", false);
            return;
        }
        List<View> acts = new ArrayList<>();
        switch (st) {
            case WAIT_FIRST_PRESS:
            case WAIT_CONFIRM_PRESS:
                acts.add(ui.button("Pular", false, v -> { session.skip(); afterAction(); }));
                break;
            case CONFIRMED:
                acts.add(ui.button("Próximo", true, v -> { session.next(); afterAction(); }));
                break;
            case TIMEOUT:
                acts.add(ui.button("Tentar de novo", true, v -> { session.retry(); lastSeq = currentSeq(); afterAction(); }));
                acts.add(ui.button("Pular", false, v -> { session.skip(); afterAction(); }));
                break;
            case CONFLICT:
                acts.add(ui.button("Tentar de novo", true, v -> { session.retry(); lastSeq = currentSeq(); afterAction(); }));
                acts.add(ui.button("Pular", false, v -> { session.skip(); afterAction(); }));
                break;
            case COMPLETED:
                acts.add(ui.button("Salvar resultado", true, v -> finish()));
                break;
            default:
                break;
        }
        if (st != WheelLearnSession.State.CANCELLED) {
            acts.add(ui.button("Cancelar", false, v -> {
                session.cancel();
                session = null;
                summary = "Aprendizado cancelado. Nada foi alterado.";
                render();
            }));
        }
        addActions(acts.toArray(new View[0]));
        addText("Aprendidos: " + session.learnedSnapshot().size() + " · pulados: " + session.skippedSnapshot().size(), false);
    }

    private void afterAction() {
        render();
        schedule();
    }

    private void finish() {
        try {
            WheelLearnSession.CommitResult res = session.commit();
            StringBuilder b = new StringBuilder("Aprendizado concluído (somente neste painel; o mapa de teclas em uso não foi alterado):");
            for (Map.Entry<LogicalKey, WheelLearnSession.CapturedCode> e : res.aliases.entrySet()) {
                b.append('\n').append(label(e.getKey())).append(" = código/tipo ").append(e.getValue());
            }
            if (res.aliases.isEmpty()) b.append("\nNenhum botão aprendido.");
            summary = b.toString();
        } catch (IllegalStateException e) {
            summary = "Não foi possível concluir: " + e.getMessage();
        }
        session = null;
        render();
    }

    private String stateMessage(WheelLearnSession.State st) {
        switch (st) {
            case WAIT_FIRST_PRESS:
                return session.lastCaptureMismatched()
                        ? "A segunda pressão foi diferente da primeira. Pressione o botão de novo."
                        : "Pressione o botão no volante.";
            case WAIT_CONFIRM_PRESS: return "Pressione o mesmo botão mais uma vez para confirmar.";
            case CONFIRMED: return "Botão confirmado.";
            case TIMEOUT: return "Tempo esgotado (10 s) sem pressão. Tente de novo ou pule.";
            case CONFLICT:
                return "Esse código já pertence a " + (session.conflictOwner() == null ? "outro botão" : label(session.conflictOwner()))
                        + " (código " + session.conflictRawCode() + "). Tente de novo ou pule.";
            case COMPLETED: return "Todos os botões tratados. Salve para ver o resultado.";
            default: return "Cancelado.";
        }
    }

    static String label(LogicalKey k) {
        switch (k) {
            case NEXT: return "Próxima";
            case PREVIOUS: return "Anterior";
            case PLAY_PAUSE: return "Play/Pausa";
            case PLAY: return "Play";
            case PAUSE: return "Pausa";
            case VOLUME_UP: return "Volume +";
            case VOLUME_DOWN: return "Volume -";
            case MUTE: return "Mudo";
            case CALL: return "Atender";
            case ENDCALL: return "Desligar";
            default: return k.name();
        }
    }

    private void addText(String s, boolean title) {
        TextView t = title ? ui.title(s) : ui.body(s);
        body.addView(t, ui.margins(ui.matchW(), 0, 0, 0, 10));
    }

    private void addActions(View... buttons) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.START);
        for (View b : buttons) r.addView(b, ui.margins(ui.wrap(), 0, 0, 12, 10));
        body.addView(r, ui.matchW());
    }
}
