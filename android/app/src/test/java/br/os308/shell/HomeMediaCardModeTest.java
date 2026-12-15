package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.HomeMediaCardMode;
import br.os308.shell.media.HomeMediaCardMode.Mode;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.NwdMediaDecode.A2dp;
import br.os308.shell.media.NwdMediaDecode.Call;
import br.os308.shell.media.NwdMediaDecode.Pick;

import org.junit.Test;

/** Cartão do AA na Home: AA por padrão; vira controle da fonte em execução (rádio, BT, player). */
public class HomeMediaCardModeTest {
    private static Mode d(Call c, boolean sPlaying, boolean sPresent, boolean radio, A2dp a, boolean aaPlaying, Mode prev) {
        return HomeMediaCardMode.decide(c, sPlaying, sPresent, radio, a, aaPlaying, prev);
    }

    @Test public void aaPlaying_isAa() {
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.CONNECTED, true, Mode.AA));
    }

    @Test public void radioSource_isRadio_evenIfAaSessionStillFlagged() {
        assertEquals(Mode.RADIO, d(Call.NONE, false, false, true, A2dp.UNKNOWN, false, Mode.AA));
        assertEquals(Mode.RADIO, d(Call.NONE, false, false, true, A2dp.CONNECTED, true, Mode.AA));   // NWD em rádio: AA não é a fonte (política)
    }

    @Test public void bluetoothPlaying_isBluetooth_unlessAaPlays() {
        assertEquals(Mode.BLUETOOTH, d(Call.NONE, false, false, false, A2dp.PLAYING, false, Mode.AA));
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.PLAYING, true, Mode.AA));
    }

    @Test public void ownPlayerPlaying_isSession() {
        assertEquals(Mode.SESSION, d(Call.NONE, true, true, false, A2dp.UNKNOWN, false, Mode.AA));
        assertEquals(Mode.SESSION, d(Call.NONE, true, true, false, A2dp.PLAYING, true, Mode.AA));   // mesma ordem da MediaSourcePolicy
    }

    @Test public void unknownSource_failsSafeToAa() {
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.UNKNOWN, false, Mode.AA));
        assertEquals(Mode.AA, d(null, false, false, false, null, false, null));
        assertEquals(Mode.AA, HomeMediaCardMode.fromPick(null, false, false, false, null));
        assertEquals(Mode.AA, HomeMediaCardMode.fromPick(Pick.NONE, false, false, false, Mode.AA));
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.CONNECTED, false, Mode.AA));   // BT só conectado não é fonte tocando
    }

    @Test public void callNeverHijacksTheCard() {
        assertEquals(Mode.AA, d(Call.ACTIVE, false, false, true, A2dp.PLAYING, false, Mode.RADIO));
        assertEquals(Mode.AA, HomeMediaCardMode.fromPick(Pick.CALL, true, false, false, Mode.BLUETOOTH));
    }

    @Test public void backToAa_whenSourceStopsOrAaStartsPlaying() {
        Mode m = d(Call.NONE, false, false, true, A2dp.UNKNOWN, false, Mode.AA);
        assertEquals(Mode.RADIO, m);
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.UNKNOWN, false, m));          // rádio saiu
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.UNKNOWN, true, m));           // AA voltou a tocar
        Mode b = d(Call.NONE, false, false, false, A2dp.PLAYING, false, Mode.AA);
        assertEquals(Mode.BLUETOOTH, b);
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.PLAYING, true, b));           // AA assumiu o som
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.DISCONNECTED, false, b));     // BT desconectou
    }

    @Test public void pausingBluetoothOrPlayer_keepsCardOnSource_untilItGoesAway() {
        assertEquals(Mode.BLUETOOTH, d(Call.NONE, false, false, false, A2dp.CONNECTED, false, Mode.BLUETOOTH));
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.CONNECTED, true, Mode.BLUETOOTH));
        assertEquals(Mode.SESSION, d(Call.NONE, false, true, false, A2dp.UNKNOWN, false, Mode.SESSION));
        assertEquals(Mode.AA, d(Call.NONE, false, false, false, A2dp.UNKNOWN, false, Mode.SESSION));   // sessão sumiu
        assertEquals(Mode.AA, d(Call.NONE, false, true, false, A2dp.UNKNOWN, false, Mode.AA));         // sessão pausada nunca assumiu: AA
    }

    @Test public void fromPick_matchesHubFacts() {
        assertEquals(Mode.RADIO, HomeMediaCardMode.fromPick(Pick.RADIO, true, false, false, Mode.AA));
        assertEquals(Mode.BLUETOOTH, HomeMediaCardMode.fromPick(Pick.BLUETOOTH, true, true, false, Mode.AA));
        assertEquals(Mode.SESSION, HomeMediaCardMode.fromPick(Pick.SESSION, true, false, false, Mode.AA));
        assertEquals(Mode.AA, HomeMediaCardMode.fromPick(Pick.SESSION, false, false, false, Mode.AA));
        assertEquals(Mode.BLUETOOTH, HomeMediaCardMode.fromPick(Pick.NONE, false, true, false, Mode.BLUETOOTH));
        assertEquals(Mode.AA, HomeMediaCardMode.fromPick(Pick.NONE, false, true, false, Mode.AA));
    }

    @Test public void commandsHaveExplicitTargets() {
        assertEquals(MediaCommand.Target.RADIO, HomeMediaCardMode.command(Mode.RADIO, MediaCommand.Action.NEXT).target);
        assertEquals(MediaCommand.Target.BLUETOOTH, HomeMediaCardMode.command(Mode.BLUETOOTH, MediaCommand.Action.PREVIOUS).target);
        assertEquals(MediaCommand.Target.SESSION, HomeMediaCardMode.command(Mode.SESSION, MediaCommand.Action.PLAY_PAUSE).target);
    }

    @Test public void labelsAndRadioPlayIsNotDirect() {
        assertEquals("Rádio NWD", HomeMediaCardMode.sourceName(Mode.RADIO, null));
        assertEquals("Bluetooth", HomeMediaCardMode.sourceName(Mode.BLUETOOTH, "x"));
        assertEquals("Player", HomeMediaCardMode.sourceName(Mode.SESSION, ""));
        assertEquals("Spotify", HomeMediaCardMode.sourceName(Mode.SESSION, "Spotify"));
        assertEquals("Android Auto", HomeMediaCardMode.sourceName(Mode.AA, null));
        assertFalse(HomeMediaCardMode.playIsDirect(Mode.RADIO));
        assertTrue(HomeMediaCardMode.playIsDirect(Mode.BLUETOOTH));
        assertEquals("Abrir rádio", HomeMediaCardMode.playDescription(Mode.RADIO));
    }
}
