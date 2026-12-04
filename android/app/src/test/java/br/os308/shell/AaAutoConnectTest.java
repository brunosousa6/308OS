package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.projection.AaAutoConnect;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.UsbPhone.Mode;

public class AaAutoConnectTest {
    @Test public void connectsWhenSelectedPrefOnNotManual() {
        assertTrue(AaAutoConnect.shouldConnect(true, true, false, State.IDLE, false));
        assertTrue(AaAutoConnect.shouldConnect(true, true, false, State.DISCONNECTED, false));
        assertTrue(AaAutoConnect.shouldConnect(true, true, false, State.FAILED, true));
    }

    @Test public void blockedByEachCondition() {
        assertFalse(AaAutoConnect.shouldConnect(false, true, false, State.IDLE, false));
        assertFalse(AaAutoConnect.shouldConnect(true, false, false, State.IDLE, false));
        assertFalse(AaAutoConnect.shouldConnect(true, true, true, State.IDLE, true));
        assertFalse(AaAutoConnect.shouldConnect(true, true, false, State.UNAVAILABLE, true));
        assertFalse(AaAutoConnect.shouldConnect(true, true, false, State.CONNECTED, true));
    }

    @Test public void connectingOnlyRepeatedOnUsbEvent() {
        assertFalse(AaAutoConnect.shouldConnect(true, true, false, State.CONNECTING, false));
        assertTrue(AaAutoConnect.shouldConnect(true, true, false, State.CONNECTING, true));
    }

    @Test public void manualDisconnectClearedByReplugOrConnect() {
        AaAutoConnect a = AaAutoConnect.get();
        a.onUsb(Mode.NONE);
        a.onManualDisconnect();
        assertTrue(a.manualOff());
        assertFalse(a.onUsb(Mode.NONE));
        assertTrue(a.manualOff());
        assertTrue(a.onUsb(Mode.ACCESSORY));     // plug
        assertFalse(a.manualOff());
        a.onManualDisconnect();
        assertFalse(a.onUsb(Mode.ACCESSORY));    // mesmo estado: não é plug
        assertTrue(a.manualOff());
        a.onManualConnect();
        assertFalse(a.manualOff());
        a.onUsb(Mode.NONE);
    }

    @Test public void raiseOnlyFromHomeOrAuto() {
        assertTrue(AaAutoConnect.shouldRaise("home"));
        assertTrue(AaAutoConnect.shouldRaise("auto"));
        assertFalse(AaAutoConnect.shouldRaise("music"));
    }
}
