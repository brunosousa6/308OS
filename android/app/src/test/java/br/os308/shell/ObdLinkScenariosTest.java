package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import br.os308.shell.vehicle.ElmTransport;
import br.os308.shell.vehicle.McuStateSource;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Máquina de estados do enlace OBD no provedor (CarSim sintético, relógio falso, sem tempo real): CONNECTED só com o
 * adaptador verificado, prazos que sobrevivem à recriação, ACC rápido, vaga SPP presa, operação pendente (BLOCKED),
 * chamada HFP (flag desligada por padrão) e orçamento de recuperação.
 */
public class ObdLinkScenariosTest {
    private static Obd2VehicleProvider prov(CarSim car, FakeMono clk) { return new Obd2VehicleProvider(car, 100, 0, clk); }

    private static final class FakeMcu implements McuStateSource {
        Integer state = 1;
        long uptime = 3_600_000L;
        @Override public Integer mcuState() { return state; }
        @Override public long uptimeMs() { return uptime; }
    }

    private static boolean ok(Obd2VehicleProvider p) {
        String s = p.lastInfo().status;
        return s.equals("ok") || s.equals("partial");
    }

    /** Responde "?" a tudo, com prompt: o adaptador "fala" mas não é um ELM utilizável. */
    private static final class QuestionElm extends ElmTransport {
        int closes;
        private byte[] out = new byte[0];
        @Override public boolean isSimulated() { return false; }
        @Override public String kind() { return "q"; }
        @Override public void open() { }
        @Override public void close() { closes++; }
        @Override protected void writeRaw(byte[] d) { out = "?\r\r>".getBytes(StandardCharsets.US_ASCII); }
        @Override protected byte[] readRaw(long t) {
            byte[] r = out;
            out = new byte[0];
            return r;
        }
    }

