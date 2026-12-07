package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdEqBaselineStore;
import br.os308.shell.media.NwdEqReference;
import br.os308.shell.media.NwdMediaOutcome;
import br.os308.shell.media.NwdMediaOutcome.Reflection;
import br.os308.shell.screens.audio.AaStats;
import br.os308.shell.screens.audio.SourceStatus;

import java.util.List;

import org.junit.Test;

/** AUDIO-01: referência persistida do EQ, leitura de volta (refletido/indisponível/não confirmado) e atividade real do DSP do AA. */
public class EqReferenceAndActivityTest {
    private static final class MemStore implements NwdEqBaselineStore {
        String rec;
        int saves;
        boolean failSave;
        @Override public String load() { return rec; }
        @Override public boolean save(String r) { saves++; if (failSave) return false; rec = r; return true; }
        @Override public void clear() { rec = null; }
    }

    private static NwdEqBaseline eq(Integer preset, Integer treble, Integer tenor, Integer bass) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = preset; b.treble = treble; b.tenor = tenor; b.bass = bass; b.loudness = 0; b.fader = 7; b.balance = 7;
        return b;
    }

    // ---- referência persistida

    @Test public void referenceIsPersistedBeforeFirstAdjust_andNotOverwrittenByLaterOnes() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        assertTrue(r.captureIfAbsent(eq(0, 7, 7, 7), 1000));
        String saved = st.rec;
        assertTrue(r.persisted());
        // ajustes seguintes (valores já alterados) NÃO substituem a referência
        assertFalse(r.captureIfAbsent(eq(0, 12, 3, 9), 2000));
        assertEquals(saved, st.rec);
        assertEquals(1, st.saves);
        assertEquals(Integer.valueOf(7), r.get().treble);
    }

    @Test public void referenceSurvivesProcessRestart_andIsNotRecapturedAlreadyAltered() {
        MemStore st = new MemStore();
        new NwdEqReference(st, "FW1").captureIfAbsent(eq(0, 7, 7, 7), 1000);
        NwdEqReference after = new NwdEqReference(st, "FW1");           // processo novo
        assertTrue(after.has());
        assertEquals(1000, after.savedAtMs());
        assertFalse("não recaptura já alterada", after.captureIfAbsent(eq(0, 12, 3, 9), 5000));
        assertEquals(Integer.valueOf(7), after.get().bass);
    }

    @Test public void referenceFromAnotherBuildOrSchema_isIgnored() {
        MemStore st = new MemStore();
        new NwdEqReference(st, "FW1").captureIfAbsent(eq(0, 7, 7, 7), 1000);
        assertFalse(new NwdEqReference(st, "FW2").has());
        st.rec = st.rec.replace("v=1", "v=9");
        assertFalse(new NwdEqReference(st, "FW1").has());
        st.rec = "lixo;sem=formato";
        assertNull(NwdEqBaseline.parse(st.rec, null));
        assertNull(NwdEqBaseline.parse("v=1;build=FW1;at=1;mcu_eq=abc", "FW1"));
    }

    @Test public void saveFailure_isReportedAsNotPersisted_butMemoryKeepsIt() {
        MemStore st = new MemStore();
        st.failSave = true;
        NwdEqReference r = new NwdEqReference(st, "FW1");
        assertTrue(r.captureIfAbsent(eq(0, 7, 7, 7), 1));
        assertTrue(r.has());
        assertFalse(r.persisted());
    }

    @Test public void emptyReading_isNotAReference() {
        NwdEqReference r = new NwdEqReference(new MemStore(), "FW1");
        assertFalse(r.captureIfAbsent(new NwdEqBaseline(), 1));
        assertFalse(r.has());
    }

    @Test public void restore_sendNeverClears_partialReportsNofM_andReferenceKept() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        r.captureIfAbsent(eq(0, 7, 7, 7), 1);
        String partial = r.onRestore(6, 3, "recusado: rajada");
        assertTrue(partial, partial.contains("3 de 6"));
        assertTrue(partial.contains("referência mantida"));
        assertTrue(r.has());
        assertTrue(new NwdEqReference(st, "FW1").has());
        // envio aceito (6 de 6) NÃO é efeito confirmado: a referência continua até a leitura de volta
        assertTrue(r.onRestore(6, 6, null).contains("referência mantida"));
        assertTrue(r.has());
        assertTrue(new NwdEqReference(st, "FW1").has());
    }

    @Test public void restoreVerified_clearsOnlyWhenReadbackMatches() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        NwdEqBaseline orig = eq(0, 7, 7, 7);
        r.captureIfAbsent(orig, 1);
        assertFalse("readback ausente", r.onRestoreVerified(orig, null));
        assertFalse("readback vazio", r.onRestoreVerified(orig, new NwdEqBaseline()));
        assertFalse("readback divergente", r.onRestoreVerified(orig, eq(0, 12, 7, 7)));
        assertTrue(r.has());
        assertTrue(new NwdEqReference(st, "FW1").has());
        assertFalse("outra referência que não a restaurada", r.onRestoreVerified(eq(0, 7, 7, 7), eq(0, 7, 7, 7)));
        assertTrue(r.onRestoreVerified(orig, eq(0, 7, 7, 7)));
        assertFalse(r.has());
        assertFalse(new NwdEqReference(st, "FW1").has());
    }

    @Test public void saveFailure_retriesSameImageWithoutRecapturingAlteredEq_andBlocksFirstAdjust() {
        MemStore st = new MemStore();
        st.failSave = true;
        NwdEqReference r = new NwdEqReference(st, "FW1");
        assertFalse("1º ajuste bloqueado: sem gravação", r.secureBeforeAdjust(eq(0, 7, 7, 7), 100));
        assertTrue(r.has());
        assertFalse(r.persisted());
        // o EQ já foi alterado no meio-tempo; a nova tentativa grava a imagem ORIGINAL com o instante original
        assertFalse("ainda falhando", r.secureBeforeAdjust(eq(0, 12, 3, 9), 900));
        st.failSave = false;
        assertTrue(r.secureBeforeAdjust(eq(0, 12, 3, 9), 1700));
        assertTrue(r.persisted());
        assertEquals(Integer.valueOf(7), r.get().treble);
        assertEquals(100, r.savedAtMs());
        NwdEqReference after = new NwdEqReference(st, "FW1");
        assertEquals(Integer.valueOf(7), after.get().treble);
        assertEquals(100, after.savedAtMs());
    }

    // ---- V3-05: zero envio nativo sem referência persistida suficiente para desfazer o comando

    @Test public void emptyReading_blocksAdjust_noReference() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        NwdEqReference.Gate g = r.gateBeforeAdjust(0, new NwdEqBaseline(), 1);
        assertFalse(g.allowed);
        assertEquals(NwdEqReference.GateState.NO_REFERENCE, g.state);
        assertTrue(g.reason.contains("não foi possível guardar o ajuste atual"));
        assertFalse(r.has());
        assertEquals(0, st.saves);
        assertFalse(r.gateBeforeAdjust(5, null, 2).allowed);
    }

    @Test public void saveFailure_blocksAdjust_notPersisted_thenRetryKeepsContentAndInstant() {
        MemStore st = new MemStore();
        st.failSave = true;
        NwdEqReference r = new NwdEqReference(st, "FW1");
        NwdEqReference.Gate g = r.gateBeforeAdjust(0, eq(0, 7, 7, 7), 100);
        assertFalse(g.allowed);
        assertEquals(NwdEqReference.GateState.NOT_PERSISTED, g.state);
        st.failSave = false;
        assertTrue(r.gateBeforeAdjust(0, eq(0, 12, 3, 9), 900).allowed);
        assertEquals(Integer.valueOf(7), r.get().treble);
        assertEquals(100, r.savedAtMs());
    }

    @Test public void partialReference_blocksCommandsWithoutDemonstrableRecovery() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        NwdEqBaseline part = new NwdEqBaseline();
        part.fader = 7;                       // só fader lido
        assertFalse("tom sem eq/tons salvos", r.gateBeforeAdjust(0, part, 10).allowed);
        assertEquals(NwdEqReference.GateState.INCOMPLETE, r.gateBeforeAdjust(0, part, 11).state);
        assertFalse("preset sem eq salvo", r.gateBeforeAdjust(5, part, 12).allowed);
        assertFalse("grave pesado sem heavy", r.gateBeforeAdjust(7, part, 13).allowed);
        assertFalse("loudness sem loudness", r.gateBeforeAdjust(17, part, 14).allowed);
        assertFalse("tipo fora do escopo", r.gateBeforeAdjust(99, part, 15).allowed);
        assertTrue("fader tem o próprio valor salvo", r.gateBeforeAdjust(12, part, 16).allowed);
        assertEquals(Integer.valueOf(7), r.get().fader);
    }

    @Test public void toneCommands_withPresetZero_needAllThreeTones_withPresetNonZero_needOnlyPreset() {
        NwdEqBaseline noTenor = eq(0, 7, null, 7);
        NwdEqReference a = new NwdEqReference(new MemStore(), "FW1");
        assertFalse(a.gateBeforeAdjust(0, noTenor, 1).allowed);   // preset 0 carrega tabela: tenor não recuperável
        NwdEqReference b = new NwdEqReference(new MemStore(), "FW1");
        assertTrue(b.gateBeforeAdjust(0, eq(0, 7, 7, 7), 1).allowed);
        NwdEqBaseline preset = eq(3, null, null, null);
        NwdEqReference c = new NwdEqReference(new MemStore(), "FW1");
        assertTrue(c.gateBeforeAdjust(2, preset, 1).allowed);     // preset 3 salvo recarrega a tabela
        assertTrue(c.gateBeforeAdjust(5, preset, 2).allowed);
    }

    @Test public void completeReference_allowsAndNeverRecapturesAltered() {
        MemStore st = new MemStore();
        NwdEqReference r = new NwdEqReference(st, "FW1");
        assertTrue(r.gateBeforeAdjust(13, eq(0, 7, 7, 7), 1).allowed);
        assertEquals(NwdEqReference.GateState.READY, r.gateOf(13).state);
        assertEquals(NwdEqReference.GateState.READY, r.gateOf(0).state);
        assertEquals(1, st.saves);
    }

    @Test public void restoreNeverRunsByItself_noAutoReapply() {
        // construir a referência a partir do armazenamento não aplica nada: só expõe o plano, que a UI dispara por botão
        MemStore st = new MemStore();
        new NwdEqReference(st, "FW1").captureIfAbsent(eq(3, 7, 7, 7), 1);
        NwdEqReference r = new NwdEqReference(st, "FW1");
        assertEquals("preset 3 salvo: o plano reaplica o preset (não os agudos/médios/graves)", 1 + 3, r.get().restorePlan().size());
    }

    @Test public void readbackCompare_ignoresToneKeysWhenAPresetWasSaved() {
        NwdEqBaseline want = eq(2, 7, 7, 7), got = eq(2, 9, 9, 9);
        assertTrue(NwdEqBaseline.mismatches(want, got).isEmpty());
        got.eq = 4;
        List<String> bad = NwdEqBaseline.mismatches(want, got);
        assertEquals("[" + NwdEqBaseline.K_EQ + "]", bad.toString());
        NwdEqBaseline w0 = eq(0, 7, 7, 7), g0 = eq(0, 7, 8, 7);
        assertEquals("[" + NwdEqBaseline.K_TENOR + "]", NwdEqBaseline.mismatches(w0, g0).toString());
    }

    // ---- solicitado / refletido / indisponível / não confirmado

    @Test public void outcomeReflection_keepsExistingSemantics_andAddsUnavailableAndNotConfirmed() {
        NwdMediaOutcome o = NwdMediaOutcome.sent("graves", 1000).withEqType(2);
        assertEquals(Reflection.PENDING, o.reflection());
        assertEquals("solicitado", o.reflectionLabel());
        assertTrue(o.waiting(1500));
        assertEquals("graves: enviado, aguardando NWD", o.message(1500));

        o.markReflected(true);
        assertEquals(Reflection.SETTINGS_ONLY, o.reflection());
        assertEquals("refletido", o.reflectionLabel());
        assertTrue(o.message(1500).contains("efeito sonoro não verificado"));
        o.markUnavailable();                                  // depois de refletido, nada piora
        o.markNotConfirmed("3");
        assertEquals(Reflection.SETTINGS_ONLY, o.reflection());

        NwdMediaOutcome u = NwdMediaOutcome.sent("balanço", 1000);
        u.markUnavailable();
        assertEquals(Reflection.UNAVAILABLE, u.reflection());
        assertEquals("indisponível", u.reflectionLabel());
        assertFalse(u.waiting(1500));
        assertTrue(u.message(1500).contains("indisponível"));
        assertTrue(u.isResolved());
        assertFalse(u.isReflected());

        NwdMediaOutcome n = NwdMediaOutcome.sent("preset", 1000);
        n.markNotConfirmed("4");
        assertEquals(Reflection.NOT_CONFIRMED, n.reflection());
        assertEquals("preset: enviado; a NWD publica 4 (não confirmado)", n.message(1500));

        assertEquals(Reflection.PENDING, NwdMediaOutcome.refused("x", 1).reflection());
        assertFalse(NwdMediaOutcome.failed("x", 1).isResolved());
    }

    // ---- DSP preparado x áudio processado recentemente

    @Test public void allocatedStreamWithoutPcm_isPreparedNotActive() {
        AaStats s = AaStats.parse("{\"v\":1,\"cfg\":true,\"bypass\":false,\"streams\":1,\"peak\":0.000,\"clip\":0,\"gr\":0.0,\"blocks\":0,\"ageMs\":-1}");
        SourceStatus st = SourceStatus.androidAuto(s);
        assertEquals(SourceStatus.Level.READY, st.level);
        assertEquals("DSP PREPARADO", st.badge());
        assertFalse(st.inUse);
        assertFalse(s.processedRecently(SourceStatus.RECENT_MS));
    }

    @Test public void recentPcm_isActive_oldPcm_isPrepared_bypassKept() {
        String recent = "{\"v\":1,\"cfg\":true,\"bypass\":false,\"streams\":1,\"peak\":0.4,\"clip\":0,\"gr\":0.0,\"blocks\":900,\"ageMs\":30}";
        SourceStatus a = SourceStatus.androidAuto(AaStats.parse(recent));
        assertEquals(SourceStatus.Level.ACTIVE, a.level);
        assertTrue(a.inUse);
        String byp = recent.replace("\"bypass\":false", "\"bypass\":true");
        assertEquals(SourceStatus.Level.BYPASS, SourceStatus.androidAuto(AaStats.parse(byp)).level);
        String old = recent.replace("\"ageMs\":30", "\"ageMs\":9000");
        assertEquals(SourceStatus.Level.READY, SourceStatus.androidAuto(AaStats.parse(old)).level);
        String edge = recent.replace("\"ageMs\":30", "\"ageMs\":" + SourceStatus.RECENT_MS);
        assertEquals(SourceStatus.Level.ACTIVE, SourceStatus.androidAuto(AaStats.parse(edge)).level);
    }

    @Test public void olderEngineWithoutActivityKeys_isNeverShownAsActive_orZeroAge() {
        AaStats s = AaStats.parse("{\"v\":1,\"cfg\":true,\"bypass\":false,\"streams\":2,\"peak\":0.4,\"clip\":0,\"gr\":0.0}");
        assertFalse(s.hasActivity);
        assertEquals(-1, s.ageMs);
        assertEquals(SourceStatus.Level.READY, SourceStatus.androidAuto(s).level);
        assertFalse(s.processedRecently(Long.MAX_VALUE));
    }

    @Test public void noStreams_isIdle_andNoTelemetry_isUnknown() {
        AaStats s = AaStats.parse("{\"v\":1,\"cfg\":true,\"bypass\":false,\"streams\":0,\"peak\":0.0,\"clip\":0,\"gr\":0.0,\"blocks\":10,\"ageMs\":50000}");
        assertEquals(SourceStatus.Level.IDLE, SourceStatus.androidAuto(s).level);
        assertEquals(SourceStatus.Level.UNKNOWN, SourceStatus.androidAuto(null).level);
    }
}
