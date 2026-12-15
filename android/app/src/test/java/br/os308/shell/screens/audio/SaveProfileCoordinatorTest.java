package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import br.os308.audiodsp.DspConfig;
import br.os308.shell.media.NwdEqBaseline;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

/**
 * AU02: gravação única e versionada do "Meu Som" (perfil mostrado + perfil que o boot restaura). SIMULADO: armazenamento e perfil do
 * boot em memória, com injeção de falha em cada escrita; não é a central nem o SharedPreferences. A "morte do processo" é uma exceção
 * lançada ANTES da k-ésima escrita; depois um coordenador NOVO sobre o mesmo estado persistido recupera.
 */
public class SaveProfileCoordinatorTest {
    private static final class Crash extends RuntimeException { }

    /** Contador de escritas persistentes compartilhado por TODOS os armazenamentos (cada escrita é um possível ponto de morte). */
    private static final class Env {
        int ops;
        int crashAt = -1;       // morre ANTES desta escrita (1-based)
        int failAt = -1;        // esta escrita devolve false (não grava)
        boolean tick() {
            ops++;
            if (ops == crashAt) throw new Crash();
            return ops != failAt;
        }
    }

    private static final class Mem implements AudioProfileStore.Storage {
        final Map<String, String> m = new HashMap<>();
        final Env env;
        Mem(Env env) { this.env = env; }
        @Override public String get(String k) { return m.get(k); }
        @Override public boolean put(String k, String v) { if (!env.tick()) return false; m.put(k, v); return true; }
        @Override public void remove(String k) { if (env.tick()) m.remove(k); }
    }

    /** SIMULADO: o "Meu som" do boot (nwd_native_mine). */
    private static final class FakeBoot implements SaveProfileCoordinator.Boot {
        String rec;
        final Env env;
        String commitError;
        FakeBoot(Env env) { this.env = env; }
        @Override public String mineRecord() { return rec; }
        @Override public String mineHash() {
            if (rec == null) return "";
            NwdEqBaseline.Saved s = NwdEqBaseline.parse(rec, null);
            return s == null ? "" : hash(s.baseline);
        }
        @Override public String hashOf(NwdEqBaseline b) { return hash(b); }
        @Override public String commit(NwdEqBaseline b) {
            if (commitError != null) return commitError;
            if (!env.tick()) return "não foi possível gravar o perfil";
            rec = b.serialize("FW", 5);
            return null;
        }
        @Override public boolean restore(String raw) {
            if (!env.tick()) return false;
            rec = raw;
            return true;
        }
    }

    private static String hash(NwdEqBaseline b) {
        return AudioProfileStore.hash(b.eq + "|" + b.treble + "|" + b.tenor + "|" + b.bass + "|" + b.heavy + "|" + b.fader + "|" + b.balance + "|" + b.loudness);
    }

