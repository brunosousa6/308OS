package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.MediaSourceSelect;
import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaDecode.Pick;
import br.os308.shell.media.NwdMediaGuard.Command;
import br.os308.shell.media.NwdMediaOutcome;

import org.junit.Test;

import java.util.List;

/** Lógica pura da UI de mídia (ADR-008): resultado honesto, plano de restauração do EQ e escolha da fonte destacada. */
public class NwdMediaUiLogicTest {
    private static final String[] PKGS = {"com.spotify.music", "com.google.android.apps.youtube.music", "com.nwd.radio", "com.nwd.bt.music"};

    @Test public void fonteDestacada() {
        assertEquals(2, MediaSourceSelect.choose(Pick.RADIO, "com.nwd.radio", null, PKGS));
        assertEquals(3, MediaSourceSelect.choose(Pick.BLUETOOTH, "com.nwd.bt.music", null, PKGS));
        assertEquals(0, MediaSourceSelect.choose(Pick.SESSION, null, "com.spotify.music", PKGS));
        assertEquals(1, MediaSourceSelect.choose(Pick.SESSION, null, "com.google.android.apps.youtube.music", PKGS));
        // chamada e nada: nenhuma; sessão de app desconhecido: nenhuma
        assertEquals(-1, MediaSourceSelect.choose(Pick.CALL, "com.nwd.android.phone", null, PKGS));
        assertEquals(-1, MediaSourceSelect.choose(Pick.NONE, null, null, PKGS));
        assertEquals(-1, MediaSourceSelect.choose(Pick.SESSION, null, "org.exemplo.player", PKGS));
        assertEquals(-1, MediaSourceSelect.choose(Pick.RADIO, null, "com.spotify.music", PKGS));
        assertEquals(-1, MediaSourceSelect.choose(null, "com.nwd.radio", null, PKGS));
        assertEquals(-1, MediaSourceSelect.choose(Pick.RADIO, "com.nwd.radio", null, null));
    }

    @Test public void resultadoEnviadoAguardandoDepoisSemConfirmacao() {
        NwdMediaOutcome o = NwdMediaOutcome.sent("próxima", 1000);
        assertEquals("próxima: enviado, aguardando NWD", o.message(1500));
        assertTrue(o.waiting(1500));
        assertEquals("próxima: enviado; sem confirmação da NWD", o.message(1000 + NwdMediaOutcome.WAIT_MS));
        assertFalse(o.waiting(1000 + NwdMediaOutcome.WAIT_MS));
        assertEquals("", o.message(1000 + NwdMediaOutcome.SHOW_MS));
        assertFalse(o.isWarn());
    }

    @Test public void resultadoRefletido() {
        NwdMediaOutcome o = NwdMediaOutcome.sent("sintonia", 0);
        o.markReflected(false);
        assertEquals("sintonia: a NWD refletiu a mudança", o.message(100));
        assertFalse(o.waiting(100));
        NwdMediaOutcome e = NwdMediaOutcome.sent("ajuste de áudio 0", 0);
        e.markReflected(true);
        assertTrue(e.message(100).contains("efeito sonoro não verificado"));
    }

    @Test public void resultadoRecusaMostraMotivo() {
        NwdMediaOutcome o = NwdMediaOutcome.refused("fonte não é rádio", 0);
        assertEquals("Recusado: fonte não é rádio", o.message(10));
        assertTrue(o.isWarn());
        assertEquals("Falhou: x", NwdMediaOutcome.failed("x", 0).message(10));
    }

    @Test public void baselineMapeiaTiposParaChavesSettings() {
        assertEquals("mcu_treble", NwdEqBaseline.keyOfType(0));
        assertEquals("mcu_tenor", NwdEqBaseline.keyOfType(1));
        assertEquals("mcu_bass", NwdEqBaseline.keyOfType(2));
        assertEquals("mcu_eq", NwdEqBaseline.keyOfType(5));
        assertEquals("mcu_heavy_bass", NwdEqBaseline.keyOfType(7));
        assertEquals("mcu_fader", NwdEqBaseline.keyOfType(12));
        assertEquals("mcu_balance", NwdEqBaseline.keyOfType(13));
        assertEquals("mcu_state_equal", NwdEqBaseline.keyOfType(17));
        assertNull(NwdEqBaseline.keyOfType(14));
        assertNull(NwdEqBaseline.keyOfType(8));
    }

    private static void is(Command c, int type, int value) {
        assertEquals(6, c.tx);
        assertEquals(type, c.arg(0));
        assertEquals(value, c.arg(1));
    }

    @Test public void restauracaoComPresetSalvoReaplicaPresetEDepoisOsOutros() {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = 3; b.treble = 9; b.tenor = 9; b.bass = 9; b.heavy = 7; b.fader = 5; b.balance = 8; b.loudness = 1;
        List<Command> p = b.restorePlan();
        assertEquals(5, p.size());
        is(p.get(0), 5, 3);          // 0/1/2 não são reaplicados: forçariam mcu_eq=0 (McuAudioManager.java:369-398)
        is(p.get(1), 7, 7);
        is(p.get(2), 12, 5);
        is(p.get(3), 13, 8);
        is(p.get(4), 17, 1);
    }

    @Test public void restauracaoPersonalizadaReaplicaAgudosMediosGraves() {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = 0; b.treble = 7; b.tenor = 7; b.bass = 10; b.loudness = 0;
        List<Command> p = b.restorePlan();
        assertEquals(4, p.size());
        is(p.get(0), 0, 7);
        is(p.get(1), 1, 7);
        is(p.get(2), 2, 10);
        is(p.get(3), 17, 0);
    }

    @Test public void restauracaoOmiteChavesAusentes() {
        NwdEqBaseline b = new NwdEqBaseline();
        assertTrue(b.isEmpty());
        assertTrue(b.restorePlan().isEmpty());
        b.balance = 7;
        assertFalse(b.isEmpty());
        assertEquals(1, b.restorePlan().size());
        // eq ausente: trata como personalizado (só reaplica o que existe)
        b.treble = 4;
        List<Command> p = b.restorePlan();
        is(p.get(0), 0, 4);
        is(p.get(1), 13, 7);
    }
}
