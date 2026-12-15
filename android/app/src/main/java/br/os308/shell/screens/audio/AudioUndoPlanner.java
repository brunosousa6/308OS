package br.os308.shell.screens.audio;

import br.os308.shell.media.NativeAudioActiveRead;
import br.os308.shell.media.NwdEqBaseline;

import java.util.ArrayList;
import java.util.List;

/**
 * AU01: plano de "Desfazer" do 308 Audio, puro. Dado o snapshot completo tirado antes da primeira mudança da sessão e a leitura
 * atual, devolve os envios (tx 6, só tipos 0/1/2/5/7/12/13/17) na ordem que a NWD exige.
 *
 * <p>Por que a ordem (CONFIRMADO_EM_FONTE, {@code McuAudioManager.saveAudioParamArm}, {@code :364-466}):
 * <ul>
 *   <li>escrever tipo 0/1/2 (tom) força {@code mcu_eq = 0} (preset personalizado) e grava a memória do tom
 *       ({@code :370-390});</li>
 *   <li>o tipo 5 com valor 0 recarrega os tons padrão e SOBRESCREVE a memória ({@code :392-398}); por isso NUNCA se envia 5=0: o
 *       personalizado volta só pelos tons (que já forçam o preset 0);</li>
 *   <li>o tipo 5 com 1..5 só troca o preset, a memória dos tons fica ({@code :403-444});</li>
 *   <li>7, 12, 13 e 17 não mexem em preset nem tons ({@code :449-464}).</li>
 * </ul>
 * Logo: tons (agudos e graves, tipos 0/2) primeiro (só os que diferem, ou todos para forçar o personalizado), depois grave pesado, fader, balanço, loudness e, POR
 * ÚLTIMO, o preset 1..5 do snapshot (reenviado também quando algum tom foi escrito, porque o tom escrito derrubou o preset).
 */
public final class AudioUndoPlanner {
    private AudioUndoPlanner() { }

    /** Um envio do plano. */
    public static final class Step {
        public final int type, value;
        public final String label;

        Step(int type, int value, String label) {
            this.type = type;
            this.value = value;
            this.label = label;
        }

        @Override public String toString() { return label + "=" + value; }
    }

    /** Cópia profunda (o objeto lido é mutável). */
    public static NwdEqBaseline copy(NwdEqBaseline b) {
        NwdEqBaseline c = new NwdEqBaseline();
        if (b == null) return c;
        c.eq = b.eq;
        c.treble = b.treble;
        c.tenor = b.tenor;
        c.bass = b.bass;
        c.heavy = b.heavy;
        c.fader = b.fader;
        c.balance = b.balance;
        c.loudness = b.loudness;
        return c;
    }

    /** Envios para levar a central de {@code cur} de volta a {@code snap}. Vazio = já está igual. */
    public static List<Step> plan(NwdEqBaseline snap, NwdEqBaseline cur) { return plan(snap, cur, false); }

    /**
     * {@code tonesTainted}: a sessão mandou 5=0 (recarrega os tons padrão na MEMÓRIA do serviço sem mudar as chaves do Settings); a
     * leitura do Settings não enxerga isso, então todos os tons do snapshot são reescritos.
     */
    public static List<Step> plan(NwdEqBaseline snap, NwdEqBaseline cur, boolean tonesTainted) {
        List<Step> p = new ArrayList<>();
        if (snap == null) return p;
        if (cur == null) cur = new NwdEqBaseline();
        boolean snapCustom = snap.eq != null && snap.eq.intValue() == 0;
        boolean snapPreset = snap.eq != null && snap.eq.intValue() != 0;
        boolean curCustom = cur.eq != null && cur.eq.intValue() == 0;
        // snapshot personalizado e central num preset (ou preset ilegível): escrever os tons é o que devolve ao personalizado
        boolean forceTones = (snapCustom && !curCustom) || tonesTainted;
        boolean tones = false;
        tones |= tone(p, 0, "agudos", snap.treble, cur.treble, forceTones);
        // médios (tipo 1) NÃO são enviados: o 308 Audio não os oferece (Médios: não ofertado); ver unrestorable()
        tones |= tone(p, 2, "graves", snap.bass, cur.bass, forceTones);
        diff(p, 7, "grave pesado", snap.heavy, cur.heavy);
        diff(p, 12, "fader", snap.fader, cur.fader);
        diff(p, 13, "balanço", snap.balance, cur.balance);
        diff(p, 17, "loudness", snap.loudness, cur.loudness);
        if (snapPreset && (tones || cur.eq == null || !cur.eq.equals(snap.eq))) p.add(new Step(5, snap.eq.intValue(), "preset"));
        return p;
    }

