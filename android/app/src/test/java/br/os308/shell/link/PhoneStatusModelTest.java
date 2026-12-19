package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.InetAddress;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.os308.shell.link.LinkController.State;
import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.SimPhone;

/** C17: bateria do celular e "celular esquecido". Dados SIMULADOS; o celular real só no F05/F08. */
public class PhoneStatusModelTest {
    private static final long T0 = 1_000_000L, MIN = 60_000L;

    private static KdePacket battery(int pct, boolean charging) {
        return new KdePacket(KdePacket.BATTERY).put("currentCharge", pct).put("isCharging", charging).put("thresholdEvent", 0);
    }

    // ---- bateria ----

    @Test public void semDadoOuComAChaveDesligadaNaoMostraNada() {
        PhoneStatusModel m = new PhoneStatusModel();
        assertFalse(m.chip(T0, true).visible);
        m.accept(battery(64, false), T0);
        assertTrue(m.chip(T0, true).visible);
        assertFalse("chave desligada: invisível", m.chip(T0, false).visible);
    }

    @Test public void mostraPorcentagemCargaEIdadeDoDado() {
        PhoneStatusModel m = new PhoneStatusModel();
        m.accept(battery(64, false), T0);
        assertEquals("Celular 64%", m.chip(T0 + 30_000, true).text);
        assertEquals("Celular 64% · 3 min", m.chip(T0 + 3 * MIN + 5_000, true).text);
        m.accept(battery(65, true), T0 + 4 * MIN);
        assertEquals("Celular 65% · carga", m.chip(T0 + 4 * MIN, true).text);
        assertFalse("não inventa 4G nem sinal", m.chip(T0 + 4 * MIN, true).text.contains("4G"));
    }

    @Test public void dadoComMaisDeCincoMinutosFicaAtenuado() {
        PhoneStatusModel m = new PhoneStatusModel();
        m.accept(battery(80, false), T0);
        assertFalse(m.chip(T0 + 5 * MIN, true).dim);
        PhoneStatusModel.Chip old = m.chip(T0 + 5 * MIN + 1, true);
        assertTrue("passou de 5 min: atenuado", old.dim);
        assertTrue("ainda visível, com a idade", old.visible && old.text.contains("5 min"));
    }

    @Test public void dadoComMaisDeUmaHoraSomeEHoraVirouHoras() {
        PhoneStatusModel m = new PhoneStatusModel();
        m.accept(battery(80, false), T0);
        assertEquals("Celular 80% · 1 h", m.chip(T0 + 60 * MIN, true).text);
        assertTrue(m.chip(T0 + 60 * MIN, true).visible);
        assertFalse("mais de 1 h: some, não mostra número velho como atual", m.chip(T0 + 60 * MIN + 1, true).visible);
        assertEquals("", PhoneStatusModel.ageText(59_999));
        assertEquals("1 min", PhoneStatusModel.ageText(60_000));
        assertEquals("59 min", PhoneStatusModel.ageText(59 * MIN + 59_000));
        assertEquals("2 h", PhoneStatusModel.ageText(2 * 60 * MIN + 5));
    }

    @Test public void ignoraPacoteQueNaoEBateriaEValorInvalido() {
        PhoneStatusModel m = new PhoneStatusModel();
        m.accept(new KdePacket(KdePacket.NOTIFICATION).put("currentCharge", 50), T0);
        assertFalse(m.hasData());
        m.accept(battery(120, false), T0);
        m.accept(battery(-5, false), T0);
        assertFalse("fora de 0..100 é descartado", m.hasData());
        m.accept(battery(70, false), T0);
        m.accept(battery(300, true), T0 + 10);
        assertEquals("o valor inválido não apaga o bom", "Celular 70%", m.chip(T0 + 10, true).text);
        m.accept(null, T0);
    }

    @Test public void limparApagaTudo() {
        PhoneStatusModel m = new PhoneStatusModel();
        m.accept(battery(64, true), T0);
        m.clear();
        assertFalse(m.hasData());
        assertFalse(m.chip(T0, true).visible);
    }

    // ---- celular esquecido ----

    @Test public void disparaUmaVezDoLigadoParaODesligadoComCelularConectado() {
        PhoneStatusModel.AccWatch w = new PhoneStatusModel.AccWatch();
        assertFalse(w.evaluate(Boolean.TRUE, true, true, T0));
        assertFalse(w.evaluate(Boolean.TRUE, true, true, T0 + 1_000));
        assertTrue("ligado -> desligado, conectado, função ligada", w.evaluate(Boolean.FALSE, true, true, T0 + 2_000));
        assertTrue(w.active(T0 + 2_001));
        assertTrue(w.active(T0 + 2_000 + PhoneStatusModel.ALERT_MS - 1));
        assertFalse("avisa por 10 s", w.active(T0 + 2_000 + PhoneStatusModel.ALERT_MS));
        assertFalse("outro desligado seguido não repete", w.evaluate(Boolean.FALSE, true, true, T0 + 3_000));
        w.evaluate(Boolean.TRUE, true, true, T0 + 20_000);
        assertTrue("ligou de novo e desligou: avisa de novo", w.evaluate(Boolean.FALSE, true, true, T0 + 21_000));
    }

    @Test public void nuloNuncaContaComoDesligadoENemSemUmLigadoVistoAntes() {
        PhoneStatusModel.AccWatch w = new PhoneStatusModel.AccWatch();
        assertFalse("desligado sem ter visto ligado: nada", w.evaluate(Boolean.FALSE, true, true, T0));
        assertFalse(w.evaluate(null, true, true, T0 + 1_000));
        w.evaluate(Boolean.TRUE, true, true, T0 + 2_000);
        assertFalse("dado ausente não é desligado", w.evaluate(null, true, true, T0 + 3_000));
        assertFalse(w.active(T0 + 3_000));
    }

