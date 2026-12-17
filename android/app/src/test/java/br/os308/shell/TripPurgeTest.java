package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.Test;

import br.os308.shell.vehicle.*;

/**
 * C29 (parte 1, camada de dados): purga do histórico de "Minha viagem" — seleção pura ({@link TripPurge}: fuso, virada de
 * ano, em andamento/simulada, MARKED/BEFORE), recusa do dono do OBD virando falha VISÍVEL, "tudo ou nada" da memória e
 * {@code version()} como sinal de recarga das telas. Nenhum dado pessoal (ids e números de laboratório).
 */
public class TripPurgeTest {
    private static final TimeZone SP = TimeZone.getTimeZone("America/Sao_Paulo");

    /** Relógio fixo (o mesmo truque do ObdOwnershipTest: o backend falso decide o estado, o relógio só pauta o retry). */
    static final class Clock implements MonoClock {
        long now = 1_000;
        @Override public long nowMs() { return now; }
    }

    // ---- helpers

    /** Instante local (ms) de ano/mês/dia hh:mm no fuso dado (mês 1..12, como na tela). */
    private static long localMs(int y, int m, int d, int hh, int mm, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.ROOT);
        c.set(Calendar.YEAR, y);
        c.set(Calendar.MONTH, m - 1);
        c.set(Calendar.DAY_OF_MONTH, d);
        c.set(Calendar.HOUR_OF_DAY, hh);
        c.set(Calendar.MINUTE, mm);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Viagem fechada/real curta: id, início, 10 km e 1 L OBD (fuelL() = 1 sem janela Raise). */
    private static MyTrip trip(String id, long startMs) {
        MyTrip t = new MyTrip();
        t.id = id;
        t.startMs = startMs;
        t.closed = true;
        t.endMs = startMs + 3_600_000L;
        t.distKm = 10.0;
        t.obdFuelL = 1.0;
        t.obdFuelKm = 10.0;
        return t;
    }

    private static TripPurge.Spec spec(int mode) {
        TripPurge.Spec s = new TripPurge.Spec();
        s.mode = mode;
        return s;
    }

    @Test public void mesComFusoEViradaDeAno() {
        long dez31 = localMs(2025, 12, 31, 23, 50, SP);
        long jan01 = localMs(2026, 1, 1, 0, 10, SP);
        long dez15 = localMs(2025, 12, 15, 8, 0, SP);
        long fev05 = localMs(2026, 2, 5, 10, 0, SP);
        List<MyTrip> l = Arrays.asList(trip("fev05", fev05), trip("jan01", jan01), trip("dez31", dez31), trip("dez15", dez15));

        TripPurge.Spec jan = spec(TripPurge.Spec.MONTH);
        jan.monthStartMs = TripPurge.monthStart(2026, 1, SP);
        assertEquals(Collections.singletonList("jan01"), TripPurge.select(l, jan, SP, null).ids);

        TripPurge.Spec dez = spec(TripPurge.Spec.MONTH);
        dez.monthStartMs = TripPurge.monthStart(2025, 12, SP);
        TripPurge.Plan pDez = TripPurge.select(l, dez, SP, null);
        assertEquals("dezembro são as duas, na ordem da entrada (mais recente primeiro)", Arrays.asList("dez31", "dez15"), pDez.ids);
        assertEquals(2, pDez.trips);
        assertEquals(20.0, pDez.km, 1e-9);      // Σ distKm
        assertEquals(2.0, pDez.liters, 1e-9);   // Σ fuelL()
        try {
            pDez.ids.add("x");
            fail("a lista do plano é imutável de fora");
        } catch (UnsupportedOperationException expected) { }

        // MESMOS ms lidos em UTC: 23:50 de 31/12 em SP é 02:50 de 01/01 UTC — o fuso muda o mês da viagem
        TimeZone utc = TimeZone.getTimeZone("UTC");
        TripPurge.Spec janUtc = spec(TripPurge.Spec.MONTH);
        janUtc.monthStartMs = TripPurge.monthStart(2026, 1, utc);
        assertEquals("em UTC a virada de ano acontece 3 h antes: dez31 cai em janeiro", Arrays.asList("jan01", "dez31"),
                TripPurge.select(l, janUtc, utc, null).ids);
        TripPurge.Spec dezUtc = spec(TripPurge.Spec.MONTH);
        dezUtc.monthStartMs = TripPurge.monthStart(2025, 12, utc);
        assertEquals(Collections.singletonList("dez15"), TripPurge.select(l, dezUtc, utc, null).ids);

        // consistência com o resumo mensal/diário: apagar "01/2026" remove exatamente o que aquele resumo agrupa
        assertEquals(TripPurge.monthStart(2026, 1, SP), TripSummaries.periodStart(jan01, TripSummaries.Period.MONTH, SP));
        assertEquals(TripPurge.dateStart(2025, 12, 31, SP), TripSummaries.periodStart(dez31, TripSummaries.Period.DAY, SP));
    }

