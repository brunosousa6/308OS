package br.os308.shell.connections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.audio.AudioCapability;
import br.os308.shell.audio.AudioCapability.Control;
import br.os308.shell.audio.AudioCapability.Route;
import br.os308.shell.audio.AudioCapability.Status;
import br.os308.shell.audio.AudioRouteState;
import br.os308.shell.connections.SafeActionGate.Action;
import java.util.EnumMap;
import java.util.EnumSet;
import org.junit.Test;

/** Contratos puros da ROM 0.9 (R09 Etapa 1). */
public class Rom09ContractsTest {
    private static SafeActionGate.Context parked(boolean confirmed) {
        return new SafeActionGate.Context(false, false, false, confirmed, ConnectionState.SPP_STUCK);
    }

    @Test public void macIsMasked() {
        assertEquals("…8DC5", ConnectionDevice.maskId("AA:BB:CC:DD:8D:C5"));
        assertEquals("…8DC5", ConnectionDevice.maskId("aabbccdd8dc5"));
        assertEquals("usb-aa", ConnectionDevice.maskId("usb-aa"));
        assertEquals("?", ConnectionDevice.maskId(null));
    }

    @Test public void phoneConnectedWhileObdStuckAreIndependent() {
        EnumMap<LinkLayer, ConnectionState> obd = new EnumMap<>(LinkLayer.class);
        obd.put(LinkLayer.SPP_INSTANCE, ConnectionState.CONNECTED);
        obd.put(LinkLayer.LOCAL_SOCKET, ConnectionState.FAILED);
        ConnectionDevice o = new ConnectionDevice("AA:BB:CC:DD:8D:C5", ConnectionRole.OBD, ConnectionState.SPP_STUCK, "spp_preso", 10, obd);
        ConnectionDevice p = new ConnectionDevice("AA:BB:CC:DD:33:20", ConnectionRole.PHONE, ConnectionState.CONNECTED, null, 10, null);
        assertTrue(o.state.isProblem());
        assertTrue(p.state.isLinked());
        assertEquals(ConnectionState.CONNECTED, o.layer(LinkLayer.SPP_INSTANCE));
        assertEquals(ConnectionState.FAILED, o.layer(LinkLayer.LOCAL_SOCKET));
        assertEquals(ConnectionState.UNKNOWN, o.layer(LinkLayer.OBD_DATA));
    }

    @Test public void productionNeverReleasesSppOrRestartsStack() {
        SafeActionGate g = SafeActionGate.production();
        for (Action a : new Action[]{Action.BT_SPP_INSTANCE_RELEASE, Action.BT_STACK_RESTART}) {
            SafeActionGate.Decision d = g.check(a, parked(true));
            assertFalse(d.allowed);
            assertEquals("metodo_nao_provado", d.reasonKey);
        }
    }

    @Test public void provenRecoveryStillNeedsParkedNoCallNoReverseAndConfirmation() {
        SafeActionGate g = SafeActionGate.withProven(EnumSet.of(Action.BT_STACK_RESTART));
        assertEquals("conducao_desconhecida", g.check(Action.BT_STACK_RESTART,
                new SafeActionGate.Context(null, false, false, true, null)).reasonKey);
        assertEquals("em_movimento", g.check(Action.BT_STACK_RESTART,
                new SafeActionGate.Context(true, false, false, true, null)).reasonKey);
        assertEquals("chamada_ativa", g.check(Action.BT_STACK_RESTART,
                new SafeActionGate.Context(false, true, false, true, null)).reasonKey);
        assertEquals("re_ativa", g.check(Action.BT_STACK_RESTART,
                new SafeActionGate.Context(false, false, true, true, null)).reasonKey);
        SafeActionGate.Decision noConfirm = g.check(Action.BT_STACK_RESTART, parked(false));
        assertFalse(noConfirm.allowed);
        assertTrue(noConfirm.needsConfirmation);
        assertTrue(g.check(Action.BT_STACK_RESTART, parked(true)).allowed);
        assertFalse(g.check(Action.BT_SPP_INSTANCE_RELEASE, parked(true)).allowed);
    }

