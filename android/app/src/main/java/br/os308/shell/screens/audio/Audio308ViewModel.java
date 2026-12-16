package br.os308.shell.screens.audio;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.audio.AudioCapability;
import br.os308.shell.audio.AudioCapability.Control;
import br.os308.shell.audio.AudioCapability.Route;
import br.os308.shell.audio.AudioCapability.Status;
import br.os308.shell.audio.AudioRouteState;
import br.os308.shell.connections.SafeActionGate;
import br.os308.shell.connections.SafeActionGate.Action;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaGuard;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Modelo da tela 308 Audio (puro, sem android.*): o que cada controle mostra e se pode mudar AGORA, honesto por fonte.
 *
 * <p>Regras: (1) o ajuste nativo (tx 6) é UM só, global; a fonte só diz onde ele é audível, nunca há valor por fonte; (2) o Bass
 * Boost é o shelf de graves do DSP digital e só está ativo em player local / mídia do Android Auto com o DSP provadamente no
 * caminho, nas outras fontes é "indisponível nesta fonte"; (3) o tipo 7 da NWD NÃO é Bass Boost: é "Grave pesado (NWD, experimental)",
 * ajustável (decisão do usuário, 2026-12-15) mas sempre com o selo "efeito sem teste" até alguém medir; vai por eqSet como os demais; (4) toda mudança passa pelo {@link SafeActionGate}
 * (sem chamada nem ré; estado desconhecido = bloqueado); (5) o selo de cada controle vem do {@link AudioCapability.Status}.
 * Quem envia continua sendo só {@code NwdMediaControl.eqSet} e {@code DspSettings.save}; este modelo não envia nada.
 */
public final class Audio308ViewModel {
    public enum Id { BASS, TREBLE, BALANCE, FADER, LOUDNESS, HEAVY_BASS, BASS_BOOST, HPF }

    /** Selo por controle (rodapé). */
    public enum Seal {
        CONFIRMED(Audio308Texts.HEARD_LABEL), REFLECTED("valor refletido"), UNTESTED("efeito sem teste"), UNSUPPORTED("não suportado");
        public final String text;
        Seal(String t) { text = t; }
    }

    public static final String HEAVY_BASS_LABEL = "Grave pesado (NWD, experimental)";
    public static final String BASS_BOOST_LABEL = "Bass Boost (DSP digital)";
    public static final String HPF_LABEL = "HPF 90 Hz (DSP digital)";
    public static final String UNAVAILABLE_HERE = "indisponível nesta fonte";
    public static final String NATIVE_IS_GLOBAL = "Ajuste nativo único: vale para todas as fontes (a central não guarda um por fonte).";
    public static final String NO_SOURCE = "Nenhuma fonte tocando";

    /** Entradas (lidas pela tela a cada ciclo). */
    public static final class Inputs {
        public AudioCapability caps = AudioCapability.defaults();
        public SourceStatus[] sources = new SourceStatus[0];
        /** null = não lido (bloqueia: falha fechada). */
        public Boolean callActive, reverseActive;
        /** null = a central libera tx 6 (arm_ctrl_ic = 1); senão o motivo. */
        public String nativeBlock;
        public boolean dspBypass;
        public double bassBoostDb, hpfHz;
        /** Prova observada por controle (publicado de volta / confirmado pelo usuário); só sobe o selo, nunca desbloqueia. */
        public final EnumMap<Id, Status> proof = new EnumMap<>(Id.class);
    }

    /** Estado de um controle na tela. */
    public static final class ControlView {
        public final Id id;
        public final String label;
        public final boolean enabled;
        public final Seal seal;
        /** Por que está desabilitado (null = habilitado). */
        public final String reason;
        /** Estado curto ("ativo", "indisponível nesta fonte"…); "" quando não há. */
        public final String state;

        ControlView(Id id, String label, boolean enabled, Seal seal, String reason, String state) {
            this.id = id;
            this.label = label;
            this.enabled = enabled;
            this.seal = seal;
            this.reason = reason;
            this.state = state;
        }
    }

    public static final class Model {
        public final AudioRouteState route;
        public final String sourceLabel, footerChain, footerSeals;
        /** O DSP está em bypass (A/B em A ou fonte em nível BYPASS): configurações do DSP são salvas, mas sem efeito agora. */
        public boolean bypass;
        /** null = ajuste nativo permitido agora; senão o motivo do bloqueio (chamada, ré, central). */
        public final String nativeBlock;
        private final ControlView[] views;

