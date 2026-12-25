package br.os308.shell.vehicle;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import br.os308.shell.BuildConfig;
import br.os308.shell.core.Prefs;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 308 Vehicle API — ponto único de acesso aos dados do carro dentro do app.
 * Troca de provedor não afeta a UI (a UI só conhece VehicleSnapshot). Atualiza a 1 Hz.
 */
public final class VehicleApi {
    public interface Listener { void onVehicle(VehicleSnapshot s); }

    private static VehicleApi instance;
    private final List<VehicleProvider> providers = new ArrayList<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VehicleProvider active;
    private VehicleSnapshot last;
    private volatile boolean running;
    private ManualSimSource manual;
    private final NwdCanProvider nwdCan = new NwdCanProvider();
    private boolean attached;
    private Prefs prefs;
    private Context appCtx;
    private McuStateSource mcuState;   // porta do SPP da GOC (mcu_state); só com Context
    private final VehicleProvider none = new NoSourceProvider();

    /** Menor intervalo entre duas entregas à UI/BoardFeed (4 Hz): o tick de 1 s e os avisos do OBD dividem este teto. */
    static final long MIN_STEP_MS = 250;
    private long lastStepAt = Long.MIN_VALUE;
    private boolean forceNext;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long n = MonoClock.SYSTEM.nowMs();
            if (forceNext || lastStepAt == Long.MIN_VALUE || n - lastStepAt >= MIN_STEP_MS) step();   // um aviso do OBD acabou de entregar
            forceNext = false;
            handler.postDelayed(this, 1000);
        }
    };

    /** Publicação do OBD (thread de coleta, no máximo 4 Hz): leva o dado novo à UI sem esperar o tick de 1 s. */
    private final AtomicBoolean obdKickPending = new AtomicBoolean(false);
    private final Runnable obdKickRun = new Runnable() {
        @Override public void run() {
            long wait = lastStepAt == Long.MIN_VALUE ? 0 : MIN_STEP_MS - (MonoClock.SYSTEM.nowMs() - lastStepAt);
            if (wait > 0) { handler.postDelayed(this, wait); return; }   // ainda dentro dos 250 ms: o aviso fica pendente
            obdKickPending.set(false);
            if (running) step();
        }
    };
    private final Runnable obdUpdate = new Runnable() {
        @Override public void run() {
            if (running && obdKickPending.compareAndSet(false, true)) handler.post(obdKickRun);
        }
    };

    /**
     * Um passo: lê a fonte ativa e as fontes reais em paralelo (OBD-II e NWD CAN, sempre juntos quando a fonte escolhida é
     * real) e entrega ao BoardFeed (modelo/viagem/gráficos, independente de Activity) e às telas.
     */
    private void step() {
        lastStepAt = MonoClock.SYSTEM.nowMs();
        long now = System.currentTimeMillis();
        CanLatencyProbe.get().poll(lastStepAt, now, MonoClock.ELAPSED.nowMs());   // CAN-01: só mede (flag a cada 10 s)
        VehicleSnapshot s = active == null ? null : active == nwdCan ? readCan(now) : active.read(now);
        syncCan();
        // OBD-II em paralelo (2026-12-01): com adaptador configurado e outra fonte ativa (ex.: NWD CAN), o OBD é lido
        // também, para o computador de bordo combinar por sinal (rpm/temp. motor do OBD; velocidade/odômetro/externa do CAN).
        Obd2VehicleProvider obd = obdProvider();
        if (obd != null && obd != active && obd.status() == VehicleProvider.Status.AVAILABLE) lastObd = obd.read(now);
        else if (obd != active) lastObd = null;
        // CAN em paralelo quando a fonte escolhida é o OBD-II (a ativa já é lida acima quando é o CAN)
        if (canOn && active != nwdCan) lastCan = readCan(now);
        else if (active != nwdCan) lastCan = null;
        // fonte sem resposta: notifica "sem dados" em vez de deixar a UI congelada no último valor (honestidade)
        if (s == null && active != null) s = VehicleSnapshot.noData(active.id(), active.isSimulated(), now);
        if (s != null) {
            last = s;
            BoardFeed.get().onVehicle(s);                    // antes das telas; não depende de Activity nem de tela aberta
            for (Listener l : listeners) l.onVehicle(s);
        }
    }

    /**
     * Leitura ÚNICA do NWD CAN no app (K09). Com o kit do carro no ar, compara primeiro e só depois sobrepõe os sinais que o
     * Bruno ligou; sem kit, o snapshot sai como veio. O kit usa ELAPSED e o OBD usa SYSTEM: cada idade no seu relógio.
     */
    private VehicleSnapshot readCan(long now) {
        VehicleSnapshot c = nwdCan.read(now);
        br.os308.shell.kit.KitHub hub = br.os308.shell.kit.KitHub.peek();
        return hub == null ? c : hub.merge(c, lastObd(), MonoClock.ELAPSED.nowMs(), MonoClock.SYSTEM.nowMs());
    }

    /**
     * Aviso imediato de ré (evento backcar do NWD CAN): coalescido, entregue na thread principal, relê SÓ o CAN e vai direto
     * aos {@link BodyKick.Listener} (BodyBridge). Não passa por step(): não realimenta BoardFeed/telas nem muda o laço de 1 s.
     */
    private final BodyKick bodyKick = new BodyKick(new java.util.concurrent.Executor() {
        @Override public void execute(Runnable r) { handler.post(r); }
    }, new BodyKick.Fresh() {
        @Override public VehicleSnapshot read() { return refreshBody(); }
    });

    public void addBodyListener(BodyKick.Listener l) { bodyKick.addListener(l); }

    public void removeBodyListener(BodyKick.Listener l) { bodyKick.removeListener(l); }

    /**
     * Roda na thread principal. Releitura do NWD CAN (só leitura; efeito colateral = o mesmo de um passo: flush do log de
     * campo e limpeza de estado se o serviço caiu). Fonte ativa = CAN: o snapshot de carroceria é o novo (e vira {@code last});
     * CAN em paralelo ao OBD-II: atualiza {@code lastCan}. Sem CAN em uso: null (a ponte usa o snapshot da fonte ativa).
     */
    private VehicleSnapshot refreshBody() {
        if (!running) return null;
        long now = System.currentTimeMillis();
        if (active == nwdCan) {
            VehicleSnapshot c = readCan(now);
            if (c == null) return last;
            last = c;
            return c;
        }
        if (canOn) {
            lastCan = readCan(now);
            return bodyOf(false, true, last, lastCan, now);
        }
        return null;
    }

    private VehicleApi() {
        nwdCan.setReverseListener(new Runnable() {
            @Override public void run() { if (running) bodyKick.request(); }
        });
        VehicleProvider sim = new SimulatedVehicleProvider(System.currentTimeMillis() - 30_000);
        providers.add(sim);
        providers.add(new TwinReplayProvider("short_trip"));   // Digital Twin: replay SIMULADO do cenário curto
        Obd2VehicleProvider obd0 = new Obd2VehicleProvider();
        obd0.setUpdateListener(obdUpdate);
        obd0.setSpeedSource(obdSpeedSource);   // P2-06: só tem efeito com o perfil experimental (padrão BASELINE)
        providers.add(obd0);
        providers.add(new NwdVehicleProvider());
        providers.add(nwdCan);                                 // NWD CAN, somente leitura: só liga se o usuário escolher (ADR-006)
        providers.add(none);
        if (BuildConfig.SIM_PANEL) {                           // painel manual SOMENTE no flavor de laboratório (eval)
            manual = new ManualSimSource();
            providers.add(manual);
        }
        // Launcher (produção): sem fonte real validada o padrão é "nenhuma fonte" (indisponível), nunca simulado
        // escondido. Eval (laboratório): simulador, sempre sinalizado SIMULADO. Trocar é um toque em Ajustes.
        active = BuildConfig.IS_LAUNCHER ? none : sim;
    }

    public static synchronized VehicleApi get() {
        if (instance == null) instance = new VehicleApi();
        return instance;
    }

    /** Instância já criada, sem criar uma (o receiver de liberação do OBD não deve ligar nada). */
    public static synchronized VehicleApi peek() { return instance; }

    /** Libera (true) ou retoma (false) o adaptador OBD-II. Bloqueia ao liberar: chamar em fundo. */
    public void setObdReleased(boolean release) {
        Obd2VehicleProvider p = obdProvider();
        if (p == null) return;
        if (release) p.release(); else p.resume();
    }

    public List<VehicleProvider> providers() { return providers; }
    public VehicleProvider active() { return active; }
    public VehicleSnapshot last() { return last; }

    /** C41: Binder atual do CanService da NWD (null = sem conexão). Só leitura da referência; usado pela consulta Trip (D6). */
    public android.os.IBinder nwdCanBinder() { return nwdCan.serviceBinder(); }

    /** Fonte manual do painel debug/eval; null no launcher (nunca registrada fora do flavor eval). */
    public ManualSimSource manual() { return manual; }

    /** Lê já (sem esperar o próximo ciclo de 1 s) e mantém UM único laço: usado após mudança no painel e na retomada. */
    public void refreshNow() {
        if (!running) return;
        handler.removeCallbacks(tick);
        forceNext = true;
        handler.post(tick);
    }

    /** Dá Context aos provedores que ligam em serviços do sistema (NWD CAN). Idempotente; não liga nada. */
    public synchronized void attach(Context ctx) {
        if (attached) return;
        attached = true;
        if (ctx.getApplicationContext() != null) ctx = ctx.getApplicationContext();   // o singleton vive mais que a Activity: guardá-la a prendia na memória
        nwdCan.attach(new NwdCanBinderLink(ctx));
        nwdCan.attachBroadcast(new NwdBroadcastReceiverLink(ctx));   // ré/faróis/aviso de portas por broadcast, só leitura
        prefs = new Prefs(ctx);
        appCtx = ctx;
        try { CanLatencyProbe.init(ctx.getExternalFilesDir(null)); } catch (RuntimeException e) { /* sem flag */ }
        mcuState = new SettingsMcuState(ctx);
        applyCarInfoLog();
        applyRaiseSpeed();
        reloadObd();   // adaptador OBD-II escolhido em Ajustes (Bluetooth/TCP) vira o transporte do provedor obd2
        start();       // os provedores e o BoardFeed rodam independentes de Activity/tela (pausa, Android Auto)
    }

    /** Há provedor OBD Bluetooth ativo (o CallMonitor só lê o estado de chamada nesse caso). */
    private volatile boolean obdCallWatch;

    /**
     * Reconstrói o provedor OBD-II a partir das prefs (obd_transport/obd_bt_addr/...) e o coloca no mesmo lugar da lista.
     * O antigo é fechado em thread de fundo (fechar socket pode bloquear). Se era o ativo, o novo assume; se o novo
     * estiver indisponível, cai para "nenhuma fonte". Não conecta nada: a conexão ocorre na 1ª coleta, em fundo.
     * Chamar somente na UI thread (a lista de provedores não é sincronizada).
     */
    public synchronized void reloadObd() {
        if (prefs == null) return;
        int idx = -1;
        for (int i = 0; i < providers.size(); i++) if (providers.get(i) instanceof Obd2VehicleProvider) { idx = i; break; }
        if (idx < 0) return;
        final Obd2VehicleProvider old = (Obd2VehicleProvider) providers.get(idx);
        Obd2VehicleProvider fresh = Obd2VehicleProvider.fromPrefs(prefs);
        obdCallWatch = false;   // religado abaixo só se o novo provedor for Bluetooth
        if (fresh.transport() instanceof BluetoothTransport) fresh.setMcuStateSource(mcuState);   // GOC: não conectar cedo (campo 2026-12-05)
        if (fresh.transport() instanceof BluetoothTransport) {   // HFP + SPP abertos juntos derrubam a GOC (campo 2026-12-06)
            final SettingsCallState call = new SettingsCallState(appCtx);
            fresh.setCallStateSource(new Obd2VehicleProvider.CallStateSource() {
                @Override public boolean inCall() { return call.inCall(); }

                @Override public CallState callState() { return call.callState(); }

                /** Sempre: com a antiga opção desligada, o OBD derrubou o Bluetooth duas vezes na mesma chamada (campo 2026-12-14). */
                @Override public boolean enabled() { return true; }
            });
            fresh.setCancelExecutor(Obd2VehicleProvider.ASYNC_CANCEL);
            fresh.setCallGuard(CallGuard.shared());   // política única do processo: sobrevive a este reloadObd
            obdCallWatch = true;
            CallMonitor.Needed watch = new CallMonitor.Needed() {
                @Override public boolean needed() { return obdCallWatch; }
            };
            CallMonitor.start(appCtx, watch);    // observer + polling em HandlerThread própria (idempotente)
            CallLogWatch.start(appCtx, watch);   // antecipa a pausa na chamada feita (idempotente; exige READ_LOGS)
        }
        fresh.inheritReleased(old);   // liberado para reinstalar: o provedor novo não reocupa a vaga SPP até resume()
        fresh.setUpdateListener(obdUpdate);
        fresh.setSpeedSource(obdSpeedSource);   // P2-06
        old.setUpdateListener(null);
        providers.set(idx, fresh);
        if (active == old) active = fresh.status() == VehicleProvider.Status.AVAILABLE ? fresh : none;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { old.retire(); }
        }, "obd-close");
        t.setDaemon(true);
        t.start();
    }

    /** Provider NWD CAN (computador de bordo bruto, dump do CarInfo): sempre o mesmo objeto, ativo ou não. */
    public NwdCanProvider nwdCan() { return nwdCan; }

    /** Log de campo do CarInfo ligado? Sempre no flavor eval (laboratório); no launcher só pela chave de debug nas prefs. */
    public boolean carInfoLogEnabled() {
        return BuildConfig.SIM_PANEL || (prefs != null && prefs.getBool(Prefs.KEY_CARINFO_LOG, false));
    }

    /** Liga/desliga a chave de debug (prefs) do log compacto de mudanças do CarInfo (tag 308os.carinfo, no máx. 1 linha/s). */
    public void setCarInfoLogPref(boolean on) {
        if (prefs != null) prefs.putBool(Prefs.KEY_CARINFO_LOG, on);
        applyCarInfoLog();
    }

    private void applyCarInfoLog() {
        nwdCan.merger().setLogSink(carInfoLogEnabled() ? new NwdCarMerger.LogSink() {
            @Override public void line(String text) { Log.i("308os.carinfo", text); }
        } : null);
    }

    /**
     * Seleciona provedor; provedores indisponíveis/bloqueados são recusados (retorna false). Provedores com ciclo de
     * vida ({@link ManagedProvider}) são desligados ao sair e ligados ao entrar (solta inscrições em serviços externos).
     */
    public boolean select(String id) {
        for (VehicleProvider p : providers) {
            if (p.id().equals(id)) {
                if (p.status() != VehicleProvider.Status.AVAILABLE) return false;
                if (active == p) return true;
                VehicleProvider prev = active;
                active = p;
                if (prev instanceof ManagedProvider && prev != nwdCan) ((ManagedProvider) prev).deactivate();
                if (p instanceof ManagedProvider && p != nwdCan) ((ManagedProvider) p).activate();
                syncCan();
                return true;
            }
        }
        return false;
    }

    private boolean canOn;

    /**
     * Fusão CAN+OBD: o NWD CAN (somente leitura) fica ligado quando a fonte escolhida é ELE ou o OBD-II, ou seja, escolher
     * qualquer fonte REAL liga as duas e uma não derruba a outra. Simulado/manual/gêmeo/nenhuma continuam exclusivos (o
     * CAN só liga por escolha explícita, ADR-006). Idempotente; chamado em cada passo (o serviço NWD pode aparecer depois).
     */
    private void syncCan() {
        boolean want = active == nwdCan || (active instanceof Obd2VehicleProvider && nwdCan.status() == VehicleProvider.Status.AVAILABLE);
        if (want && !canOn) {
            nwdCan.activate();
            canOn = true;
        } else if (!want && canOn) {
            nwdCan.deactivate();
            canOn = false;
            lastCan = null;
        }
    }

    public void resetTrip() {
        if (active instanceof SimulatedVehicleProvider) ((SimulatedVehicleProvider) active).resetTrip();
    }

    public void addListener(Listener l) {
        listeners.add(l);
        if (last != null) l.onVehicle(last);
    }

    public void removeListener(Listener l) { listeners.remove(l); }

    private volatile VehicleSnapshot lastObd;

    private Obd2VehicleProvider obdProvider() {
        for (VehicleProvider p : providers) if (p instanceof Obd2VehicleProvider) return (Obd2VehicleProvider) p;
        return null;
    }

    /** Último snapshot do OBD-II: o da fonte ativa se ela for o OBD; senão o da leitura em paralelo (ou null). */
    public VehicleSnapshot lastObd() { return active instanceof Obd2VehicleProvider ? last : lastObd; }

    private volatile VehicleSnapshot lastCan;

    /** P2-06: velocidade CAN (C1) entregue ao scheduler OBD sem expor classes NWD. */
    private final ObdSpeedSource obdSpeedSource = new ObdSpeedSource() {
        @Override public SpeedSample speed() { return speedSample(); }
    };

    /** Último snapshot do NWD CAN: o da fonte ativa se ela for o CAN; senão o da leitura em paralelo (ou null). */
    /**
     * C1/P2-06: amostra imutável da velocidade CAN para o scheduler OBD (valor, origem, idade, VALID/RETAINED/ABSENT, geração).
     * Calculada na hora, no relógio ELAPSED do merger; null se o CAN não está rodando. Só VALID pode dispensar 010D.
     */
    public SpeedSample speedSample() {
        SpeedSample raise = RaiseSpeedHub.get().selectedSample(MonoClock.ELAPSED.nowMs());   // só em ON (pref raise_speed_mode); padrão SHADOW = null
        if (raise != null) return raise;
        return nwdCanRunning() ? nwdCan.speedSample(MonoClock.ELAPSED.nowMs()) : null;
    }

    /** Raise 0x7D (velocidade provável): modo da pref raise_speed_mode (OFF|SHADOW|ON) e leituras de OBD para o árbitro. GPS: sem fonte compartilhada ainda. */
    private void applyRaiseSpeed() {
        RaiseSpeedHub h = RaiseSpeedHub.get();
        h.setMode(prefs);
        h.setPeers(new RaiseSpeedHub.Peers() {
            private VehicleSnapshot.Signal sig() {
                VehicleSnapshot o = lastObd();
                return o == null || o.simulated ? null : o.signals.get("speed_kmh");
            }
            @Override public Float obdKmh() { VehicleSnapshot.Signal g = sig(); return g != null && g.state == SignalBank.State.LIVE ? g.value : null; }
            @Override public long obdAgeMs() { VehicleSnapshot.Signal g = sig(); return g == null ? -1 : g.ageMs; }
            @Override public Float gpsKmh() { return null; }
            @Override public long gpsAgeMs() { return -1; }
        });
    }

    public VehicleSnapshot lastCan() { return active == nwdCan ? last : lastCan; }

    /** O NWD CAN está sendo lido (como fonte ativa ou em paralelo ao OBD-II)? */
    public boolean nwdCanRunning() { return active == nwdCan || canOn; }

    /**
     * Snapshot de CARROCERIA/RÉ: portas, ré, setas e faróis só existem no NWD CAN. Com o OBD-II escolhido e o CAN ligado em
     * paralelo (syncCan) o snapshot entregue aos listeners é o do OBD (sem portas nem ré); a ré e os alertas de portas
     * devem ler ESTE. Fonte única e estável (fonte = nwd_can; sem leitura ainda = "sem dados", nunca o OBD): trocar de fonte
     * a cada passo reiniciaria o episódio de alerta. Fonte ativa não-real (simulada/gêmeo/manual/nenhuma): o snapshot ativo.
     */
    public VehicleSnapshot bodySnapshot() {
        return bodyOf(active == nwdCan, canOn, last, lastCan, System.currentTimeMillis());
    }

    /** Carroceria para as telas: {@link #bodySnapshot()}, ou {@code fallback} (o snapshot recebido) se ainda não há nenhum. */
    public VehicleSnapshot bodyOr(VehicleSnapshot fallback) {
        VehicleSnapshot b = bodySnapshot();
        return b != null ? b : fallback;
    }

    /** Regra pura de {@link #bodySnapshot()} (testável na JVM, sem instanciar a VehicleApi). */
    public static VehicleSnapshot bodyOf(boolean activeIsCan, boolean canOn, VehicleSnapshot last, VehicleSnapshot lastCan, long nowMs) {
        if (activeIsCan || !canOn) return last;
        return lastCan != null ? lastCan : VehicleSnapshot.noData(NwdCanProvider.ID, false, nowMs);
    }

    public void start() {
        if (running) return;
        running = true;
        handler.post(tick);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }
}