    @Test public void noReconnectLoopWhenSppStuck() {
        SafeActionGate g = SafeActionGate.production();
        assertEquals("obd_spp_preso_sem_laco", g.check(Action.OBD_RECONNECT, parked(false)).reasonKey);
        assertTrue(g.check(Action.OBD_RECONNECT,
                new SafeActionGate.Context(true, false, false, false, ConnectionState.FAILED)).allowed);
        assertEquals("chamada_ativa", g.check(Action.OBD_RECONNECT,
                new SafeActionGate.Context(false, true, false, false, ConnectionState.FAILED)).reasonKey);
    }

    @Test public void audioWritesBlockedInCallReverseOrUnknown() {
        SafeActionGate g = SafeActionGate.production();
        assertFalse(g.check(Action.AUDIO_NATIVE_WRITE, new SafeActionGate.Context(false, true, false, false, null)).allowed);
        assertFalse(g.check(Action.AUDIO_DSP_CHANGE, new SafeActionGate.Context(false, false, true, false, null)).allowed);
        assertFalse(g.check(Action.AUDIO_NATIVE_WRITE, new SafeActionGate.Context(false, null, false, false, null)).allowed);
        assertTrue(g.check(Action.AUDIO_NATIVE_WRITE, new SafeActionGate.Context(true, false, false, false, null)).allowed);
    }

    @Test public void unknownCallStateFailsClosedForPhoneAndObd() {
        SafeActionGate g = SafeActionGate.production();
        SafeActionGate.Decision d = g.check(Action.PHONE_DISCONNECT, new SafeActionGate.Context(true, null, false, false, null));
        assertFalse(d.allowed);
        assertTrue(d.needsConfirmation);
        SafeActionGate.Decision ok = g.check(Action.PHONE_DISCONNECT, new SafeActionGate.Context(true, null, false, true, null));
        assertTrue(ok.allowed);
        SafeActionGate.Decision obd = g.check(Action.OBD_RECONNECT, new SafeActionGate.Context(true, null, false, false, ConnectionState.FAILED));
        assertFalse(obd.allowed);
        assertEquals("chamada_desconhecida", obd.reasonKey);
        assertEquals("chamada_desconhecida", g.check(Action.OBD_RECONNECT, new SafeActionGate.Context(true, null, false, true, null)).reasonKey);
    }

    @Test public void phoneDisconnectDuringCallNeedsConfirmation() {
        SafeActionGate g = SafeActionGate.production();
        SafeActionGate.Decision d = g.check(Action.PHONE_DISCONNECT, new SafeActionGate.Context(true, true, false, false, null));
        assertFalse(d.allowed);
        assertTrue(d.needsConfirmation);
        assertTrue(g.check(Action.PHONE_DISCONNECT, new SafeActionGate.Context(true, false, false, false, null)).allowed);
    }

    @Test public void backendDefaultsUnknownAndNativeWriteNeedsResponding() {
        NativeBackendStatus s = new NativeBackendStatus();
        assertEquals(NativeBackendStatus.Health.UNKNOWN, s.get(NativeBackendStatus.Backend.GOC_DAEMON));
        assertFalse(s.nativeAudioWritable());
        s.observe(NativeBackendStatus.Backend.SETTING_SERVICE, NativeBackendStatus.Health.RESPONDING);
        assertTrue(s.nativeAudioWritable());
    }

