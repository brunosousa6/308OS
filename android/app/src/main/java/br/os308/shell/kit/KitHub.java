package br.os308.shell.kit;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import br.os308.shell.BuildConfig;
import br.os308.shell.core.KeyValueStore;
import br.os308.shell.core.Prefs;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.diagnostics.IncidentTrigger;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.TcpTransport;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;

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

    /** K10: o que o hub precisa do Android para trocar a rota do OBD; nos testes é falso. Tudo na thread da tela. */
    interface Obd {
        void reload();
        void postTick(Runnable tick, long ms);
        void cancelTick(Runnable tick);
    }

    /** K11: para onde vão os incidentes; nos testes é uma lista. */
    interface Incidents {
        void fire(IncidentTrigger trigger, String payload);
    }

    private static Obd android() {
        final Handler main = new Handler(Looper.getMainLooper());
        return new Obd() {
            @Override public void reload() { VehicleApi.get().reloadObd(); }
            @Override public void postTick(Runnable tick, long ms) { main.postDelayed(tick, ms); }
            @Override public void cancelTick(Runnable tick) { main.removeCallbacks(tick); }
        };
    }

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
            instance.obd = android();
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
        reloadPending = restoreObdPrefs(prefs);   // K10: processo novo começa no Bluetooth
    }

    /** Relê a chave e o endereço e sobe ou desce. Idempotente; não espera a thread, então não trava a tela. */
    public void refresh() {
        applySettings();
        tick();   // fora do monitor: pode recarregar o OBD
    }

    private synchronized void applySettings() {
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
        Arrays.fill(armed, false);                  // desligar não é módulo calado
        for (String node : NODES) {                 // desautorizar e autorizar de novo apaga o que era do módulo
            String id = store.allowedId(node);
            if (id != null) { store.allow(node, null); store.allow(node, id); }
        }
    }

    public boolean running() { return link != null; }

    // ---- K09: comparar, sobrepor e ligar um sinal por vez

    /** Referência de velocidade e rotação só vale se for de agora. */
    static final long REF_FRESH_MS = 2_000;
    private static final long OBSERVE_MS = 1_000, TANK_MS = 60_000;
    private long observedAt = Long.MIN_VALUE;
    private volatile Drop lastDrop;

    /** Sinal ligado que divergiu e voltou sozinho para a sombra, com os valores do momento. */
    public static final class Drop {
        public final KitSignal signal;
        public final Double kit, reference;
        public final long atMs;
        Drop(KitSignal signal, Double kit, Double reference, long atMs) {
            this.signal = signal;
            this.kit = kit;
            this.reference = reference;
            this.atMs = atMs;
        }
    }

    /** Última queda sozinha neste processo; null = nenhuma. */
    public Drop lastDrop() { return lastDrop; }

    /**
     * Chamado em TODA leitura do CAN, com o snapshot recém-montado. A comparação vem ANTES da sobreposição: depois dela o kit
     * seria comparado com ele mesmo. Escuta desligada: devolve o mesmo objeto, intocado.
     */
    public VehicleSnapshot merge(VehicleSnapshot can, VehicleSnapshot obd, long nowMs, long obdNowMs) {
        if (!running()) return can;
        noteAcc(can, obd, nowMs);
        observe(can, obd, nowMs, obdNowMs);
        KitOverlay.apply(can, gate, store, nowMs);
        return can;
    }

    /** No máximo uma vez por segundo, mesmo com leituras a 4 Hz e avisos de ré. */
    private synchronized void observe(VehicleSnapshot can, VehicleSnapshot obd, long nowMs, long obdNowMs) {
        if (observedAt != Long.MIN_VALUE && nowMs - observedAt < OBSERVE_MS) return;
        observedAt = nowMs;
        for (KitSignal s : KitSignal.values()) {
            if (s.net == KitSignal.Net.K || s.target == null) continue;
            Double ref = reference(s, can, obd, obdNowMs);
            Double kit = store.read(s, nowMs).value;
            if (!gate.observe(s, ref, nowMs)) continue;
            prefs.putString(KEY_ON_PREFIX + s.key, "");
            lastDrop = new Drop(s, kit, ref, nowMs);
            incidents.fire(IncidentTrigger.KIT_DIVERGED,   // observe() só diz true na queda: já é a borda
                    payload(s.net == KitSignal.Net.AR ? "ar" : "can", s.key, kit, ref));
        }
    }

    /**
     * Valor da fonte de hoje para comparar, ou null se ausente, vencido, simulado ou vindo do próprio kit. Velocidade e
     * rotação: OBD com menos de 2 s; na falta, CAN com observação nova. Os outros: CAN e depois OBD. Porta e ré chegam só na
     * mudança e a NWD as mantém: para sim/não, valor mantido vale (sem isso as trocas nunca seriam contadas).
     */
    public static Double reference(KitSignal s, VehicleSnapshot can, VehicleSnapshot obd, long obdNowMs) {
        return today(s, can != null && can.simulated ? null : can, obd != null && obd.simulated ? null : obd, obdNowMs);
    }

    /** Mesma regra, só para a TELA: aceita fonte simulada (quem mostra marca SIMULADO). Nunca usar para comparar. */
    public static Double today(KitSignal s, VehicleSnapshot can, VehicleSnapshot obd, long obdNowMs) {
        boolean motion = s.target != null && (s.target.equals("speed_kmh") || s.target.equals("rpm"));
        Double first = motion ? fromObd(s, obd, obdNowMs) : fromCan(s, can);
        return first != null ? first : motion ? fromCan(s, can) : fromObd(s, obd, obdNowMs);
    }

    private static Double fromObd(KitSignal s, VehicleSnapshot obd, long obdNowMs) {
        Double v = usable(s, obd);
        VehicleSnapshot.Signal g = v == null ? null : obd.signals.get(s.target);
        if (g == null || g.state != SignalBank.State.LIVE) return null;
        long age = obdNowMs - g.lastValidAtElapsed;      // a idade gravada no sinal está parada desde a montagem
        long limit = s.target.equals("speed_kmh") || s.target.equals("rpm") ? REF_FRESH_MS : g.limitMs;
        return age < 0 || age >= limit ? null : v;
    }

    private static Double fromCan(KitSignal s, VehicleSnapshot can) {
        Double v = usable(s, can);
        if (v == null) return null;
        if (s.target.equals("speed_kmh")) {
            VehicleSnapshot.Signal g = can.carSignals.get(s.target);
            return g != null && g.state == SignalBank.State.LIVE && g.ageMs >= 0 && g.ageMs < REF_FRESH_MS ? v : null;
        }
        VehicleSnapshot.Evidence e = can.evidence.get(s.target);
        if (s.target.equals("rpm")) return e != null && !e.held && e.ageMs >= 0 && e.ageMs < REF_FRESH_MS ? v : null;
        return e != null && e.held && !s.bool() ? null : v;
    }

    private static Double usable(KitSignal s, VehicleSnapshot v) {
        String id = s.target;
        if (v == null || id == null || v.stale.contains(id) || v.unavailable.contains(id) || v.noData.contains(id)
                || v.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return null;
        VehicleSnapshot.Evidence e = v.evidence.get(id);
        return e != null && KitOverlay.ORIGIN.equals(e.origin) ? null : field(v, id);
    }

    /** Campo do snapshot pelo id do sinal; null = sem valor ou sem campo. */
    public static Double field(VehicleSnapshot v, String id) {
        switch (id) {
            case "speed_kmh": return num(v.speedKmh);
            case "rpm": return num(v.rpm);
            case "reverse": return flag(v.reverse);
            case "fuel_level_pct": return num(v.fuelLevelPct);
            case "range_km": return num(v.rangeKm);
            case "odometer_km": return num(v.odometerKm);
            case "outside_temp_c": return num(v.outsideTempC);
            case "coolant_temp_c": return num(v.coolantTempC);
            case "instant_consumption_l100": return num(v.instantConsumptionL100);
            case "doors.front_left": return flag(v.doors.frontLeft);
            case "doors.front_right": return flag(v.doors.frontRight);
            case "doors.rear_left": return flag(v.doors.rearLeft);
            case "doors.rear_right": return flag(v.doors.rearRight);
            case "doors.trunk": return flag(v.doors.trunk);
            case "battery_v": return num(v.batteryV);
            case "intake_temp_c": return num(v.intakeTempC);
            case "engine_load_pct": return num(v.engineLoadPct);
            case "fuel_trim_short_pct": return num(v.fuelTrimShortPct);
            case "fuel_trim_long_pct": return num(v.fuelTrimLongPct);
            case "map_kpa": return num(v.mapKpa);
            case "timing_advance_deg": return num(v.timingAdvanceDeg);
            case "throttle_pct": return num(v.throttlePct);
            default: return null;
        }
    }

    private static Double num(Float f) { return f == null ? null : (double) f; }

    private static Double flag(Boolean b) { return b == null ? null : b ? 1.0 : 0.0; }

    /** Pedido do Bruno, com o carro parado (quem chama confere). Só grava se o {@link KitGate} aceitar. */
    public synchronized KitGate.Answer turnOn(KitSignal s, boolean seenOnPanel, long nowMs) {
        if (!running()) return KitGate.Answer.NEEDS_MORE_DATA;
        KitGate.Answer a = gate.turnOn(s, seenOnPanel, nowMs);
        if (a == KitGate.Answer.OK) prefs.putString(KEY_ON_PREFIX + s.key, "ON");
        return a;
    }

    public synchronized void turnOff(KitSignal s) {
        gate.turnOff(s);
        prefs.putString(KEY_ON_PREFIX + s.key, "");
    }

    private final ArrayDeque<double[]> tankWindow = new ArrayDeque<>();   // {instante, litros}
    private KitSignal tankSource;
    private long tankSince = Long.MIN_VALUE, tankSentAt = Long.MIN_VALUE;

    /**
     * Litros para o tanque calculado, ou null se não é hora. Mediana de 60 s completos (o combustível balança), no máximo uma
     * vez por minuto. Com o sinal em litros ligado, o percentual nunca entra, nem quando faltam os litros.
     */
    public synchronized Double tankLiters(long nowMs, double capacityL) {
        KitSignal src = !running() ? null : gate.mode(KitSignal.TANQUE_L) == KitGate.Mode.ON ? KitSignal.TANQUE_L
                : gate.mode(KitSignal.TANQUE_PCT) == KitGate.Mode.ON ? KitSignal.TANQUE_PCT : null;
        Double v = src == null ? null : gate.value(src, nowMs);
        if (v == null || src != tankSource) { tankWindow.clear(); tankSince = Long.MIN_VALUE; }
        tankSource = src;
        if (v == null) return null;
        if (tankSince == Long.MIN_VALUE) tankSince = nowMs;
        if (tankWindow.isEmpty() || nowMs - tankWindow.peekLast()[0] >= OBSERVE_MS)
            tankWindow.addLast(new double[] {nowMs, src == KitSignal.TANQUE_L ? v : v / 100 * capacityL});
        while (nowMs - tankWindow.peekFirst()[0] > TANK_MS) tankWindow.removeFirst();
        if (nowMs - tankSince < TANK_MS || (tankSentAt != Long.MIN_VALUE && nowMs - tankSentAt < TANK_MS)) return null;
        tankSentAt = nowMs;
        double[] l = new double[tankWindow.size()];
        int i = 0;
        for (double[] p : tankWindow) l[i++] = p[1];
        Arrays.sort(l);
        return l.length % 2 == 1 ? l[l.length / 2] : (l[l.length / 2 - 1] + l[l.length / 2]) / 2;
    }

    public KitStore store() { return store; }

    public KitGate gate() { return gate; }

    public TyreBook tyres() { return tyres; }

    /** Grava o aparelho autorizado do módulo; id null ou vazio desautoriza. */
    public synchronized void authorize(String node, String id) {
        String clean = id == null || id.isEmpty() ? null : id;
        prefs.putString(KEY_ID_PREFIX + node, clean == null ? "" : clean);
        store.allow(node, clean);
        for (int i = 0; i < NODES.length; i++) if (NODES[i].equals(node)) armed[i] = false;
    }

    // ---- K10: motor pelo leitor (TCP, como um ELM327). Endereço só vai para as preferências, nunca para log ou tela.

    /** Chave "Ler o motor pelo leitor"; desligada de fábrica em todas as versões. */
    public static final String KEY_OBD_READER = "kit_obd_reader";
    /** Marca = endereço que o kit escreveu (vazia: as preferências são do Bruno); o resto é o que ele tinha antes. */
    static final String KEY_OBD_MARK = "kit_obd_mark", KEY_PREV_TRANSPORT = "kit_obd_prev_transport",
            KEY_PREV_ENABLED = "kit_obd_prev_enabled", KEY_PREV_HOST = "kit_obd_prev_host", KEY_PREV_PORT = "kit_obd_prev_port";
    private static final String TCP_ENABLED = "obd_tcp_enabled", TCP_HOST = "obd_tcp_host", TCP_PORT = "obd_tcp_port";
    private static final long TICK_MS = 1_000;

    private final ObdRoute route = new ObdRoute();
    private final Runnable ticker = this::tick;
    Obd obd = new Obd() {
        @Override public void reload() { }
        @Override public void postTick(Runnable tick, long ms) { }
        @Override public void cancelTick(Runnable tick) { }
    };
    private boolean reloadPending;

    public static boolean obdReader(KeyValueStore s) { return s.getBool(KEY_OBD_READER, false); }

    /** Na thread da tela. Desligar volta ao Bluetooth aqui mesmo. */
    public void setObdReader(boolean on) {
        prefs.putBool(KEY_OBD_READER, on);
        tick();
    }

    public synchronized boolean obdViaReader() {
        return route.via() == ObdRoute.Via.READER && Obd2VehicleProvider.TRANSPORT_TCP.equals(
                prefs.getString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP));
    }

    /**
     * Antes de o OBD ser montado, num processo novo: desfaz a rota que ficou gravada, mesmo com o kit desligado. Com o hub já
     * vivo não faz nada (a rota é dele; {@code onCreate} também roda em recreate()).
     */
    public static synchronized void restoreObd(KeyValueStore.Writable prefs) {
        if (instance == null) restoreObdPrefs(prefs);
    }

    /** A cada segundo com o kit no ar, na thread da tela. A recarga fica fora do monitor: VehicleApi chama merge(). */
    void tick() {
        boolean reload, on;
        synchronized (this) {
            long now = clock.nowMs();
            reload = routeStep(now) | reloadPending;
            reloadPending = false;
            watchSilence(now);
            on = link != null;
        }
        obd.cancelTick(ticker);
        if (on) obd.postTick(ticker, TICK_MS);
        if (reload) obd.reload();
    }

    /** true = as preferências do OBD mudaram. */
    private boolean routeStep(long now) {
        boolean enabled = link != null && obdReader(prefs);
        KitStore.Node can = store.node("can");
        String lineK = null, address = "";
        // o status não vence sozinho: módulo calado ou simulado não diz nada
        if (enabled && can != null && !can.simulated && store.online("can", now) && !can.address.isEmpty()) {
            lineK = store.status("can", "k");
            address = can.address;
        }
        route.tick(enabled, lineK, now);
        if (route.via() != ObdRoute.Via.READER) return restoreObdPrefs(prefs);
        if (lineK == null || address.equals(prefs.getString(KEY_OBD_MARK, ""))) return false;
        useReader(address);
        return true;
    }

    private void useReader(String address) {
        String transport = prefs.getString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP);
        if (prefs.getString(KEY_OBD_MARK, "").isEmpty()) {
            prefs.putString(KEY_PREV_TRANSPORT, transport);
            prefs.putBool(KEY_PREV_ENABLED, prefs.getBool(TCP_ENABLED, false));
            prefs.putString(KEY_PREV_HOST, prefs.getString(TCP_HOST, ""));
            prefs.putInt(KEY_PREV_PORT, prefs.getInt(TCP_PORT, TcpTransport.DEFAULT_PORT));
        } else if (!Obd2VehicleProvider.TRANSPORT_TCP.equals(transport)) {
            prefs.putString(KEY_PREV_TRANSPORT, transport);   // escolha nova em Ajustes; os campos TCP salvos continuam
        }
        prefs.putString(KEY_OBD_MARK, address);
        prefs.putString(TCP_HOST, address);
        prefs.putBool(TCP_ENABLED, true);
        prefs.putInt(TCP_PORT, TcpTransport.DEFAULT_PORT);
        prefs.putString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP);
    }

    /** Devolve o que o Bruno tinha. O endereço Bluetooth nunca é tocado. */
    private static boolean restoreObdPrefs(KeyValueStore.Writable prefs) {
        String mark = prefs.getString(KEY_OBD_MARK, "");
        if (mark.isEmpty()) return false;
        // Sem conferir o endereço: energia cortada entre duas gravações deixaria o OBD preso no TCP.
        // Adaptador Bluetooth escolhido em Ajustes com a rota no leitor fica como está
        if (Obd2VehicleProvider.TRANSPORT_TCP.equals(prefs.getString(Obd2VehicleProvider.KEY_TRANSPORT,
                Obd2VehicleProvider.TRANSPORT_TCP))) {
            prefs.putString(Obd2VehicleProvider.KEY_TRANSPORT,
                    prefs.getString(KEY_PREV_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP));
        }
        prefs.putBool(TCP_ENABLED, prefs.getBool(KEY_PREV_ENABLED, false));
        prefs.putInt(TCP_PORT, prefs.getInt(KEY_PREV_PORT, TcpTransport.DEFAULT_PORT));
        prefs.putString(TCP_HOST, prefs.getString(KEY_PREV_HOST, ""));
        prefs.putString(KEY_OBD_MARK, "");
        return true;
    }

    // ---- K11: kit na caixa-preta

    private static final long SILENT_MS = KitStore.OFFLINE_MS, CAR_ON_FRESH_MS = 10_000, CONFIRM_MS = 2_000;
    Incidents incidents = (trigger, payload) -> DiagnosticsHub.trigger(trigger, "kit", payload);
    private final boolean[] armed = new boolean[NODES.length];
    private long carOnAt = Long.MIN_VALUE;

    /** ACC real do CAN é estado por evento: {@code accHeld} vale com o vínculo vivo, {@code accOn} vence parado. */
    private static Boolean acc(VehicleSnapshot v) {
        if (v == null || v.simulated) return null;
        return v.accHeld != null ? v.accHeld : v.accOn;
    }

    private synchronized void noteAcc(VehicleSnapshot can, VehicleSnapshot obdSnapshot, long nowMs) {
        Boolean on = acc(can) != null ? acc(can) : acc(obdSnapshot);
        carOnAt = Boolean.TRUE.equals(on) ? nowMs : Long.MIN_VALUE;
    }

    /** Uma vez por queda: arma com o módulo no ar e o carro ligado; rearma quando ele volta. */
    private void watchSilence(long now) {
        boolean carOn = carOnAt != Long.MIN_VALUE && now - carOnAt <= CAR_ON_FRESH_MS;
        for (int i = 0; i < NODES.length; i++) {
            KitStore.Node n = link == null ? null : store.node(NODES[i]);
            if (n == null || n.simulated) {
                armed[i] = false;
            } else if (now - n.lastAt < SILENT_MS) {
                armed[i] = carOn;
            } else if (!carOn) {
                armed[i] = false;
            } else if (armed[i] && carOnAt - n.lastAt >= CONFIRM_MS) {   // ACC visto ligado já com o módulo calado
                armed[i] = false;
                incidents.fire(IncidentTrigger.KIT_STALE, payload(NODES[i], null, null, null));
            }
        }
    }

    /** Sem endereço, rede, id ou pacote. Uma casa decimal: dízimas seriam lidas como telefone pelo redator. */
    private static String payload(String node, String signal, Double kit, Double reference) {
        return "modulo=" + node + "; sinal=" + (signal == null ? "-" : signal) + "; kit=" + number(kit)
                + "; ref=" + number(reference);
    }

    private static String number(Double v) {
        return v == null ? "-" : String.format(Locale.US, Math.abs(v) >= 1000 ? "%.0f" : "%.1f", v);
    }

    /** Motivo curto da última falha de rede; vazio = sem falha ou desligado. */
    public String lastError() {
        Link l = link;
        return l == null ? "" : l.lastError();
    }
}
