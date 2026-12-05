package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import org.junit.After;
import org.junit.Test;

import br.os308.shell.projection.AaImmersive;
import br.os308.shell.projection.AaUpdateHold;
import br.os308.shell.projection.AaUpdatePrepare;

/** Imersão na projeção do AA (flags API 25, reaplicação limitada) e retenção/relatório da preparação para atualização. */
public class AaImmersiveAndPrepareTest {

    @After public void limpa() { AaUpdateHold.release(); }

    @Test public void flagsPedidasSaoAsDoImersivoSticky() {
        int f = AaImmersive.FLAGS;
        assertTrue((f & View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY) != 0);
        assertTrue((f & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) != 0);
        assertTrue((f & View.SYSTEM_UI_FLAG_FULLSCREEN) != 0);
        assertTrue((f & View.SYSTEM_UI_FLAG_LAYOUT_STABLE) != 0);
        assertTrue((f & View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION) != 0);
        assertTrue((f & View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) != 0);
    }

    @Test public void barraVisivelQuandoUmDosBitsDeOcultarFoiLimpo() {
        assertFalse(AaImmersive.barsShown(AaImmersive.FLAGS));
        assertTrue(AaImmersive.barsShown(AaImmersive.FLAGS & ~View.SYSTEM_UI_FLAG_HIDE_NAVIGATION));
        assertTrue(AaImmersive.barsShown(AaImmersive.FLAGS & ~View.SYSTEM_UI_FLAG_FULLSCREEN));
        assertTrue(AaImmersive.barsShown(0));
    }

    @Test public void reaplicacaoNuncaViraLaco() {
        AaImmersive.Limiter l = new AaImmersive.Limiter();
        assertTrue(l.allow(10_000));
        assertFalse(l.allow(10_000));
        assertFalse(l.allow(10_000 + AaImmersive.MIN_REAPPLY_INTERVAL_MS - 1));
        assertTrue(l.allow(10_000 + AaImmersive.MIN_REAPPLY_INTERVAL_MS));
        assertFalse(l.allow(10_000 + AaImmersive.MIN_REAPPLY_INTERVAL_MS + 1));
    }

    @Test public void descreveFlagsParaOLogDeCampo() {
        String d = AaImmersive.describe(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
        assertTrue(d, d.contains("HIDE_NAV") && d.contains("FULLSCREEN"));
        assertFalse(d, d.contains("STICKY"));
        assertEquals("0x0[]", AaImmersive.describe(0));
    }

    @Test public void retencaoDoShellExpiraSozinha() {
        assertFalse(AaUpdateHold.isHeld(5));
        AaUpdateHold.hold(1_000);
        assertTrue(AaUpdateHold.isHeld(1_001));
        assertTrue(AaUpdateHold.isHeld(1_000 + AaUpdateHold.TTL_MS - 1));
        assertFalse(AaUpdateHold.isHeld(1_000 + AaUpdateHold.TTL_MS));
        AaUpdateHold.hold(2_000);
        AaUpdateHold.release();
        assertFalse(AaUpdateHold.isHeld(2_001));
    }

    @Test public void resultadoJuntaAaEObdSemPerderNada() {
        assertEquals("aa=prepared;hold=on;obd=released", AaUpdatePrepare.merge("aa=prepared;hold=on", "obd=released"));
        assertEquals("aa=unknown;obd=unknown", AaUpdatePrepare.merge(null, null));
    }

    @Test public void semProcessoDoMotorNaoAfirmaMaisDoQueSabe() {
        String h = AaUpdatePrepare.notRunning(true);
        assertTrue(h, h.startsWith("aa=not-running;hold=shell"));
        assertEquals("aa=not-running;hold=off", AaUpdatePrepare.notRunning(false));
    }

    @Test public void bindSemConectarComProcessoVivoNaoAfirmaLiberacao() {
        String h = AaUpdatePrepare.bindFailed(true, true);
        assertTrue(h, h.contains("usb=unconfirmed") && h.contains("audio=unconfirmed"));
        assertFalse(h, h.contains("released"));
        // cancelar com o :aa vivo e o bind sem conectar: a retenção do motor NÃO foi solta; não pode dizer hold=off sozinho
        String c = AaUpdatePrepare.bindFailed(false, true);
        assertTrue(c, c.contains("engine_hold=unconfirmed"));
        // processo inexistente: nada a liberar (comportamento anterior)
        assertEquals(AaUpdatePrepare.notRunning(true), AaUpdatePrepare.bindFailed(true, false));
        assertEquals(AaUpdatePrepare.notRunning(false), AaUpdatePrepare.bindFailed(false, false));
    }

    @Test public void detectaProcessoDoMotorPeloSufixo() {
        assertTrue(AaUpdatePrepare.hasAaProcess(new String[] {"br.os308.shell", "br.os308.shell:aa"}));
        assertFalse(AaUpdatePrepare.hasAaProcess(new String[] {"br.os308.shell", "br.os308.shell:aaa", "outro.aa"}));
        assertFalse(AaUpdatePrepare.hasAaProcess(new String[] {null}));
        assertFalse(AaUpdatePrepare.hasAaProcess(null));
    }

    @Test public void receptorTemAcoesEstaveis() {
        assertEquals("br.os308.shell.action.PREPARE_UPDATE", PrepareUpdateReceiver.ACTION_PREPARE);
        assertEquals("br.os308.shell.action.CANCEL_UPDATE", PrepareUpdateReceiver.ACTION_CANCEL);
    }
}