    @Test public void audioDefaultsAreConservative() {
        AudioCapability c = AudioCapability.defaults();
        for (Control k : Control.values()) assertEquals(Status.UNAVAILABLE, c.get(Route.PHONE_SCO, k));
        assertEquals(Status.UNAVAILABLE, c.get(Route.FM, Control.BASS_BOOST));
        assertEquals(Status.UNAVAILABLE, c.get(Route.BT_A2DP, Control.EQ));
        // Grave pesado: oferecido como experimental nas rotas nativas (decisão 2026-12-15), nunca provado e nunca na chamada
        for (Route r : new Route[] {Route.FM, Route.BT_A2DP, Route.ANDROID_AUTO_MEDIA, Route.LOCAL_PLAYER}) {
            assertEquals(r.name(), Status.AVAILABLE_UNVERIFIED, c.get(r, Control.HEAVY_BASS_UNVERIFIED));
        }
        assertEquals(Status.UNAVAILABLE, c.get(Route.PHONE_SCO, Control.HEAVY_BASS_UNVERIFIED));
        assertEquals(Status.UNAVAILABLE, c.get(Route.FM, Control.MID_VENDOR_UNVERIFIED));
        assertEquals(Status.AVAILABLE_UNVERIFIED, c.get(Route.FM, Control.LOUDNESS));
        assertEquals(Status.AVAILABLE_UNVERIFIED, c.get(Route.ANDROID_AUTO_MEDIA, Control.BASS_BOOST));
        assertEquals(Status.AVAILABLE_UNVERIFIED, c.get(Route.LOCAL_PLAYER, Control.LIMITER));
        assertEquals(Status.AVAILABLE_UNVERIFIED, c.get(Route.ANDROID_AUTO_MEDIA, Control.HPF_LPF_IF_PATH_SUPPORTED));
        assertEquals(Status.UNAVAILABLE, c.get(Route.FM, Control.HPF_LPF_IF_PATH_SUPPORTED));
        for (Route r : Route.values()) for (Control k : Control.values())
            assertFalse(r + "/" + k, c.get(r, k).ordinal() > Status.AVAILABLE_UNVERIFIED.ordinal());
    }

    @Test public void advanceIsMonotonicAndNeverPromotesUnavailable() {
        AudioCapability c = AudioCapability.defaults();
        assertEquals(Status.UNAVAILABLE, c.advance(Route.FM, Control.BASS_BOOST, Status.PUBLISHED));
        assertEquals(Status.PUBLISHED, c.advance(Route.FM, Control.LOUDNESS, Status.PUBLISHED));
        assertEquals(Status.PUBLISHED, c.advance(Route.FM, Control.LOUDNESS, Status.REQUESTED));
        assertFalse(c.enable(Route.PHONE_SCO, Control.BASS, "qualquer"));
    }

    @Test public void enableNeedsRegisteredEvidenceAndNothingIsRegisteredYet() {
        AudioCapability c = AudioCapability.defaults();
        assertFalse(AudioCapability.isRegisteredEvidence(null));
        assertFalse(AudioCapability.isRegisteredEvidence("medido-no-carro"));
        assertFalse(c.enable(Route.FM, Control.BASS_BOOST, null));
        assertFalse(c.enable(Route.FM, Control.BASS_BOOST, "medido-no-carro"));
        assertFalse(c.enable(Route.BT_A2DP, Control.MID_VENDOR_UNVERIFIED, "ADR-019"));
        assertEquals(Status.UNAVAILABLE, c.get(Route.FM, Control.BASS_BOOST));
        assertEquals(Status.UNAVAILABLE, c.get(Route.BT_A2DP, Control.MID_VENDOR_UNVERIFIED));
    }

    @Test public void routeStateKeepsDspOffNwdRoutesAndBlocksInCall() {
        AudioCapability caps = AudioCapability.defaults();
        AudioRouteState fm = new AudioRouteState(Route.FM, Boolean.TRUE, false, false);
        assertEquals(Boolean.FALSE, fm.dspInPath);
        assertTrue(fm.canChange(caps, Control.BASS));
        assertFalse(fm.canChange(caps, Control.BASS_BOOST));
        AudioRouteState aaUnknown = new AudioRouteState(Route.ANDROID_AUTO_MEDIA, null, false, false);
        assertFalse(aaUnknown.canChange(caps, Control.BASS_BOOST));
        assertEquals("ANDROID_AUTO_MEDIA → DSP ? → PT2313 → RCA/Taramps", aaUnknown.chain());
        assertTrue(new AudioRouteState(Route.ANDROID_AUTO_MEDIA, true, false, false).canChange(caps, Control.BASS_BOOST));
        assertFalse(new AudioRouteState(Route.ANDROID_AUTO_MEDIA, true, true, false).canChange(caps, Control.BASS));
        assertFalse(new AudioRouteState(Route.FM, false, false, true).canChange(caps, Control.LOUDNESS));
    }
}
