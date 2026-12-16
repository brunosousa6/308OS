package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WheelPayloadTest {
    @Test public void nwdBroadcastPayloadNeverClaimsAPhase() {
        String p = KeyEventReceiver.wheelPayload(5, 2, KeyEventLog.Record.Phase.REPEAT, "DELIVERED:NEXT");
        assertEquals("src=NWD_BROADCAST code=5 type=2 phase=UNKNOWN guess=REPEAT route=DELIVERED:NEXT", p);
    }
}
