package br.os308.shell.kit;

import android.content.Context;

import br.os308.shell.BuildConfig;
import br.os308.shell.core.KeyValueStore;
import br.os308.shell.core.Prefs;
import br.os308.shell.vehicle.MonoClock;

/**
 * Dono do kit no processo: {@link KitStore}, {@link KitGate}, {@link TyreBook} e a escuta ({@link KitLink}). Com a chave
 * ligada há uma thread daemon e uma porta; desligada, nenhuma thread e nenhum soquete. Só escuta: nada vai para o carro.
 */
public final class KitHub {
    public static final String KEY_ENABLED = "kit_enabled", KEY_HOST = "kit_host",
            KEY_ID_PREFIX = "kit_id_", KEY_ON_PREFIX = "kit_on_";
    private static final String[] NODES = {"can", "radar_t", "radar_f", "ar"};

    /** Escuta em andamento; nos testes é falsa. */
    interface Link extends Runnable {
        void close();
        String lastError();
    }

    interface LinkFactory {
        Link create(String host, KitLink.Sink sink, KitLink.Clock clock);
    }

    private static final LinkFactory UDP = new LinkFactory() {
        @Override public Link create(String host, KitLink.Sink sink, KitLink.Clock clock) {
            final KitLink k = new KitLink(host, KitLink.PORT, sink, clock);
            return new Link() {
                @Override public void run() { k.run(); }
                @Override public void close() { k.close(); }
                @Override public String lastError() { return k.lastError(); }
            };
        }
    };

    private static KitHub instance;

    private final KeyValueStore.Writable prefs;
    private final LinkFactory factory;
    private final MonoClock clock;
    private final KitStore store;
    private final KitGate gate;
    private final TyreBook tyres = new TyreBook();
    private volatile Link link;
    private String host = "";

    public static boolean enabled(KeyValueStore s) { return s.getBool(KEY_ENABLED, Prefs.FACTORY_ON); }

    public static synchronized KitHub get(Context c) {
        if (instance == null) {
            instance = new KitHub(new Prefs(c.getApplicationContext()), UDP, MonoClock.ELAPSED, BuildConfig.SIM_PANEL);
        }
        return instance;
    }

    /** null se nunca criado. */
    public static synchronized KitHub peek() { return instance; }

    KitHub(KeyValueStore.Writable prefs, LinkFactory factory, MonoClock clock, boolean acceptSim) {
        this.prefs = prefs;
        this.factory = factory;
        this.clock = clock;
        this.store = new KitStore(acceptSim);
        this.gate = new KitGate(store);
        for (String node : NODES) {
            String id = prefs.getString(KEY_ID_PREFIX + node, "");
            if (id != null && !id.isEmpty()) store.allow(node, id);
        }
        for (KitSignal s : KitSignal.values()) gate.restore(s, prefs.getString(KEY_ON_PREFIX + s.key, ""));
    }

    /** Relê a chave e o endereço e sobe ou desce. Idempotente; não espera a thread, então não trava a tela. */
    public synchronized void refresh() {
        boolean on = enabled(prefs);
        String wanted = prefs.getString(KEY_HOST, "");
        wanted = wanted == null ? "" : wanted.trim();
        if (link != null && (!on || !wanted.equals(host))) stop();
        if (on && link == null) start(wanted);
    }

    private void start(String wanted) {
        host = wanted;
        final Link[] self = new Link[1];
        KitLink.Sink sink = new KitLink.Sink() {
            @Override public void onPacket(String text, String address, long nowMs) { receive(self[0], text, address, nowMs); }
        };
        KitLink.Clock time = new KitLink.Clock() {
            @Override public long nowMs() { return clock.nowMs(); }
        };
        self[0] = factory.create(wanted, sink, time);
        link = self[0];
        Thread t = new Thread(link, "kit-link");
        t.setDaemon(true);
        t.start();
    }

    /** Pacote de uma escuta já fechada é descartado, para não repor dado depois de desligar. */
    private synchronized void receive(Link from, String text, String address, long nowMs) {
        if (from == link) store.accept(text, address, nowMs);
    }

    private void stop() {
        link.close();
        link = null;
        for (String node : NODES) {                 // desautorizar e autorizar de novo apaga o que era do módulo
            String id = store.allowedId(node);
            if (id != null) { store.allow(node, null); store.allow(node, id); }
        }
    }

    public boolean running() { return link != null; }

    public KitStore store() { return store; }

    public KitGate gate() { return gate; }

    public TyreBook tyres() { return tyres; }

    /** Grava o aparelho autorizado do módulo; id null ou vazio desautoriza. */
    public synchronized void authorize(String node, String id) {
        String clean = id == null || id.isEmpty() ? null : id;
        prefs.putString(KEY_ID_PREFIX + node, clean == null ? "" : clean);
        store.allow(node, clean);
    }

    /** Motivo curto da última falha de rede; vazio = sem falha ou desligado. */
    public String lastError() {
        Link l = link;
        return l == null ? "" : l.lastError();
    }
}