        Model(AudioRouteState route, String sourceLabel, String footerChain, String footerSeals, String nativeBlock, ControlView[] views) {
            this.route = route;
            this.sourceLabel = sourceLabel;
            this.footerChain = footerChain;
            this.footerSeals = footerSeals;
            this.nativeBlock = nativeBlock;
            this.views = views;
        }

        public ControlView control(Id id) { return views[id.ordinal()]; }
    }

    private static final SafeActionGate GATE = SafeActionGate.production();
    private static final Control[] CAP = new Control[Id.values().length];
    static {
        CAP[Id.BASS.ordinal()] = Control.BASS;
        CAP[Id.TREBLE.ordinal()] = Control.TREBLE;
        CAP[Id.BALANCE.ordinal()] = Control.BALANCE;
        CAP[Id.FADER.ordinal()] = Control.FADER;
        CAP[Id.LOUDNESS.ordinal()] = Control.LOUDNESS;
        CAP[Id.HEAVY_BASS.ordinal()] = Control.HEAVY_BASS_UNVERIFIED;
        CAP[Id.BASS_BOOST.ordinal()] = Control.BASS_BOOST;
        CAP[Id.HPF.ordinal()] = Control.HPF_LPF_IF_PATH_SUPPORTED;
    }

    private Audio308ViewModel() { }

    /** Validade do estado de chamada vindo do hub: sem atualização por mais que isto, vira desconhecido (falha fechada). */
    public static final long CALL_TTL_MS = 10_000;

    /** Estado da chamada para o gate: {@code raw} = key_bt_state do Settings, {@code hub} = estado fresco do CallStateHub (ou UNKNOWN). Qualquer um acusando chamada vence; sem leitura = null. */
    public static Boolean callState(Integer raw, br.os308.shell.vehicle.CallState hub) { return callState(raw, hub, 0L); }

    /** Igual ao anterior, mas o estado do hub só vale se tem até {@link #CALL_TTL_MS} (idade desconhecida/negativa = vencido). */
    public static Boolean callState(Integer raw, br.os308.shell.vehicle.CallState hub, long hubAgeMs) {
        br.os308.shell.vehicle.CallState a = br.os308.shell.vehicle.CallState.fromRaw(raw);
        br.os308.shell.vehicle.CallState b = hub == null || hubAgeMs < 0 || hubAgeMs > CALL_TTL_MS ? br.os308.shell.vehicle.CallState.UNKNOWN : hub;
        if (a.isCall() || b.isCall()) return Boolean.TRUE;
        if (a == br.os308.shell.vehicle.CallState.IDLE || b == br.os308.shell.vehicle.CallState.IDLE) return Boolean.FALSE;
        return null;
    }

    /** Ré a partir do backcar_state do Settings (0 = sem ré); null = não lido. */
    public static Boolean reverseOf(Integer backcar) { return backcar == null ? null : Boolean.valueOf(backcar.intValue() != 0); }

    /** Id do controle nativo de um tipo de tx 6 (null = o 308 Audio não controla este tipo). */
    public static Id idOfType(int type) {
        switch (type) {
            case 0: return Id.TREBLE;
            case 2: return Id.BASS;
            case 7: return Id.HEAVY_BASS;
            case 12: return Id.FADER;
            case 13: return Id.BALANCE;
            case 17: return Id.LOUDNESS;
            default: return null;
        }
    }

    /** Chave de Settings.System do controle nativo (readback e confirmação de efeito). */
    public static String settingKey(Id id) {
        switch (id) {
            case TREBLE: return NwdEqBaseline.K_TREBLE;
            case BASS: return NwdEqBaseline.K_BASS;
            case HEAVY_BASS: return NwdEqBaseline.K_HEAVY;
            case FADER: return NwdEqBaseline.K_FADER;
            case BALANCE: return NwdEqBaseline.K_BALANCE;
            case LOUDNESS: return NwdEqBaseline.K_LOUDNESS;
            default: return null;
        }
    }

    public static boolean isNative(Id id) { return CAP[id.ordinal()].nativeControl; }

    /** Rota atual: chamada vence; senão a primeira fonte em uso; sem fonte = rota nula (sem prova de DSP). */
    public static AudioRouteState routeOf(Inputs in) {
        boolean call = Boolean.TRUE.equals(in.callActive), rev = Boolean.TRUE.equals(in.reverseActive);
        if (call) return new AudioRouteState(Route.PHONE_SCO, Boolean.FALSE, true, rev);
        SourceStatus first = null;
        if (in.sources != null) {
            for (SourceStatus s : in.sources) if (s != null && s.inUse) { first = s; break; }
        }
        if (first == null) return new AudioRouteState(null, null, false, rev);
        Boolean dsp;
        switch (first.level) {
            case ACTIVE: case BYPASS: dsp = Boolean.TRUE; break;
            case NONE: dsp = Boolean.FALSE; break;
            default: dsp = null;            // preparado, ocioso ou desconhecido: sem prova de caminho
        }
        return new AudioRouteState(AudioRouteState.routeOf(first.source), dsp, false, rev);
    }

