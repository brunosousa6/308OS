package br.os308.nwdsim;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.nwdsim.sim.BtModel;
import br.os308.nwdsim.sim.DoorFrame;
import br.os308.nwdsim.sim.RadioModel;
import br.os308.nwdsim.sim.SimMaps;
import br.os308.nwdsim.sim.SimState;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.vehicle.NwdBroadcastDecode;
import br.os308.shell.vehicle.NwdDoorDecode;
import br.os308.shell.vehicle.NwdTxGuard;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleBodyState.Status;

/** Contratos entre o simulador e as classes puras do Shell (portas, EQ, mídia, chaves de Settings). */
public class ShellContractTest {
    @Test public void doorFrameDecodedByShell() {
        Status[] s = NwdDoorDecode.decode(DoorFrame.encode(true, false, true, false, true, false));
        assertEquals(Status.OPEN, s[Opening.FRONT_LEFT.ordinal()]);
        assertEquals(Status.CLOSED, s[Opening.FRONT_RIGHT.ordinal()]);
        assertEquals(Status.OPEN, s[Opening.REAR_LEFT.ordinal()]);
        assertEquals(Status.CLOSED, s[Opening.REAR_RIGHT.ordinal()]);
        assertEquals(Status.OPEN, s[Opening.TRUNK.ordinal()]);
        assertEquals(Status.UNKNOWN, s[Opening.HOOD.ordinal()]);   // o Shell não lê o capô (ADR-007)
    }

    @Test public void doorFrameLayoutIsExact() {
        assertArrayEquals(new byte[] {0x6E, 0x03, 0x01, (byte) 0x80, (byte) 0xFF}, DoorFrame.encode(true, false, false, false, false, false));
        assertArrayEquals(new byte[] {0x6E, 0x03, 0x01, 0x08, (byte) 0xFF}, DoorFrame.encode(false, false, false, false, true, false));
        assertTrue(NwdDoorDecode.isDoorFrame(DoorFrame.encode(new SimState())));
    }

    @Test public void invalidDoorFrameIsUnknownInShell() {
        byte[] bad = DoorFrame.encodeInvalid();
        assertFalse(NwdDoorDecode.isDoorFrame(bad));
        for (Status st : NwdDoorDecode.decode(bad)) assertEquals(Status.UNKNOWN, st);
    }

    @Test public void eqKeyMapEqualsShell() {
        for (int t = -1; t < 25; t++) assertEquals("tipo " + t, NwdEqBaseline.keyOfType(t), SimMaps.eqKeyOfType(t));
    }

    @Test public void settingsKeysEqualShellKeys() {
        assertEquals(NwdMediaDecode.KEY_CURRENT_SOURCE, SimMaps.K_SOURCE);
        assertEquals(NwdMediaDecode.KEY_BT_STATE, SimMaps.K_BT_STATE);
        assertEquals(NwdMediaDecode.KEY_BT_A2DP_STATE, SimMaps.K_BT_A2DP);
        assertEquals(NwdBroadcastDecode.SETTING_BACKCAR, SimMaps.K_BACKCAR);
        assertEquals(NwdBroadcastDecode.SETTING_NO_SOURCE, SimMaps.K_NO_SOURCE);
        assertEquals(NwdBroadcastDecode.SETTING_DOOR_NOTICE, SimMaps.K_DOOR_NOTICE);
        assertEquals(NwdEqBaseline.K_ARM_IC, SimMaps.K_ARM_IC);
        assertEquals(NwdEqBaseline.K_MAX_TTB, SimMaps.K_MAX_TTB);
        assertEquals(NwdEqBaseline.K_MAX_BF, SimMaps.K_MAX_BF);
        assertEquals(NwdEqBaseline.K_DSP_MAX_EQ, SimMaps.K_DSP_MAX_EQ);
        for (String k : NwdEqBaseline.VALUE_KEYS) {
            boolean found = false;
            for (String s : SimMaps.allKeys()) if (s.equals(k)) found = true;
            assertTrue("semente de " + k, found);
        }
    }

    @Test public void eqRangesAcceptedByShellGuard() {
        NwdMediaGuard.Snapshot s = snapshot(0, 1, 0, 0, 2);
        for (int t : new int[] {0, 1, 2, 5, 7, 12, 13, 17}) {
            int max = SimMaps.eqMax(t);
            assertEquals("faixa do tipo " + t, NwdMediaGuard.eqMax(t, s), max);
        }
    }

    private static NwdMediaGuard.Snapshot snapshot(int source, int mcu, int backcar, int keyBt, int a2dp) {
        NwdMediaGuard.Snapshot s = new NwdMediaGuard.Snapshot();
        s.currentSource = source;
        s.mcuState = mcu;
        s.backcarState = backcar;
        s.keyBtState = keyBt;
        s.keyBtA2dpState = a2dp;
        s.armCtrlIc = 1;
        s.maxTrebleTenorBass = 14;
        s.maxBalanceFader = 14;
        s.dspMaxEq = 14;
        s.radioBand = 0;
        return s;
    }

