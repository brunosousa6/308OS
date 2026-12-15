package br.os308.shell.audio;

import java.util.EnumMap;
import java.util.Map;

/**
 * Matriz de capacidades do 308 Audio (contrato ROM 0.9, 04_308_AUDIO.md): o que cada controle pode fazer em cada rota.
 * Pura. O padrão é conservador: nada nasce confirmado; controle sem rota provada fica {@link Status#UNAVAILABLE}.
 *
 * <p>Fatos usados: a central tem PT2313 (bass/treble/loudness/fader/balance, sem EQ de 32 bandas) controlado pelo
 * {@code com.nwd.setting.service} (SettingFeature tx 6, {@code arm_ctrl_ic=1}, {@code arm_ctrl_dsp=0}); o DSP do app só está no
 * caminho do player local e da mídia do Android Auto (SourceStatus); FM e Bluetooth passam pela rota da NWD.
 * O ajuste nativo é UM só, global (sem perfil por fonte: docs/rom09/AUDIO_SOURCE_CAPABILITIES.md); as linhas por rota dizem
 * onde ele é audível, não que exista um valor por fonte.
 */
public final class AudioCapability {
    /** Rota de áudio (contrato: FM, BT_A2DP, ANDROID_AUTO_MEDIA, LOCAL_PLAYER, PHONE_SCO). */
    public enum Route { FM, BT_A2DP, ANDROID_AUTO_MEDIA, LOCAL_PLAYER, PHONE_SCO }

    public enum Control {
        BASS(true), MID_VENDOR_UNVERIFIED(true), TREBLE(true), LOUDNESS(true), BALANCE(true), FADER(true), PRESET(true),
        HEAVY_BASS_UNVERIFIED(true),
        EQ(false), PARAMETRIC_EQ(false), BASS_BOOST(false), PREAMP(false), LIMITER(false), HPF_LPF_IF_PATH_SUPPORTED(false);

        /** true = hardware/NWD (PT2313 via SettingFeature); false = DSP digital do app. */
        public final boolean nativeControl;
        Control(boolean n) { nativeControl = n; }
    }

    /**
     * Ordem de prova: UNAVAILABLE < AVAILABLE_UNVERIFIED < REQUESTED (enviado) < PUBLISHED (lido de volta) <
     * EFFECT_CONFIRMED_BY_USER (ouvido em campo).
     */
    public enum Status { UNAVAILABLE, AVAILABLE_UNVERIFIED, REQUESTED, PUBLISHED, EFFECT_CONFIRMED_BY_USER }

    private final EnumMap<Route, EnumMap<Control, Status>> m = new EnumMap<>(Route.class);

    private AudioCapability() {
        for (Route r : Route.values()) {
            EnumMap<Control, Status> row = new EnumMap<>(Control.class);
            for (Control c : Control.values()) row.put(c, Status.UNAVAILABLE);
            m.put(r, row);
        }
    }

    /** Matriz inicial da ROM 0.9 (sem nenhuma prova de efeito). */
    public static AudioCapability defaults() {
        AudioCapability a = new AudioCapability();
        for (Route r : Route.values()) {
            if (r == Route.PHONE_SCO) continue;            // voz da chamada: nada é alterado
            for (Control c : Control.values()) {
                if (!c.nativeControl) continue;
                // Médios (tipo 1): experimento, não oferta. Grave pesado (tipo 7): oferecido como EXPERIMENTAL por decisão do usuário
                // (2026-12-15); fica em AVAILABLE_UNVERIFIED ("efeito sem teste") até haver medição; nunca em PHONE_SCO.
                if (c == Control.MID_VENDOR_UNVERIFIED) continue;
                a.m.get(r).put(c, Status.AVAILABLE_UNVERIFIED);
            }
        }
        for (Route r : new Route[]{Route.ANDROID_AUTO_MEDIA, Route.LOCAL_PLAYER}) {
            for (Control c : Control.values()) {
                if (!c.nativeControl) a.m.get(r).put(c, Status.AVAILABLE_UNVERIFIED); // HPF existe no DspConfig (20..400 Hz)
            }
        }
        return a;
    }

    public Status get(Route r, Control c) { return m.get(r).get(c); }

    /** Pode ser oferecido na UI como controle ativo nesta rota. */
    public boolean offered(Route r, Control c) { return get(r, c) != Status.UNAVAILABLE; }

    /**
     * Avança a prova de um controle. Nunca rebaixa por engano nem promove o que é UNAVAILABLE (prova de rota nova exige
     * {@link #enable} com evidência registrada). Retorna o estado resultante.
     */
    public Status advance(Route r, Control c, Status to) {
        Status cur = get(r, c);
        if (cur == Status.UNAVAILABLE || to == null || to == Status.UNAVAILABLE) return cur;
        if (to.ordinal() > cur.ordinal()) m.get(r).put(c, to);
        return get(r, c);
    }

    /**
     * Registro de evidências que autorizam {@link #enable}: cada id só entra aqui junto de uma ADR e de uma medição/ensaio em campo
     * (ex.: efeito de um controle medido numa rota). Vazio de propósito: hoje nenhuma rota além das de {@link #defaults()} tem prova,
     * então {@code enable} nunca liga nada. Não há setter nem chamador livre: acrescentar um id é uma mudança de código revisada.
     */
    private static final java.util.Set<String> EVIDENCE_REGISTRY = java.util.Collections.emptySet();

    /** O id está no registro de evidências? (para testes e para a UI explicar o porquê). */
    public static boolean isRegisteredEvidence(String evidenceId) { return evidenceId != null && EVIDENCE_REGISTRY.contains(evidenceId); }

    /**
     * Liga um controle numa rota SÓ com um id do registro de evidências ({@link #isRegisteredEvidence}); nunca na chamada.
     * Sem id registrado devolve false e não altera nada.
     */
    public boolean enable(Route r, Control c, String evidenceId) {
        if (r == Route.PHONE_SCO || !isRegisteredEvidence(evidenceId)) return false;
        if (get(r, c) == Status.UNAVAILABLE) m.get(r).put(c, Status.AVAILABLE_UNVERIFIED);
        return true;
    }

    public Map<Control, Status> row(Route r) { return new EnumMap<>(m.get(r)); }
}