    @Test public void recusaDoDonoApareceComoFalha() {
        MemoryTripRepository mem = new MemoryTripRepository();
        assertTrue(mem.commit(trip("t1", 1000), null));
        assertTrue(mem.commit(trip("t2", 2000), null));
        // backend que devolve null = "outro processo é o dono": mayRun() false e reason() estável
        ObdOwnership outroDono = new ObdOwnership(() -> null, new Clock(), ObdOwnership.RETRY_MS);
        assertFalse(outroDono.mayRun());
        assertEquals("OBD em uso por outra instância", outroDono.reason());
        OwnerGuardedTripRepository g = new OwnerGuardedTripRepository(mem, outroDono);

        TripPurge.Result r = g.deleteClosed(Arrays.asList("t1", "t2"));
        assertFalse("a recusa do dono VIRA falha visível", r.ok());
        assertEquals(2, r.requested);
        assertEquals(0, r.removed);
        assertTrue(r.error.contains("outra instância"));
        assertTrue("nada saiu", mem.exists("t1") && mem.exists("t2"));
        assertEquals(2, mem.listClosed().size());
        assertEquals(1, g.refusedCount());

        TripPurge.Result vazia = g.deleteClosed(Collections.<String>emptyList());
        assertTrue("lista vazia nem consulta a trava", vazia.ok());
        assertEquals(0, vazia.requested);
        assertEquals("vazia não é recusa", 1, g.refusedCount());
        assertTrue(g.deleteClosed(null).ok());
        assertEquals(1, g.refusedCount());
    }

    @Test public void falhaNoMeioNaoApagaPelaMetade() {
        MemoryTripRepository mem = new MemoryTripRepository();
        assertTrue(mem.commit(trip("t1", 1000), Arrays.asList(new TripSegment(0, 1000, 1.0, 0.1, 1.0))));
        assertTrue(mem.commit(trip("t2", 2000), null));
        assertTrue(mem.commit(trip("t3", 3000), null));

        mem.failWrites = true;
        TripPurge.Result falha = mem.deleteClosed(Arrays.asList("t1", "t2", "t3", "t2"));
        assertFalse(falha.ok());
        assertEquals("requested conta os distintos pedidos", 3, falha.requested);
        assertEquals(0, falha.removed);
        assertEquals("nada saiu pela metade", 3, mem.listClosed().size());
        assertFalse(mem.segments("t1").isEmpty());

        mem.failWrites = false;
        TripPurge.Result r = mem.deleteClosed(Arrays.asList("t1", "fantasma", "t3"));
        assertTrue(r.ok());
        assertEquals(3, r.requested);
        assertEquals("removed conta só as existentes", 2, r.removed);
        assertFalse(mem.exists("t1"));
        assertTrue("t2 continua", mem.exists("t2"));
        assertFalse(mem.exists("t3"));
        assertTrue("trechos junto com a viagem", mem.segments("t1").isEmpty());
        assertEquals(1, mem.listClosed().size());
    }

    @Test public void emAndamentoESimuladaNuncaSaoApagadas() {
        // (a) plano: a em andamento (ongoingId) e a simulada ficam FORA mesmo que estejam na lista de entrada
        MyTrip simulada = trip("sim", 4000);
        simulada.simulated = true;
        List<MyTrip> l = Arrays.asList(trip("fechada", 3000), simulada, trip("agora", 5000));
        assertEquals(Collections.singletonList("fechada"), TripPurge.select(l, spec(TripPurge.Spec.ALL), SP, "agora").ids);

        // (b) repositório: viagem ABERTA passada no deleteClosed NÃO sai (filtro closed=1)
        MemoryTripRepository mem = new MemoryTripRepository();
        MyTrip aberta = new MyTrip();
        aberta.id = "aberta";
        aberta.startMs = 1000;
        assertTrue(mem.commit(aberta, null));
        assertTrue(mem.commit(trip("fechada2", 2000), null));
        TripPurge.Result r = mem.deleteClosed(Arrays.asList("aberta", "fechada2"));
        assertTrue(r.ok());
        assertEquals(1, r.removed);
        assertEquals("a aberta continua (é o checkpoint vivo)", 1, mem.listOpen().size());
        assertEquals("a fechada saiu", 0, mem.listClosed().size());
    }

    @Test public void marcadasEAntesDeUmaData() {
        List<MyTrip> l = Arrays.asList(trip("a", 1000), trip("b", 2000), trip("c", 3000));

        TripPurge.Spec marcadas = spec(TripPurge.Spec.MARKED);
        marcadas.marked = new LinkedHashSet<>(Arrays.asList("a", "nao-existe", "c"));
        assertEquals("ids desconhecidos são ignorados", Arrays.asList("a", "c"), TripPurge.select(l, marcadas, SP, null).ids);

        TripPurge.Spec exato = spec(TripPurge.Spec.BEFORE);
        exato.beforeMs = 2000;
        assertEquals("exatamente em beforeMs fica FORA (estritamente menor)", Collections.singletonList("a"),
                TripPurge.select(l, exato, SP, null).ids);

        TripPurge.Spec umMsAntes = spec(TripPurge.Spec.BEFORE);
        umMsAntes.beforeMs = 2001;
        assertEquals(Arrays.asList("a", "b"), TripPurge.select(l, umMsAntes, SP, null).ids);
    }

    @Test public void versaoMudaAoApagar() {
        MemoryTripRepository mem = new MemoryTripRepository();
        assertTrue(mem.commit(trip("t1", 1000), null));
        long v0 = mem.version();
        assertTrue(mem.deleteClosed(Collections.<String>emptyList()).ok());
        assertEquals("vazia não sobe version", v0, mem.version());
        TripPurge.Result r = mem.deleteClosed(Collections.singletonList("t1"));
        assertTrue(r.ok());
        assertEquals(1, r.removed);
        assertTrue("as telas recarregam comparando version()", mem.version() > v0);
    }
}