    private static NwdEqBaseline profile(int treble, int bass, int fader) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = 0; b.treble = treble; b.tenor = 8; b.bass = bass; b.heavy = 3; b.fader = fader; b.balance = 7; b.loudness = 1;
        return b;
    }

    private static DspConfig dsp(double db) {
        return DspConfig.defaults().toBuilder().setBassBoost(80, db).build();
    }

    private final Env env = new Env();
    private final Mem mem = new Mem(env);
    private final FakeBoot boot = new FakeBoot(env);

    private SaveProfileCoordinator coord() {
        return new SaveProfileCoordinator(new AudioProfileStore(mem, "FW"), mem, boot);
    }

    private SaveProfileCoordinator.Outcome seedOld() {
        SaveProfileCoordinator.Outcome o = coord().save(profile(9, 4, 7), dsp(3), 1000);
        assertTrue(o.message, o.ok);
        return o;
    }

    @Test public void cleanSaveWritesBothAndIsConsistent() {
        SaveProfileCoordinator.Outcome o = seedOld();
        assertEquals(1, o.version);
        SaveProfileCoordinator c = coord();
        assertTrue(c.consistency(), c.isConsistent());
        assertTrue(c.consistency().contains("restaura ao ligar"));
        assertEquals(hash(profile(9, 4, 7)), boot.mineHash());
        assertEquals(Integer.valueOf(9), c.shownNative().value.treble);
        assertNull("diário apagado no fim", mem.get(SaveProfileCoordinator.K_TXN));
        SaveProfileCoordinator.Outcome o2 = c.save(profile(10, 5, 7), dsp(4), 2000);
        assertTrue(o2.message, o2.ok);
        assertEquals(2, o2.version);
        assertEquals(hash(profile(10, 5, 7)), boot.mineHash());
        assertTrue(c.isConsistent());
    }

    @Test public void resetSignatureOrUnreadNeverReachesAnyStore() {
        NwdEqBaseline reset = new NwdEqBaseline();
        reset.eq = 1; reset.treble = 7; reset.tenor = 7; reset.bass = 7; reset.fader = 7; reset.balance = 7; reset.loudness = 0;
        SaveProfileCoordinator.Outcome o = coord().save(reset, null, 10);
        assertFalse(o.message, o.ok);
        assertEquals(0, env.ops);
        assertNull(boot.rec);
        NwdEqBaseline unread = new NwdEqBaseline();
        assertFalse(coord().save(unread, null, 11).ok);
        assertEquals(0, env.ops);
    }

    /** Morte do processo antes de CADA escrita da gravação nova: o boot vê o perfil velho ou o novo, nunca um misto, e a tela concorda com ele. */
    @Test public void processDeathAtEveryWriteKeepsBootAndShownInAgreement() {
        // medição: quantas escritas tem uma gravação limpa nova
        seedOld();
        int base = env.ops;
        coord().save(profile(10, 5, 9), dsp(4), 2000);
        int total = env.ops - base;
        assertTrue("gravação com várias fases: " + total, total >= 6);

        int forwardSeen = 0, backSeen = 0;
        for (int k = 1; k <= total; k++) {
            Env e = new Env();
            Mem m = new Mem(e);
            FakeBoot b = new FakeBoot(e);
            AudioProfileStore st = new AudioProfileStore(m, "FW");
            assertTrue(new SaveProfileCoordinator(st, m, b).save(profile(9, 4, 7), dsp(3), 1000).ok);
            String oldHash = b.mineHash(), newHash = hash(profile(10, 5, 9));
            e.ops = 0;
            e.crashAt = k;
            try {
                new SaveProfileCoordinator(st, m, b).save(profile(10, 5, 9), dsp(4), 2000);
                fail("devia morrer na escrita " + k);
            } catch (Crash expected) { /* processo morreu */ }
            e.crashAt = -1;
            String bootDuring = b.mineHash();
            assertTrue("k=" + k + " o boot vê o velho ou o novo, nunca outro: " + bootDuring, bootDuring.equals(oldHash) || bootDuring.equals(newHash));

            SaveProfileCoordinator fresh = new SaveProfileCoordinator(new AudioProfileStore(m, "FW"), m, b);   // processo novo
            SaveProfileCoordinator.Recovery r1 = fresh.recover();
            assertEquals("k=" + k + " recuperar de novo não faz nada (idempotente)", SaveProfileCoordinator.Recovery.NONE, fresh.recover());
            assertNull("k=" + k + " diário resolvido", m.get(SaveProfileCoordinator.K_TXN));
            assertTrue("k=" + k + " após recuperar: " + fresh.consistency(), fresh.isConsistent());
            String after = b.mineHash();
            assertTrue(after.equals(oldHash) || after.equals(newHash));
            AudioProfileStore.Record<NwdEqBaseline> shown = fresh.shownNative();
            assertNotNull(shown);
            boolean isNew = after.equals(newHash);
            assertEquals("k=" + k + " mostrado = restaura", isNew ? 10 : 9, shown.value.treble.intValue());
            assertEquals("k=" + k + " versão do mostrado", isNew ? 2 : 1, shown.version);
            if (bootDuring.equals(oldHash)) assertTrue("k=" + k + " " + r1, r1 == SaveProfileCoordinator.Recovery.ROLLED_BACK || r1 == SaveProfileCoordinator.Recovery.NONE);
            if (isNew) forwardSeen++; else backSeen++;
            if (!bootDuring.equals(oldHash)) assertTrue("boot já tinha o novo só depois do commit: k=" + k, isNew);
            // a gravação seguinte funciona normalmente depois da recuperação
            SaveProfileCoordinator.Outcome next = fresh.save(profile(11, 6, 5), null, 3000);
            assertTrue("k=" + k + " " + next.message, next.ok);
            assertTrue(fresh.isConsistent());
            assertEquals(hash(profile(11, 6, 5)), b.mineHash());
        }
        assertTrue("alguma morte antes do commit mantém o perfil anterior", backSeen > 0);
        assertTrue("alguma morte depois do commit avança", forwardSeen > 0);
    }

    /** Mesmo perfil gravado de novo (valores idênticos): a morte em qualquer escrita não deixa versão divergente nem diário preso. */
    @Test public void processDeathWhenNewProfileEqualsOldKeepsVersionsConsistent() {
        seedOld();
        int base = env.ops;
        coord().save(profile(9, 4, 7), dsp(3), 2000);
        int total = env.ops - base;
        assertTrue(total >= 5);
        for (int k = 1; k <= total; k++) {
            Env e = new Env();
            Mem m = new Mem(e);
            FakeBoot b = new FakeBoot(e);
            AudioProfileStore st = new AudioProfileStore(m, "FW");
            assertTrue(new SaveProfileCoordinator(st, m, b).save(profile(9, 4, 7), dsp(3), 1000).ok);
            e.ops = 0;
            e.crashAt = k;
            try {
                new SaveProfileCoordinator(st, m, b).save(profile(9, 4, 7), dsp(3), 2000);
                fail("devia morrer na escrita " + k);
            } catch (Crash expected) { /* processo morreu */ }
            e.crashAt = -1;
            SaveProfileCoordinator fresh = new SaveProfileCoordinator(new AudioProfileStore(m, "FW"), m, b);
            fresh.recover();
            assertEquals(SaveProfileCoordinator.Recovery.NONE, fresh.recover());
            assertTrue("k=" + k + " " + fresh.consistency(), fresh.isConsistent());
            assertNull(m.get(SaveProfileCoordinator.K_TXN));
            assertEquals(9, fresh.shownNative().value.treble.intValue());
            assertEquals(hash(profile(9, 4, 7)), b.mineHash());
        }
    }

    /** Uma captura legítima feita por outra tela depois da morte NÃO é apagada pela recuperação. */
    @Test public void recoveryDoesNotEraseALegitimateForeignCapture() {
        seedOld();
        env.ops = 0;
        env.crashAt = 3;               // morre antes do COMMIT
        try { coord().save(profile(10, 5, 9), dsp(4), 2000); fail(); } catch (Crash expected) { /* ok */ }
        env.crashAt = -1;
        assertEquals(hash(profile(9, 4, 7)), boot.mineHash());
        boot.rec = profile(13, 2, 2).serialize("FW", 9);          // EqScreen capturou outro perfil nesse meio tempo
        coord().recover();
        assertEquals(hash(profile(13, 2, 2)), boot.mineHash());
    }

    /** Falha (não morte) de gravação em cada escrita: nunca promove perfil ruim; o anterior segue aplicável. */
    @Test public void writeFailureAtEveryWriteKeepsPreviousProfile() {
        seedOld();
        int base = env.ops;
        coord().save(profile(10, 5, 9), dsp(4), 2000);
        int total = env.ops - base;
        for (int k = 1; k <= total; k++) {
            Env e = new Env();
            Mem m = new Mem(e);
            FakeBoot b = new FakeBoot(e);
            AudioProfileStore st = new AudioProfileStore(m, "FW");
            assertTrue(new SaveProfileCoordinator(st, m, b).save(profile(9, 4, 7), dsp(3), 1000).ok);
            String oldHash = b.mineHash();
            e.ops = 0;
            e.failAt = k;
            SaveProfileCoordinator c = new SaveProfileCoordinator(st, m, b);
            SaveProfileCoordinator.Outcome o = c.save(profile(10, 5, 9), dsp(4), 2000);
            e.failAt = -1;
            SaveProfileCoordinator fresh = new SaveProfileCoordinator(new AudioProfileStore(m, "FW"), m, b);
            fresh.recover();
            assertTrue("k=" + k + " " + fresh.consistency(), fresh.isConsistent());
            if (o.ok) {
                // só pode "dar certo" se a escrita que falhou era a limpeza do diário (já confirmado e relido)
                assertEquals("k=" + k, hash(profile(10, 5, 9)), b.mineHash());
                assertEquals(10, fresh.shownNative().value.treble.intValue());
            } else {
                assertEquals("k=" + k + " " + o.message, oldHash, b.mineHash());
                assertEquals("k=" + k, 9, fresh.shownNative().value.treble.intValue());
                assertEquals("k=" + k, 1, fresh.shownNative().version);
            }
            assertNull(m.get(SaveProfileCoordinator.K_TXN));
        }
    }

    @Test public void bootCommitErrorRollsBackStoreAndKeepsPreviousBootProfile() {
        seedOld();
        boot.commitError = "o perfil gravado não pôde ser relido";
        String oldHash = boot.mineHash();
        SaveProfileCoordinator.Outcome o = coord().save(profile(10, 5, 9), dsp(4), 2000);
        assertFalse(o.ok);
        assertTrue(o.message, o.message.contains("perfil anterior foi mantido"));
        assertEquals(oldHash, boot.mineHash());
        SaveProfileCoordinator c = coord();
        assertEquals(9, c.shownNative().value.treble.intValue());
        assertEquals(1, c.shownNative().version);
        assertTrue(c.isConsistent());
    }

    @Test public void saveWhileUnresolvedTxnRecoversFirst() {
        seedOld();
        env.ops = 0;
        env.crashAt = 4;            // morre no meio
        try { coord().save(profile(10, 5, 9), dsp(4), 2000); fail(); } catch (Crash expected) { /* ok */ }
        env.crashAt = -1;
        SaveProfileCoordinator.Outcome o = coord().save(profile(12, 6, 3), null, 3000);
        assertTrue(o.message, o.ok);
        assertEquals(hash(profile(12, 6, 3)), boot.mineHash());
        assertTrue(coord().isConsistent());
        assertNull(mem.get(SaveProfileCoordinator.K_TXN));
    }

    @Test public void repeatedIdenticalSaveIsIdempotent() {
        seedOld();
        SaveProfileCoordinator c = coord();
        SaveProfileCoordinator.Outcome o = c.save(profile(9, 4, 7), dsp(3), 2000);
        assertTrue(o.message, o.ok);
        assertEquals(hash(profile(9, 4, 7)), boot.mineHash());
        assertTrue(c.isConsistent());
        assertEquals(SaveProfileCoordinator.Recovery.NONE, c.recover());
    }

    @Test public void legacyProfileWithoutPointerIsDeclaredUnchecked() {
        // gravado por versão anterior (AudioProfileStore direto, sem ponteiro): não finge conferência
        AudioProfileStore st = new AudioProfileStore(mem, "FW");
        st.saveNative(profile(9, 4, 7), 100);
        SaveProfileCoordinator c = new SaveProfileCoordinator(st, mem, boot);
        assertFalse(c.isConsistent());
        assertTrue(c.consistency(), c.consistency().contains("antes do controle de versão"));
    }

    @Test public void tornJournalIsDiscardedWithoutTouchingLiveProfile() {
        seedOld();
        mem.m.put(SaveProfileCoordinator.K_TXN, "h=000000000000|id=1;hash=x");
        assertEquals(SaveProfileCoordinator.Recovery.NONE, coord().recover());
        assertNull(mem.get(SaveProfileCoordinator.K_TXN));
        assertTrue(coord().isConsistent());
    }
}