    @Test public void ligadoVelhoDemaisNaoValeComoPrefixoDoDesligar() {
        PhoneStatusModel.AccWatch w = new PhoneStatusModel.AccWatch();
        w.evaluate(Boolean.TRUE, true, true, T0);
        assertFalse(w.evaluate(Boolean.FALSE, true, true, T0 + PhoneStatusModel.ACC_TRUE_MAX_AGE_MS + 1));
        w.evaluate(Boolean.TRUE, true, true, T0 + 100_000);
        assertTrue(w.evaluate(Boolean.FALSE, true, true, T0 + 100_000 + PhoneStatusModel.ACC_TRUE_MAX_AGE_MS));
    }

    @Test public void semEnlaceOuComAFuncaoDesligadaNaoAvisa() {
        PhoneStatusModel.AccWatch w = new PhoneStatusModel.AccWatch();
        w.evaluate(Boolean.TRUE, true, true, T0);
        assertFalse("celular não conectado", w.evaluate(Boolean.FALSE, false, true, T0 + 1_000));
        w.evaluate(Boolean.TRUE, true, false, T0 + 2_000);
        assertFalse("opção desligada de fábrica", w.evaluate(Boolean.FALSE, true, false, T0 + 3_000));
        assertFalse(w.active(T0 + 3_000));
    }

    @Test public void gatilhoDoAccFicaTravadoAteOF08() {
        assertFalse("ACC=0 não foi comprovado no carro: gatilho travado por constante", PhoneStatusModel.ACC_OFF_PROVEN);
        PhoneStatusModel m = new PhoneStatusModel();
        m.accWatch().onAcc(Boolean.TRUE, true, true, T0);
        assertFalse("travado: o caminho público nunca dispara", m.accWatch().onAcc(Boolean.FALSE, true, true, T0 + 1_000));
        assertFalse(m.accWatch().active(T0 + 1_001));
    }

    @Test public void tocarNoAvisoOEncerra() {
        PhoneStatusModel.AccWatch w = new PhoneStatusModel.AccWatch();
        w.evaluate(Boolean.TRUE, true, true, T0);
        assertTrue(w.evaluate(Boolean.FALSE, true, true, T0 + 1_000));
        w.dismiss();
        assertFalse(w.active(T0 + 1_001));
    }

    @Test public void opcoesDaPonteNascemDesligadas() {
        LinkTestKit.MapStore s = new LinkTestKit.MapStore();
        assertFalse("avisar celular esquecido: desligado de fábrica", PhoneScreenModel.forgottenAlert(s));
        assertFalse("chave geral: desligada de fábrica", br.os308.shell.core.Prefs.phoneLinkEnabled(s));
    }

    // ---- a bateria pelo enlace, contra o celular SIMULADO ----

    public static class ViaEnlace {
        private static LinkIdentity phoneId;
        @Rule public TemporaryFolder tmp = new TemporaryFolder();
        private FakeClock clock;
        private LinkController ctl;
        private LinkDriver driver;
        private SimPhone phone;
        private final PhoneStatusModel status = new PhoneStatusModel();

        @BeforeClass public static void ids() throws Exception {
            phoneId = LinkIdentity.create("dddddddddddddddddddddddddddddddd", System.currentTimeMillis());
        }

        @Before public void setUp() {
            clock = new FakeClock();
            ctl = new LinkController(clock);
            driver = new LinkDriver(ctl, clock, new FilePinStore(new java.io.File(tmp.getRoot(), "link")), new LinkDriver.Net() {
                @Override public int networkId() { return 7; }
                @Override public InetAddress target() { return InetAddress.getLoopbackAddress(); }
            }, new MessageInbox(), "308 OS", 4000, 6000);
            driver.attachStatus(status);
        }

        @After public void tearDown() {
            driver.stop();
            if (phone != null) phone.close();
        }

        private void spin(long ms) throws Exception {
            long end = System.nanoTime() + ms * 1_000_000L;
            while (System.nanoTime() < end) { driver.tick(); Thread.sleep(25); }
        }

        @Test(timeout = 60000) public void bateriaDoCelularChegaPeloPedidoDeSilencioEApagaAoCair() throws Exception {
            phone = new SimPhone(phoneId, null);
            ctl.setEnabled(true);
            ctl.setNetwork(7);
            assertTrue(ctl.requestPairing());
            long end = System.nanoTime() + 15_000_000_000L;
            while (ctl.state() != State.CONECTADO && System.nanoTime() < end) { driver.tick(); Thread.sleep(25); }
            assertEquals(State.CONECTADO, ctl.state());
            assertFalse("antes do pedido não há dado", status.hasData());
            clock.advance(61_000);   // silêncio de 60 s: a central pede a bateria e o celular simulado responde 80%
            end = System.nanoTime() + 15_000_000_000L;
            while (!status.hasData() && System.nanoTime() < end) { driver.tick(); Thread.sleep(25); }
            assertTrue(status.hasData());
            assertEquals("Celular 80%", status.chip(clock.nowMs(), true).text);
            driver.stop();   // desligar a ponte: nenhum dado do celular fica
            assertFalse(status.hasData());
            assertFalse(status.chip(clock.nowMs(), true).visible);
        }
    }
}
