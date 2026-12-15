package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.HomeMediaCardMode;
import br.os308.shell.media.HomeMediaCardMode.Mode;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommand.Action;
import br.os308.shell.media.MediaCommand.Origin;
import br.os308.shell.media.MediaCommand.Target;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.media.MediaCommandRouter.Result;
import br.os308.shell.media.MediaSourcePolicy;
import br.os308.shell.media.NwdMediaDecode.A2dp;
import br.os308.shell.media.NwdMediaDecode.Call;
import br.os308.shell.vehicle.CallState;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** MEDIA-01: roteador único, destino explícito preservado e política de fonte ativa. */
public class MediaRouterTest {
    private static final class Probe implements MediaCommandRouter.Sink {
        final List<String> got = new ArrayList<>();
        boolean accept = true;
        @Override public boolean deliver(MediaCommand c) { got.add(c.action + ":" + c.origin); return accept; }
    }

    private static MediaCommandRouter router(boolean aaPlaying, Call call, boolean sessPlaying, boolean sessPresent, boolean radio, A2dp a2dp) {
        MediaCommandRouter r = new MediaCommandRouter();
        r.setPolicy(c -> MediaSourcePolicy.resolve(c.origin, call, sessPlaying, sessPresent, radio, a2dp, aaPlaying));
        return r;
    }

    @Test public void aaCardWhileFmPlays_goesToAaOnly() {
        MediaCommandRouter r = router(false, Call.NONE, false, false, true, A2dp.CONNECTED);   // FM é a fonte
        Probe aa = new Probe(), fm = new Probe();
        r.setSink(Target.AA, aa);
        r.setSink(Target.RADIO, fm);
        assertEquals(Result.DELIVERED, r.dispatch(MediaCommand.aaCard(Action.PLAY_PAUSE)));
        assertEquals(1, aa.got.size());
        assertEquals(0, fm.got.size());
    }

    /** Cartão da Home em modo fonte: destino explícito da fonte mostrada, mesmo com o AA tocando/registrado (nunca vai ao AA). */
    @Test public void sourceCardCommandsGoOnlyToTheDisplayedSource() {
        Mode[] modes = {Mode.RADIO, Mode.BLUETOOTH, Mode.SESSION};
        Target[] targets = {Target.RADIO, Target.BLUETOOTH, Target.SESSION};
        for (int i = 0; i < modes.length; i++) {
            MediaCommandRouter r = router(true, Call.NONE, false, false, false, A2dp.UNKNOWN);
            Probe aa = new Probe();
            Probe[] src = {new Probe(), new Probe(), new Probe()};
            r.setSink(Target.AA, aa);
            for (int k = 0; k < targets.length; k++) r.setSink(targets[k], src[k]);
            for (Action a : new Action[] {Action.PREVIOUS, Action.PLAY_PAUSE, Action.NEXT}) {
                assertEquals(Result.DELIVERED, r.dispatch(HomeMediaCardMode.command(modes[i], a)));
            }
            assertEquals(modes[i] + " recebe os 3", 3, src[i].got.size());
            for (int k = 0; k < src.length; k++) if (k != i) assertEquals(0, src[k].got.size());
            assertEquals("AA não recebe", 0, aa.got.size());
        }
    }

    @Test public void sourceCardCommandIsNotRedirected_whenSourceSinkIsGone() {
        MediaCommandRouter r = router(true, Call.NONE, false, false, false, A2dp.PLAYING);
        Probe aa = new Probe();
        r.setSink(Target.AA, aa);
        assertEquals(Result.NO_SINK, r.dispatch(HomeMediaCardMode.command(Mode.BLUETOOTH, Action.NEXT)));
        assertEquals(0, aa.got.size());
    }

    @Test public void sourceCardHasNoCommandForAaMode() {
        assertNull(HomeMediaCardMode.command(Mode.AA, Action.NEXT));
        assertNull(HomeMediaCardMode.command(null, Action.NEXT));
    }

