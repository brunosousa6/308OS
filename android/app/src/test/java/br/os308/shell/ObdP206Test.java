package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.os308.shell.vehicle.Obd2Decoder;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdExport;
import br.os308.shell.vehicle.ObdLayers;
import br.os308.shell.vehicle.ObdRequestLog;
import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.ObdSpeedSource;
import br.os308.shell.vehicle.ReplayTransport;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.SpeedSample;

/** P2-06: exportação limitada, reteste 010C no caminho comum e perfil experimental de carga mínima (desligado por padrão). */
public class ObdP206Test {
    private static final class Src implements ObdSpeedSource {
        volatile SpeedSample cur;
        @Override public SpeedSample speed() { return cur; }
    }

    private static SpeedSample valid(int gen, long age) {
        return new SpeedSample(40f, false, "nwd_can", age, SpeedSample.State.VALID, gen, 0);
    }

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final CarSim car = CarSim.car308(clk);
        final Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
        final Src src = new Src();

        Rig(boolean low) {
            car.dpnModel = true;
            p.setSpeedSource(src);
            if (low) p.setProfile(ObdScheduler.Profile.LOW_LOAD);
        }

        int count(String cmd) {
            int n = 0;
            for (String s : car.sent) if (s.equals(cmd)) n++;
            return n;
        }

