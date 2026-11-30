package br.os308.nwdsim.setting;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.media.NwdMediaGuard;

public class SettingContractTest {
    @Test public void descriptorEqualsShell() {
        assertEquals(NwdMediaGuard.DESC_SETTING, SettingSimService.DESCRIPTOR);
    }
}
