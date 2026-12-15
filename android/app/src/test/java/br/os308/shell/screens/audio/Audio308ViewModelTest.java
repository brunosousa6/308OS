package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.audio.AudioCapability;
import br.os308.shell.audio.AudioCapability.Route;
import br.os308.shell.audio.AudioCapability.Status;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.screens.audio.Audio308ViewModel.ControlView;
import br.os308.shell.screens.audio.Audio308ViewModel.Id;
import br.os308.shell.screens.audio.Audio308ViewModel.Inputs;
import br.os308.shell.screens.audio.Audio308ViewModel.Model;
import br.os308.shell.screens.audio.Audio308ViewModel.PresetPlan;
import br.os308.shell.screens.audio.Audio308ViewModel.Seal;
import br.os308.shell.screens.audio.SourceStatus.Level;
import br.os308.shell.screens.audio.SourceStatus.Source;
import org.junit.Test;

/** Modelo do 308 Audio: capacidade por fonte, selos, gate de chamada/ré, Bass Boost só com DSP no caminho, Grave pesado. */
public class Audio308ViewModelTest {
    private static Inputs in(SourceStatus s) {
        Inputs i = new Inputs();
        i.sources = s == null ? new SourceStatus[0] : new SourceStatus[] {s};
        i.callActive = Boolean.FALSE;
        i.reverseActive = Boolean.FALSE;
        return i;
    }

    private static SourceStatus player() { return SourceStatus.player(true, false, "", true, false); }

    private static SourceStatus aa(Level l) { return new SourceStatus(Source.ANDROID_AUTO, l, "x", true); }

    @Test public void fmAndBluetoothHaveNoBassBoostButNativeWorks() {
        for (SourceStatus s : new SourceStatus[] {SourceStatus.radio(true), SourceStatus.bluetooth(true)}) {
            Model m = Audio308ViewModel.build(in(s));
            ControlView bb = m.control(Id.BASS_BOOST);
            assertFalse(bb.enabled);
            assertEquals(Audio308ViewModel.UNAVAILABLE_HERE, bb.state);
            assertEquals(Seal.UNSUPPORTED, bb.seal);
            assertTrue(m.control(Id.BASS).enabled);
            assertTrue(m.control(Id.LOUDNESS).enabled);
            assertFalse(m.control(Id.HPF).enabled);
        }
    }

    @Test public void bassBoostActiveOnlyForPlayerAndAaWithProvenDsp() {
        Model p = Audio308ViewModel.build(in(player()));
        assertTrue(p.control(Id.BASS_BOOST).enabled);
        assertEquals("disponível, desligado", p.control(Id.BASS_BOOST).state);
        Model a = Audio308ViewModel.build(in(aa(Level.ACTIVE)));
        assertTrue(a.control(Id.BASS_BOOST).enabled);
        Inputs on = in(aa(Level.ACTIVE));
        on.bassBoostDb = 2.5;
        assertEquals("ativo +2,5 dB", Audio308ViewModel.build(on).control(Id.BASS_BOOST).state);
        // preparado / ocioso / desconhecido: sem prova de caminho, nunca "ativo" nem habilitado
        for (Level l : new Level[] {Level.READY, Level.UNKNOWN, Level.IDLE}) {
            Inputs i = in(aa(l));
            i.bassBoostDb = 3;
            ControlView bb = Audio308ViewModel.build(i).control(Id.BASS_BOOST);
            assertFalse(l.name(), bb.enabled);
            assertFalse(l.name(), bb.state.startsWith("ativo"));
        }
        // player no fallback sem DSP
        Model fb = Audio308ViewModel.build(in(SourceStatus.player(false, true, "codec", true, false)));
        assertFalse(fb.control(Id.BASS_BOOST).enabled);
        assertEquals(Audio308ViewModel.UNAVAILABLE_HERE, fb.control(Id.BASS_BOOST).state);
    }