    /** Todo comando que o guarda do Shell aprova tem layout que os serviços do simulador sabem ler. */
    @Test public void approvedCommandsMatchSimulatorLayouts() {
        long t = 1_000_000;
        NwdMediaGuard g = new NwdMediaGuard();
        NwdMediaGuard.Snapshot bt = snapshot(0, 1, 0, 0, 2);
        NwdMediaGuard.Verdict v = g.check(NwdMediaGuard.Command.btPlayControl(2), bt, t);
        assertTrue(v.allowed);
        assertEquals("I", v.layout);
        assertEquals(23, v.command.tx);
        assertEquals(NwdMediaGuard.DESC_BT, v.command.target);
        v = g.check(NwdMediaGuard.Command.btIsMusicPlaying(), bt, t + 1000);
        assertTrue(v.allowed);
        assertEquals("", v.layout);
        assertEquals(24, v.command.tx);

        NwdMediaGuard.Snapshot eq = snapshot(0, 1, 0, 0, 2);
        v = g.check(NwdMediaGuard.Command.eqSetAudioParam(0, 9), eq, t + 2000);
        assertTrue(v.allowed);
        assertEquals("II", v.layout);
        assertEquals(6, v.command.tx);
        v = g.check(NwdMediaGuard.Command.eqSetDsp(12, 5), eq, t + 3000);
        assertTrue(v.allowed);
        assertEquals("BB", v.layout);
        assertEquals(31, v.command.tx);

        NwdMediaGuard.Snapshot radio = snapshot(4, 1, 0, 0, 2);
        int[] expectTx = {3, 4, 26};
        NwdMediaGuard.Command[] cmds = {NwdMediaGuard.Command.radioSeek(true), NwdMediaGuard.Command.radioSearch(false), NwdMediaGuard.Command.radioPrefab(true)};
        for (int i = 0; i < cmds.length; i++) {
            v = g.check(cmds[i], radio, t + 10_000 + i * 1000L);
            assertTrue(v.reason, v.allowed);
            assertEquals("I", v.layout);
            assertEquals(expectTx[i], v.command.tx);
            assertEquals(NwdMediaGuard.DESC_RADIO, v.command.target);
        }
        v = g.check(NwdMediaGuard.Command.radioChangeBand(), radio, t + 20_000);
        assertTrue(v.allowed);
        assertEquals("", v.layout);
        assertEquals(5, v.command.tx);
    }

    @Test public void seededSettingsLetShellGuardApproveBt() {
        // com as sementes do simulador (fonte 0, mcu 1, ré 0, chamada 0, A2DP 2) o BT é liberado
        NwdMediaGuard.Snapshot s = new NwdMediaGuard.Snapshot();
        for (String[] kv : SimMaps.seeds()) {
            int v = Integer.parseInt(kv[1]);
            switch (kv[0]) {
                case "mcu_current_source": s.currentSource = v; break;
                case "mcu_state": s.mcuState = v; break;
                case "mcu_backcar_state": s.backcarState = v; break;
                case "key_bt_state": s.keyBtState = v; break;
                case "key_bt_a2dp_state": s.keyBtA2dpState = v; break;
                case "arm_ctrl_ic": s.armCtrlIc = v; break;
                case "mcu_max_treble_tenor_bass_volume": s.maxTrebleTenorBass = v; break;
                case "mcu_max_balance_fader": s.maxBalanceFader = v; break;
                case "dsp_max_eq": s.dspMaxEq = v; break;
                default: break;
            }
        }
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(NwdMediaGuard.Command.btPlayControl(0), s, 1_000_000).allowed);
        assertTrue(g.check(NwdMediaGuard.Command.eqSetAudioParam(1, 14), s, 1_001_000).allowed);
        assertFalse(g.check(NwdMediaGuard.Command.eqSetAudioParam(1, 15), s, 1_002_000).allowed);
    }

    @Test public void txCodesAndDescriptorsEqualShell() {
        assertEquals("com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature", NwdTxGuard.DESCRIPTOR);
        int[] shell = NwdTxGuard.allowedCodes();
        assertEquals(6, shell.length);
        for (int c : new int[] {17, 18, 27, 28, 11, 12}) assertTrue("tx " + c, NwdTxGuard.isAllowed(c));
    }

    @Test public void shellDecodesSimulatorBroadcastExtras() {
        assertEquals(Boolean.TRUE, NwdBroadcastDecode.binary(Byte.valueOf((byte) 1)));
        assertEquals(Boolean.FALSE, NwdBroadcastDecode.binary(Byte.valueOf((byte) 0)));
        assertNull(NwdBroadcastDecode.binary(Integer.valueOf(1)));   // int NÃO vale: o simulador envia byte
        assertEquals("FM 97,7 MHz", NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) 0), Integer.valueOf(new RadioModel().freq())));
        assertEquals("Faixa de Teste 1", NwdMediaDecode.id3Text(BtModel.TRACKS[0][0]));
    }

    @Test public void modelsStayInShellRanges() {
        RadioModel r = new RadioModel();
        for (int i = 0; i < 40; i++) {
            r.seek(true);
            assertNotNull(NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) r.band()), Integer.valueOf(r.freq())));
        }
        for (int i = 0; i < 12; i++) {
            r.changeBand();
            r.search(i % 2 == 0);
            assertNotNull("banda " + r.band() + " freq " + r.freq(), NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) r.band()), Integer.valueOf(r.freq())));
        }
        for (int f : RadioModel.PRESETS) {
            assertTrue(f >= NwdMediaGuard.FM_MIN && f <= NwdMediaGuard.FM_MAX);
        }
    }
}
