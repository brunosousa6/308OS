package br.os308.shell.screens.audio;

import br.os308.shell.media.NativeAudioActiveRead;
import br.os308.shell.media.NativeAudioStateRepository;
import br.os308.shell.media.NwdEqBaseline;

import java.util.ArrayList;
import java.util.List;

/**
 * AU01: executor SEQUENCIAL do "Desfazer" (puro; as portas fazem o I/O). Roda o plano de {@link AudioUndoPlanner} um envio por vez,
 * reavaliando o bloqueio (chamada/ré/central) ANTES de cada um, espera a leitura de volta e compara com o snapshot COMPLETO.
 *
 * <p>Honestidade: só é {@link Level#COMPLETE} com todos os envios aceitos, leitura de volta igual ao snapshot em TODAS as chaves e
 * DSP local restaurado (se havia). Qualquer parte que falhe, não possa ser enviada ou não seja confirmada é {@link Level#PARTIAL} com
 * o detalhe do que faltou; nunca sucesso total. A leitura ativa (tx 7), quando existir, só acrescenta divergências; indisponível
 * vira "ativo não confirmado" na mensagem, sem derrubar nem inflar o resultado.
 */
public final class AudioUndoRunner {
    public static final long GAP_MS = 150;
    public static final long READBACK_MS = NativeAudioStateRepository.READBACK_MS;

    public enum Level { NOTHING, COMPLETE, PARTIAL, FAILED }

    public static final class Result {
        public final Level level;
        public final int planned, sent;
        public final List<String> problems;
        public final String message;

        Result(Level level, int planned, int sent, List<String> problems, String message) {
            this.level = level;
            this.planned = planned;
            this.sent = sent;
            this.problems = problems;
            this.message = message;
        }
    }

    /** Portas (produção: {@code NwdMediaControl}, tela e {@code DspSettings}). Tudo bloqueante e fora da main. */
    public interface Port {
        /** null = pode enviar agora; senão o motivo (chamada, ré, central). Chamada antes de CADA envio. */
        String gate();

        /** Envia UM tx 6 e espera o resultado. */
        NativeAudioStateRepository.SendResult send(int type, int value);

        /** Leitura atual do Settings.System (null = sem leitura). */
        NwdEqBaseline read();

        void sleep(long ms);

        /** Leitura ativa (tx 7); null = nunca consultada. Não precisa estar disponível. */
        NativeAudioActiveRead.Result active();

        /** Restaura o DSP local e confere; null = ok, senão o motivo. Só chamada se havia snapshot de DSP. */
        String restoreDsp();
    }

    private AudioUndoRunner() { }

    public static Result run(Port port, NwdEqBaseline snap, boolean hasDspSnapshot) { return run(port, snap, hasDspSnapshot, false); }

    /** {@code tonesTainted}: ver {@link AudioUndoPlanner#plan(NwdEqBaseline, NwdEqBaseline, boolean)}. */
    public static Result run(Port port, NwdEqBaseline snap, boolean hasDspSnapshot, boolean tonesTainted) {
        List<String> problems = new ArrayList<>();
        NwdEqBaseline before = port.read();
        List<AudioUndoPlanner.Step> plan = snap == null ? new ArrayList<AudioUndoPlanner.Step>() : AudioUndoPlanner.plan(snap, before, tonesTainted);
        int sent = 0;
        boolean stopped = false;
        if (before == null && snap != null) problems.add("leitura atual da central indisponível (plano completo enviado)");
        if (snap != null) problems.addAll(AudioUndoPlanner.unrestorable(snap, before, tonesTainted));
        for (int i = 0; i < plan.size() && !stopped; i++) {
            AudioUndoPlanner.Step s = plan.get(i);
            String block = port.gate();
            if (block != null) {
                problems.add("parou antes de " + s.label + ": ajuste " + block);
                stopped = true;
                break;
            }
            if (sent > 0) port.sleep(GAP_MS);
            NativeAudioStateRepository.SendResult r = port.send(s.type, s.value);
            if (r == null || !r.accepted) {
                problems.add(s.label + " não enviado: " + (r == null ? "sem resposta" : r.detail));
                stopped = true;
                break;
            }
            sent++;
        }
        if (stopped) {
            int left = plan.size() - sent - 1;
            if (left > 0) problems.add(left + " ajuste(s) seguinte(s) não enviado(s)");
        }
        boolean dspBad = false;
        if (hasDspSnapshot) {
            String d = port.restoreDsp();
            if (d != null) { problems.add("DSP não restaurado: " + d); dspBad = true; }
        }
        if (snap != null && sent > 0) port.sleep(READBACK_MS);
        NwdEqBaseline got = snap == null ? null : port.read();
        if (snap != null) {
            if (got == null) problems.add("leitura de volta indisponível: não confirmado");
            else for (String m : AudioUndoPlanner.mismatches(snap, got)) problems.add("não confirmado na leitura de volta: " + m);
        }
        NativeAudioActiveRead.Result act = snap == null ? null : port.active();
        String activeNote = "";
        if (act != null) {
            if (act.any()) {
                List<String> dv = NativeAudioActiveRead.diff(act, snap);
                if (!dv.isEmpty()) problems.add("ativo (tx 7) difere do snapshot: " + join(dv));
                else activeNote = " Ativo (tx 7, NWD) confere.";
            } else {
                activeNote = " Ativo (tx 7) não confirmado" + (act.detail.isEmpty() ? "" : " (" + act.detail + ")") + ": só a leitura do Settings confere.";
            }
        }
        boolean nothing = plan.isEmpty() && !hasDspSnapshot && problems.isEmpty();
        Level level;
        if (nothing) level = Level.NOTHING;
        else if (problems.isEmpty()) level = Level.COMPLETE;
        else if (sent == 0 && (!hasDspSnapshot || dspBad) && !plan.isEmpty()) level = Level.FAILED;
        else level = Level.PARTIAL;
        String msg;
        switch (level) {
            case NOTHING: msg = "Desfazer: já estava como no início."; break;
            case COMPLETE: msg = "Desfazer concluído: " + sent + " ajuste(s) enviado(s)" + (hasDspSnapshot ? " e DSP restaurado" : "")
                    + ", leitura de volta igual ao início." + activeNote; break;
            case FAILED: msg = "Desfazer NÃO feito: " + join(problems) + "."; break;
            default: msg = "Desfazer PARCIAL (" + sent + " de " + plan.size() + " ajustes enviados): " + join(problems) + "." + activeNote; break;
        }
        return new Result(level, plan.size(), sent, problems, msg);
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() == 0 ? "" : "; ").append(s);
        return b.toString();
    }
}