    @Test public void bypassIsInThePathButSaysNoEffect() {
        Inputs i = in(SourceStatus.player(true, false, "", true, true));
        i.dspBypass = true;
        i.bassBoostDb = 3;
        ControlView bb = Audio308ViewModel.build(i).control(Id.BASS_BOOST);
        assertTrue(bb.enabled);
        assertTrue(bb.state.contains("bypass"));
    }

    @Test public void bypassPresetMessageDoesNotClaimAppliedEffect() {
        Inputs i = in(SourceStatus.player(true, false, "", true, true));   // fonte em nível BYPASS
        Model m = Audio308ViewModel.build(i);
        assertTrue(m.bypass);
        PresetPlan p = Audio308ViewModel.planPreset(Audio308Presets.EQUILIBRADO, m, 14, cur(0, 3, 3, 0), null, DspConfig.defaults(), null);
        assertFalse(p.message, p.message.contains("DSP digital aplicado"));
        assertTrue(p.message, p.message.contains("configurado, sem efeito (bypass)"));
        Inputs ok = in(player());
        assertFalse(Audio308ViewModel.build(ok).bypass);
        PresetPlan q = Audio308ViewModel.planPreset(Audio308Presets.EQUILIBRADO, Audio308ViewModel.build(ok), 14, cur(0, 3, 3, 0), null, DspConfig.defaults(), null);
        assertTrue(q.message, q.message.contains("DSP digital aplicado"));
    }

    @Test public void callOrReverseBlockEverythingAndUnknownFailsClosed() {
        for (int k = 0; k < 4; k++) {
            Inputs i = in(player());
            if (k == 0) i.callActive = Boolean.TRUE;
            if (k == 1) i.callActive = null;
            if (k == 2) i.reverseActive = Boolean.TRUE;
            if (k == 3) i.reverseActive = null;
            Model m = Audio308ViewModel.build(i);
            assertNotNull("k=" + k, m.nativeBlock);
            for (Id id : new Id[] {Id.BASS, Id.TREBLE, Id.BALANCE, Id.FADER, Id.LOUDNESS, Id.BASS_BOOST, Id.HPF}) {
                assertFalse("k=" + k + " " + id, m.control(id).enabled);
                assertNotNull(m.control(id).reason);
            }
        }
        Model call = Audio308ViewModel.build(withCall());
        assertEquals(Route.PHONE_SCO, call.route.route);
        assertTrue(call.nativeBlock.contains("chamada"));
        assertTrue(call.footerChain.contains("Chamada"));
    }

    private static Inputs withCall() {
        Inputs i = in(player());
        i.callActive = Boolean.TRUE;
        return i;
    }

    @Test public void idleSourceStillAllowsGlobalNativeAdjustment() {
        Model m = Audio308ViewModel.build(in(null));
        assertNull(m.nativeBlock);
        assertTrue(m.control(Id.BASS).enabled);
        assertTrue(m.control(Id.TREBLE).enabled);
        assertTrue(m.control(Id.LOUDNESS).enabled);
        assertFalse(m.control(Id.BASS_BOOST).enabled);
        assertEquals(Audio308ViewModel.NO_SOURCE, m.sourceLabel);
    }

    @Test public void armBlockedMeansNothingNativeIsEnabled() {
        Inputs i = in(player());
        i.nativeBlock = "arm_ctrl_ic != 1";
        Model m = Audio308ViewModel.build(i);
        assertFalse(m.control(Id.BASS).enabled);
        assertEquals(Seal.UNSUPPORTED, m.control(Id.BASS).seal);
        assertTrue(m.control(Id.BASS_BOOST).enabled);     // o DSP digital não depende do ARM da central
    }

