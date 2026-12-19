package br.os308.shell.link;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import br.os308.shell.vehicle.MonoClock;

/**
 * Executa as decisões do {@link LinkController} (C12). Puro Java (a rede Wi-Fi entra pela interface {@link Net}), então a JVM
 * testa com um celular simulado.
 *
 * <p>Threads: UMA thread permanente de enlace ({@code 308os-link}, criada só com a função ligada) que bloqueia em
 * {@link PhoneLink#run}; o {@link #tick()} roda na thread que o chamar (o serviço usa a principal, a cada poucos segundos) e
 * NUNCA faz rede: o que exige escrita ou fechamento de socket (pedir bateria, fechar, desfazer o par) sai por uma thread curta
 * que termina logo. Com a função desligada: zero thread e zero socket.
 *
 * <p>Privacidade: nada de nome, título ou texto vai para log; as mensagens só passam pelo {@link MessageInbox} em memória, que é
 * limpo quando o enlace cai, ao desligar e ao esquecer o celular.
 */
public final class LinkDriver {
    /** Rede atual. */
    public interface Net {
        /** Identificador estável da rede Wi-Fi atual; 0 = sem Wi-Fi. */
        int networkId();

        /** Endereço do celular (no hotspot, o gateway); null se não houver. */
        InetAddress target();
    }

    /** Pedido de bateria: o celular responde com um pacote e isso prova que o enlace vive. NÃO VERIFICADO no celular real (F05). */
    static final String BATTERY_REQUEST = "kdeconnect.battery.request";
    static final int WAIT_MS = 20_000, WAIT_PAIR_MS = 40_000;

    private final LinkController ctl;
    private final MonoClock clock;
    private final FilePinStore store;
    private final Net net;
    private final MessageInbox inbox;
    private final String deviceName;
    private final int waitMs, waitPairMs;

    private final BlockingQueue<Boolean> jobs = new LinkedBlockingQueue<>();
    private Thread worker;
    private volatile PhoneLink link;
    private volatile boolean stopped;
    private volatile int forgetEpoch;
    private volatile int testResult;   // 0 nada, 1 enviado ao celular, 2 falhou
    private volatile PhoneStatusModel status;

    public LinkDriver(LinkController ctl, MonoClock clock, FilePinStore store, Net net, MessageInbox inbox, String deviceName) {
        this(ctl, clock, store, net, inbox, deviceName, WAIT_MS, WAIT_PAIR_MS);
    }

    LinkDriver(LinkController ctl, MonoClock clock, FilePinStore store, Net net, MessageInbox inbox, String deviceName, int waitMs, int waitPairMs) {
        this.ctl = ctl; this.clock = clock; this.store = store; this.net = net; this.inbox = inbox; this.deviceName = deviceName;
        this.waitMs = waitMs; this.waitPairMs = waitPairMs;
    }

    // ---- ciclo de vida ----

    /** Cria a thread de enlace, só se a função estiver ligada. Idempotente. */
    public synchronized void start() {
        if (worker != null || !ctl.enabled()) return;
        stopped = false;
        worker = new Thread(this::loop, "308os-link");
        worker.setDaemon(true);
        worker.start();
    }

    /** Derruba o enlace e encerra a thread. Seguro de qualquer thread (o fechamento do socket sai por thread curta). */
    public synchronized void stop() {
        stopped = true;
        closeAsync(link);
        jobs.clear();
        Thread w = worker;
        worker = null;
        if (w != null) w.interrupt();
        ctl.abortSession();
        inbox.clear();
        PhoneStatusModel st = status;
        if (st != null) st.clear();
    }

    public synchronized boolean threadAlive() { return worker != null && worker.isAlive(); }

    /** Um passo de decisão. Barato; sem rede. */
    public void tick() {
        if (!ctl.enabled()) { if (threadAlive()) stop(); return; }
        ctl.setNetwork(net.networkId());
        start();
        switch (ctl.tick()) {
            case CONECTAR: jobs.offer(ctl.sessionPairing()); break;
            case PEDIR_BATERIA: pingAsync(link); break;
            case FECHAR: closeAsync(link); break;
            default: break;
        }
    }

    // ---- ações do usuário ----

    /** Esquecer o celular na hora: pino, nome e mensagens somem; o celular é avisado se houver enlace. */
    public void forgetNow() {
        forgetEpoch++;
        store.forgetAll();
        inbox.clear();
        PhoneStatusModel st = status;
        if (st != null) st.clear();
        ctl.forget();
        PhoneLink l = link;
        if (l != null) unpairAndClose(l);
    }

    /** "Fazer tocar": true = pedido despachado (o resultado fica em {@link #testResult()}); false = sem enlace pareado agora. */
    public boolean ringAsync() {
        final PhoneLink l = link;
        if (l == null || !l.paired()) return false;
        testResult = 0;
        Thread t = new Thread(() -> testResult = l.ring() ? 1 : 2, "308os-link-ring");
        t.setDaemon(true);
        t.start();
        return true;
    }

