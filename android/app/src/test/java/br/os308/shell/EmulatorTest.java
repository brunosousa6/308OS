package br.os308.shell;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.core.Emulator;

public class EmulatorTest {
    @Test public void centralNuncaEEmulador() {
        // valores reais da central (diagnostics/session_20261127_121524_full/hardware/getprop.txt)
        assertFalse(Emulator.detect("sun8iw11p1",
                "Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys", "t3_k2001_nwd"));
        // mesmo que algum campo pareça genérico, o hardware da central vence
        assertFalse(Emulator.detect("sun8iw11p1", "generic/x", "sdk_x"));
    }

    @Test public void avdApi25EEmulador() {
        assertTrue(Emulator.detect("ranchu",
                "Android/sdk_google_phone_x86_64/generic_x86_64:7.1.1/NYC/1:userdebug/test-keys", "sdk_google_phone_x86_64"));
        assertTrue(Emulator.detect("goldfish", "", ""));
    }

    @Test public void nulosNaoQuebram() {
        assertFalse(Emulator.detect(null, null, null));
    }
}