    @Test public void heavyBassIsLabeledExperimentalAdjustableAndUntested() {
        assertEquals("Grave pesado (NWD, experimental)", Audio308ViewModel.HEAVY_BASS_LABEL);
        assertFalse(Audio308ViewModel.HEAVY_BASS_LABEL.contains("Bass Boost"));
        assertFalse(Audio308ViewModel.BASS_BOOST_LABEL.contains("Grave pesado"));
        assertTrue(Audio308ViewModel.isNative(Id.HEAVY_BASS));
        assertFalse(Audio308ViewModel.isNative(Id.BASS_BOOST));
        assertEquals(Id.HEAVY_BASS, Audio308ViewModel.idOfType(7));
        assertEquals("mcu_heavy_bass", Audio308ViewModel.settingKey(Id.HEAVY_BASS));
        for (SourceStatus s : new SourceStatus[] {player(), SourceStatus.radio(true), SourceStatus.bluetooth(true), null}) {
            ControlView h = Audio308ViewModel.build(in(s)).control(Id.HEAVY_BASS);
            assertEquals(Audio308ViewModel.HEAVY_BASS_LABEL, h.label);
            assertTrue(h.enabled);
            assertEquals(Seal.UNTESTED, h.seal);
        }
        // mesmo gate dos outros: chamada, ré e leitura desconhecida bloqueiam; ARM bloqueado também
        Inputs call = in(player());
        call.callActive = Boolean.TRUE;
        assertFalse(Audio308ViewModel.build(call).control(Id.HEAVY_BASS).enabled);
        Inputs rev = in(player());
        rev.reverseActive = null;
        assertFalse(Audio308ViewModel.build(rev).control(Id.HEAVY_BASS).enabled);
        Inputs arm = in(player());
        arm.nativeBlock = "arm_ctrl_ic != 1";
        assertFalse(Audio308ViewModel.build(arm).control(Id.HEAVY_BASS).enabled);
        // sem oferta na matriz (ex.: removido) = desabilitado e com nota honesta
        Inputs none = in(player());
        none.caps = AudioCapability.defaults();
        assertTrue(none.caps.offered(Route.FM, AudioCapability.Control.HEAVY_BASS_UNVERIFIED));
    }

    @Test public void sealsFollowTheProofLevel() {
        Inputs i = in(player());
        assertEquals(Seal.UNTESTED, Audio308ViewModel.build(i).control(Id.TREBLE).seal);
        i.proof.put(Id.TREBLE, Status.REQUESTED);
        assertEquals(Seal.UNTESTED, Audio308ViewModel.build(i).control(Id.TREBLE).seal);
        i.proof.put(Id.TREBLE, Status.PUBLISHED);
        assertEquals(Seal.REFLECTED, Audio308ViewModel.build(i).control(Id.TREBLE).seal);
        i.proof.put(Id.TREBLE, Status.EFFECT_CONFIRMED_BY_USER);
        assertEquals(Seal.CONFIRMED, Audio308ViewModel.build(i).control(Id.TREBLE).seal);
        assertEquals("marcado pelo usuário (não é prova física)", Seal.CONFIRMED.text);
        assertEquals("valor refletido", Seal.REFLECTED.text);
        assertEquals("efeito sem teste", Seal.UNTESTED.text);
        assertEquals("não suportado", Seal.UNSUPPORTED.text);
        // prova nunca desbloqueia o que a matriz não oferece (Bass Boost em FM)
        Inputs fm = in(SourceStatus.radio(true));
        fm.proof.put(Id.BASS_BOOST, Status.EFFECT_CONFIRMED_BY_USER);
        assertEquals(Seal.UNSUPPORTED, Audio308ViewModel.build(fm).control(Id.BASS_BOOST).seal);
    }

    @Test public void footerShowsChainAndGroupedSeals() {
        Model p = Audio308ViewModel.build(in(player()));
        assertTrue(p.footerChain, p.footerChain.startsWith("Player local → DSP 308 → PT2313 (provável) → RCA/Taramps"));
        assertTrue(p.footerSeals, p.footerSeals.contains("efeito sem teste: Graves, Agudos"));
        assertTrue(p.footerSeals, p.footerSeals.contains("Grave pesado"));
        assertFalse(p.footerSeals.contains("não suportado: Grave pesado"));
        Model f = Audio308ViewModel.build(in(SourceStatus.radio(true)));
        assertTrue(f.footerChain, f.footerChain.startsWith("Rádio FM → sem DSP → PT2313 (provável)"));
        assertTrue(f.footerSeals.contains("não suportado: Bass Boost, HPF"));
    }

    // ---- presets

