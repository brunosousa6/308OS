package br.os308.nwdsim.radio;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaGuard;

public class RadioContractTest {
    @Test public void descriptorActionsAndExtrasEqualShell() {
        assertEquals(NwdMediaGuard.DESC_RADIO, RadioSimService.DESCRIPTOR);
        assertEquals(NwdMediaGuard.ACTION_RADIO_REQUEST_FREQ, RadioSimService.ACTION_REQUEST);
        assertEquals(NwdMediaGuard.ACTION_RADIO_SET_FREQ, RadioSimService.ACTION_SET);
        assertEquals(NwdMediaGuard.EXTRA_RADIO_FREQ, RadioSimService.EXTRA_SET);
        assertEquals(NwdMediaDecode.ACTION_RADIO_FREQ, RadioSimService.ACTION_FREQ);
        assertEquals(NwdMediaDecode.EXTRA_FREQ, RadioSimService.EXTRA_FREQ);
        assertEquals(NwdMediaDecode.EXTRA_BAND, RadioSimService.EXTRA_BAND);
    }
}