    @Test public void explicitAaTargetNeverFallsBack_whenAaDisconnectsOrRefuses() {
        MediaCommandRouter r = router(false, Call.NONE, false, false, true, A2dp.PLAYING);
        Probe aa = new Probe(), fm = new Probe(), bt = new Probe();
        r.setSink(Target.AA, aa);
        r.setSink(Target.RADIO, fm);
        r.setSink(Target.BLUETOOTH, bt);
        aa.accept = false;                                              // AA suspenso: recusa
        assertEquals(Result.REFUSED, r.dispatch(MediaCommand.aaCard(Action.NEXT)));
        r.clearSink(Target.AA, aa);                                     // AA desconecta com o comando pendente
        assertEquals(Result.NO_SINK, r.dispatch(MediaCommand.aaCard(Action.NEXT)));
        assertEquals(0, fm.got.size());
        assertEquals(0, bt.got.size());
    }

    @Test public void oldSinkCannotClearNewerSink() {
        MediaCommandRouter r = new MediaCommandRouter();
        Probe oldS = new Probe(), newS = new Probe();
        r.setSink(Target.AA, oldS);
        r.setSink(Target.AA, newS);
        r.clearSink(Target.AA, oldS);
        assertEquals(Result.DELIVERED, r.dispatch(MediaCommand.aaCard(Action.PLAY)));
        assertEquals(1, newS.got.size());
    }

    @Test public void steeringFollowsActiveSource_notConnectedBluetooth() {
        // BT apenas conectado (pausado), nada tocando: o volante não acorda o BT nem manda tecla de sistema
        MediaCommandRouter r = router(false, Call.NONE, false, false, false, A2dp.CONNECTED);
        Probe bt = new Probe(), key = new Probe();
        r.setSink(Target.BLUETOOTH, bt);
        r.setSink(Target.SYSTEM_KEY, key);
        assertEquals(Result.IGNORED, r.dispatch(MediaCommand.steering(Action.PLAY_PAUSE)));
        assertEquals(0, bt.got.size() + key.got.size());
        // o cartão genérico (que mostra os controles do BT) continua podendo retomá-lo
        assertEquals(Result.DELIVERED, r.dispatch(MediaCommand.generic(Action.PLAY_PAUSE)));
        assertEquals(1, bt.got.size());
    }

    /** Bluetooth e rádio: a NWD já executa a tecla; encaminhar de novo pularia duas faixas. Vale mesmo com o AA também "tocando". */
    @Test public void steeringNeverRepeatsWhatNwdAlreadyDoes() {
        for (boolean aa : new boolean[] {false, true}) {
            MediaCommandRouter bt = router(aa, Call.NONE, false, true, false, A2dp.PLAYING);
            MediaCommandRouter fm = router(aa, Call.NONE, false, false, true, A2dp.CONNECTED);
            Probe p = new Probe();
            for (MediaCommandRouter r : new MediaCommandRouter[] {bt, fm}) {
                for (Target t : new Target[] {Target.AA, Target.BLUETOOTH, Target.RADIO, Target.SESSION}) r.setSink(t, p);
                assertEquals(Result.IGNORED, r.dispatch(MediaCommand.steering(Action.NEXT)));
            }
            assertEquals(0, p.got.size());
        }
    }

