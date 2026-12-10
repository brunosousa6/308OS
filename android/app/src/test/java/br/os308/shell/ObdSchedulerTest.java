package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.SignalBank;

/** Agendador por níveis (puro): cadência, ordem, "não suportado nesta sessão", reteste, replay. */
public class ObdSchedulerTest {
    private static List<Integer> run(ObdScheduler s, long now) {
        List<Integer> due = s.nextPass(now);
        for (int pid : due) s.attempted(pid);
        return due;
    }

    @Test public void primeiraPassadaTemTudoComRapidosPrimeiroDepoisMedioDepoisLento() {
        ObdScheduler s = new ObdScheduler();
        List<Integer> due = run(s, 0);
        assertEquals(Arrays.asList(0x0C, 0x0D, 0x0B), due.subList(0, 3));
        assertEquals(new HashSet<>(Arrays.asList(0x0F, 0x04, 0x11)), new HashSet<>(due.subList(3, 6)));
        for (int pid : ObdScheduler.SLOW) assertTrue(Integer.toHexString(pid), due.contains(pid));
        for (int pid : ObdScheduler.SLOW_DECLARED_ONLY) assertFalse("só se declarado: " + Integer.toHexString(pid), due.contains(pid));
    }

    @Test public void cadenciaRapidoTodaPassadaMedioACada3LentoACada10() {
        ObdScheduler s = new ObdScheduler();
        run(s, 0);
        int fast = 0, medium = 0, slow = 0;
        for (int i = 2; i <= 31; i++) {                     // passadas 2..31 (30 passadas)
            List<Integer> due = run(s, i);
            if (due.contains(0x0C)) fast++;
            if (due.contains(0x0F)) medium++;
            if (due.contains(0x05)) slow++;
        }
        assertEquals(30, fast);
        assertEquals(10, medium);
        assertEquals(3, slow);
    }

    @Test public void extrasDeclaradosEntramSoComSuporte() {
        ObdScheduler s = new ObdScheduler();
        s.setSupported(new HashSet<>(Arrays.asList(0x0C, 0x0D, 0x0B, 0x52, 0x05)));
        List<Integer> due = run(s, 0);
        assertTrue(due.contains(0x52));
        assertFalse("não declarado: fora", due.contains(0x0F));
        assertFalse(due.contains(0x04));
    }

    @Test public void dezNoDataComEcuVivaViraNaoSuportadoERetestaEm5min() {
        ObdScheduler s = new ObdScheduler();
        long t = 0;
        for (int i = 0; i < ObdScheduler.NEVER_MISSES - 1; i++) { run(s, t); s.onNoData(0x2F, t, true); t += 1000; }
        assertFalse(s.unsupported(t).contains(0x2F));
        s.onNoData(0x2F, t, true);
        assertTrue(s.unsupported(t).contains(0x2F));
        for (int i = 0; i < 40; i++) assertFalse("fora da consulta", run(s, t + i).contains(0x2F));
        long later = t + ObdScheduler.REPROBE_MS + 1;
        assertFalse(s.unsupported(later).contains(0x2F));
        List<Integer> due = null;
        for (int i = 0; i < 12 && (due == null || !due.contains(0x2F)); i++) due = run(s, later + i);
        assertTrue("retestado", due.contains(0x2F));
        s.onNoData(0x2F, later, true);                      // uma única falha no reteste silencia de novo
        assertTrue(s.unsupported(later + 1).contains(0x2F));
    }

    @Test public void ecuMudaNaoEnsinaNada() {
        ObdScheduler s = new ObdScheduler();
        for (int i = 0; i < 3 * ObdScheduler.NEVER_MISSES; i++) s.onNoData(0x2F, i, false);   // ECU dormindo/link caído
        assertTrue(s.unsupported(100).isEmpty());
    }

    @Test public void quemJaRespondeuOuEProtegidoNuncaVira() {
        ObdScheduler s = new ObdScheduler();
        s.onData(0x04, 0);
        for (int i = 0; i < 3 * ObdScheduler.NEVER_MISSES; i++) { s.onNoData(0x04, i, true); s.onNoData(0x05, i, true); s.onNoData(0x0C, i, true); }
        assertTrue(s.unsupported(1000).isEmpty());
    }

    @Test public void decoderErrorNaoViraNaoSuportadoNemMexeNaCadencia() {
        ObdScheduler s = new ObdScheduler();
        for (int i = 0; i < 3 * ObdScheduler.NEVER_MISSES; i++) { run(s, i); s.onDecoderError(0x2F); s.onDecoderError(0x04); }
        assertTrue("erro de parser não silencia PID", s.unsupported(1000).isEmpty());
        assertTrue("PID segue devido", run(s, 1000).contains(0x2F));
        // não consome a 'primeira falha seguida' do NO DATA nem zera misses acumulados
        ObdScheduler t = new ObdScheduler();
        for (int i = 0; i < ObdScheduler.NEVER_MISSES - 1; i++) { t.onNoData(0x2F, i, true); t.onDecoderError(0x2F); }
        assertTrue(t.unsupported(100).isEmpty());
        t.onNoData(0x2F, 100, true);
        assertTrue("misses de NO DATA preservados", t.unsupported(100).contains(0x2F));
        t.onDecoderError(0x99);                       // PID desconhecido: sem efeito/sem exceção
    }