    public int testResult() { return testResult; }

    /** Resultado do pedido de resposta pronta (C16). */
    public enum Reply { SEM_ENLACE, SEM_ID, ENVIANDO }

    /** Quem quer saber se o pacote da resposta saiu. Roda na thread curta de envio, nunca na principal. */
    public interface ReplyCallback { void done(boolean sent); }

    /**
     * Resposta pronta (C16). O identificador de resposta vale UMA vez: é consumido aqui, então um segundo toque não envia nada
     * ({@link Reply#SEM_ID}). Sem enlace pareado agora, nada é consumido nem enviado ({@link Reply#SEM_ENLACE}). Sem nova
     * tentativa automática: se o pacote não sai, {@code cb.done(false)} e o usuário decide. "Enviado" só quer dizer que o pacote
     * saiu para o celular: o protocolo NÃO confirma que o WhatsApp entregou. O texto nunca vai para log.
     */
    public Reply replyAsync(String chatId, final String text, final ReplyCallback cb) {
        final PhoneLink l = link;
        if (l == null || !l.paired()) return Reply.SEM_ENLACE;
        final String replyId = inbox.takeReplyId(chatId);
        if (replyId == null) return Reply.SEM_ID;
        Thread t = new Thread(() -> {
            boolean sent = l.reply(replyId, text);
            if (cb != null) cb.done(sent);
        }, "308os-link-reply");
        t.setDaemon(true);
        t.start();
        return Reply.ENVIANDO;
    }

    /** Estado do celular (bateria) alimentado pelos pacotes; opcional. Chamar antes de {@link #start()}. */
    public void attachStatus(PhoneStatusModel s) { status = s; }

    // ---- thread de enlace ----

    private void loop() {
        try {
            ctl.setPaired(store.hasPaired());
            ctl.setPhoneName(store.phoneName());
            while (!stopped) {
                boolean pairing = jobs.take();
                if (stopped) break;
                session(pairing);
            }
        } catch (InterruptedException ended) { /* parada pedida */ }
    }

    private void session(boolean pairing) {
        final int epoch = forgetEpoch;
        Throwable err = null;
        PhoneLink l = null;
        try {
            LinkIdentity id = store.identity(System.currentTimeMillis());
            l = new PhoneLink(id, deviceName, store);
            link = l;
            InetAddress target = net.target();
            if (target == null) throw new IOException("celular não respondeu");
            l.run(target, pairing ? waitPairMs : waitMs, pairing, new PhoneLink.Listener() {
                @Override public void onPairCode(String code) { ctl.onPairCode(code); }

                @Override public void onPaired(String phoneName) {
                    store.setPhoneName(phoneName);
                    ctl.setPaired(true);
                    ctl.onConnected(phoneName);
                }

                @Override public void onPacket(KdePacket p) {
                    ctl.onPacket();
                    inbox.accept(p, clock.nowMs());
                    PhoneStatusModel st = status;
                    if (st != null) st.accept(p, clock.nowMs());
                }
            });
        } catch (Throwable e) {   // inclui IllegalStateException (relógio) e erros de TLS: tudo vira LinkFailure
            err = e;
        } finally {
            link = null;
            if (l != null) l.close();
            inbox.clear();   // some ao cair o enlace
            PhoneStatusModel st = status;
            if (st != null) st.clear();
        }
        if (epoch != forgetEpoch) store.forgetAll();   // esquecer no meio de um pareamento: o pino gravado depois não vale
        ctl.setPaired(store.hasPaired() && epoch == forgetEpoch);
        if (!store.hasPaired()) ctl.setPhoneName("");
        ctl.onEnded(err);
    }

    // ---- threads curtas de rede ----

    private static void closeAsync(final PhoneLink l) {
        if (l == null) return;
        Thread t = new Thread(l::close, "308os-link-close");
        t.setDaemon(true);
        t.start();
    }

    private static void pingAsync(final PhoneLink l) {
        if (l == null) return;
        Thread t = new Thread(() -> {
            try { l.send(new KdePacket(BATTERY_REQUEST).put("request", true)); } catch (IOException e) { l.close(); }
        }, "308os-link-ping");
        t.setDaemon(true);
        t.start();
    }

    private static void unpairAndClose(final PhoneLink l) {
        Thread t = new Thread(() -> {
            try { l.send(new KdePacket(KdePacket.PAIR).put("pair", false)); } catch (IOException ignored) { /* já caiu */ }
            l.close();
        }, "308os-link-unpair");
        t.setDaemon(true);
        t.start();
    }

    // ---- utilitário ----

    /** {@code WifiManager.getDhcpInfo().gateway}: inteiro com o primeiro octeto no byte menos significativo. */
    public static InetAddress gatewayAddress(int gateway) {
        if (gateway == 0) return null;
        byte[] b = {(byte) gateway, (byte) (gateway >> 8), (byte) (gateway >> 16), (byte) (gateway >> 24)};
        try { return InetAddress.getByAddress(b); } catch (UnknownHostException impossible) { return null; }
    }
}