    private static NwdEqBaseline cur(int eq, int bass, int treble, int loud) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = eq; b.bass = bass; b.treble = treble; b.loudness = loud; b.fader = 7; b.balance = 7;
        return b;
    }

    @Test public void presetPlansNeverTouchHeavyMidPresetOrLoudness() {
        Model m = Audio308ViewModel.build(in(player()));
        for (String n : Audio308Presets.NAMES) {
            NwdEqBaseline mine = cur(0, 9, 6, 0);
            PresetPlan p = Audio308ViewModel.planPreset(n, m, 14, cur(0, 3, 3, 0), mine, DspConfig.defaults(), DspConfig.defaults());
            for (int[] s : p.nativeSends) {
                assertTrue(n + " tipo " + s[0], s[0] == 0 || s[0] == 2 || s[0] == 12 || s[0] == 13);
                assertTrue(s[1] >= 0 && s[1] <= 14);
            }
        }
        PresetPlan eq = Audio308ViewModel.planPreset(Audio308Presets.EQUILIBRADO, m, 14, cur(0, 3, 3, 0), null, DspConfig.defaults(), null);
        assertEquals(2, eq.nativeSends.size());
        assertEquals(7, eq.nativeSends.get(0)[1]);
        PresetPlan gp = Audio308ViewModel.planPreset(Audio308Presets.GRAVE_PRESENTE, m, 14, cur(0, 7, 7, 0), null, DspConfig.defaults(), null);
        assertEquals(1, gp.nativeSends.size());
        assertEquals(8, gp.nativeSends.get(0)[1]);
        assertTrue(gp.message, gp.message.contains("analógico"));
        assertNotNull(eq.dsp);
    }

    @Test public void presetOnBlockedOrNonDspSourceSendsNothingOrSkipsDsp() {
        Inputs i = in(player());
        i.callActive = Boolean.TRUE;
        PresetPlan p = Audio308ViewModel.planPreset(Audio308Presets.VOZ, Audio308ViewModel.build(i), 14, cur(0, 3, 3, 0), null, DspConfig.defaults(), null);
        assertTrue(p.nativeSends.isEmpty());
        assertNull(p.dsp);
        assertTrue(p.nothingToDo);
        PresetPlan fm = Audio308ViewModel.planPreset(Audio308Presets.GRAVE_PRESENTE, Audio308ViewModel.build(in(SourceStatus.radio(true))), 14,
                cur(0, 7, 7, 0), null, DspConfig.defaults(), null);
        assertFalse(fm.nativeSends.isEmpty());         // nativo é global
        assertNull(fm.dsp);                            // DSP não está nesta rota
        assertTrue(fm.message.contains(Audio308ViewModel.UNAVAILABLE_HERE));
    }

    @Test public void meuSomNeedsSavedProfileAndNeverCarriesLoudness() {
        Model m = Audio308ViewModel.build(in(player()));
        assertTrue(Audio308ViewModel.planPreset(Audio308Presets.MEU_SOM, m, 14, cur(0, 7, 7, 0), null, DspConfig.defaults(), null).nothingToDo);
        NwdEqBaseline mine = cur(0, 9, 5, 1);
        PresetPlan p = Audio308ViewModel.planPreset(Audio308Presets.MEU_SOM, m, 14, cur(0, 7, 7, 0), mine, DspConfig.defaults(), DspConfig.defaults());
        for (int[] s : p.nativeSends) assertTrue(s[0] != 17 && s[0] != 5 && s[0] != 7 && s[0] != 1);
        assertEquals(2, p.nativeSends.size());
    }

    @Test public void presetOverActiveCentralPresetAlwaysSendsTones() {
        Model m = Audio308ViewModel.build(in(player()));
        // preset da central ativo (mcu_eq=1): graves/agudos lidos são memória; enviar leva ao ajuste personalizado
        PresetPlan p = Audio308ViewModel.planPreset(Audio308Presets.EQUILIBRADO, m, 14, cur(1, 7, 7, 1), null, DspConfig.defaults(), null);
        assertEquals(2, p.nativeSends.size());
    }
}
