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
    /** Pneus (K13): pareamento e pressão-alvo persistidos; último instante andando. */
    static final String KEY_TYRE_SENSOR = "kit_tyre_sensor_", KEY_TYRE_PSI = "kit_tyre_psi_", KEY_TYRE_MOVED = "kit_tyre_moved";
    private final double[] tyreTargets = new double[TyreBook.Wheel.values().length];
    private long movedAt = Long.MIN_VALUE, speedAt = Long.MIN_VALUE, movedWall, movedSaved;
    private boolean fast, tyresSim;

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
        restoreTyres();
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
        if (from == link && store.accept(text, address, nowMs) == KitStore.Result.ACCEPTED) feedTyres(nowMs);
    }

    private void restoreTyres() {
        for (TyreBook.Wheel w : TyreBook.Wheel.values()) {
            String sensor = prefs.getString(KEY_TYRE_SENSOR + w.name(), "");
            if (sensor != null && !sensor.isEmpty()) tyres.pair(w, sensor);
            try {
                double psi = Double.parseDouble(prefs.getString(KEY_TYRE_PSI + w.name(), ""));
                if (tyres.target(w, psi)) tyreTargets[w.ordinal()] = psi;
            } catch (RuntimeException none) { /* sem alvo: não julga */ }
        }
        try { movedWall = movedSaved = Long.parseLong(prefs.getString(KEY_TYRE_MOVED, "")); }
        catch (RuntimeException none) { movedWall = 0; }
    }

    private void feedTyres(long nowMs) {
        for (KitSignal s : new KitSignal[] {KitSignal.KMH, KitSignal.K_KMH}) {
            KitStore.Reading r = store.read(s, nowMs);
            if (r.value != null) { noteSpeed(r.value, r.simulated); break; }
        }
        KitStore.Node can = store.node("can");
        for (KitPacket.Tyre t : store.tyres()) {
            long at = store.tyreAt(t.id);
            if (at == Long.MIN_VALUE) continue;
            if (can != null && can.simulated) tyresSim = true;
            double wallDays = (System.currentTimeMillis() - (nowMs - at)) / 86_400_000.0;
            tyres.onReading(t, at, parkedMs(at, nowMs), wallDays);
        }
    }

    /** Velocidade vista agora (kit ou app). Simulado não grava hora no aparelho. */
    public synchronized void noteSpeed(double kmh, boolean simulated) {
        speedAt = clock.nowMs();
        fast = kmh > 0;
        if (!fast) return;
        movedAt = speedAt;
        if (simulated) return;
        movedWall = System.currentTimeMillis();
        if (Math.abs(movedWall - movedSaved) >= 60_000) {
            movedSaved = movedWall;
            prefs.putString(KEY_TYRE_MOVED, Long.toString(movedWall));
        }
    }

    /** null = não sei (sem velocidade há mais de 10 s). */
    public synchronized Boolean moving(long nowMs) {
        if (movedAt != Long.MIN_VALUE && nowMs - movedAt <= 3_000) return true;   // duas fontes: andando vence o zero
        if (speedAt == Long.MIN_VALUE || nowMs - speedAt > 10_000) return null;
        return fast;
    }

    /** Instante (relógio do kit) da última vez andando; MIN_VALUE = não visto neste processo. */
    public synchronized long movedAt() { return movedAt; }

    /** Há quanto tempo o carro estava parado no instante {@code atMs}; -1 = não sei. */
    public synchronized long parkedMs(long atMs, long nowMs) {
        long p = parkedSince(atMs, nowMs);
        // "frio" só com velocidade conhecida agora: o carro pode ter andado sem ninguém ver
        return p >= TyreBook.COLD_AFTER_MS && moving(nowMs) == null ? -1 : p;
    }

    private long parkedSince(long atMs, long nowMs) {
        if (movedAt != Long.MIN_VALUE) return Math.max(0, atMs - movedAt);
        long parked = System.currentTimeMillis() - movedWall;
        if (movedWall <= 0 || parked < 0 || atMs == Long.MIN_VALUE) return -1;
        return Math.max(0, parked - (nowMs - atMs));
    }

    /** Pareia (id null = esquece) e persiste; false = o sensor já está em outra roda. */
    public synchronized boolean pairTyre(TyreBook.Wheel w, String sensorId) {
        if (!tyres.pair(w, sensorId)) return false;
        prefs.putString(KEY_TYRE_SENSOR + w.name(), sensorId == null ? "" : sensorId);
        return true;
    }

    /** Pressão certa (psi), persistida; false = fora de 15 a 60. */
    public synchronized boolean tyreTarget(TyreBook.Wheel w, double psi) {
        if (!tyres.target(w, psi)) return false;
        tyreTargets[w.ordinal()] = psi;
        prefs.putString(KEY_TYRE_PSI + w.name(), Double.toString(psi));
        return true;
    }

    /** 0 = não informada. */
    public synchronized double tyreTarget(TyreBook.Wheel w) { return tyreTargets[w.ordinal()]; }

    public synchronized boolean tyresSimulated() { return tyresSim; }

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