    @Test public void steeringPausedAa_onlyPlayPauseResumes() {
        assertEquals(Target.AA, MediaSourcePolicy.resolveSteering(Action.PLAY_PAUSE, Call.NONE, false, false, A2dp.CONNECTED, false, true));
        assertNull(MediaSourcePolicy.resolveSteering(Action.NEXT, Call.NONE, false, false, A2dp.CONNECTED, false, true));
        // campo 2026-12-15: AA tocando + A2DP conectado -> a NWD já manda a2dp_Next/a2dp_Last; o 308 OS não reenvia
        assertNull(MediaSourcePolicy.resolveSteering(Action.NEXT, Call.NONE, false, false, A2dp.CONNECTED, true, false));
        assertNull(MediaSourcePolicy.resolveSteering(Action.PREVIOUS, Call.NONE, false, false, A2dp.CONNECTED, true, false));
        assertEquals(Target.AA, MediaSourcePolicy.resolveSteering(Action.PLAY_PAUSE, Call.NONE, false, false, A2dp.CONNECTED, true, false));
        assertEquals(Target.AA, MediaSourcePolicy.resolveSteering(Action.NEXT, Call.NONE, false, false, A2dp.DISCONNECTED, true, false));
        assertNull(MediaSourcePolicy.resolveSteering(Action.PLAY_PAUSE, Call.NONE, false, false, A2dp.PLAYING, false, true));
        assertNull(MediaSourcePolicy.resolveSteering(Action.PLAY_PAUSE, Call.ACTIVE, false, false, A2dp.CONNECTED, true, false));
    }

    @Test public void steeringDuringCall_doesNothing_cardOpensPhone() {
        MediaCommandRouter r = router(false, Call.ACTIVE, false, false, false, A2dp.PLAYING);
        Probe phone = new Probe();
        r.setSink(Target.PHONE, phone);
        assertEquals(Result.IGNORED, r.dispatch(MediaCommand.steering(Action.NEXT)));
        assertEquals(Result.DELIVERED, r.dispatch(MediaCommand.generic(Action.PLAY_PAUSE)));
        assertEquals(1, phone.got.size());
    }

    @Test public void genericFollowsPlayingAa_butNotWhenNwdIsOnRadio() {
        assertEquals(Target.AA, MediaSourcePolicy.resolve(Origin.STEERING, Call.NONE, false, false, false, A2dp.CONNECTED, true));
        assertNull(MediaSourcePolicy.resolve(Origin.STEERING, Call.NONE, false, false, true, A2dp.CONNECTED, true));
        assertEquals(Target.RADIO, MediaSourcePolicy.resolve(Origin.CARD_GENERIC, Call.NONE, false, false, true, A2dp.CONNECTED, true));
        assertEquals(Target.SESSION, MediaSourcePolicy.resolve(Origin.CARD_GENERIC, Call.NONE, true, true, false, A2dp.DISCONNECTED, true));
    }

    @Test public void systemKeyOnlyFromGenericCardWithoutAnySource() {
        assertEquals(Target.SYSTEM_KEY, MediaSourcePolicy.resolve(Origin.CARD_GENERIC, Call.NONE, false, false, false, A2dp.DISCONNECTED, false));
        assertNull(MediaSourcePolicy.resolve(Origin.STEERING, Call.NONE, false, false, false, A2dp.DISCONNECTED, false));
        assertNull(MediaSourcePolicy.resolve(Origin.STEERING, Call.NONE, false, false, false, A2dp.UNKNOWN, false));
    }

    @Test public void sinkException_isReportedAsRefused() {
        MediaCommandRouter r = new MediaCommandRouter();
        r.setSink(Target.AA, c -> { throw new IllegalStateException("x"); });
        assertEquals(Result.REFUSED, r.dispatch(MediaCommand.aaCard(Action.PAUSE)));
    }

    @Test public void callHubDeliversCurrentStateOnAddAndOnlyOnChange() {
        CallStateHub h = new CallStateHub();
        final List<CallState> seen = new ArrayList<>();
        h.update(CallState.ACTIVE, 10);
        h.addListener(s -> seen.add(s.state));
        h.update(CallState.ACTIVE, 20);                  // renovação ÚNICA: a reentrega era velha (relógio do sistema vs. 10)
        h.update(CallState.ACTIVE, 25);                  // nova renovação com o mesmo enum: não avisa
        h.update(CallState.IDLE, 5);                     // leitura mais velha: ignorada
        h.update(CallState.IDLE, 30);
        assertEquals(3, seen.size());
        assertEquals(CallState.ACTIVE, seen.get(0));
        assertEquals(CallState.ACTIVE, seen.get(1));
        assertEquals(CallState.IDLE, seen.get(2));
    }
}