    @Test public void conectadoSoComAdaptadorVerificadoConnectSemEntradaSaidaNaoBasta() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.timeoutCmds.add("ATZ");                       // connect() voltou, mas o adaptador não responde nada
        Obd2VehicleProvider p = prov(car, clk);
        VehicleSnapshot s = p.snapshot(0);
        assertEquals("no_response", p.lastInfo().status);
        assertFalse(p.lastInfo().adapterSynced);
        assertEquals(ObdLinkState.RECOVERING, p.linkState());
        assertEquals(ObdCause.ADAPTER_NOT_VERIFIED, p.lastInfo().cause);
        assertTrue("socket fechado de forma consistente com ready=false", car.closes >= 1);
        assertNull("nada LIVE sem resposta valida", s.rpm);
        assertEquals(0, countValid(p));
    }

    private static int countValid(Obd2VehicleProvider p) {
        int n = 0;
        for (br.os308.shell.vehicle.SignalBank.Sig g : p.signals().all()) if (g.value != null) n++;
        return n;
    }

    @Test public void adaptadorQueSoDizPontoDeInterrogacaoNaoEVerificado() {
        QuestionElm q = new QuestionElm();
        Obd2VehicleProvider p = new Obd2VehicleProvider(q, 100, 0, new FakeMono());
        p.snapshot(0);
        assertEquals("no_response", p.lastInfo().status);
        assertFalse(p.lastInfo().adapterSynced);
        assertEquals(ObdCause.ADAPTER_NOT_VERIFIED, p.lastInfo().cause);
        assertTrue(q.closes >= 1);
    }

    @Test public void adaptadorSincronizadoNaoImplicaEcuRespondendo() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.atzRestores = false;
        car.allNoData = true;                             // o ELM responde (prompt, OK nos AT), a ECU não
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        assertEquals(ObdLinkState.CONNECTED, p.linkState());
        assertTrue("adaptador sincronizado", p.lastInfo().adapterSynced);
        assertFalse("mas a ECU não responde", p.lastInfo().ecuResponding);
        assertEquals(ObdCause.ECU_NO_DATA, p.lastInfo().cause);
        assertEquals(0, countValid(p));
    }

    @Test public void ecuRespondendoMarcaEcuERestauraSemCausa() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        assertTrue(ok(p));
        assertTrue(p.lastInfo().adapterSynced);
        assertTrue(p.lastInfo().ecuResponding);
        assertEquals(ObdLinkState.CONNECTED, p.linkState());
    }

    /** A graça de 15 s pós-Broken pipe é um PRAZO: o provedor recriado (reloadObd) a herda e não conecta antes dele. */
    @Test public void gracaPosBrokenPipeSobreviveARecriacaoDoProvedor() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider old = prov(car, clk);
        old.snapshot(0);
        car.linkDownMsg = "falha de escrita: java.io.IOException: Broken pipe";
        car.linkDown = true;
        old.snapshot(0);
        assertEquals(ObdCause.PEER_CLOSED, old.lastInfo().cause);
        car.linkDown = false;
        Obd2VehicleProvider fresh = prov(car, clk);
        fresh.inheritReleased(old);
        int opens = car.openAttempts;
        clk.advance(4_000);
        fresh.snapshot(0);
        assertEquals("nenhum connect durante a graça", opens, car.openAttempts);
        assertEquals("waiting_goc", fresh.lastInfo().status);
        assertEquals(ObdLinkState.WAITING_GOC, fresh.linkState());
        assertEquals(ObdCause.PEER_CLOSED, fresh.lastInfo().cause);
        clk.advance(Obd2VehicleProvider.GOC_RESTART_GRACE_MS - 4_000 - 1);
        fresh.snapshot(0);
        assertEquals("ainda 1 ms antes do prazo", opens, car.openAttempts);
        clk.advance(1);
        fresh.snapshot(0);
        assertEquals("prazo vencido: conecta", opens + 1, car.openAttempts);
        assertTrue(ok(fresh));
    }

    /** O provedor SEM herança não teria a graça (prova de que o teste anterior depende de inheritReleased). */
    @Test public void semHerancaOProvedorNovoNaoSabeDaGraca() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider old = prov(car, clk);
        old.snapshot(0);
        car.linkDownMsg = "falha de escrita: java.io.IOException: Broken pipe";
        car.linkDown = true;
        old.snapshot(0);
        car.linkDown = false;
        Obd2VehicleProvider fresh = prov(car, clk);
        fresh.snapshot(0);
        assertTrue(ok(fresh));
    }

    /** A graça de 20 s pós-ACC (porta da GOC) também é herdada, mesmo com uptime alto (> 60 s). */
    @Test public void gracaPosAccSobreviveARecriacaoMesmoComUptimeAlto() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeMcu mcu = new FakeMcu();
        Obd2VehicleProvider old = prov(car, clk);
        old.setMcuStateSource(mcu);
        mcu.state = 0;
        old.snapshot(0);
        clk.advance(1000);
        mcu.state = 1;                                    // acordou: graça de 20 s a partir daqui
        old.snapshot(0);
        assertEquals("waiting_goc", old.lastInfo().status);
        Obd2VehicleProvider fresh = prov(car, clk);
        fresh.setMcuStateSource(mcu);
        fresh.inheritReleased(old);
        clk.advance(10_000);
        fresh.snapshot(0);
        assertEquals("waiting_goc", fresh.lastInfo().status);
        assertEquals(0, car.openAttempts);
        clk.advance(10_001);
        fresh.snapshot(0);
        assertEquals(1, car.openAttempts);
    }

    @Test public void vagaSppPresaPorTextoDaGocViraCausaTipadaEPrazoDe30s() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.openFail = "nao foi possivel conectar a **:**:**:**:EE:FF (seguro: x; inseguro: java.io.IOException: all clients are connected)";
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        assertTrue(p.sppSlotStuck());
        assertEquals(ObdCause.SLOT_STUCK, p.lastInfo().cause);
        assertTrue(p.lastInfo().detail, p.lastInfo().detail.contains("vaga SPP da central presa"));
        int a = car.openAttempts;
        clk.advance(20_000);
        p.snapshot(0);
        assertEquals("dentro dos 30 s: nenhuma tentativa", a, car.openAttempts);
        clk.advance(10_001);
        p.snapshot(0);
        assertEquals("passados 30 s: uma tentativa", a + 1, car.openAttempts);
        // ciclo de ACC (nova geração) devolve a vaga e cancela a espera
        FakeMcu mcu = new FakeMcu();
        p.setMcuStateSource(mcu);
        mcu.state = 1;
        p.snapshot(0);
        assertEquals("1ª leitura conhecida cria geração: tenta de novo", a + 2, car.openAttempts);
    }

    /**
     * Operação de socket ABANDONADA (prazo esgotou, thread viva): BLOCKED até a pendente VOLTAR e passar a quarentena Q
     * (30 s, contados do retorno; dobra a cada novo abandono; CONNECTED verificado zera). Sem depender de nova geração.
     */
    @Test public void abandonadaSaiDeBlockedQuandoAPendenteVoltaEPassaAQuarentena() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        car.openFail = "nao foi possivel conectar a **:**:**:**:EE:FF (seguro: tempo esgotado ao conectar (10000 ms))";
        car.openFailAbandoned = true;
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        int attempts = car.openAttempts;
        car.openFail = null;                              // a thread abandonada "voltou" (CarSim não tem flight)
        clk.advance(10_000);
        p.snapshot(0);                                    // 1º retorno visto: a quarentena de 30 s conta daqui
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        clk.advance(29_999);
        p.snapshot(0);
        assertEquals("1 ms antes de Q: ainda BLOCKED", ObdLinkState.BLOCKED, p.linkState());
        assertEquals("nenhum connect durante a quarentena", attempts, car.openAttempts);
        clk.advance(1);
        p.snapshot(0);
        assertEquals("Q vencido: conecta sem precisar de nova geração", attempts + 1, car.openAttempts);
        assertTrue(ok(p));
        assertEquals(ObdLinkState.CONNECTED, p.linkState());
    }

    /** Q dobra a cada novo abandono (30/60/120...), com teto de 10 min; um CONNECTED verificado zera a série. */
    @Test public void quarentenaDobraACadaAbandonoEZeraComConnectedVerificado() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        long[] expectedQ = {30_000, 60_000, 120_000, 240_000, 480_000, 600_000, 600_000};
        String abandonedMsg = "nao foi possivel conectar a **:**:**:**:EE:FF (seguro: tempo esgotado ao conectar (10000 ms))";
        car.openFail = abandonedMsg;
        car.openFailAbandoned = true;
        p.snapshot(0);                                    // 1º abandono
        for (long q : expectedQ) {
            assertEquals(ObdLinkState.BLOCKED, p.linkState());
            assertEquals(q, p.link().quarantineMs());
            car.openFail = null;                          // a pendente voltou
            p.snapshot(0);                                // retorno visto agora: Q conta daqui
            int at = car.openAttempts;
            clk.advance(q - 1);
            p.snapshot(0);
            assertEquals("Q-1 ms: ainda BLOCKED (Q=" + q + ")", ObdLinkState.BLOCKED, p.linkState());
            assertEquals(at, car.openAttempts);
            clk.advance(1);
            car.openFail = abandonedMsg;                  // Q vencido: tenta e abandona de novo (sem sucesso no meio)
            p.snapshot(0);
            assertEquals("Q vencido: uma tentativa", at + 1, car.openAttempts);
        }
        // sucesso verificado zera a série: o próximo abandono volta a 30 s
        car.openFail = null;
        car.openFailAbandoned = false;
        p.snapshot(0);
        clk.advance(600_001);
        p.snapshot(0);
        assertTrue(ok(p));
        assertEquals(ObdLinkState.CONNECTED, p.linkState());
        car.linkDown = true;
        p.snapshot(0);                                    // cai
        car.linkDown = false;
        car.openFail = "nao foi possivel conectar a **:**:**:**:EE:FF (seguro: tempo esgotado ao conectar (10000 ms))";
        car.openFailAbandoned = true;
        clk.advance(120_000);
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        assertEquals("série zerada pelo CONNECTED verificado", 30_000L, p.link().quarantineMs());
    }

    /** Nova geração (ACC) é atalho para a quarentena, mas a graça de 20 s do GocSppGate continua valendo; o BLOCKED é herdado. */
    @Test public void novaGeracaoEncurtaAQuarentenaSujeitaAGracaDaGoc() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeMcu mcu = new FakeMcu();
        Obd2VehicleProvider p = prov(car, clk);
        p.setMcuStateSource(mcu);
        car.openFail = "nao foi possivel conectar a **:**:**:**:EE:FF (seguro: tempo esgotado ao conectar (10000 ms))";
        car.openFailAbandoned = true;
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        int attempts = car.openAttempts;
        car.openFail = null;                              // voltou, mas Q (30 s) ainda não passou
        clk.advance(1_000);
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        // um provedor recriado herda o bloqueio (e a quarentena em curso)
        Obd2VehicleProvider fresh = prov(car, clk);
        fresh.setMcuStateSource(mcu);
        fresh.inheritReleased(p);
        clk.advance(1_000);
        fresh.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, fresh.linkState());
        assertEquals(attempts, car.openAttempts);
        // ciclo de ACC: nova geração; a graça de 20 s da GOC vale; depois dela conecta (bem antes de Q+retorno terminar)
        mcu.state = 0;
        fresh.snapshot(0);
        clk.advance(1_000);
        mcu.state = 1;
        fresh.snapshot(0);
        clk.advance(19_000);
        fresh.snapshot(0);
        assertEquals("ainda na graça de 20 s", attempts, car.openAttempts);
        clk.advance(1_001);
        fresh.snapshot(0);
        assertEquals("atalho da nova geração, após a graça", attempts + 1, car.openAttempts);
        assertTrue(ok(fresh));
        assertEquals(ObdLinkState.CONNECTED, fresh.linkState());
    }

    @Test public void recusaPorOperacaoPendenteNaoArmaBlockedEVoltaAssimQueAPendenteVolta() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.openFail = "operacao anterior ainda pendente (conectar) em **:**:**:**:EE:FF";   // recusa de entrada, não abandono
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        car.openFail = null;
        clk.advance(31_000);
        p.snapshot(0);
        assertTrue("sem nova geração obrigatória: só a recusa de entrada", ok(p));
    }

    @Test public void operacaoPendenteVaiParaBlockedSemEnviarNada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.openFail = "operacao anterior ainda pendente (conectar) em **:**:**:**:EE:FF";
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        assertEquals("transport_error", p.lastInfo().status);
        assertEquals(ObdLinkState.BLOCKED, p.linkState());
        assertEquals(ObdCause.PENDING_BLOCKED, p.lastInfo().cause);
        assertTrue(car.sent.isEmpty());
        assertTrue("espera crescente, não laço apertado", p.nextWaitMs("transport_error") >= 1000);
    }

    /** ACC liga/desliga rápido: nenhum connect antes de 20 s do ÚLTIMO acordar, nada de socket em espera. */
    @Test public void accRapidoLigaDesligaNaoConectaAntesDaUltimaGraca() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeMcu mcu = new FakeMcu();
        Obd2VehicleProvider p = prov(car, clk);
        p.setMcuStateSource(mcu);
        p.snapshot(0);                                    // ativa há muito tempo: conecta
        assertEquals(1, car.opens);
        for (int i = 0; i < 4; i++) {
            clk.advance(900);
            mcu.state = 0;
            p.snapshot(0);
            assertEquals(ObdLinkState.STANDBY, p.linkState());
            assertEquals("standby", p.lastInfo().status);
            clk.advance(900);
            mcu.state = 1;
            p.snapshot(0);
            assertEquals(ObdLinkState.WAITING_GOC, p.linkState());
        }
        assertEquals("nenhum connect nas oscilações", 1, car.opens);
        assertTrue("socket devolvido à GOC na espera", car.closes >= 1);
        clk.advance(19_000);
        p.snapshot(0);
        assertEquals(1, car.opens);                       // 19 s depois do último acordar
        clk.advance(1_001);
        p.snapshot(0);
        assertEquals("20 s desde o último acordar", 2, car.opens);
        assertTrue(ok(p));
        assertTrue("histórico de transições registrado e sem dados sensíveis", p.link().history().size() >= 8);
        for (String h : p.link().history()) assertFalse(h, h.contains(":"));
    }

    private static final class FakeCall implements Obd2VehicleProvider.CallStateSource {
        volatile boolean call;
        @Override public boolean inCall() { return call; }
    }

    @Test public void chamadaHfpComFlagDesligadaNaoMudaNada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        FakeCall c = new FakeCall();
        c.call = true;
        p.setCallStateSource(c);
        p.setSuspendOnCall(false);
        p.snapshot(0);
        assertTrue("flag desligada: segue consultando", ok(p));
        assertFalse(car.sent.isEmpty());
    }

    @Test public void chamadaLiberaSocketSemEscritaEReabreApos10sDoFim() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeCall c = new FakeCall();
        Obd2VehicleProvider p = prov(car, clk);
        p.setCallStateSource(c);
        p.snapshot(0);
        assertTrue(ok(p));
        assertEquals(1, car.opens);
        assertEquals(0, car.closes);
        int sent = car.sent.size();
        c.call = true;                                    // chamada com o OBD conectado
        p.snapshot(0);
        assertEquals(ObdLinkState.CALL_ACTIVE, p.linkState());
        assertEquals("call_active", p.lastInfo().status);
        assertEquals("socket liberado (fechado)", 1, car.closes);
        assertEquals("nenhuma escrita ao liberar", sent, car.sent.size());
        for (int i = 0; i < 5; i++) { clk.advance(20_000); p.snapshot(0); }
        assertEquals("sem E/S nem reconexão durante a chamada", sent, car.sent.size());
        assertEquals(1, car.opens);
        assertEquals(1, car.closes);
        c.call = false;
        p.snapshot(0);
        assertEquals("fim da chamada: ainda esperando", 1, car.opens);
        assertEquals(sent, car.sent.size());
        clk.advance(9_999);
        p.snapshot(0);
        assertEquals("1 ms antes dos 10 s", 1, car.opens);
        clk.advance(1);
        p.snapshot(0);
        assertEquals("reabre após 10 s", 2, car.opens);
        assertTrue(ok(p));
    }

    @Test public void chamadaDuranteConexaoNaoConectaECallEndRespeitaPrazoDaGoc() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeCall c = new FakeCall();
        c.call = true;
        Obd2VehicleProvider p = prov(car, clk);
        p.setCallStateSource(c);
        p.snapshot(0);
        assertEquals(ObdLinkState.CALL_ACTIVE, p.linkState());
        assertEquals(0, car.openAttempts);
        assertTrue(car.sent.isEmpty());
        assertEquals(1000, p.nextWaitMs("call_active"));
        c.call = false;
        p.link().holdConnectUntil(clk.nowMs() + 30_000, ObdCause.PEER_CLOSED);   // hold existente maior que 10 s vence
        p.snapshot(0);
        clk.advance(15_000);
        p.snapshot(0);
        assertEquals("o hold maior da GOC continua valendo", 0, car.openAttempts);
        clk.advance(15_001);
        p.snapshot(0);
        assertEquals(1, car.opens);
    }

    @Test public void chamadasRepetidasCadaUmaLiberaEReabre() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeCall c = new FakeCall();
        Obd2VehicleProvider p = prov(car, clk);
        p.setCallStateSource(c);
        p.snapshot(0);
        for (int i = 1; i <= 3; i++) {
            c.call = true;
            p.snapshot(0);
            p.snapshot(0);                                // várias passadas na mesma chamada: fecha uma vez só
            assertEquals(i, car.closes);
            c.call = false;
            p.snapshot(0);
            clk.advance(10_000);
            p.snapshot(0);
            assertEquals(i + 1, car.opens);
            assertTrue(ok(p));
        }
        c.call = true;                                    // chamada curta, termina antes dos 10 s: o prazo recomeça
        p.snapshot(0);
        c.call = false;
        p.snapshot(0);
        clk.advance(5_000);
        c.call = true;
        p.snapshot(0);
        c.call = false;
        p.snapshot(0);
        clk.advance(9_000);
        p.snapshot(0);
        assertEquals("10 s contam do FIM da última chamada", 4, car.opens);
        clk.advance(1_000);
        p.snapshot(0);
        assertEquals(5, car.opens);
    }

    @Test public void chamadaDuranteReinitNaoEscreveMaisNada() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        final FakeCall c = new FakeCall();
        Obd2VehicleProvider p = prov(car, clk);
        p.setCallStateSource(c);
        p.snapshot(0);
        assertTrue(ok(p));
        car.allNoData = true;                             // força passadas sem dados até o reinit
        int guard = 0;
        int atz = 0;
        while (guard++ < 12) {
            clk.advance(1_000);
            p.snapshot(0);
            for (String s : car.sent) if (s.startsWith("ATZ")) atz++;
            if (atz > 1) break;
        }
        // chamada a partir de agora: nada novo é escrito e o socket é liberado
        c.call = true;
        int sent = car.sent.size();
        int closes = car.closes;
        p.snapshot(0);
        assertEquals(sent, car.sent.size());
        assertEquals(closes + 1, car.closes);
        assertEquals(ObdLinkState.CALL_ACTIVE, p.linkState());
    }

    @Test public void chamadaSemVazamentoDeThread() throws Exception {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        FakeCall c = new FakeCall();
        Obd2VehicleProvider p = prov(car, clk);
        p.setCallStateSource(c);
        p.setSleeper(new Obd2VehicleProvider.Sleeper() {
            @Override public void sleep(long ms) throws InterruptedException { clk.advance(ms); Thread.sleep(1); }
        });
        int before = pollThreads();
        p.read(0);                                        // inicia o laço real
        Thread.sleep(100);
        c.call = true;
        Thread.sleep(100);
        c.call = false;
        Thread.sleep(100);
        p.close();
        long end = System.currentTimeMillis() + 3000;
        while (pollThreads() > before && System.currentTimeMillis() < end) Thread.sleep(20);
        assertEquals("a thread obd2-poll termina após close()", before, pollThreads());
    }

    private static int pollThreads() {
        int n = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) if ("obd2-poll".equals(t.getName()) && t.isAlive()) n++;
        return n;
    }

    @Test public void reinitSemRespostaFechaOTransporteECooldownVemAntes() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        car.atzRestores = false;
        car.allNoData = true;
        for (int i = 1; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT; i++) p.snapshot(0);
        car.timeoutCmds.add("ATZ");                       // o reinit não terá resposta
        int closes = car.closes;
        p.snapshot(0);                                    // K-ésima passada: reinit
        assertEquals(1, p.reinitCount());
        assertEquals("no_response", p.lastInfo().status);
        assertEquals("timeout no reinit fecha o socket de forma consistente", closes + 1, car.closes);
        assertEquals(ObdLinkState.RECOVERING, p.linkState());
    }

    /** Campo 2026-12-06: ECU lenta (DATA em 450-700 ms) com prazo ATSTC8 (800 ms): sem queda e sem reinit em 30 passadas. */
    @Test public void ecuLenta450a700msNaoDerrubaNemReinicia() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.latencyMs = 650;
        Obd2VehicleProvider p = prov(car, clk);
        for (int i = 0; i < 30; i++) {
            p.snapshot(0);
            assertTrue("passada " + i + ": " + p.lastInfo().status, ok(p));
            clk.advance(p.nextWaitMs(p.lastInfo().status));
        }
        assertEquals(0, p.reinitCount());
        assertEquals(ObdLinkState.CONNECTED, p.linkState());
        assertTrue("init com ATSTC8 (800 ms)", car.count("ATSTC8") >= 1);
        assertEquals("o prazo antigo de 500 ms não é mais enviado", 0, car.count("ATST7D"));
    }

    /** Rajada de NO DATA logo após DATA (motor girando): um reteste curto 010C antes do reinit completo; depois reinit normal. */
    @Test public void rajadaDeNoDataComMotorGirandoFazRetesteCurtoAntesDoReinit() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);
        car.atzRestores = false;
        car.allNoData = true;
        int before = car.count("010C");
        for (int i = 0; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT; i++) p.snapshot(0);
        assertEquals("reinit só depois do reteste falhar", 1, p.reinitCount());
        assertTrue("010C extra do reteste", car.count("010C") > before + Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT - 1);
    }

    /** Recuperação limitada: orçamento de reinit por janela, mesmo com o cooldown de 60 s vencendo. */
    @Test public void orcamentoDeRecuperacaoLimitaReinitsEmDezMinutos() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        car.atzRestores = false;
        car.allNoData = true;
        Obd2VehicleProvider p = prov(car, clk);
        long t0 = clk.nowMs();
        while (clk.nowMs() - t0 < 590_000) {
            p.snapshot(0);
            clk.advance(p.nextWaitMs(p.lastInfo().status));
        }
        assertTrue("reinits " + p.reinitCount(), p.reinitCount() >= 1);
        assertTrue("reinits " + p.reinitCount(), p.reinitCount() <= Obd2VehicleProvider.RECOVERY_BUDGET);
    }

    @Test public void deadlineGlobalDaPassadaNaoInicia11ComandosComAdaptadorLento() {
        FakeMono clk = new FakeMono();
        CarSim car = CarSim.car308(clk);
        Obd2VehicleProvider p = prov(car, clk);
        p.snapshot(0);                                    // conecta e descobre
        car.latencyMs = 1_500;                            // adaptador muito lento
        car.sent.clear();
        long t0 = clk.nowMs();
        p.snapshot(0);
        long elapsed = clk.nowMs() - t0;
        assertTrue("passada de " + elapsed + " ms", elapsed <= ObdScheduler.PASS_DEADLINE_MS + 1_500);
        assertTrue("cabe 3-4 comandos, sent=" + car.sent, car.sent.size() <= 4);
        assertFalse(car.sent.isEmpty());
    }
}
