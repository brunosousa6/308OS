package br.os308.nwdsim.bt;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaGuard;

public class BtContractTest {
    @Test public void descriptorAndBroadcastEqualShell() {
        assertEquals(NwdMediaGuard.DESC_BT, BtSimService.DESCRIPTOR);
        assertEquals(NwdMediaDecode.ACTION_ID3, BtSimService.ACTION_ID3);
        assertEquals(NwdMediaDecode.EXTRA_ID3_TITLE, BtSimService.EXTRA_TITLE);
        assertEquals(NwdMediaDecode.EXTRA_ID3_ARTIST, BtSimService.EXTRA_ARTIST);
    }
}