    @Test public void timeoutNaoContaParaNaoSuportado() {
        ObdScheduler s = new ObdScheduler();
        for (int i = 0; i < 3 * ObdScheduler.NEVER_MISSES; i++) s.onTimeout(0x2F);
        assertTrue(s.unsupported(10).isEmpty());
    }

    @Test public void falhaDePidQueJaRespondeuTentaDeNovoNaProximaPassadaUmaVez() {
        ObdScheduler s = new ObdScheduler();
        run(s, 0);
        s.onData(0x05, 0);
        for (int i = 1; i < 4; i++) run(s, i);
        s.onNoData(0x05, 4, true);
        assertTrue("1a falha: devido já na próxima passada", run(s, 5).contains(0x05));
        s.onNoData(0x05, 6, true);
        assertFalse("2a falha seguida: volta à cadência", run(s, 7).contains(0x05));
    }

    @Test public void orcamentoOsAdiadosContinuamDevidosEOMaisAtrasadoVaiPrimeiro() {
        ObdScheduler s = new ObdScheduler();
        List<Integer> first = s.nextPass(0);                // varredura: o provedor só consulta alguns (orçamento)
        List<Integer> consulted = first.subList(0, 5);      // 3 rápidos + 2 médios
        for (int pid : consulted) s.attempted(pid);
        List<Integer> second = s.nextPass(1);
        assertEquals(Arrays.asList(0x0C, 0x0D, 0x0B), second.subList(0, 3));
        assertEquals("o adiado vai primeiro entre os não rápidos", first.get(5), second.get(3));
    }

    @Test public void replayConsultaTodoOConjuntoBasicoACadaPassada() {
        ObdScheduler s = new ObdScheduler(true);
        for (int i = 0; i < 3; i++) {
            List<Integer> due = run(s, i);
            assertEquals(ObdScheduler.REPLAY_CORE.length, due.size());
        }
        assertTrue(s.replayMode());
    }

    @Test public void todosOsPidsSaoDaListaFechadaDaGuarda() {
        Set<Integer> all = new HashSet<>();
        for (int p : ObdScheduler.FAST) all.add(p);
        for (int p : ObdScheduler.MEDIUM) all.add(p);
        for (int p : ObdScheduler.SLOW) all.add(p);
        for (int p : ObdScheduler.SLOW_DECLARED_ONLY) all.add(p);
        for (int p : all) assertTrue(Integer.toHexString(p), br.os308.shell.vehicle.ObdGuard.ALLOWED.contains(br.os308.shell.vehicle.ObdGuard.cmdFor(p)));
        List<Integer> l = new ArrayList<>(all);
        assertEquals(SignalBank.Level.FAST, new ObdScheduler().levelOf(0x0C));
        assertEquals(SignalBank.Level.MEDIUM, new ObdScheduler().levelOf(0x0F));
        assertEquals(SignalBank.Level.SLOW, new ObdScheduler().levelOf(0x05));
        assertTrue(l.size() >= 19);
    }

    @Test public void silencioFuncionaComRelogioMonotonicoNegativoEOrigemZero() {
        ObdScheduler s = new ObdScheduler();
        long t0 = -ObdScheduler.REPROBE_MS;                    // unsupportedUntil == 0: o sentinela antigo (!= 0) ignorava
        for (int i = 0; i < ObdScheduler.NEVER_MISSES; i++) s.onNoData(0x2F, t0, true);
        assertTrue(s.unsupported(t0 + 1).contains(0x2F));
        assertFalse(s.nextPass(t0 + 1).contains(0x2F));
        assertFalse(s.unsupported(0).contains(0x2F));          // reteste: no instante exato volta a ser devido
    }

    @Test public void timeoutNaoConsomeARetentativaImediataDaPrimeiraNoData() {
        ObdScheduler s = new ObdScheduler();
        run(s, 0);
        s.onData(0x05, 0);
        for (int i = 1; i < 4; i++) run(s, i);
        s.onTimeout(0x05);
        s.onTimeout(0x05);
        s.onNoData(0x05, 4, true);
        assertTrue("1a NO DATA depois de timeouts: devido ja na proxima passada", run(s, 5).contains(0x05));
    }

    @Test public void falhaNaoTrocaARotuloDeOrigemDoUltimoValorValido() {
        SignalBank b = new SignalBank();
        b.valid("rpm", 800f, SignalBank.Level.FAST, 100, SignalBank.Origin.CAN);
        b.miss("rpm", SignalBank.Level.FAST, 200, SignalBank.Q_NO_DATA, SignalBank.Origin.OBD);
        SignalBank.Sig g = b.get("rpm");
        assertEquals(SignalBank.Origin.CAN, g.origin);
        assertEquals(Float.valueOf(800f), g.value);
        assertEquals(100, g.lastValidAtElapsed);
        assertEquals(200, g.readAtElapsed);
        b.miss("temp", SignalBank.Level.SLOW, 300, SignalBank.Q_TIMEOUT, SignalBank.Origin.OBD);   // nunca houve valor
        assertEquals(SignalBank.Origin.OBD, b.get("temp").origin);
    }
}