    static String routeLabel(Route r) {
        if (r == null) return NO_SOURCE;
        switch (r) {
            case FM: return "Rádio FM";
            case BT_A2DP: return "Música Bluetooth";
            case ANDROID_AUTO_MEDIA: return "Android Auto (mídia)";
            case LOCAL_PLAYER: return "Player local";
            default: return "Chamada";
        }
    }

    /** Motivo legível do gate (chave do {@link SafeActionGate.Decision}). */
    static String gateReason(String key) {
        switch (key) {
            case "chamada_ativa": return "bloqueado: chamada ativa";
            case "chamada_desconhecida": return "bloqueado: estado da chamada não lido";
            case "re_ativa": return "bloqueado: marcha à ré";
            case "re_desconhecida": return "bloqueado: estado da ré não lido";
            default: return "bloqueado: " + key;
        }
    }

    /** Gate do ajuste nativo/DSP para as entradas (null = permitido). */
    public static String gateBlock(Inputs in, Action a) {
        SafeActionGate.Decision d = GATE.check(a, new SafeActionGate.Context(null, in.callActive, in.reverseActive, false, null));
        return d.allowed ? null : gateReason(d.reasonKey);
    }

    private static Seal seal(Status s) {
        switch (s) {
            case EFFECT_CONFIRMED_BY_USER: return Seal.CONFIRMED;
            case PUBLISHED: return Seal.REFLECTED;
            case UNAVAILABLE: return Seal.UNSUPPORTED;
            default: return Seal.UNTESTED;       // AVAILABLE_UNVERIFIED e REQUESTED: enviado ou oferecido, sem efeito provado
        }
    }

    private static Status max(Status a, Status b) { return b != null && b.ordinal() > a.ordinal() ? b : a; }

    public static Model build(Inputs in) {
        AudioRouteState rs = routeOf(in);
        Route r = rs.route;
        // nativo é global: com fonte ociosa ou chamada, a oferta é a da rota de mídia (FM), nunca a de SCO (nada nasce oferecido ali)
        Route nativeRef = r == null || r == Route.PHONE_SCO ? Route.FM : r;
        String nativeGate = gateBlock(in, Action.AUDIO_NATIVE_WRITE);
        String dspGate = gateBlock(in, Action.AUDIO_DSP_CHANGE);
        String nativeBlock = in.nativeBlock != null ? in.nativeBlock : nativeGate;
        ControlView[] v = new ControlView[Id.values().length];
        for (Id id : Id.values()) {
            Control c = CAP[id.ordinal()];
            if (c.nativeControl) v[id.ordinal()] = nativeView(in, id, c, nativeRef, nativeBlock);
            else v[id.ordinal()] = dspView(in, id, c, rs, dspGate);
        }
        String src = r == null ? NO_SOURCE : routeLabel(r);
        Model model = new Model(rs, src, footerChain(rs), footerSeals(v), nativeBlock, v);
        model.bypass = bypassOf(in);
        return model;
    }

    /** DSP em bypass: chave A/B do app ou a primeira fonte em uso reporta o nível BYPASS. */
    static boolean bypassOf(Inputs in) {
        if (in.dspBypass) return true;
        if (in.sources != null) {
            for (SourceStatus s : in.sources) if (s != null && s.inUse) return s.level == SourceStatus.Level.BYPASS;
        }
        return false;
    }

    private static ControlView nativeView(Inputs in, Id id, Control c, Route ref, String block) {
        String label = id == Id.HEAVY_BASS ? HEAVY_BASS_LABEL : label(id);
        boolean offered = in.caps.offered(ref, c);
        if (!offered) {
            String why = id == Id.HEAVY_BASS ? Audio308Texts.HEAVY_NOTE : "sem suporte nesta central";
            return new ControlView(id, label, false, Seal.UNSUPPORTED, why, "");
        }
        Status st = max(in.caps.get(ref, c), in.proof.get(id));
        if (in.nativeBlock != null) return new ControlView(id, label, false, id == Id.HEAVY_BASS ? Seal.UNTESTED : Seal.UNSUPPORTED, in.nativeBlock, "");
        // Grave pesado: o selo é SEMPRE "efeito sem teste" (nada mediu o efeito; "refletido" só diz que a central publicou o valor)
        Seal sl = id == Id.HEAVY_BASS ? Seal.UNTESTED : seal(st);
        return new ControlView(id, label, block == null, sl, block, "");
    }

