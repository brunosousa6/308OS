package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.net.InetAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.os308.shell.link.LinkController.State;
import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.SimPhone;

/** C16: resposta pronta pelo enlace contra um celular SIMULADO em 127.0.0.1 (não prova o WhatsApp real: F05/F07). */
public class QuickReplyTest {
    private static LinkIdentity phoneId;
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private FakeClock clock;
    private LinkController ctl;
    private MessageInbox inbox;
    private LinkDriver driver;
    private SimPhone phone;
    private volatile int netId = 7;

    @BeforeClass public static void ids() throws Exception {
        phoneId = LinkIdentity.create("cccccccccccccccccccccccccccccccc", System.currentTimeMillis());
    }

    @Before public void setUp() {
        clock = new FakeClock();
        ctl = new LinkController(clock);
        inbox = new MessageInbox();
        driver = new LinkDriver(ctl, clock, new FilePinStore(new java.io.File(tmp.getRoot(), "link")), new LinkDriver.Net() {
            @Override public int networkId() { return netId; }
            @Override public InetAddress target() { return InetAddress.getLoopbackAddress(); }
        }, inbox, "308 OS", 4000, 6000);
    }

    @After public void tearDown() {
        driver.stop();
        if (phone != null) phone.close();
    }

    private interface Cond { boolean ok(); }

    private void await(String what, Cond c) throws Exception {
        long end = System.nanoTime() + 15_000_000_000L;
        while (System.nanoTime() < end) {
            driver.tick();
            if (c.ok()) return;
            Thread.sleep(25);
        }
        throw new AssertionError("não chegou a: " + what + " (estado " + ctl.state() + ")");
    }

    private void connectWithMessage() throws Exception {
        phone = new SimPhone(phoneId, null);
        ctl.setEnabled(true);
        ctl.setNetwork(7);
        assertTrue(ctl.requestPairing());
        await("conectado com mensagem", () -> ctl.state() == State.CONECTADO && !inbox.chats(clock.nowMs()).isEmpty());
    }

    private int replyPackets() {
        int n = 0;
        for (String l : phone.log) if (l.endsWith(KdePacket.NOTIFICATION_REPLY)) n++;
        return n;
    }

    @Test(timeout = 60000) public void toqueDuploEnviaUmaVezSo() throws Exception {
        connectWithMessage();
        String chatId = inbox.chats(clock.nowMs()).get(0).id;
        assertNotNull("há id de resposta", inbox.chats(clock.nowMs()).get(0).replyId);
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicInteger sent = new AtomicInteger(-1);
        LinkDriver.Reply first = driver.replyAsync(chatId, "Já estou chegando", ok -> { sent.set(ok ? 1 : 0); done.countDown(); });
        LinkDriver.Reply second = driver.replyAsync(chatId, "Já estou chegando", ok -> sent.set(99));   // o segundo toque
        assertEquals(LinkDriver.Reply.ENVIANDO, first);
        assertEquals("o id vale uma vez: o segundo toque não envia", LinkDriver.Reply.SEM_ID, second);
        assertTrue("o pacote saiu", done.await(10, TimeUnit.SECONDS));
        assertEquals("só 'saiu para o celular', nunca 'entregue'", 1, sent.get());
        await("celular recebeu a resposta", () -> replyPackets() >= 1);
        Thread.sleep(300);
        assertEquals("um único pacote de resposta no fio", 1, replyPackets());
        assertEquals("o id foi consumido; botões desabilitam até chegar mensagem nova", null, inbox.chats(clock.nowMs()).get(0).replyId);
    }

    @Test(timeout = 60000) public void enlaceCaiuFalhaENaoTentaDeNovoSozinho() throws Exception {
        connectWithMessage();
        String chatId = inbox.chats(clock.nowMs()).get(0).id;
        netId = 0;   // o Wi-Fi sumiu: o próximo passo do relógio derruba o enlace e a caixa é limpa
        await("enlace caiu", () -> ctl.state() != State.CONECTADO);
        assertEquals("sem enlace: falha e nada enviado", LinkDriver.Reply.SEM_ENLACE, driver.replyAsync(chatId, "Ok, combinado.", null));
        Thread.sleep(300);
        assertEquals("nenhuma nova tentativa automática", 0, replyPackets());
        assertTrue("a caixa foi limpa com o enlace", inbox.chats(clock.nowMs()).isEmpty());
    }

    @Test(timeout = 60000) public void conversaDesconhecidaNaoEnvia() throws Exception {
        connectWithMessage();
        assertEquals(LinkDriver.Reply.SEM_ID, driver.replyAsync("0|com.whatsapp|nao-existe|x|1", "Ok", null));
        Thread.sleep(200);
        assertEquals(0, replyPackets());
    }
}
