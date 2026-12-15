package br.os308.shell.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * AU02 (lado do repositório): {@code capture(NwdEqBaseline)} grava EXATAMENTE a leitura recebida (sem segunda leitura que corra com a
 * tela) e confere relendo; registro cru e hash permitem ao diário devolver o perfil anterior. SIMULADO: armazenamento em memória.
 */
public class NativeAudioCaptureTest {
    private static final class Mem implements NwdEqBaselineStore {
        String rec;
        boolean failSave, corrupt;
        @Override public String load() { return rec; }
        @Override public boolean save(String r) { if (failSave) return false; rec = corrupt ? r.replace("mcu_bass=", "mcu_bass=9") : r; return true; }
        @Override public void clear() { rec = null; }
    }

    private int liveReads;
    private final NwdEqBaseline live = baseline(0, 9, 8, 4, 3, 7, 7, 1);
    private final Mem mine = new Mem();
    private final NativeAudioStateRepository repo = new NativeAudioStateRepository(new NativeAudioStateRepository.Reader() {
        @Override public NwdEqBaseline baseline() { liveReads++; return live; }
        @Override public NwdMediaGuard.Snapshot snapshot() { return new NwdMediaGuard.Snapshot(); }
        @Override public Integer setting(String key) { return null; }
    }, new NativeAudioStateRepository.Sender() {
        @Override public NativeAudioStateRepository.SendResult send(NwdMediaGuard.Command c) { throw new AssertionError("capture nunca envia"); }
    }, mine, new Mem(), new Mem(), "FW", new NativeAudioStateRepository.Clock() {
        @Override public long now() { return 5; }
        @Override public void sleep(long ms) { }
    });

    private static NwdEqBaseline baseline(int eq, int treble, int tenor, int bass, int heavy, int fader, int balance, int loud) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = eq; b.treble = treble; b.tenor = tenor; b.bass = bass; b.heavy = heavy; b.fader = fader; b.balance = balance; b.loudness = loud;
        return b;
    }

    @Test public void captureWithBaselineWritesThatReadingWithoutReadingAgain() {
        NwdEqBaseline given = baseline(0, 11, 6, 5, 2, 8, 6, 1);       // diferente do que a central "tem agora"
        assertNull(repo.capture(given));
        assertEquals(0, liveReads);
        assertEquals(repo.hashOf(given), repo.profileHash());
        assertEquals(Integer.valueOf(11), repo.profileBaseline().treble);
    }

    @Test public void captureRefusesTheResetSignatureAndEmptyAndKeepsPrevious() {
        assertNull(repo.capture(live));
        String before = repo.profileRecord();
        assertNotNull(repo.capture(new NwdEqBaseline()));
        assertNotNull(repo.capture(baseline(1, 7, 7, 7, 3, 7, 7, 0)));    // assinatura do reset (preset 1 + loudness 0)
        assertEquals(before, repo.profileRecord());
    }

    @Test public void captureDetectsAWriteThatReadsBackDifferent() {
        mine.corrupt = true;
        String why = repo.capture(live);
        assertNotNull(why);
        assertTrue(why, why.contains("difere"));
    }

    @Test public void captureReportsWriteFailure() {
        mine.failSave = true;
        assertEquals("não foi possível gravar o perfil", repo.capture(live));
    }

    @Test public void restoreRecordBringsBackThePreviousProfileOrClears() {
        assertEquals("", repo.profileHash());
        assertNull(repo.profileRecord());
        assertNull(repo.capture(live));
        String old = repo.profileRecord();
        String oldHash = repo.profileHash();
        assertNull(repo.capture(baseline(0, 12, 6, 5, 2, 8, 6, 1)));
        assertFalse(oldHash.equals(repo.profileHash()));
        assertTrue(repo.restoreProfileRecord(old));
        assertEquals(oldHash, repo.profileHash());
        assertTrue(repo.restoreProfileRecord(null));
        assertNull(repo.profileRecord());
        assertEquals("", repo.profileHash());
    }

    @Test public void legacyCaptureStillReadsOnceAndSavesTheSame() {
        assertNull(repo.capture());
        assertEquals(1, liveReads);
        assertEquals(repo.hashOf(live), repo.profileHash());
    }
}