    private static ControlView dspView(Inputs in, Id id, Control c, AudioRouteState rs, String dspGate) {
        String label = id == Id.BASS_BOOST ? BASS_BOOST_LABEL : HPF_LABEL;
        Route r = rs.route;
        boolean here = r != null && in.caps.offered(r, c) && Boolean.TRUE.equals(rs.dspInPath);
        if (!here) {
            boolean never = r == Route.FM || r == Route.BT_A2DP || r == Route.PHONE_SCO || Boolean.FALSE.equals(rs.dspInPath);
            String why = r == null ? NO_SOURCE + ": o DSP só atua em player local e mídia do Android Auto"
                    : never ? UNAVAILABLE_HERE : "caminho do DSP não verificado agora";
            return new ControlView(id, label, false, never ? Seal.UNSUPPORTED : Seal.UNTESTED, why,
                    never ? UNAVAILABLE_HERE : "não verificado");
        }
        Status st = max(in.caps.get(r, c), in.proof.get(id));
        if (dspGate != null) return new ControlView(id, label, false, seal(st), dspGate, "");
        String state;
        boolean byp = bypassOf(in);
        if (id == Id.BASS_BOOST) {
            state = byp ? "DSP configurado, sem efeito (bypass)" : in.bassBoostDb > 0 ? "ativo +" + fmt(in.bassBoostDb) + " dB" : "disponível, desligado";
        } else {
            state = byp ? "DSP configurado, sem efeito (bypass)" : in.hpfHz > 0 ? "ativo" : "disponível, desligado";
        }
        return new ControlView(id, label, true, seal(st), null, state);
    }

    static String fmt(double d) {
        double r = Math.round(d * 10) / 10.0;
        return (r == Math.floor(r) ? String.valueOf((long) r) : String.valueOf(r)).replace('.', ',');
    }

    static String label(Id id) {
        switch (id) {
            case BASS: return "Graves";
            case TREBLE: return "Agudos";
            case BALANCE: return "Balanço";
            case FADER: return "Fader";
            case LOUDNESS: return "Loudness";
            case HEAVY_BASS: return HEAVY_BASS_LABEL;
            case BASS_BOOST: return BASS_BOOST_LABEL;
            default: return HPF_LABEL;
        }
    }

    /** Cadeia do rodapé: {@link AudioRouteState#chain()} com o nome legível da rota e o elo PT2313 marcado como provável. */
    static String footerChain(AudioRouteState rs) {
        String c = rs.chain();
        String name = rs.route == null ? "?" : rs.route.name();
        String label = routeLabel(rs.route);
        return (c.startsWith(name) ? label + c.substring(name.length()) : c).replace("PT2313", "PT2313 (provável)");
    }

    static String shortName(Id id) {
        switch (id) {
            case HEAVY_BASS: return "Grave pesado";
            case BASS_BOOST: return "Bass Boost";
            case HPF: return "HPF";
            default: return label(id);
        }
    }

    /** Selos agrupados: "efeito sem teste: Graves, Agudos · não suportado: Grave pesado". */
    static String footerSeals(ControlView[] views) {
        StringBuilder out = new StringBuilder();
        for (Seal s : Seal.values()) {
            StringBuilder names = new StringBuilder();
            for (ControlView cv : views) {
                if (cv.seal != s) continue;
                names.append(names.length() == 0 ? "" : ", ").append(shortName(cv.id));
            }
            if (names.length() > 0) out.append(out.length() == 0 ? "" : " · ").append(s.text).append(": ").append(names);
        }
        return out.toString();
    }

    // ---- planos de preset (nada é enviado aqui)

    /** Estado do preset do app após um ajuste manual aceito, inclusive no DSP. */
    public static String presetAfterManualEdit(String activePreset) {
        return Audio308Presets.isFactory(activePreset) ? ParamEdit.CUSTOM : activePreset;
    }

    public static final class ManualNativeEdit {
        public final String preset;
        public final NwdMediaGuard.Command command;

        private ManualNativeEdit(String preset, NwdMediaGuard.Command command) {
            this.preset = preset;
            this.command = command;
        }
    }

