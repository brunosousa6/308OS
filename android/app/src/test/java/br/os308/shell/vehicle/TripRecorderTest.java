package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Gravador de viagens: início, fim por inatividade/ignição/zerar, simulado descartado, persistência da viagem aberta. */
public class TripRecorderTest {
    private static final long T0 = 1_700_000_000_000L;

    private static TripRecorder rec(List<TripHistory.Entry> out) {
        TripRecorder r = new TripRecorder();
        r.setSink(out::add);
        return r;
    }

    private static long drive(TripRecorder r, long t, int seconds, double kmh, boolean sim) {
        for (int i = 0; i < seconds; i++) {
            r.feed(t, kmh, 8.0, 30.0, sim, false, TripHistory.SRC_CAN, null);
            t += 1000;
        }
        return t;
    }

    @Test public void naoComecaParado() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        drive(r, T0, 120, 3.0, false);
        assertFalse(r.active());
        assertEquals(-1, r.startMs());
        r.feed(T0 + 200_000, null, null, null, false, false, null, null);   // sem dado de velocidade
        assertFalse(r.active());
        assertTrue(out.isEmpty());
    }

    @Test public void viagemComecaEFechaPorInatividade() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 300, 60.0, false);
        assertTrue(r.active());
        assertEquals(T0, r.startMs());
        assertTrue(r.openKm() > 4.0);
        long idleStart = t;
        t = drive(r, t, 700, 0.0, false);   // > 10 min parado
        assertFalse(r.active());
        assertEquals(1, out.size());
        TripHistory.Entry e = out.get(0);
        assertEquals(T0, e.startMs);
        assertTrue("fim = último instante em movimento, a espera não infla a viagem", e.endMs <= idleStart);
        assertTrue(e.km > 4.0 && e.km < 5.5);
        assertEquals(TripHistory.SRC_CAN, e.distSrc);
        assertNull("sem preço aqui; quem põe é o BoardFeed", e.pricePerL);
    }

    @Test public void semDadoDeVelocidadeFechaPorInatividade() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 120, 50.0, false);
        r.feed(t + TripRecorder.END_IDLE_MS + 1000, null, null, null, false, false, null, null);
        assertFalse(r.active());
        assertEquals(1, out.size());
    }

    @Test public void ignicaoDesligadaComCarroParadoFecha() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = T0;
        for (int i = 0; i < 120; i++, t += 1000) r.feed(t, 50.0, 8.0, 30.0, false, false, TripHistory.SRC_OBD, Boolean.TRUE);
        assertTrue(r.active());
        r.feed(t, 0.0, 8.0, 30.0, false, false, TripHistory.SRC_OBD, Boolean.FALSE);
        assertFalse(r.active());
        assertEquals(1, out.size());
        assertEquals(TripHistory.SRC_OBD, out.get(0).distSrc);
    }

    @Test public void ignicaoDesconhecidaNaoFecha() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 120, 50.0, false);
        r.feed(t, 0.0, null, null, false, false, TripHistory.SRC_CAN, null);   // acc null = desconhecida
        assertTrue(r.active());
        assertTrue(out.isEmpty());
    }

    @Test public void simuladoDescartaAViagemEImpedeOutra() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 120, 50.0, false);
        assertTrue(r.active());
        t = drive(r, t, 5, 50.0, true);
        assertFalse(r.active());
        drive(r, t, 120, 50.0, true);
        assertFalse(r.active());
        assertTrue("nada simulado chega ao histórico", out.isEmpty());
    }

    @Test public void zerarFechaEEntregaSemSinkNaoQuebra() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 120, 50.0, false);
        r.finish(t);
        assertFalse(r.active());
        assertEquals(1, out.size());
        r.finish(t + 1000);   // sem viagem aberta: nada
        assertEquals(1, out.size());
        TripRecorder semSink = new TripRecorder();
        drive(semSink, T0, 120, 50.0, false);
        semSink.finish(T0 + 200_000);   // sem destino: ignora
        assertFalse(semSink.active());
    }

    @Test public void semVazaoDeArCombustivelFicaNull() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = T0;
        for (int i = 0; i < 120; i++, t += 1000) r.feed(t, 50.0, null, null, false, false, TripHistory.SRC_CAN, null);
        r.finish(t);
        assertEquals(1, out.size());
        assertNull(out.get(0).fuelL);
        assertNull(out.get(0).fuelKm);
    }

    @Test public void origemMistaQuandoAFonteMuda() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = T0;
        for (int i = 0; i < 60; i++, t += 1000) r.feed(t, 50.0, null, null, false, false, TripHistory.SRC_CAN, null);
        for (int i = 0; i < 60; i++, t += 1000) r.feed(t, 50.0, null, null, false, false, TripHistory.SRC_OBD, null);
        r.finish(t);
        assertEquals(TripHistory.SRC_MIXED, out.get(0).distSrc);
    }

    @Test public void salvarERestaurarViagemAberta() {
        TripRecorder a = rec(new ArrayList<>());
        assertNull(a.save());
        long t = drive(a, T0, 120, 50.0, false);
        String s = a.save();
        assertNotNull(s);
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder b = rec(out);
        assertTrue(b.restore(s));
        assertTrue(b.active());
        assertEquals(T0, b.startMs());
        assertFalse("não sobrescreve viagem em curso", b.restore(s));
        // a central desligou: no próximo início o tempo parado fecha a viagem restaurada
        b.feed(t + TripRecorder.END_IDLE_MS + 5000, 0.0, null, null, false, false, TripHistory.SRC_CAN, null);
        assertFalse(b.active());
        assertEquals(1, out.size());
        assertTrue(out.get(0).km > 1.0);
    }

    @Test public void textoRestauradoInvalidoEhRecusado() {
        for (String s : new String[] {null, "", "x", "R1;1;2", "R2;" + T0 + ";" + T0 + ";can;0;0;0;0;a;b;c;d;e",
                "R1;0;0;can;0;0;0;0;1;1;1;1;1", "R1;100;50;can;0;0;0;0;1;1;1;1;1", "R1;a;b;can;0;0;0;0;1;1;1;1;1",
                "R1;100;200;;0;0;0;0;1;1;1;1;1", "R1;100;200;can;-1;0;0;0;1;1;1;1;1"}) {
            TripRecorder r = rec(new ArrayList<>());
            assertFalse(String.valueOf(s), r.restore(s));
            assertFalse(r.active());
        }
    }

    @Test public void viagemRestauradaSobreviveAoPrimeiroFeedSimulado() {
        TripRecorder a = rec(new ArrayList<>());
        long t = drive(a, T0, 60, 50.0, false);
        String saved = a.save();
        assertNotNull(saved);
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        assertTrue(r.restore(saved));
        r.feed(t + 1000, 40.0, 8.0, 30.0, true, false, TripHistory.SRC_CAN, null);   // flavor eval: feed simulado primeiro
        assertTrue(r.active());                                                    // não descartada
        assertEquals(saved, r.save());                                             // e intacta (simulado não a toca)
        r.feed(t + 2000, 50.0, 8.0, 30.0, false, false, TripHistory.SRC_CAN, null);   // dado real: segue
        assertTrue(r.active());
        // viagem NÃO restaurada continua sendo descartada por dado simulado
        TripRecorder n = rec(new ArrayList<>());
        drive(n, T0, 30, 50.0, false);
        n.feed(T0 + 40_000, 40.0, 8.0, 30.0, true, false, null, null);
        assertFalse(n.active());
        // e depois de receber dado real, uma restaurada passa a ser descartada como qualquer outra
        r.feed(t + 3000, 40.0, 8.0, 30.0, true, false, null, null);
        assertFalse(r.active());
        assertTrue(out.isEmpty());
    }

    @Test public void relogioParaTrasFechaAViagemSemTravar() {
        List<TripHistory.Entry> out = new ArrayList<>();
        TripRecorder r = rec(out);
        long t = drive(r, T0, 60, 50.0, false);
        assertTrue(r.active());
        r.feed(T0 - 3_600_000L, 0.0, 8.0, 30.0, false, false, TripHistory.SRC_CAN, null);   // RTC zerou: relógio uma hora atrás
        assertFalse(r.active());
        assertEquals(1, out.size());
        assertTrue(out.get(0).endMs >= out.get(0).startMs);
        // e uma viagem nova no relógio novo funciona normalmente
        drive(r, T0 - 3_000_000L, 30, 50.0, false);
        assertTrue(r.active());
    }
}