        long age(int pid) {
            SignalBank.Sig s = p.signals().get(Obd2Decoder.signalId(pid));
            return s == null ? Long.MAX_VALUE : clk.nowMs() - s.lastValidAtElapsed;
        }
    }

    // ------------------------------------------------------------------ anel e exportação

    @Test public void clearNaoContaComoDescarteDoTeto() {
        ObdRequestLog log = new ObdRequestLog();
        for (int i = 0; i < 3; i++) log.add("010C", i, i + 1, "41 0C 00 00", "DATA", "6");
        log.clear();
        assertEquals(0, log.dropped());
        assertEquals(3, log.cleared());
        for (int i = 0; i < ObdRequestLog.CAP + 5; i++) log.add("010C", i, i + 1, "x", "DATA", "6");
        assertEquals(5, log.dropped());
        assertEquals(3 + ObdRequestLog.CAP + 5, log.total());
        assertEquals("o 1o retido é o 9o registrado (3 apagados + 5 descartados)", 9, log.snapshot().get(0).seq);
    }

    @Test public void exportacaoTemIdsPerfilDescartesECoberturaDeclarada() {
        Rig r = new Rig(false);
        r.p.snapshot(0);
        String j = r.p.exportJson("0.0.0-test", "abc1234", 1_700_000_000_000L);
        assertTrue(j.contains("\"schema\":\"obd_export/1\""));
        assertTrue(j.contains("\"connection_id\":1"));
        assertTrue(j.contains("\"profile\":\"baseline\""));
        assertTrue("CarSim não é simulado, mas o app nunca se declara campo", j.contains("\"provenance\":\"desconhecida\""));
        assertTrue(j.contains("\"session_id\":\"" + r.p.sessionId() + "\""));
        assertTrue(j.contains("\"cmd\":\"ATZ\""));
        assertTrue(j.contains("\"ring_cap\":64"));
        assertTrue("sem perdas ainda", j.contains("\"complete\":true"));
        assertFalse("resposta bruta nunca sai", j.contains("\"raw\""));
        assertFalse(j.contains("41 0C"));
        assertFalse("transporte só como tipo", j.contains("**:"));
        for (int i = 1; i < 40; i++) r.p.snapshot(i);
        String k = r.p.exportJson("0.0.0-test", "abc1234", 1_700_000_000_000L);
        assertTrue(r.p.requestLog().total() > ObdRequestLog.CAP);
        assertTrue("anel de 64 não é histórico: perda declarada", k.contains("\"complete\":false"));
        assertTrue(k.contains("\"dropped\":" + r.p.requestLog().dropped()));
        assertEquals(ObdRequestLog.CAP, r.p.requestLog().size());
    }

    @Test public void conexaoEReinitTemIdentidadeSeparada() {
        Rig r = new Rig(false);
        assertEquals(0, r.p.connectionId());
        r.p.snapshot(0);
        assertEquals(1, r.p.connectionId());
        assertEquals(0, r.p.reinitSeq());
        for (ObdRequestLog.Entry e : r.p.requestLog().snapshot()) assertEquals(1, e.conn);
        r.p.snapshot(1);
        assertEquals("pass seguinte NÃO é conexão nova", 1, r.p.connectionId());
    }

    @Test public void provedorSimuladoExportaReplayEMarcaSimulated() {
        Obd2VehicleProvider p = new Obd2VehicleProvider(new ReplayTransport("# SIMULADO\n@ ATZ\nELM327 v1.5\n"), 500, 2);
        String j = p.exportJson("t", "c", 1L);
        assertTrue(j.contains("\"provenance\":\"replay\""));
        assertTrue(j.contains("\"simulated\":true"));
    }

    /** Golden compartilhado com tests/test_obd_goals.py (sintético -> exportação -> analisador mantém sintético). */
    @Test public void goldenDeExportacaoSinteticaBateComOFixture() throws Exception {
        ObdRequestLog log = new ObdRequestLog();
        log.context(1, 0);
        long t = 1000;
        String[][] seq = {{"ATZ", "OK"}, {"ATDPN", "OK"}, {"010C", "DATA"}, {"010D", "DATA"}, {"010B", "DATA"}, {"0105", "DATA"},
                {"010C", "DATA"}, {"010B", "DATA"}, {"010C", "NO DATA"}, {"010D", "DATA"}};
        for (String[] s : seq) {
            log.add(s[0], t, t + 400, "41 0C 12 34", s[1], "A5");
            t += 450;
        }
        List<ObdScheduler.SpeedEdge> edges = Arrays.asList(new ObdScheduler.SpeedEdge(1900, false, -1, "sem_amostra"),
                new ObdScheduler.SpeedEdge(3000, true, 120, "valida"));
        ObdLayers layers = new ObdLayers(true, true, "A5", 4, 450);
        String json = ObdExport.toJson(new ObdExport.Meta("0.0.0-golden", "0000000", "can_010d_reduced", "golden01", "replay", true, "bt",
                "C0:FF:EE:00:11:22", 1, 0, 1_800_000_000_000L, 6000), log.snapshot(), log.total(), log.dropped(), log.cleared(), layers, edges, 0);
        assertFalse("MAC nunca sai", json.contains("C0:FF") || json.contains("11:22"));
        File fx = new File("../../tests/fixtures/obd_export_sintetico.json");
        File out = new File("build/obd_export_sintetico.actual.json");
        out.getParentFile().mkdirs();
        Files.write(out.toPath(), json.getBytes(StandardCharsets.UTF_8));
        assertTrue("fixture ausente: copie " + out.getAbsolutePath(), fx.isFile());
        String expected = new String(Files.readAllBytes(fx.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");   // checkout com CRLF
        assertEquals(expected, json);
    }

    // ------------------------------------------------------------------ reteste 010C

    /** Só a 4a ocorrência de 010C (o reteste, depois de 3 passadas em NO DATA) responde; o resto é NO DATA. */
    private static final class RetestCar extends CarSim {
        int n010c;
        boolean armed;
        RetestCar(FakeMono c) { super(c); answers.putAll(CarSim.car308(c).answers); }
        @Override protected long latency() {
            String last = sent.isEmpty() ? "" : sent.get(sent.size() - 1);
            if (armed && last.equals("010C")) allNoData = ++n010c != 4;
            return super.latency();
        }
    }

    @Test public void retesteCurto010CPublicaPeloCaminhoComumSemRenovarOutrosPids() {
        FakeMono clk = new FakeMono();
        RetestCar car = new RetestCar(clk);
        car.dpnModel = true;
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
        p.snapshot(0);                                   // passada boa: tudo vivo
        long mapAt = p.signals().get("map_kpa").lastValidAtElapsed;
        long rpmAt = p.signals().get("rpm").lastValidAtElapsed;
        car.armed = true;
        car.allNoData = true;
        for (int i = 1; i <= 3 && car.n010c < 4; i++) p.snapshot(i);
        assertEquals("o reteste (4a 010C) rodou", 4, car.n010c);
        SignalBank.Sig rpm = p.signals().get("rpm");
        assertTrue("010C rejuvenesceu pelo banco de sinais", rpm.lastValidAtElapsed > rpmAt);
        assertEquals("nenhum outro PID foi renovado", mapAt, p.signals().get("map_kpa").lastValidAtElapsed);
        assertEquals("sem reinit: a leitura válida do reteste evita o ATZ", 0, p.reinitCount());
        boolean achou = false;
        for (ObdRequestLog.Entry e : p.requestLog().snapshot())
            if ("reteste_010C".equals(e.recovery)) {
                achou = true;
                assertEquals("010C", e.cmd);
                assertEquals("DATA", e.cls);
            }
        assertTrue("reteste visível no anel com motivo", achou);
        assertTrue("métrica do PID atualizada", p.layers().validPids >= 1);
    }

    // ------------------------------------------------------------------ perfil experimental (scheduler puro)

    @Test public void baselineIgnoraAFonteDeVelocidade() {
        Src s = new Src();
        s.cur = valid(1, 50);
        ObdScheduler a = new ObdScheduler(), b = new ObdScheduler();
        a.setSpeedSource(s);
        assertEquals(ObdScheduler.Profile.BASELINE, a.profile());
        for (int i = 0; i < 40; i++) {
            long now = i * 2000L;
            List<Integer> x = a.nextPass(now), y = b.nextPass(now);
            assertEquals(y, x);
            assertFalse(a.skipForSpeed(0x0D, now));
            for (int pid : x) { a.attempted(pid, now); b.attempted(pid); a.onData(pid, now); b.onData(pid, now); }
        }
        assertTrue(a.speedEdges().isEmpty());
    }

    @Test public void soCanValidoDispensa010DEOResto_reativaOFallback() {
        ObdScheduler s = new ObdScheduler();
        s.setProfile(ObdScheduler.Profile.LOW_LOAD);
        Src src = new Src();
        s.setSpeedSource(src);
        assertFalse("sem fonte (null): lê 010D", s.skipForSpeed(0x0D, 0));
        src.cur = valid(1, 100);
        assertTrue("VALID de geração atual", s.skipForSpeed(0x0D, 10));
        assertFalse("outro PID nunca é pulado", s.skipForSpeed(0x0C, 10));
        src.cur = new SpeedSample(40f, false, "nwd_can", 100, SpeedSample.State.RETAINED, 1, 0);
        assertFalse("retido", s.skipForSpeed(0x0D, 20));
        src.cur = valid(1, 100);
        assertTrue(s.skipForSpeed(0x0D, 30));
        src.cur = new SpeedSample(null, false, "nwd_can", 100, SpeedSample.State.ABSENT, 1, 0);
        assertFalse("ausente", s.skipForSpeed(0x0D, 40));
        src.cur = valid(1, 100);
        assertTrue(s.skipForSpeed(0x0D, 50));
        src.cur = new SpeedSample(40f, true, "sim", 100, SpeedSample.State.VALID, 1, 0);
        assertFalse("simulado nunca vale", s.skipForSpeed(0x0D, 60));
        src.cur = valid(2, 100);
        assertTrue("geração nova", s.skipForSpeed(0x0D, 70));
        src.cur = valid(1, 100);
        assertFalse("regressão de geração", s.skipForSpeed(0x0D, 80));
        src.cur = valid(2, ObdScheduler.SPEED_MAX_AGE_MS + 1);
        assertFalse("vencido pela idade", s.skipForSpeed(0x0D, 90));
        src.cur = valid(2, 100);
        assertTrue("boa de novo", s.skipForSpeed(0x0D, 100));
        List<ObdScheduler.SpeedEdge> e = s.speedEdges();
        assertFalse(e.get(0).covered);
        assertEquals("sem_amostra", e.get(0).reason);
        assertTrue(e.get(e.size() - 1).covered);
        assertEquals(0, s.speedEdgesDropped());
        assertTrue("010D continua devido (nada foi 'tentado')", s.nextPass(1000).contains(0x0D));
    }

    @Test public void fonteQueLancaCaiNoFallbackEOAnelDeTransicoesTemTeto() {
        ObdScheduler s = new ObdScheduler();
        s.setProfile(ObdScheduler.Profile.LOW_LOAD);
        final boolean[] boom = {false};
        final SpeedSample ok = valid(1, 10);
        s.setSpeedSource(new ObdSpeedSource() {
            @Override public SpeedSample speed() {
                if (boom[0]) throw new IllegalStateException("x");
                return ok;
            }
        });
        assertTrue(s.skipForSpeed(0x0D, 0));
        boom[0] = true;
        assertFalse(s.skipForSpeed(0x0D, 1));
        for (int i = 0; i < ObdScheduler.SPEED_EDGES_CAP * 2; i++) {
            boom[0] = i % 2 == 0;
            s.skipForSpeed(0x0D, 10 + i);
        }
        assertEquals(ObdScheduler.SPEED_EDGES_CAP, s.speedEdges().size());
        assertTrue(s.speedEdgesDropped() > 0);
    }

    @Test public void replayIgnoraOPerfil() {
        ObdScheduler s = new ObdScheduler(true);
        s.setProfile(ObdScheduler.Profile.LOW_LOAD);
        assertEquals(ObdScheduler.Profile.BASELINE, s.profile());
    }

    // ------------------------------------------------------------------ perfil experimental (provedor, respostas lentas)

    @Test public void comCanValido010DNaoVaiAoAdaptadorEFallbackVoltaNaProximaFronteira() {
        Rig r = new Rig(true);
        r.src.cur = valid(1, 100);
        for (int i = 0; i < 4; i++) r.p.snapshot(i);
        assertEquals("CAN válido: nenhum 010D enviado", 0, r.count("010D"));
        assertTrue(r.count("010C") >= 4);
        r.src.cur = new SpeedSample(40f, false, "nwd_can", 9000, SpeedSample.State.RETAINED, 1, 0);
        r.p.snapshot(10);
        assertEquals("retido: 010D de volta já nessa passada, uma vez", 1, r.count("010D"));
        r.src.cur = valid(1, 100);
        r.p.snapshot(11);
        assertEquals("CAN voltou: sem novo 010D", 1, r.count("010D"));
        assertEquals("o log de transições tem ida e volta", 3, r.p.scheduler().speedEdges().size());
    }

    @Test public void baselineContinuaLendo010DComFonteValida() {
        Rig r = new Rig(false);
        r.src.cur = valid(1, 100);
        for (int i = 0; i < 4; i++) r.p.snapshot(i);
        assertTrue(r.count("010D") >= 4);
    }

    @Test public void respostasLentasNaoCriamStarvationDosPidsComPrazoPorIdade() {
        Rig r = new Rig(true);
        r.car.latencyMs = 800;                           // ECU lenta (campo: 400-700 ms; aqui pior caso)
        r.src.cur = valid(1, 100);
        long worst05 = 0, worst0F = 0;
        int passes = 0;
        for (int i = 0; i < 80; i++) {
            r.p.snapshot(i);
            passes++;
            if (i > 6) {
                worst05 = Math.max(worst05, r.age(0x05));
                worst0F = Math.max(worst0F, r.age(0x0F));
            }
        }
        assertEquals("rápidos nunca deslocados: 010C em toda passada", passes, r.count("010C"));
        assertEquals(passes, r.count("010B"));
        assertTrue("0105 respeita a meta de 15 s (pior " + worst05 + ")", worst05 <= 15_000);
        assertTrue("010F com prazo por idade (pior " + worst0F + ")", worst0F <= 15_000);
        assertEquals(0, r.count("010D"));
    }

    @Test public void cargaMinimaNaoEnviaMaisComandosQueOBaseline() {
        Rig low = new Rig(true), base = new Rig(false);
        low.src.cur = valid(1, 100);
        base.src.cur = valid(1, 100);
        low.car.latencyMs = base.car.latencyMs = 420;
        for (int i = 0; i < 60; i++) {
            low.p.snapshot(i);
            base.p.snapshot(i);
        }
        long tLow = low.clk.nowMs(), tBase = base.clk.nowMs();
        double rateLow = low.car.sent.size() / (double) (tLow - 1_000_000L), rateBase = base.car.sent.size() / (double) (tBase - 1_000_000L);
        assertTrue("cmd/s do perfil mínimo (" + rateLow + ") <= baseline (" + rateBase + ")", rateLow <= rateBase);
    }

    @Test public void pidSemRespostaPorIdadeNaoEMartelado() {
        Rig r = new Rig(true);
        r.car.latencyMs = 420;
        r.src.cur = valid(1, 100);
        r.p.snapshot(0);
        r.car.answers.remove("0105");                    // passa a NO DATA; ever=true, nunca silenciado
        int before = r.count("0105");
        long t0 = r.clk.nowMs();
        int i = 1;
        while (r.clk.nowMs() - t0 < 120_000) r.p.snapshot(i++);
        long span = r.clk.nowMs() - t0;
        int attempts = r.count("0105") - before;
        assertTrue("alguma tentativa", attempts >= 1);
        assertTrue("tentativas de 0105 (" + attempts + ") limitadas pelo intervalo mínimo em " + span + " ms",
                attempts <= span / ObdScheduler.AGE_RETRY_MIN_MS + 3);
    }

    @Test public void agedPidNaoQuebraOBaseline() {
        ObdScheduler s = new ObdScheduler();                // baseline
        List<Integer> due = s.nextPass(0);
        for (int pid : due) { s.attempted(pid, 0); s.onData(pid, 0); }
        assertNull(s.speedCovered());
        for (int i = 1; i < 5; i++) {
            long now = 20_000L * i;
            assertFalse("baseline: prazo por idade não existe", s.isPriority(0x05));
            s.nextPass(now);
            assertFalse(s.isPriority(0x05));
        }
    }

    /** CarSim que troca a fonte de velocidade no meio da passada (quando o ULTIMO comando enviado é {@code trigger}), uma vez. */
    private static final class FlipCar extends CarSim {
        final Src src;
        String trigger;
        SpeedSample to;
        boolean fired;
        FlipCar(FakeMono c, Src src) { super(c); this.src = src; answers.putAll(CarSim.car308(c).answers); }
        @Override protected long latency() {
            String last = sent.isEmpty() ? "" : sent.get(sent.size() - 1);
            if (!fired && trigger != null && last.equals(trigger)) {
                fired = true;
                src.cur = to;
            }
            return super.latency();
        }
    }

    private static SpeedSample retained() {
        return new SpeedSample(40f, false, "nwd_can", 9000, SpeedSample.State.RETAINED, 1, 0);
    }

    @Test public void transacaoEmCursoDe010DTerminaEASoOProximoSlotSegueOEstadoNovo() {
        FakeMono clk = new FakeMono();
        Src src = new Src();
        FlipCar car = new FlipCar(clk, src);
        car.dpnModel = true;
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
        p.setSpeedSource(src);
        p.setProfile(ObdScheduler.Profile.LOW_LOAD);
        src.cur = retained();                  // fallback: 010D é lido
        car.trigger = "010D";
        car.to = valid(1, 50);                 // a fonte vira VALID DURANTE o 010D em curso
        p.snapshot(0);
        int n = 0;
        for (String c : car.sent) if (c.equals("010D")) n++;
        assertEquals("o 010D em curso não foi cortado nem repetido", 1, n);
        boolean data = false;
        for (ObdRequestLog.Entry e : p.requestLog().snapshot()) if (e.cmd.equals("010D") && e.cls.equals("DATA")) data = true;
        assertTrue("terminou como DATA no anel", data);
        assertNotNull("e publicou no banco de sinais", p.signals().get("speed_kmh"));
        p.snapshot(1);
        n = 0;
        for (String c : car.sent) if (c.equals("010D")) n++;
        assertEquals("só o próximo slot segue o estado novo: CAN válido pula o 010D", 1, n);
    }

    @Test public void fonteQueFicaRetidaNoMeioDaPassadaReativa010DNoSlotSeguinte() {
        FakeMono clk = new FakeMono();
        Src src = new Src();
        FlipCar car = new FlipCar(clk, src);
        car.dpnModel = true;
        Obd2VehicleProvider p = new Obd2VehicleProvider(car, 100, 0, clk);
        p.setSpeedSource(src);
        p.setProfile(ObdScheduler.Profile.LOW_LOAD);
        src.cur = valid(1, 50);
        car.trigger = "010C";                  // 010C é o 1o comando da passada; 010D é o 2o
        car.to = retained();
        p.snapshot(0);
        int n = 0;
        for (String c : car.sent) if (c.equals("010D")) n++;
        assertEquals("fallback no próximo comando legal da MESMA passada", 1, n);
    }

    @Test public void connectionIdAcompanhaSocketNovoDeVerdadeEReinitNaoOAltera() {
        Rig r = new Rig(false);
        r.p.snapshot(0);
        assertEquals(1, r.p.connectionId());
        assertEquals(r.car.opens, r.p.connectionId());
        r.car.linkDown = true;
        r.p.snapshot(1);
        r.car.linkDown = false;
        r.clk.advance(600_001);
        r.p.snapshot(2);
        r.p.snapshot(3);
        assertTrue("reabriu de verdade", r.car.opens >= 2);
        assertEquals("connection_id == sockets realmente abertos", r.car.opens, r.p.connectionId());
        int id = r.p.connectionId();
        r.car.allNoData = true;                         // ECU muda: o provedor faz reinit (ATZ) sem socket novo
        for (int i = 0; i < 12 && r.p.reinitCount() == 0; i++) {
            r.p.snapshot(10 + i);
            r.clk.advance(20_000);
        }
        assertTrue("houve reinit", r.p.reinitCount() > 0);
        assertEquals("reinit não é conexão nova", id, r.p.connectionId());
        assertTrue(r.p.reinitSeq() >= 1);
    }

    @Test public void camadasEExportacaoViajamJuntas() {
        Rig r = new Rig(false);
        r.p.snapshot(0);
        ObdLayers l = r.p.layers();
        String j = r.p.exportJson("t", "c", 5L);
        assertNotNull(l);
        assertTrue(j.contains("\"level\":\"" + l.level() + "\""));
        assertTrue(j.contains("\"protocol_confirmed\":" + l.protocolConfirmed));
        List<String> cmds = new ArrayList<>();
        for (ObdRequestLog.Entry e : r.p.requestLog().snapshot()) cmds.add(e.cmd);
        assertTrue(cmds.contains("010C"));
    }
}