    /** Planeja um ajuste aceito pelo gate. O próprio comando de tom faz a transição para mcu_eq=0. */
    public static ManualNativeEdit planManualNativeEdit(String activePreset, Model model, int type, int value) {
        Id id = idOfType(type);
        if (id == null || !model.control(id).enabled) {
            return new ManualNativeEdit(activePreset, null);
        }
        // Enviar também tipo 5=0 recarregaria a memória de tons da central.
        return new ManualNativeEdit(presetAfterManualEdit(activePreset),
                NwdMediaGuard.Command.eqSetAudioParam(type, value));
    }

    /** Resultado de escolher um preset: o que enviar ao nativo (tipo, valor), a config do DSP e a mensagem para a UI. */
    public static final class PresetPlan {
        public final List<int[]> nativeSends = new ArrayList<>();
        public DspConfig dsp;
        public String message = "";
        public boolean nothingToDo;
    }

    /**
     * Plano de um preset. {@code maxTone} = faixa lida (mcu_max_treble_tenor_bass_volume), {@code current} = leitura do Settings,
     * {@code mineNative}/{@code mineDsp} = "Meu Som" salvo (null = não há). Nunca inclui tipo 1, 5, 7 nem 17.
     */
    public static PresetPlan planPreset(String name, Model m, int maxTone, NwdEqBaseline current, NwdEqBaseline mineNative,
                                        DspConfig currentDsp, DspConfig mineDsp) {
        PresetPlan p = new PresetPlan();
        Audio308Presets.Preset f = Audio308Presets.get(name);
        Integer bass, treble, fader = null, balance = null;
        DspConfig dsp;
        if (f != null) {
            if (maxTone < 2) { p.message = "Faixa de graves/agudos não lida: nada enviado."; p.nothingToDo = true; return p; }
            bass = Integer.valueOf(Audio308Presets.raw(f.bassSteps, maxTone));
            treble = Integer.valueOf(Audio308Presets.raw(f.trebleSteps, maxTone));
            dsp = Audio308Presets.dspFor(f, currentDsp);
        } else if (Audio308Presets.MEU_SOM.equals(name)) {
            if (mineNative == null) { p.message = "Nenhum Meu Som salvo ainda. Ajuste e toque em Salvar Meu Som."; p.nothingToDo = true; return p; }
            bass = mineNative.bass;
            treble = mineNative.treble;
            fader = mineNative.fader;
            balance = mineNative.balance;
            dsp = mineDsp;
        } else {
            p.message = "Preset desconhecido."; p.nothingToDo = true; return p;
        }
        StringBuilder msg = new StringBuilder();
        if (m.nativeBlock != null) {
            msg.append("Ajuste nativo ").append(m.nativeBlock).append(". ");
        } else {
            add(p, 2, bass, current == null ? null : current.bass, current != null && current.eq != null && current.eq.intValue() != 0);
            add(p, 0, treble, current == null ? null : current.treble, current != null && current.eq != null && current.eq.intValue() != 0);
            add(p, 12, fader, current == null ? null : current.fader, false);
            add(p, 13, balance, current == null ? null : current.balance, false);
            msg.append(p.nativeSends.isEmpty() ? "Nativo já estava assim. " : "Nativo (global, vale p/ todas as fontes): " + p.nativeSends.size() + " ajuste(s). ");
        }
        if (dsp != null) {
            ControlView bb = m.control(Id.BASS_BOOST);
            if (bb.enabled && m.bypass) { p.dsp = dsp; msg.append("DSP digital ").append("configurado, sem efeito (bypass). "); }
            else if (bb.enabled) { p.dsp = dsp; msg.append("DSP digital aplicado (player/Android Auto). "); }
            else msg.append("Parte digital não aplicada (").append(bb.reason == null ? "" : bb.reason).append("). ");
        }
        if (f != null && f.bassSteps > 0 && m.nativeBlock == null) {
            msg.append("Graves nativos +").append(f.bassSteps).append(" passo (analógico, sem HPF, efeito não medido). ");
        }
        msg.append("Loudness não muda por preset.");
        p.message = msg.toString();
        p.nothingToDo = p.nativeSends.isEmpty() && p.dsp == null;
        return p;
    }

    private static void add(PresetPlan p, int type, Integer want, Integer cur, boolean presetActive) {
        if (want == null) return;
        // com preset da central ativo (mcu_eq != 0) o valor lido de graves/agudos é só memória: enviar sempre leva ao ajuste personalizado
        if (!presetActive && want.equals(cur)) return;
        p.nativeSends.add(new int[] {type, want.intValue()});
    }
}
