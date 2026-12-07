package br.os308.shell.media;

import java.util.ArrayList;
import java.util.List;

/**
 * Estado do EQ da central guardado ANTES do primeiro ajuste (ADR-008), para "Restaurar como estava". Sem android.*.
 * Chaves de Settings.System (SettingTableKey.java:11-58 do audioset; escritas em McuAudioManager.saveAudioParamArm,
 * McuAudioManager.java:364-466). Chave ausente (null) é omitida na restauração.
 *
 * Ordem do plano (McuAudioManager.java:369-398): os tipos 0/1/2 forçam mcu_eq=0 e o preset 0 carrega a tabela padrão, então:
 * se o preset salvo é 0 reaplicam-se agudos/médios/graves salvos; se é 1..5 reaplica-se o preset (que recarrega a tabela);
 * depois grave pesado, fader, balanço e loudness.
 */
public final class NwdEqBaseline {
    public static final String K_EQ = "mcu_eq", K_TREBLE = "mcu_treble", K_TENOR = "mcu_tenor", K_BASS = "mcu_bass",
            K_HEAVY = "mcu_heavy_bass", K_FADER = "mcu_fader", K_BALANCE = "mcu_balance", K_LOUDNESS = "mcu_state_equal";
    public static final String K_MAX_TTB = "mcu_max_treble_tenor_bass_volume", K_MAX_BF = "mcu_max_balance_fader",
            K_DSP_MAX_EQ = "dsp_max_eq", K_ARM_IC = "arm_ctrl_ic";
    public static final String[] VALUE_KEYS = {K_EQ, K_TREBLE, K_TENOR, K_BASS, K_HEAVY, K_FADER, K_BALANCE, K_LOUDNESS};

    public Integer eq, treble, tenor, bass, heavy, fader, balance, loudness;

    /** Chave de Settings que reflete o tipo de tx 6 (null se o tipo não é do escopo). */
    public static String keyOfType(int type) {
        switch (type) {
            case 0: return K_TREBLE;
            case 1: return K_TENOR;
            case 2: return K_BASS;
            case 5: return K_EQ;
            case 7: return K_HEAVY;
            case 12: return K_FADER;
            case 13: return K_BALANCE;
            case 17: return K_LOUDNESS;
            default: return null;
        }
    }

    public boolean isEmpty() {
        return eq == null && treble == null && tenor == null && bass == null && heavy == null && fader == null
                && balance == null && loudness == null;
    }

    /** Versão do formato persistido (AUDIO-01). */
    public static final int SCHEMA = 1;

    /** Referência lida do armazenamento: o EQ, quando foi capturado e em qual compilação da central. */
    public static final class Saved {
        public final NwdEqBaseline baseline;
        public final long savedAtMs;
        public final String build;

        Saved(NwdEqBaseline baseline, long savedAtMs, String build) {
            this.baseline = baseline;
            this.savedAtMs = savedAtMs;
            this.build = build;
        }
    }

    /** Texto persistido: {@code v=1;build=...;at=...;mcu_eq=..;...} (chave ausente é omitida). Sem ';' e '=' em {@code build}. */
    public String serialize(String build, long savedAtMs) {
        StringBuilder b = new StringBuilder("v=").append(SCHEMA).append(";build=").append(clean(build)).append(";at=").append(savedAtMs);
        Integer[] v = {eq, treble, tenor, bass, heavy, fader, balance, loudness};
        for (int i = 0; i < v.length; i++) if (v[i] != null) b.append(';').append(VALUE_KEYS[i]).append('=').append(v[i].intValue());
        return b.toString();
    }

    private static String clean(String s) { return s == null ? "" : s.replace(';', '_').replace('=', '_'); }

    /**
     * Lê o texto persistido. null se vazio, de OUTRA versão do formato, de OUTRA compilação (a referência de um firmware não vale
     * para outro) ou sem nenhum valor. {@code expectedBuild == null} não confere a compilação.
     */
    public static Saved parse(String text, String expectedBuild) {
        if (text == null || text.isEmpty()) return null;
        NwdEqBaseline b = new NwdEqBaseline();
        long at = 0;
        String build = null;
        boolean schemaOk = false;
        for (String part : text.split(";")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String k = part.substring(0, i), val = part.substring(i + 1);
            try {
                switch (k) {
                    case "v": schemaOk = Integer.parseInt(val) == SCHEMA; break;
                    case "build": build = val; break;
                    case "at": at = Long.parseLong(val); break;
                    case K_EQ: b.eq = Integer.valueOf(val); break;
                    case K_TREBLE: b.treble = Integer.valueOf(val); break;
                    case K_TENOR: b.tenor = Integer.valueOf(val); break;
                    case K_BASS: b.bass = Integer.valueOf(val); break;
                    case K_HEAVY: b.heavy = Integer.valueOf(val); break;
                    case K_FADER: b.fader = Integer.valueOf(val); break;
                    case K_BALANCE: b.balance = Integer.valueOf(val); break;
                    case K_LOUDNESS: b.loudness = Integer.valueOf(val); break;
                    default: break;
                }
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (!schemaOk || b.isEmpty()) return null;
        if (expectedBuild != null && !clean(expectedBuild).equals(build)) return null;
        return new Saved(b, at, build);
    }

    /**
     * Chaves do plano de restauração cujo valor publicado agora difere do salvo (leitura de volta; não prova efeito sonoro). Com
     * preset salvo diferente de 0, agudos/médios/graves não são comparados (o preset recarrega a tabela).
     */
    public static List<String> mismatches(NwdEqBaseline want, NwdEqBaseline got) {
        List<String> out = new ArrayList<>();
        boolean preset = want.eq != null && want.eq.intValue() != 0;
        cmp(out, K_EQ, want.eq, got.eq);
        if (!preset) {
            cmp(out, K_TREBLE, want.treble, got.treble);
            cmp(out, K_TENOR, want.tenor, got.tenor);
            cmp(out, K_BASS, want.bass, got.bass);
        }
        cmp(out, K_HEAVY, want.heavy, got.heavy);
        cmp(out, K_FADER, want.fader, got.fader);
        cmp(out, K_BALANCE, want.balance, got.balance);
        cmp(out, K_LOUDNESS, want.loudness, got.loudness);
        return out;
    }

    private static void cmp(List<String> out, String key, Integer want, Integer got) {
        if (want != null && !want.equals(got)) out.add(key);
    }

    /** Comandos (ainda sujeitos ao guarda, um a um) que devolvem o EQ ao estado salvo, na ordem correta. */
    public List<NwdMediaGuard.Command> restorePlan() {
        List<NwdMediaGuard.Command> p = new ArrayList<>();
        if (eq != null && eq.intValue() != 0) {
            p.add(NwdMediaGuard.Command.eqSetAudioParam(5, eq.intValue()));
        } else {
            if (treble != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(0, treble.intValue()));
            if (tenor != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(1, tenor.intValue()));
            if (bass != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(2, bass.intValue()));
        }
        if (heavy != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(7, heavy.intValue()));
        if (fader != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(12, fader.intValue()));
        if (balance != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(13, balance.intValue()));
        if (loudness != null) p.add(NwdMediaGuard.Command.eqSetAudioParam(17, loudness.intValue()));
        return p;
    }
}
