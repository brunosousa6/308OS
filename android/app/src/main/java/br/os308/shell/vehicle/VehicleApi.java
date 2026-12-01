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
    private boolean running;
    private ManualSimSource manual;
    private final NwdCanProvider nwdCan = new NwdCanProvider();
    private boolean attached;
    private Prefs prefs;
    private final VehicleProvider none = new NoSourceProvider();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            VehicleSnapshot s = active != null ? active.read(now) : null;
            // OBD-II em paralelo (2026-12-01): com adaptador configurado e outra fonte ativa (ex.: NWD CAN), o OBD é lido
            // também, para o computador de bordo combinar (CAN primeiro; OBD onde a caixa não entrega) e a tela Motor.
            Obd2VehicleProvider obd = obdProvider();
            if (obd != null && obd != active && obd.status() == VehicleProvider.Status.AVAILABLE) lastObd = obd.read(now);
            else if (obd != active) lastObd = null;
            // fonte sem resposta: notifica "sem dados" em vez de deixar a UI congelada no último valor (honestidade)
            if (s == null && active != null) s = VehicleSnapshot.noData(active.id(), active.isSimulated(), now);
            if (s != null) {
                last = s;
                for (Listener l : listeners) l.onVehicle(s);
            }
            handler.postDelayed(this, 1000);
        }
    };

    private VehicleApi() {
        VehicleProvider sim = new SimulatedVehicleProvider(System.currentTimeMillis() - 30_000);
        providers.add(sim);
        providers.add(new TwinReplayProvider("short_trip"));   // Digital Twin: replay SIMULADO do cenário curto
        providers.add(new Obd2VehicleProvider());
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

    /** Fonte manual do painel debug/eval; null no launcher (nunca registrada fora do flavor eval). */
    public ManualSimSource manual() { return manual; }

    /** Lê já (sem esperar o próximo ciclo de 1 s) e mantém UM único laço: usado após mudança no painel e na retomada. */
    public void refreshNow() {
        if (!running) return;
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    /** Dá Context aos provedores que ligam em serviços do sistema (NWD CAN). Idempotente; não liga nada. */
    public synchronized void attach(Context ctx) {
        if (attached) return;
        attached = true;
        nwdCan.attach(new NwdCanBinderLink(ctx));
        nwdCan.attachBroadcast(new NwdBroadcastReceiverLink(ctx));   // ré/faróis/aviso de portas por broadcast, só leitura
        prefs = new Prefs(ctx);
        applyCarInfoLog();
        reloadObd();   // adaptador OBD-II escolhido em Ajustes (Bluetooth/TCP) vira o transporte do provedor obd2
    }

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
        providers.set(idx, fresh);
        if (active == old) active = fresh.status() == VehicleProvider.Status.AVAILABLE ? fresh : none;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { old.close(); }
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
                if (prev instanceof ManagedProvider) ((ManagedProvider) prev).deactivate();
                if (p instanceof ManagedProvider) ((ManagedProvider) p).activate();
                return true;
            }
        }
        return false;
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
