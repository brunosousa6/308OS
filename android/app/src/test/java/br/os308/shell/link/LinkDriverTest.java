package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.net.InetAddress;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.os308.shell.link.LinkController.State;
import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.SimPhone;

/** C12: motor da ponte contra um celular SIMULADO em 127.0.0.1 (não prova o celular real: F05/F06). */
public class LinkDriverTest {
    private static LinkIdentity phoneId;
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private FakeClock clock;
    private LinkController ctl;
    private FilePinStore store;
    private MessageInbox inbox;
    private volatile int netId = 7;
    private LinkDriver driver;
    private SimPhone phone;

    @BeforeClass public static void ids() throws Exception {
        phoneId = LinkIdentity.create("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", System.currentTimeMillis());
    }

    @Before public void setUp() throws Exception {
        clock = new FakeClock();
        ctl = new LinkController(clock);
        store = new FilePinStore(new java.io.File(tmp.getRoot(), "link"));
        inbox = new MessageInbox();
        driver = new LinkDriver(ctl, clock, store, new LinkDriver.Net() {
            @Override public int networkId() { return netId; }
            @Override public InetAddress target() { return InetAddress.getLoopbackAddress(); }
        }, inbox, "308 OS", 4000, 6000);
    }

    @After public void tearDown() {
        driver.stop();
        if (phone != null) phone.close();
        long end = System.nanoTime() + 5_000_000_000L;
        while (hasThread("308os-link") && System.nanoTime() < end) {
            try { Thread.sleep(20); } catch (InterruptedException e) { break; }
        }
    }

    private void startPairing() {
        ctl.setEnabled(true);
        ctl.setNetwork(netId);   // o serviço faz isto no tick; aqui antes, porque o pedido de par exige Wi-Fi
        assertTrue(ctl.requestPairing());
    }

    private interface Cond { boolean ok(); }

    /** Gira o tick (como o serviço faria a cada 3 s) até a condição valer. */
    private void await(String what, Cond c) throws Exception {
        long end = System.nanoTime() + 15_000_000_000L;
        while (System.nanoTime() < end) {
            driver.tick();
            if (c.ok()) return;
            Thread.sleep(25);
        }
        throw new AssertionError("não chegou a: " + what + " (estado " + ctl.state() + ", falha " + ctl.failure() + ")");
    }

