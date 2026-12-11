package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import br.os308.shell.vehicle.SpeedArbiter.Mode;
import br.os308.shell.vehicle.SpeedArbiter.Result;
import br.os308.shell.vehicle.SpeedArbiter.Src;

public class SpeedArbiterTest {
    private static final long T = 10_000;

    @Test public void semFonteNenhuma() {
        Result r = new SpeedArbiter().decide(Mode.ON, T, null, 0, null, 0);
        assertEquals(Src.NONE, r.src);
        assertNull(r.selected);
        assertEquals("sem", r.canGate);
    }

    @Test public void canConfiavelEmOnGanhaDoObd() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(50f, T - 100);
        Result r = a.decide(Mode.ON, T, 49f, T - 200, 60f, T - 200);
        assertEquals(Src.CAN, r.src);
        assertEquals(50f, r.selected, 0f);
        assertEquals("ok", r.canGate);
    }

    @Test public void canSemObdEmOnPassaPelosGatesDeFaixaESalto() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(50f, T - 100);
        assertEquals(Src.CAN, a.decide(Mode.ON, T, null, 0, null, 0).src);
    }

    @Test public void shadowCalculaMasNaoSelecionaCan() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(50f, T - 100);
        Result r = a.decide(Mode.SHADOW, T, 49f, T - 300, null, 0);
        assertEquals(Src.OBD, r.src);
        assertEquals(49f, r.selected, 0f);
        assertEquals(50f, r.can, 0f);
        assertEquals("shadow", r.canGate);
        assertEquals("SHADOW sem OBD nem GPS: indisponivel", Src.NONE, a.decide(Mode.SHADOW, T, null, 0, null, 0).src);
        assertEquals(Src.NONE, a.decide(Mode.OFF, T, null, 0, null, 0).src);
    }

    @Test public void obdSemCanEGpsSemObd() {
        SpeedArbiter a = new SpeedArbiter();
        assertEquals(Src.OBD, a.decide(Mode.ON, T, 30f, T - 500, 31f, T - 500).src);
        Result g = a.decide(Mode.ON, T, null, 0, 31f, T - 500);
        assertEquals(Src.GPS, g.src);
        assertEquals(31f, g.selected, 0f);
    }

    @Test public void obdVencidoCaiParaGps() {
        SpeedArbiter a = new SpeedArbiter();
        assertEquals(Src.GPS, a.decide(Mode.ON, T, 30f, T - SpeedArbiter.STALE_MS - 1, 31f, T - 100).src);
        assertEquals(Src.NONE, a.decide(Mode.ON, T, 30f, T - SpeedArbiter.STALE_MS - 1, 31f, T - SpeedArbiter.STALE_MS - 1).src);
    }

    @Test public void gateFaixa() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(251f, T - 100);
        Result r = a.decide(Mode.ON, T, 40f, T - 100, null, 0);
        assertEquals("faixa", r.canGate);
        assertEquals(Src.OBD, r.src);
        SpeedArbiter n = new SpeedArbiter();
        n.offerCan(-1f, T - 100);
        assertEquals("faixa", n.decide(Mode.ON, T, null, 0, null, 0).canGate);
        SpeedArbiter ok = new SpeedArbiter();
        ok.offerCan(250f, T - 100);
        assertEquals("ok", ok.decide(Mode.ON, T, null, 0, null, 0).canGate);
    }

    @Test public void gateSalto() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(40f, T - 600);
        a.offerCan(120f, T - 100);   // +80 km/h em 0,5 s
        Result r = a.decide(Mode.ON, T, 41f, T - 100, null, 0);
        assertEquals("salto", r.canGate);
        assertEquals(Src.OBD, r.src);
        a.offerCan(121f, T);           // amostra seguinte consistente volta a valer
        assertEquals("ok", a.decide(Mode.ON, T + 10, null, 0, null, 0).canGate);
        SpeedArbiter b = new SpeedArbiter();
        b.offerCan(40f, T - 600);
        b.offerCan(55f, T - 100);      // +15 em 0,5 s = 30 km/h/s: plausivel (frenagem/arrancada)
        assertEquals("ok", b.decide(Mode.ON, T, null, 0, null, 0).canGate);
    }

    @Test public void gateDiscordanciaComObd() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(60f, T - 100);
        Result r = a.decide(Mode.ON, T, 50f, T - 100, null, 0);
        assertEquals("discorda", r.canGate);
        assertEquals(Src.OBD, r.src);
        assertEquals("OBD vencido nao veta o CAN", Src.CAN, a.decide(Mode.ON, T, 50f, T - 4000, null, 0).src);
        SpeedArbiter b = new SpeedArbiter();
        b.offerCan(25f, T - 100);
        assertEquals("ok", b.decide(Mode.ON, T, 20f, T - 100, null, 0).canGate);
        SpeedArbiter c = new SpeedArbiter();
        c.offerCan(110f, T - 100);
        assertEquals("ok", c.decide(Mode.ON, T, 100f, T - 100, null, 0).canGate);
        SpeedArbiter d = new SpeedArbiter();
        d.offerCan(112f, T - 100);
        assertEquals("discorda", d.decide(Mode.ON, T, 100f, T - 100, null, 0).canGate);
    }

    @Test public void canVencidoAposTresSegundos() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(50f, T - SpeedArbiter.STALE_MS);
        assertEquals(Src.CAN, a.decide(Mode.ON, T, null, 0, null, 0).src);
        Result r = a.decide(Mode.ON, T + 1, 49f, T, null, 0);
        assertEquals("vencido", r.canGate);
        assertNull(r.can);
        assertEquals(Src.OBD, r.src);
    }

    @Test public void linhaDeLogEModoPadrao() {
        SpeedArbiter a = new SpeedArbiter();
        a.offerCan(49f, T - 100);
        Result r = a.decide(Mode.SHADOW, T, 48f, T - 100, null, 0);
        assertEquals("can=49.0 obd=48.0 gps=- selected=48.0 src=OBD mode=SHADOW gate=shadow", r.line(48f, null, Mode.SHADOW));
        assertEquals(Mode.SHADOW, Mode.parse(null));
        assertEquals(Mode.SHADOW, Mode.parse("lixo"));
        assertEquals(Mode.ON, Mode.parse("on"));
        assertEquals(Mode.OFF, Mode.parse("OFF"));
    }

    @Test public void rotuloNuncaConfirmado() {
        assertEquals(false, RaiseSpeedHub.ORIGIN.toLowerCase().contains("confirmado"));
        assertEquals(true, RaiseSpeedHub.ORIGIN.contains("prov"));
    }
}
