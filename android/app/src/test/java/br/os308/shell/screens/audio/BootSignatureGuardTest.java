package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NativeAudioBootPolicy;
import br.os308.shell.media.NwdEqBaseline;
import org.junit.Test;

/** Nenhum perfil/preset salvo pode ter a assinatura de reset do boot (preset 1 + loudness 0). */
public class BootSignatureGuardTest {
    private static NwdEqBaseline b(Integer eq, Integer loud) {
        NwdEqBaseline x = new NwdEqBaseline();
        x.eq = eq; x.loudness = loud; x.bass = 7; x.treble = 7;
        return x;
    }

    @Test public void rejectsPresetOneWithLoudnessOff() {
        assertNotNull(BootSignatureGuard.rejectReason(b(1, 0)));
        assertEquals(BootSignatureGuard.MESSAGE, BootSignatureGuard.rejectReason(1, 0));
        assertTrue(BootSignatureGuard.MESSAGE.contains("preset 1"));
    }

    @Test public void acceptsEverythingElse() {
        assertNull(BootSignatureGuard.rejectReason(b(0, 0)));
        assertNull(BootSignatureGuard.rejectReason(b(1, 1)));
        assertNull(BootSignatureGuard.rejectReason(b(2, 0)));
    }

    @Test public void failsClosedOnMissingReads() {
        // P1-1: leitura ausente/nula BLOQUEIA (antes passava)
        assertEquals(BootSignatureGuard.UNREAD_MESSAGE, BootSignatureGuard.rejectReason(b(null, 0)));
        assertEquals(BootSignatureGuard.UNREAD_MESSAGE, BootSignatureGuard.rejectReason(b(0, null)));
        assertEquals(BootSignatureGuard.UNREAD_MESSAGE, BootSignatureGuard.rejectReason((NwdEqBaseline) null));
        assertNotNull(BootSignatureGuard.rejectReason((Integer) null, (Integer) null));
        assertNull(BootSignatureGuard.rejectReason(Integer.valueOf(0), Integer.valueOf(1)));
    }

    @Test public void unknownLoudnessWithPresetOneIsRejectedConservatively() {
        assertNotNull(BootSignatureGuard.rejectReason(b(1, null)));
    }

    @Test public void agreesWithTheBootTriggerItself() {
        for (int eq = 0; eq <= 5; eq++) {
            for (int l = 0; l <= 1; l++) {
                NwdEqBaseline x = b(eq, l);
                assertEquals("eq=" + eq + " l=" + l, NativeAudioBootPolicy.resetSeen(x), BootSignatureGuard.matchesResetSignature(x));
            }
        }
    }

    @Test public void factoryPresetsNeverEndAtTheResetSignature() {
        // presets de fábrica só enviam graves/agudos (tipos 2/0), que levam a central a mcu_eq=0
        for (String n : Audio308Presets.NAMES) {
            if (!Audio308Presets.isFactory(n)) continue;
            for (int loud = 0; loud <= 1; loud++) assertFalse(n, BootSignatureGuard.matchesResetSignature(b(0, loud)));
        }
    }
}