    private static boolean hasThread(String name) {
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals(name) && t.isAlive()) return true;
        return false;
    }

    @Test(timeout = 60000) public void chaveDesligadaNaoCriaThreadNemAbreSocketNemEnviaNada() throws Exception {
        phone = new SimPhone(phoneId, null);
        ctl.setPaired(true);   // até com celular pareado
        for (int i = 0; i < 20; i++) { clock.advance(5_000); driver.tick(); Thread.sleep(20); }
        assertFalse(driver.threadAlive());
        assertFalse("nenhuma thread da ponte", hasThread("308os-link"));
        assertEquals("nenhum pacote UDP saiu", 0, phone.hellos.get());
        assertEquals(State.PARADO, ctl.state());
        java.net.ServerSocket probe = new java.net.ServerSocket(PhoneLink.PORT_MIN);   // a porta nunca foi tomada
        probe.close();
    }

    @Test(timeout = 90000) public void parearReceberCairReconectarSemParearEPedirBateria() throws Exception {
        phone = new SimPhone(phoneId, null);
        phone.dropSession = 1;
        phone.pairGate = new CountDownLatch(1);   // segura o aceite para ler o código dos dois lados
        startPairing();
        await("código de pareamento", () -> ctl.pairCode().length() == 8 && !phone.lastCode.isEmpty());
        assertEquals("o código da central é o do celular", phone.lastCode, ctl.pairCode());
        assertTrue("só uma thread de enlace", hasThread("308os-link"));
        phone.pairGate.countDown();
        await("pareado (a sessão 1 cai logo depois: não dá para esperar CONECTADO)", () -> store.hasPaired() && !ctl.phoneName().isEmpty());
        assertEquals("Celular SIM", ctl.phoneName());
        assertEquals("Celular SIM", store.phoneName());
        assertEquals("identidade enviada dentro do TLS (v8)", "S1 kdeconnect.identity", phone.log.poll());

        // o celular derrubou a sessão 1 logo depois da notificação: queda, caixa limpa, espera de 2 s
        await("queda", () -> ctl.state() == State.ESPERA);
        assertTrue("a caixa some quando o enlace cai", inbox.chats(clock.nowMs()).isEmpty());
        assertEquals(LinkFailure.ENLACE_CAIU, ctl.failure());
        assertEquals(2_000, ctl.waitLeftMs());
        assertTrue("o pino continua", store.hasPaired());

        // reconexão: sem novo pareamento
        clock.advance(2_000);
        await("reconectado", () -> ctl.state() == State.CONECTADO && phone.sessions.get() == 2);
        assertEquals("o par foi pedido uma única vez", 1, phone.pairRequests.get());

        // silêncio de 60 s: a central pede a bateria, o celular responde e o enlace segue
        clock.advance(61_000);
        await("pedido de bateria recebido", () -> phone.log.contains("S2 " + LinkDriver.BATTERY_REQUEST));
        await("resposta conta como tráfego", () -> ctl.state() == State.CONECTADO);
        clock.advance(11_000);
        driver.tick();
        Thread.sleep(200);
        assertEquals("respondeu: não reconecta", State.CONECTADO, ctl.state());
        assertEquals("segue na sessão 2", 2, phone.sessions.get());
    }

    @Test(timeout = 90000) public void trocaDeRedeNoMeioDerrubaEReconectaNaHora() throws Exception {
        phone = new SimPhone(phoneId, null);
        startPairing();
        await("conectado", () -> ctl.state() == State.CONECTADO);
        assertEquals(1, phone.sessions.get());
        netId = 8;   // mudou a rede
        await("sessão nova na rede nova", () -> phone.sessions.get() == 2 && ctl.state() == State.CONECTADO);
        assertEquals("sem espera: a troca de rede zera o recuo", 0, ctl.failures());
    }

    @Test(timeout = 90000) public void semWifiAguardaEVoltandoConecta() throws Exception {
        phone = new SimPhone(phoneId, null);
        startPairing();
        await("conectado", () -> ctl.state() == State.CONECTADO);
        netId = 0;
        await("sem Wi-Fi", () -> ctl.state() == State.AGUARDANDO_WIFI);
        netId = 7;
        await("de volta", () -> ctl.state() == State.CONECTADO && phone.sessions.get() == 2);
    }

    @Test(timeout = 90000) public void desligarAChaveEncerraAThreadEOEnlace() throws Exception {
        phone = new SimPhone(phoneId, null);
        startPairing();
        await("conectado", () -> ctl.state() == State.CONECTADO);
        ctl.setEnabled(false);
        driver.tick();
        assertFalse(driver.threadAlive());
        assertTrue("caixa vazia", inbox.chats(clock.nowMs()).isEmpty());
        int hellos = phone.hellos.get();
        for (int i = 0; i < 20; i++) { clock.advance(10_000); driver.tick(); Thread.sleep(10); }
        assertEquals("não procura o celular de novo", hellos, phone.hellos.get());
        assertFalse(hasThread("308os-link"));
    }

    @Test(timeout = 90000) public void esquecerApagaPinoNomeEMensagensEAvisaOCelular() throws Exception {
        phone = new SimPhone(phoneId, null);
        startPairing();
        await("conectado com mensagem", () -> ctl.state() == State.CONECTADO && !inbox.chats(clock.nowMs()).isEmpty());
        List<MessageInbox.Chat> chats = inbox.chats(clock.nowMs());
        assertEquals(LinkTestKit.SIM_TITLE, chats.get(0).title);   // dado fictício SIMULADO
        driver.forgetNow();
        assertFalse(store.hasPaired());
        assertEquals("", store.phoneName());
        assertEquals("", ctl.phoneName());
        assertTrue(inbox.chats(clock.nowMs()).isEmpty());
        assertFalse(ctl.paired());
        await("celular avisado do fim do par", () -> phone.log.contains("S1 kdeconnect.pair false"));
        await("parado", () -> ctl.state() == State.PARADO);
        int hellos = phone.hellos.get();
        for (int i = 0; i < 15; i++) { clock.advance(10_000); driver.tick(); Thread.sleep(10); }
        assertEquals("esquecido: não reconecta", hellos, phone.hellos.get());
        assertNull(store.pinned("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"));
    }

    @Test(timeout = 60000) public void celularRecusaOParNaoFicaPareadoNemRepete() throws Exception {
        phone = new SimPhone(phoneId, null);
        phone.acceptPair = false;
        startPairing();
        await("falha do par", () -> ctl.failure() == LinkFailure.PAREAMENTO_RECUSADO && ctl.state() == State.PARADO);
        assertFalse(store.hasPaired());
        int hellos = phone.hellos.get();
        for (int i = 0; i < 10; i++) { clock.advance(60_000); driver.tick(); Thread.sleep(10); }
        assertEquals("uma tentativa por pedido", hellos, phone.hellos.get());
    }

    @Test public void gatewayDoDhcpEEnderecoComPrimeiroOctetoNoByteMenosSignificativo() {
        int g = (1 << 24) | (43 << 16) | (168 << 8) | 192;   // 192.168.43.1 como o WifiManager entrega
        assertEquals("192.168.43.1", LinkDriver.gatewayAddress(g).getHostAddress());
        assertNull("0 = sem gateway", LinkDriver.gatewayAddress(0));
        assertNotNull(LinkDriver.gatewayAddress(0xFFFFFFFF));
    }
}
