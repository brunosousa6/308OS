package br.os308.nwdsim.can;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.vehicle.NwdBroadcastDecode;
import br.os308.shell.vehicle.NwdTxGuard;

/** O CanService/CanHub simulados falam exatamente o que o Shell espera (constantes copiadas do Shell). */
public class CanContractTest {
    @Test public void txCodesEqualShellGuard() {
        assertEquals(NwdTxGuard.TX_ADD_CAR_INFO_CALLBACK, CanHub.TX_ADD_CAR);
        assertEquals(NwdTxGuard.TX_REMOVE_CAR_INFO_CALLBACK, CanHub.TX_REMOVE_CAR);
        assertEquals(NwdTxGuard.TX_ADD_CAN_CAR_INFO_CALLBACK, CanHub.TX_ADD_TYPED);
        assertEquals(NwdTxGuard.TX_REMOVE_CAN_CAR_INFO_CALLBACK, CanHub.TX_REMOVE_TYPED);
        assertEquals(NwdTxGuard.TX_ADD_DOOR_CALLBACK, CanHub.TX_ADD_DOOR);
        assertEquals(NwdTxGuard.TX_REMOVE_DOOR_CALLBACK, CanHub.TX_REMOVE_DOOR);
    }

    @Test public void callbackDescriptorAndCodesAsShellExpects() {
        assertEquals("com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback", CanHub.CB_DESCRIPTOR);
        assertEquals(1, CanHub.CB_CAN_DATA);
        assertEquals(2, CanHub.CB_CAR_INFO);
    }

    @Test public void broadcastActionsEqualShell() {
        assertEquals(NwdBroadcastDecode.ACTION_BACKCAR, CanHub.ACTION_BACKCAR);
        assertEquals(NwdBroadcastDecode.EXTRA_BACKCAR, CanHub.EXTRA_BACKCAR);
        assertEquals(NwdBroadcastDecode.ACTION_ILL, CanHub.ACTION_ILL);
        assertEquals(NwdBroadcastDecode.EXTRA_ILL, CanHub.EXTRA_ILL);
        assertEquals(NwdBroadcastDecode.ACTION_DOOR_NOTICE, CanHub.ACTION_DOOR_NOTICE);
        assertEquals(NwdBroadcastDecode.EXTRA_DOOR_NOTICE, CanHub.EXTRA_DOOR_NOTICE);
    }
}