    private static boolean tone(List<Step> p, int type, String name, Integer want, Integer cur, boolean force) {
        if (want == null) return false;
        if (!force && want.equals(cur)) return false;
        p.add(new Step(type, want.intValue(), name));
        return true;
    }

    private static void diff(List<Step> p, int type, String name, Integer want, Integer cur) {
        if (want != null && !want.equals(cur)) p.add(new Step(type, want.intValue(), name));
    }

    /**
     * O que o desfazer NÃO consegue devolver por ficar fora dos tipos do 308 Audio (médios, tipo 1). Vazio = nada perdido.
     * <ul>
     *   <li>snapshot personalizado e central num preset 1..5: o chip tem os médios da TABELA do preset
     *       ({@code McuAudioManager.getAudioParamArm}); escrever agudos/graves não os troca;</li>
     *   <li>sessão com 5=0: a memória dos médios foi para 7 sem o Settings mostrar;</li>
     *   <li>o Settings de médios difere do snapshot (alguém mexeu fora do 308 Audio).</li>
     * </ul>
     */
    public static List<String> unrestorable(NwdEqBaseline snap, NwdEqBaseline cur, boolean tonesTainted) {
        List<String> out = new ArrayList<>();
        if (snap == null || snap.tenor == null) return out;
        int want = snap.tenor.intValue();
        if (cur != null && cur.tenor != null && cur.tenor.intValue() != want) {
            out.add("médios (tipo 1 fora da lista do 308 Audio) em " + cur.tenor + ", início " + want);
        } else if (tonesTainted && want != 7) {
            out.add("médios (tipo 1 fora da lista do 308 Audio) voltaram ao padrão 7 com o preset 0 enviado, início " + want);
        } else if (snap.eq != null && snap.eq.intValue() == 0 && cur != null && cur.eq != null && cur.eq.intValue() != 0
                && NativeAudioActiveRead.presetTone(cur.eq.intValue(), 1) != want) {
            out.add("médios do chip seguem no valor do preset " + cur.eq + " (tipo 1 fora da lista do 308 Audio), início " + want);
        }
        return out;
    }

    /**
     * Chaves (Settings.System) cujo valor lido agora difere do snapshot. Compara TUDO que o snapshot tem, inclusive tons com preset
     * ≠ 0: os tons lidos são a MEMÓRIA personalizada, que o desfazer também restaura.
     */
    public static List<String> mismatches(NwdEqBaseline snap, NwdEqBaseline got) {
        List<String> out = new ArrayList<>();
        if (snap == null) return out;
        if (got == null) got = new NwdEqBaseline();
        add(out, NwdEqBaseline.K_EQ, snap.eq, got.eq);
        add(out, NwdEqBaseline.K_TREBLE, snap.treble, got.treble);
        add(out, NwdEqBaseline.K_TENOR, snap.tenor, got.tenor);
        add(out, NwdEqBaseline.K_BASS, snap.bass, got.bass);
        add(out, NwdEqBaseline.K_HEAVY, snap.heavy, got.heavy);
        add(out, NwdEqBaseline.K_FADER, snap.fader, got.fader);
        add(out, NwdEqBaseline.K_BALANCE, snap.balance, got.balance);
        add(out, NwdEqBaseline.K_LOUDNESS, snap.loudness, got.loudness);
        return out;
    }

    private static void add(List<String> out, String key, Integer want, Integer got) {
        if (want != null && !want.equals(got)) out.add(key + " " + (got == null ? "?" : got) + "≠" + want);
    }
}
