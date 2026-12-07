package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.screens.audio.SourceStatus.Level;

public class SourceStatusTest {
    @Test public void playerWithDspEngineIsActive() {
        SourceStatus s = SourceStatus.player(true, false, null, true, false);
        assertEquals(Level.ACTIVE, s.level);
        assertTrue(s.inUse);
        assertEquals("DSP NO CAMINHO", s.badge());
    }

    @Test public void playerBypassIsNotActive() {
        SourceStatus s = SourceStatus.player(true, false, null, true, true);
        assertEquals(Level.BYPASS, s.level);
        assertTrue(s.text.contains("bypass"));
        assertFalse(s.text.toLowerCase(java.util.Locale.ROOT).contains("som original"));
    }

    @Test public void bypassFlagAloneNeverProvesDsp() {
        // bypass=false (DSP "ligado" nas configurações) mas motor DSP indisponível -> NÃO é ativo
        SourceStatus fb = SourceStatus.player(false, true, "DSP indisponível para esta faixa (codec)", true, false);
        assertEquals(Level.NONE, fb.level);
        assertEquals("DSP indisponível para esta faixa (codec)", fb.text);
        SourceStatus idle = SourceStatus.player(false, false, null, false, false);
        assertEquals(Level.IDLE, idle.level);
        assertFalse(idle.inUse);
    }

    @Test public void playerFallbackNoteWithoutPrefixGetsTheDefaultMessage() {
        SourceStatus a = SourceStatus.player(false, true, null, true, false);
        assertEquals("DSP indisponível para esta faixa", a.text);
        SourceStatus b = SourceStatus.player(false, true, "formato 7.1", true, false);
        assertEquals("DSP indisponível para esta faixa (formato 7.1)", b.text);
    }

    @Test public void androidAutoStates() {
        assertEquals(Level.UNKNOWN, SourceStatus.androidAuto(null).level);
        assertFalse(SourceStatus.androidAuto(null).inUse);
        // AUDIO-01: fluxo alocado NÃO prova PCM; ACTIVE/BYPASS exigem atividade recente informada pelo motor
        SourceStatus prepared = SourceStatus.androidAuto(new AaStats(true, false, 1, 0.5f, 0, 0f));
        assertEquals(Level.READY, prepared.level);
        assertFalse(prepared.inUse);
        SourceStatus act = SourceStatus.androidAuto(new AaStats(true, false, 1, 0.5f, 0, 0f, true, 900, 40));
        assertEquals(Level.ACTIVE, act.level);
        assertEquals("Mídia processada agora há pouco; navegação/voz sem DSP", act.text);
        SourceStatus byp = SourceStatus.androidAuto(new AaStats(true, true, 1, 0.5f, 0, 0f, true, 900, 40));
        assertEquals(Level.BYPASS, byp.level);
        SourceStatus idle = SourceStatus.androidAuto(new AaStats(true, false, 0, 0f, 0, 0f));
        assertEquals(Level.IDLE, idle.level);
        assertFalse(idle.inUse);
    }

    @Test public void bluetoothAndRadioNeverShowDspActive() {
        for (boolean use : new boolean[] {false, true}) {
            for (SourceStatus s : new SourceStatus[] {SourceStatus.bluetooth(use), SourceStatus.radio(use)}) {
                assertEquals(Level.NONE, s.level);
                assertEquals(use, s.inUse);
                assertEquals("O DSP do app não está nesta rota. Use os controles de som da central.", s.text);
                assertEquals("SEM DSP", s.badge());
            }
        }
    }

    @Test public void summaryNamesTheSourceInUse() {
        SourceStatus[] none = {SourceStatus.player(false, false, null, false, false), SourceStatus.androidAuto(null),
                SourceStatus.bluetooth(false), SourceStatus.radio(false)};
        assertEquals("Nenhuma fonte tocando agora", SourceStatus.summary(none));
        SourceStatus[] radio = {none[0], none[1], none[2], SourceStatus.radio(true)};
        String r = SourceStatus.summary(radio);
        assertTrue(r, r.startsWith("Rádio FM: "));
        assertFalse(r.contains("DSP no caminho"));
        SourceStatus[] player = {SourceStatus.player(true, false, null, true, false), none[1], none[2], none[3]};
        assertEquals("Player local: DSP no caminho", SourceStatus.summary(player));
        SourceStatus[] two = {player[0], none[1], none[2], SourceStatus.radio(true)};
        assertTrue(SourceStatus.summary(two).endsWith("(+ Rádio FM)"));
    }

    @Test public void aaStatsParse() {
        AaStats s = AaStats.parse("{\"v\":1,\"cfg\":true,\"bypass\":false,\"streams\":2,\"peak\":0.5,\"clip\":3,\"gr\":1.5}");
        assertNotNull(s);
        assertTrue(s.cfg);
        assertFalse(s.bypass);
        assertEquals(2, s.streams);
        assertEquals(0.5f, s.peak, 1e-6);
        assertEquals(3L, s.clip);
        assertEquals(1.5f, s.gr, 1e-6);
        AaStats b = AaStats.parse("{\"cfg\": true, \"bypass\": true}");
        assertTrue(b.bypass);
        assertEquals(0, b.streams);
        assertNull(AaStats.parse(null));
        assertNull(AaStats.parse(""));
        assertNull(AaStats.parse("erro"));
        assertEquals(0, AaStats.parse("{\"streams\":abc}").streams);
    }
}
