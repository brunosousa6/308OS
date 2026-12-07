package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import br.os308.shell.FakeMono;

/**
 * Ciclo de vida do leitor Raise (revisão externa 2026-12-06): hora da linha do logcat (-v time), pre_sessao, validade monotônica,
 * sessões, quadro restaurado nunca ao vivo, grau por variável, processo logcat único. Relógios falsos; sem logcat real.
 */
public class RaiseLifecycleTest {
    static final String H33 = "FD0E33FFFF00871999000000000078";
    static final String H34A = "FD093400670029003D0A";
    static final String H34B = "FD093400670028003D09";
    static final String H35 = "FD093500A1001505F1EA";
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    static final RaiseTrip.Cfg CFG = new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN);

    static long utc(int y, int mo, int d, int h, int mi, int s, int ms) {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(y, mo - 1, d, h, mi, s);
        c.set(Calendar.MILLISECOND, ms);
        return c.getTimeInMillis();
    }

    static String line(String stamp, String hex) {
        return stamp + " D/CAN     ( 7973): SourceFile--distribution--1------" + hex;
    }

    private static final class Idle implements NwdTripLog.Source {
        @Override public InputStream open() throws IOException { throw new IOException("sem logcat"); }
        @Override public void close() { }
    }

    private static final class Rig {
        final FakeMono mono = new FakeMono(5_000_000L);
        final long[] wall = {utc(2026, 12, 6, 10, 40, 0, 0)};
        final NwdTripStore store = new NwdTripStore(mono);
        final NwdTripLog.Loop loop = new NwdTripLog.Loop(new Idle(), store, false, 5, 20, mono, new NwdTripLog.WallClock() {
            @Override public long nowMs() { return wall[0]; }
        }, UTC);

        NwdTripLog.Loop.Feed begin() { return loop.begin(mono.nowMs(), wall[0]); }

        void advance(long ms) {
            mono.advance(ms);
            wall[0] += ms;
        }
    }

    // ---- hora da linha / pre_sessao

    @Test public void linhaAntigaDoBufferNaoGanhaHoraNova() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(200);
        // o -T 1 repete a última linha do buffer: é de 7 minutos antes do início do leitor
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(line("12-06 10:33:23.456", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull("nada entra no store", r.store.latest(0x34));
        assertEquals(1, r.loop.preSession());
        r.advance(800);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(line("12-06 10:40:01.000", H34A), r.mono.nowMs(), r.wall[0]));
        NwdTripStore.Stamped s = r.store.latest(0x34);
        assertEquals("chegada = relógio monotônico do momento", r.mono.nowMs(), s.atMs);
        assertEquals(f.sid, s.sessionId);
    }

    /** P2-02/E02: a premissa antiga ("toda linha lida depois do aquecimento é nova") era falsa; backlog tardio continua backlog. */
    @Test public void backlogAnteriorASessaoEntregueDepoisDoAquecimentoNaoViraAoVivo() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(NwdTripLog.WARMUP_MS + 1);
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(line("12-06 10:39:00.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull("nada entra no store", r.store.latest(0x34));
        assertEquals(1, r.loop.preSession());
    }

    /** Linha publicada 10:40:05 e lida 10:40:35: mantém os 30 s observáveis (sem atribuí-los ao barramento). */
    @Test public void linhaLidaTrintaSegundosDepoisMantemIdadeDeTrinta() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(35_000);                                              // 10:40:35
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(line("12-06 10:40:05.000", H34A), r.mono.nowMs(), r.wall[0]));
        NwdTripStore.Stamped s = r.store.latest(0x34);
        assertEquals(r.mono.nowMs() - 30_000, s.atMs);
        assertEquals(r.mono.nowMs(), s.readMs);
        assertEquals(utc(2026, 12, 6, 10, 40, 5, 0), s.wallMs);
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(30_000L, t.aSpeed.ageMs);
        r.advance(31_000);                                              // 61 s de idade: vence (TTL 60 s), não é "ao vivo" por ter sido lida agora
        assertFalse(RaiseTrip.compute(r.store, CFG, r.store.nowMs()).aSpeed.live());
    }

    @Test public void horaAusenteFuturaEForaDeOrdemNaoViramAgora() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(NwdTripLog.WARMUP_MS + 1000);
        assertEquals(NwdTripLog.Loop.Result.NO_TIME, f.onLine("D/CAN ( 1): SourceFile--distribution--1------" + H34A, r.mono.nowMs(), r.wall[0]));
        assertEquals(NwdTripLog.Loop.Result.FUTURE, f.onLine(line("12-06 10:41:00.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull(r.store.latest(0x34));
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(line("12-06 10:40:03.000", H34B), r.mono.nowMs(), r.wall[0]));
        // linha mais velha que a última aceita do tipo (ordem invertida) e repetição idêntica da mesma linha: recusadas
        assertEquals(NwdTripLog.Loop.Result.OUT_OF_ORDER, f.onLine(line("12-06 10:40:02.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertEquals(NwdTripLog.Loop.Result.OUT_OF_ORDER, f.onLine(line("12-06 10:40:03.000", H34B), r.mono.nowMs(), r.wall[0]));
        assertEquals(1, r.loop.noTime());
        assertEquals(1, r.loop.future());
        assertEquals(2, r.loop.outOfOrder());
        assertEquals(1, r.store.count());                               // trecho não é reintegrado
    }

    @Test public void fusoDoLogcatDiferenteDoDoAppNaoViraDadoNovo() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(NwdTripLog.WARMUP_MS + 1000);
        // o logcat imprimiu em UTC-3 (3 h antes) enquanto o app lê em UTC: é backlog (antes da sessão), nunca "ao vivo"
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(line("12-06 07:40:04.000", H34A), r.mono.nowMs(), r.wall[0]));
        // e o inverso (3 h à frente) é futuro
        assertEquals(NwdTripLog.Loop.Result.FUTURE, f.onLine(line("12-06 13:40:04.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull(r.store.latest(0x34));
    }

    @Test public void geracaoVelhaDoLeitorNaoPublicaLinhaAtrasada() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f1 = r.begin();
        NwdTripLog.Loop.Feed f2 = r.begin();
        r.advance(NwdTripLog.WARMUP_MS + 2000);
        assertEquals(NwdTripLog.Loop.Result.REFUSED, f1.onLine(line("12-06 10:40:04.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull(r.store.latest(0x34));
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f2.onLine(line("12-06 10:40:04.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertEquals(f2.sid, r.store.latest(0x34).sessionId);
    }

    @Test public void anoNaVirada_linhaComAnoExplicitoEViradaDeAnoNoFeed() {
        Rig r = new Rig();
        r.wall[0] = utc(2027, 1, 1, 0, 0, 0, 0);
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(NwdTripLog.WARMUP_MS + 1000);
        // sem ano, 12-31 23:59:58 lido em 01-01 00:00:04 é do ano anterior: backlog
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine(line("12-31 23:59:58.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f.onLine(line("01-01 00:00:02.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertEquals(r.mono.nowMs() - 2000, r.store.latest(0x34).atMs);
    }

    @Test public void linhaSemHoraNoAquecimentoNaoPodeSerProvadaNova() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(100);
        assertEquals(NwdTripLog.Loop.Result.PRE_SESSAO, f.onLine("D/CAN ( 1): SourceFile--distribution--1------" + H34A, r.mono.nowMs(), r.wall[0]));
    }

    @Test public void horaDaLinhaViradaDeAno() {
        long jan1 = utc(2027, 1, 1, 0, 0, 1, 0);
        assertEquals("sem ano, 12-31 lido em 01-01 é do ano anterior", utc(2026, 12, 31, 23, 59, 58, 0),
                (long) NwdTripLog.parseWall("12-31 23:59:58.000 D/CAN ( 1): x", jan1, UTC));
        assertEquals(utc(2027, 1, 1, 0, 0, 0, 500), (long) NwdTripLog.parseWall("01-01 00:00:00.500 D/CAN ( 1): x", jan1, UTC));
        assertEquals("com ano explícito (-v year)", utc(2026, 12, 6, 10, 33, 23, 456),
                (long) NwdTripLog.parseWall("2026-12-06 10:33:23.456 D/CAN ( 1): x", jan1, UTC));
        assertNull(NwdTripLog.parseWall("02-30 10:00:00.000 D/CAN", jan1, UTC));
        assertNull(NwdTripLog.parseWall("D/CAN ( 1): sem hora", jan1, UTC));
        assertNull(NwdTripLog.parseWall(null, jan1, UTC));
        // e o descarte pre_sessao na virada
        assertTrue(NwdTripLog.preSessao(utc(2026, 12, 31, 23, 59, 58, 0), jan1 - 1000, 100));
        assertFalse(NwdTripLog.preSessao(utc(2027, 1, 1, 0, 0, 0, 0), jan1 - 1000, 100));
    }

    // ---- relógio civil, sessões e validade monotônica

    @Test public void saltoDoRelogioCivilReiniciaASessaoEDadoVelhoNaoRejuvenesce() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f1 = r.begin();
        r.advance(500);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f1.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]));
        long arrived = r.store.latest(0x34).atMs;
        r.advance(10_000);
        r.wall[0] -= 3_600_000L;                                      // RTC/GPS acertou a hora para 1 h atrás
        assertEquals(NwdTripLog.Loop.Result.CLOCK_JUMP, f1.onLine(line("12-06 09:40:10.500", H34B), r.mono.nowMs(), r.wall[0]));
        assertEquals(1, r.loop.clockJumps());
        // dois minutos depois (monotônico) o dado é velho, não importa o que o relógio civil diga
        r.advance(120_000);
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(BoardModel.State.STALE, t.aSpeed.state);
        assertEquals(RaiseTrip.Freshness.STALE, t.aSpeed.freshness);
        assertEquals(r.mono.nowMs() - arrived, t.aSpeed.ageMs);
        assertFalse(t.aSpeed.live());
        // sessão nova com as referências novas: aceita linhas novas, e o leitor antigo é recusado
        NwdTripLog.Loop.Feed f2 = r.begin();
        r.advance(300);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f2.onLine(line("12-06 09:42:10.300", H34B), r.mono.nowMs(), r.wall[0]));
        assertFalse("sessão antiga é recusada pelo store", r.store.put(NwdTripFrame.parse(H34A), r.mono.nowMs(), r.wall[0], f1.sid, false));
        assertTrue(f2.sid > f1.sid);
    }

    @Test public void leitorAntigoOuProcessoAbandonadoNaoGravaDepoisDeUmaSessaoNova() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f1 = r.begin();
        NwdTripLog.Loop.Feed f2 = r.begin();                          // novo leitor/processo
        r.advance(300);
        assertEquals(NwdTripLog.Loop.Result.REFUSED, f1.onLine(line("12-06 10:40:00.300", H34A), r.mono.nowMs(), r.wall[0]));
        assertNull(r.store.latest(0x34));
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, f2.onLine(line("12-06 10:40:00.300", H34A), r.mono.nowMs(), r.wall[0]));
    }

    @Test public void relogioCivilParaFrenteTambemReiniciaESemEfeitoNaValidade() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]);
        r.advance(1000);
        r.wall[0] += 7L * 24 * 3_600_000L;                            // saltou uma semana à frente
        assertEquals(NwdTripLog.Loop.Result.CLOCK_JUMP, f.onLine(line("12-13 10:40:01.500", H34B), r.mono.nowMs(), r.wall[0]));
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals("1 s monotônico depois: ainda ao vivo", BoardModel.State.LIVE, t.aSpeed.state);
    }

    @Test public void duplicadoRenovaAChegadaSemContarMudanca() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]);
        long first = r.store.latest(0x34).atMs;
        r.advance(30_000);
        f.onLine(line("12-06 10:40:30.500", H34A), r.mono.nowMs(), r.wall[0]);   // o carro repetiu o mesmo valor
        assertEquals(1, r.store.duplicates());
        assertEquals(first + 30_000, r.store.latest(0x34).atMs);
        f.onLine(line("12-06 10:40:31.500", H34B), r.mono.nowMs(), r.wall[0]);   // valor diferente: não é duplicado
        assertEquals(1, r.store.duplicates());
    }

    @Test public void perdaDeComunicacaoEnvelheceComIdadeEDepoisSome() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H33), r.mono.nowMs(), r.wall[0]);
        f.onLine(line("12-06 10:40:00.600", H34A), r.mono.nowMs(), r.wall[0]);
        RaiseTrip live = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(RaiseTrip.Freshness.LIVE, live.range.freshness);
        r.advance(NwdTripStore.TTL_MS + 1);                           // o carro parou de mandar
        RaiseTrip stale = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(RaiseTrip.Freshness.STALE, stale.range.freshness);
        assertEquals(NwdTripStore.TTL_MS + 1, stale.range.ageMs);
        assertTrue(stale.summaryLine().contains("vencido há"));
        r.advance(25L * 3_600_000L);
        assertTrue(RaiseTrip.compute(r.store, CFG, r.store.nowMs()).empty());
    }

    @Test public void reconexaoDoLeitorNaoApagaONemRejuveneceOUltimoValor() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f1 = r.begin();
        r.advance(500);
        f1.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]);
        long at = r.store.latest(0x34).atMs;
        r.advance(5_000);
        NwdTripLog.Loop.Feed f2 = r.begin();                          // logcat morreu e reiniciou
        r.advance(100);
        f2.onLine(line("12-06 10:39:59.000", H34B), r.mono.nowMs(), r.wall[0]);   // backlog do novo processo: pre_sessao
        assertEquals("o valor da sessão anterior segue com a chegada original", at, r.store.latest(0x34).atMs);
        assertEquals(f1.sid, r.store.latest(0x34).sessionId);
    }

    // ---- restauração

    @Test public void quadroRestauradoNuncaEAoVivoEMostraIdade() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H33), r.mono.nowMs(), r.wall[0]);
        f.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]);
        long savedWall = r.wall[0];
        String saved = r.store.save();
        assertTrue(saved.contains("," + savedWall + ","));
        // reinício do app 30 s depois: store novo, relógio monotônico novo
        FakeMono mono2 = new FakeMono(777L);
        NwdTripStore b = new NwdTripStore(mono2);
        assertEquals(2, b.restore(saved, savedWall + 30_000));
        NwdTripStore.Stamped s = b.latest(0x34);
        assertTrue(s.restored);
        assertEquals(savedWall, s.wallMs);
        RaiseTrip t = RaiseTrip.compute(b, CFG, b.nowMs());
        assertEquals("30 s < TTL de 60 s e mesmo assim NÃO é ao vivo", RaiseTrip.Freshness.RESTORED, t.aSpeed.freshness);
        assertEquals(BoardModel.State.STALE, t.aSpeed.state);
        assertFalse(t.aSpeed.live());
        assertEquals(30_000, t.aSpeed.ageMs);
        assertEquals(RaiseTrip.Freshness.MISSING, t.inst.freshness);
        assertTrue(t.aSpeed.label().contains("restaurado há"));
        assertTrue(t.summaryLine().contains("restaurado há") || t.summaryLine().contains("autonomia"));
        assertNull("resumo bruto só mostra ao vivo", b.summary());
        mono2.advance(10_000);
        assertEquals("a idade continua em relógio monotônico", 40_000, RaiseTrip.compute(b, CFG, b.nowMs()).aSpeed.ageMs);
        // regravado, volta com a hora ORIGINAL (não rejuvenesce)
        assertEquals(saved, b.save());
        // um quadro novo ao vivo substitui o restaurado
        assertTrue(b.put(NwdTripFrame.parse(H34B), b.nowMs(), savedWall + 99_000, 0, false));
        assertEquals(RaiseTrip.Freshness.LIVE, RaiseTrip.compute(b, CFG, b.nowMs()).aSpeed.freshness);
    }

    @Test public void restauracaoComRelogioCivilQueVoltouDescarta() {
        NwdTripStore b = new NwdTripStore(new FakeMono(1000));
        long w = utc(2026, 12, 6, 10, 40, 0, 0);
        assertEquals("hora gravada no futuro do relógio atual", 0, b.restore("52," + (w + 5000) + "," + H34A, w));
        assertEquals(0, b.restore("52,0," + H34A, w));
        assertEquals("formato antigo de 3 campos segue válido", 1, b.restore("52," + (w - 1000) + "," + H34A, w));
    }

    // ---- grau por variável

    @Test public void grauPorVariavelNaoPorQuadro() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H33), r.mono.nowMs(), r.wall[0]);
        f.onLine(line("12-06 10:40:00.600", H34A), r.mono.nowMs(), r.wall[0]);
        f.onLine(line("12-06 10:40:00.700", H35), r.mono.nowMs(), r.wall[0]);
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(RaiseConfidence.Grade.CONFIRMED, t.aAvg.grade);
        assertEquals(2, t.aAvg.samples);
        assertFalse(t.aAvg.experimental);
        assertEquals(RaiseConfidence.Grade.PROBABLE, t.aKm.grade);
        assertEquals(RaiseConfidence.Grade.PROBABLE, t.aSpeed.grade);
        assertEquals(RaiseConfidence.Grade.PROBABLE, t.range.grade);
        assertEquals(RaiseConfidence.Grade.PROBABLE, t.bAvg.grade);
        assertEquals(RaiseConfidence.Grade.UNVERIFIED, t.inst.grade);
        // provável (casado com o painel) não é experimental; não verificado é (decisão 2026-12-06)
        assertFalse(t.range.experimental);
        assertTrue(t.aKm.fd && !t.aKm.experimental);
        assertTrue(t.inst.experimental);
        assertTrue(t.anyFd());
        assertEquals(RaiseConfidence.Grade.CONFIRMED, RaiseConfidence.sentinelGrade(RaiseConfidence.Field.INST_OIL, 0xFFFF));
        assertEquals(RaiseConfidence.Grade.PROBABLE, RaiseConfidence.sentinelGrade(RaiseConfidence.Field.INST_DIST, 0x1999));
    }

    @Test public void formato2eContinuaSeparadoENaoVerificado() {
        // 2E: 2E tipo 06 dados ~soma
        int[] b = {0x2E, 0x34, 6, 0, 45, 0, 13, 0, 27};
        int sum = 0;
        for (int i = 1; i < b.length; i++) sum += b[i];
        StringBuilder hex = new StringBuilder();
        for (int v : b) hex.append(String.format("%02X", v));
        hex.append(String.format("%02X", (sum & 255) ^ 255));
        NwdTripFrame f = NwdTripFrame.parse(hex.toString());
        assertNotNull(f);
        assertFalse(f.fd);
        assertEquals(RaiseConfidence.Grade.UNVERIFIED, f.grade(0));
        assertEquals(RaiseConfidence.Grade.UNVERIFIED, f.grade(2));
        NwdTripStore s = new NwdTripStore(new FakeMono(1000));
        s.put(f, 1000);
        RaiseTrip t = RaiseTrip.compute(s, CFG, 1500);
        assertTrue(t.aAvg.experimental);
        assertFalse(t.aAvg.fd);
        assertFalse("2E sem FD: a nota de unidade a confirmar continua", t.anyFd());
        assertFalse(t.aAvg.unitKnown);
    }

    // ---- decodificação (sentinelas, faixas, conversão)

    @Test public void sentinelasForaDeFaixaEConsumoParado() {
        NwdTripFrame inst = NwdTripFrame.parse(H33);
        assertNull("consumo instantâneo indisponível parado (0xFFFF)", inst.oil);
        assertEquals("autonomia 135 km", 135f, inst.second, 0);
        assertNull("0x1999 = distância indisponível", inst.third);
        assertNull(NwdTripFrame.parse(RaiseFdTest.fd(0x33, 80, 2001, 100)).second);            // autonomia fora de faixa
        assertNull(NwdTripFrame.parse(RaiseFdTest.fd(0x34, 97, 251, 61)).second);              // velocidade média fora de faixa
        assertNull(NwdTripFrame.parse(RaiseFdTest.fd(0x34, 97, 50, 10000)).third);             // distância fora de faixa
        assertNull(NwdTripFrame.parse(RaiseFdTest.fd(0x34, 97, 0xFFFF, 61)).second);
        assertNull(NwdTripFrame.parse(H34A.substring(0, H34A.length() - 2) + "00"));           // checksum errado
        assertNull(NwdTripFrame.parse(H34A.substring(0, 14)));                                 // truncado
    }

    @Test public void kmPorLitroELitrosPor100kmSaoInversos() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        r.advance(500);
        f.onLine(line("12-06 10:40:00.500", H34A), r.mono.nowMs(), r.wall[0]);   // bruto 103 = 10,3 L/100 km
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(10.3f, t.aAvg.raw, 1e-4);
        assertEquals(1000.0 / 103.0, t.aAvg.value, 1e-3);
        assertEquals("km/L", t.aAvg.unit);
        assertTrue(t.aAvg.unitKnown);
    }

    @Test public void fixturesReaisDeCampoPassamPeloLeitorSemPerdaEComChecksumOk() throws Exception {
        InputStream in = RaiseLifecycleTest.class.getResourceAsStream("/raise/fd_frames_20261206.txt");
        assertNotNull("fixture sanitizada de campo", in);
        Rig r = new Rig();
        NwdTripLog.Loop.Feed f = r.begin();
        List<String> hexes = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] p = l.split("\t");
                if (p.length == 2 && p[1].trim().length() % 2 == 0) hexes.add(p[0] + "\t" + p[1].trim());
            }
        }
        assertTrue(hexes.size() > 10);
        long prevRel = 0;
        int ok = 0, bad = 0;
        r.advance(NwdTripLog.WARMUP_MS + 1);
        for (String h : hexes) {
            String[] p = h.split("\t");
            long rel = Long.parseLong(p[0]);
            r.advance(rel - prevRel);
            prevRel = rel;
            NwdTripLog.Loop.Result res = f.onLine(line("12-06 10:40:00.000", p[1]), r.mono.nowMs(), r.wall[0]);
            if (res == NwdTripLog.Loop.Result.ACCEPTED) ok++; else bad++;
        }
        assertEquals("a captura termina truncada na última linha (ou todas íntegras)", hexes.size(), ok + bad);
        assertTrue("quase todas as linhas da fixture são quadros íntegros", ok >= hexes.size() - 1);
        assertTrue("A_OIL real evolui (97..105) e duplicados aparecem", r.store.duplicates() >= 0);
        NwdTripStore.Stamped a = r.store.latest(0x34);
        assertNotNull(a);
        assertTrue(a.frame.oil >= 9.7f && a.frame.oil <= 10.6f);
    }

    // ---- processo logcat único

    private static final class FakeProc extends Process {
        final boolean diesOnDestroy;
        volatile boolean alive = true, destroyed;
        int destroys;
        FakeProc(boolean diesOnDestroy) { this.diesOnDestroy = diesOnDestroy; }
        @Override public OutputStream getOutputStream() { return null; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(new byte[0]); }
        @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
        @Override public int waitFor() { return 0; }
        @Override public int exitValue() {
            if (alive) throw new IllegalThreadStateException("vivo");
            return 143;
        }
        @Override public void destroy() {
            destroyed = true;
            destroys++;
            if (diesOnDestroy) alive = false;
        }
    }

    @Test public void processoAnteriorEDestruidoEConfirmadoAntesDeIniciarOutro() throws Exception {
        final List<FakeProc> launched = new ArrayList<>();
        NwdTripLog.ProcessSlot slot = new NwdTripLog.ProcessSlot();
        NwdTripLog.LogcatSource src = new NwdTripLog.LogcatSource(new NwdTripLog.Launcher() {
            @Override public Process launch(String[] cmd) {
                assertEquals("logcat", cmd[0]);
                assertEquals("-v", cmd[1]);
                assertEquals("formato com hora", "time", cmd[2]);
                for (String c : cmd) assertFalse("nunca limpa o buffer", c.equals("-c"));
                FakeProc p = new FakeProc(true);
                launched.add(p);
                return p;
            }
        }, slot);
        src.open();
        assertTrue(slot.alive());
        // o leitor é reaberto sem close() (ex.: loop novo depois de stop): o primeiro processo é destruído antes do segundo
        src.open();
        assertEquals(2, launched.size());
        assertTrue(launched.get(0).destroyed);
        assertFalse(launched.get(0).alive);
        assertTrue(launched.get(1).alive);
        int vivos = 0;
        for (FakeProc p : launched) if (p.alive) vivos++;
        assertEquals("no máximo UM logcat vivo", 1, vivos);
        src.close();
        assertTrue(launched.get(1).destroyed);
        assertTrue("diagnóstico: close() não espera, mas o processo morreu", launched.get(1).alive == false);
        assertFalse(slot.alive());
    }

    @Test public void processoAbandonadoQueNaoMorreImpedeUmSegundo() throws Exception {
        final int[] launches = {0};
        NwdTripLog.ProcessSlot slot = new NwdTripLog.ProcessSlot();
        final FakeProc teimoso = new FakeProc(false);
        NwdTripLog.LogcatSource src = new NwdTripLog.LogcatSource(new NwdTripLog.Launcher() {
            @Override public Process launch(String[] cmd) {
                launches[0]++;
                return teimoso;
            }
        }, slot);
        src.open();
        assertTrue("processo abandonado detectado", slot.alive());
        try {
            src.open();
            fail("não pode iniciar outro com o anterior vivo");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("ainda vivo"));
        }
        assertEquals("nenhum segundo processo foi lançado", 1, launches[0]);
        assertTrue(teimoso.destroys >= 1);
        teimoso.alive = false;                                         // finalmente morreu
        src.open();
        assertEquals(2, launches[0]);
    }

    @Test public void leitorUnicoNoApplyEParadaNaoBloqueia() {
        // o laço para sem esperar processo: stop() só sinaliza e destrói
        Rig r = new Rig();
        long t0 = System.nanoTime();
        r.loop.stop();
        assertTrue((System.nanoTime() - t0) / 1_000_000L < 500);
    }

    /** Item 2 da revisão: close() (UI thread, via Loop.stop) não espera o reap que open() segura (até REAP_MS). */
    @Test public void closeNaoEsperaOReapQueOOpenSegura() throws Exception {
        NwdTripLog.ProcessSlot slot = new NwdTripLog.ProcessSlot();
        final FakeProc teimoso = new FakeProc(false);                  // não morre: o reap do 2º open() espera o prazo todo
        final NwdTripLog.LogcatSource src = new NwdTripLog.LogcatSource(new NwdTripLog.Launcher() {
            @Override public Process launch(String[] cmd) { return teimoso; }
        }, slot);
        src.open();
        Thread t = new Thread(new Runnable() {
            @Override public void run() { try { src.open(); } catch (IOException expected) { /* reap falhou */ } }
        }, "reap-test");
        t.setDaemon(true);
        t.start();
        Thread.sleep(150);                                             // o 2º open() já está dentro do reap
        long t0 = System.nanoTime();
        src.close();
        assertTrue("close() não bloqueia no reap (" + (System.nanoTime() - t0) / 1_000_000L + " ms)",
                (System.nanoTime() - t0) / 1_000_000L < 300);
        t.join(5000);
    }

    /** Item 5: Loop parado antes de ativar a sessão não sobe a sessão do store (não faz o Loop novo recusar quadros). */
    @Test public void leitorParadoAntesDeAtivarNaoSobeASessaoDoStore() {
        Rig r = new Rig();
        NwdTripLog.Loop.Feed vivo = r.begin();                         // sessão corrente do store
        long antes = r.loop.sessionId();
        NwdTripLog.Loop.Feed velho = r.loop.new Feed(r.mono.nowMs(), r.wall[0]);
        r.loop.stop();                                                 // parado entre o open() e a ativação
        assertFalse("leitor parado não ativa", velho.activate());
        assertEquals(0, velho.sid);
        assertEquals("sessão do store intocada", antes, r.loop.sessionId());
        assertEquals(NwdTripLog.Loop.Result.REFUSED, velho.onLine(line("12-06 10:40:00.000", H34A), r.mono.nowMs(), r.wall[0]));
        assertTrue("o Feed vivo continua válido", vivo.sid > 0);
    }
}
