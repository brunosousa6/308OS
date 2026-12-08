package br.os308.shell.audio;

import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;

import br.os308.shell.core.Prefs;

/**
 * 308 Audio — EQ em software (android.media.audiofx) ligado a UM ID de sessão decidido por AudioPolicy:
 * sessão do player próprio (LocalPlayer, via {@link OwnAudioSession}) ou, só como opção experimental desligada por
 * padrão, a sessão global 0. ATENÇÃO: o player já passa o som pelo 308 OS Audio DSP (DspChain); o Equalizer do framework
 * nesta sessão é OUTRO estágio, em cascata (EQ duplo se os dois estiverem ajustados).
 * Controles do amplificador/processador NWD NÃO existem aqui (indisponíveis; ver AudioPolicy).
 * O EQ de software pode conflitar com ViPER4Android: o usuário escolhe um dos dois (AUDIO_SYSTEM.md).
 */
public final class AudioEngine {
    private static final String PREF_EXPERIMENTAL = "eq_experimental_global";
    private Equalizer eq;
    private BassBoost bass;
    private String error;
    private final Prefs prefs;

    public AudioEngine(Prefs prefs) { this.prefs = prefs; }

    /**
     * ID de sessão (estável) dos AudioTrack/MediaPlayer do player próprio; {@link AudioPolicy#NO_SESSION} enquanto o
     * LocalPlayer não foi criado (ele gera o ID uma vez). Nunca a sessão global 0.
     */
    public int ownSessionId() { return OwnAudioSession.id(); }

    /** Sessão global 0 mexe no áudio de TODOS os apps: bloqueada na Eval pelo mesmo gate dos controles globais. */
    public static boolean globalAllowed() { return br.os308.shell.core.GlobalSettingsPort.allowed(br.os308.shell.BuildConfig.IS_LAUNCHER); }

    public boolean experimentalGlobal() { return globalAllowed() && prefs.getBool(PREF_EXPERIMENTAL, false); }

    public void setExperimentalGlobal(boolean on) {
        if (on && !globalAllowed()) return;   // Eval: nem grava a preferência
        prefs.putBool(PREF_EXPERIMENTAL, on);
        close();
        if (on) open();
    }

    public AudioPolicy.EqMode mode() { return AudioPolicy.eqMode(ownSessionId(), experimentalGlobal(), globalAllowed()); }

    public boolean open() {
        if (eq != null) return true;
        AudioPolicy.EqMode m = mode();
        if (!AudioPolicy.eqAvailable(m)) { error = null; return false; }   // indisponível por política: nada é criado
        // Sessão do player próprio: o DspChain (308 OS Audio DSP) já processa essa faixa; um Equalizer do framework aqui
        // ficaria em CASCATA (EQ duplo). Nunca abrir; o Audio Studio (EqScreen) também não usa mais esta classe.
        if (m == AudioPolicy.EqMode.OWN_SESSION) { error = null; return false; }
        int session = AudioPolicy.targetSession(m, ownSessionId());
        try {
            eq = new Equalizer(0, session);
            try { bass = new BassBoost(0, session); } catch (RuntimeException ignored) { bass = null; }
            error = null;
            return true;
        } catch (RuntimeException e) {
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
            eq = null;
            return false;
        }
    }

    public void close() {
        if (eq != null) { eq.release(); eq = null; }
        if (bass != null) { bass.release(); bass = null; }
    }

    public String error() { return error; }
    public boolean available() { return eq != null; }
    public short bands() { return eq == null ? 0 : eq.getNumberOfBands(); }
    public short[] range() { return eq == null ? new short[]{-1500, 1500} : eq.getBandLevelRange(); }
    public int centerHz(short band) { return eq == null ? 0 : eq.getCenterFreq(band) / 1000; }
    public short level(short band) { return eq == null ? 0 : eq.getBandLevel(band); }

    public void setEnabled(boolean on) {
        if (eq != null) eq.setEnabled(on);
        if (bass != null) bass.setEnabled(on && bassStrength() > 0);
        prefs.putBool("eq_on", on);
    }

    public boolean enabled() { return prefs.getBool("eq_on", false); }

    public void setLevel(short band, short mb) {
        if (eq != null) eq.setBandLevel(band, mb);
        prefs.putInt("eq_b" + band, mb);
    }

    public void applyPreset(String name) {
        float[] p = EqPresets.PRESETS.get(name);
        if (p == null || eq == null) return;
        int n = bands();
        int[] centers = new int[n];
        for (short i = 0; i < n; i++) centers[i] = eq.getCenterFreq(i);
        short[] lv = EqPresets.toDeviceLevels(p, centers, range()[0], range()[1]);
        for (short i = 0; i < n; i++) setLevel(i, lv[i]);
        prefs.putString("eq_preset", name);
    }

    public String preset() { return prefs.getString("eq_preset", "Plano"); }

    public int bassStrength() { return prefs.getInt("bass", 0); }

    public void setBass(int strength0to1000) {
        prefs.putInt("bass", strength0to1000);
        if (bass != null && bass.getStrengthSupported()) {
            bass.setStrength((short) strength0to1000);
            bass.setEnabled(enabled() && strength0to1000 > 0);
        }
    }
}
