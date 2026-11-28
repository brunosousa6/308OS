package br.os308.shell.vehicle;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Cliente Binder CRU (sem AIDL) do CanService da NWD, SOMENTE LEITURA (ADR-004/ADR-006).
 * - Liga por Intent EXPLÍCITO (componente com.nwd.can.setting/com.nwd.can.service.CanService, action
 *   com.nwd.can.service.ACTION_CAN_SERVICE) com flags 0: NUNCA BIND_AUTO_CREATE (não cria o serviço da NWD).
 * - Toda chamada ao serviço passa por {@link #call}, o ÚNICO ponto de envio, que exige {@link NwdTxGuard} antes de
 *   montar o Parcel: só inscrição/cancelamento de callback de CarInfo (17/18, 27/28) e de portas (11/12, ADR-007).
 *   A interface do serviço NÃO é copiada para o app.
 * - Recebe por Binder-callbacks próprios (onTransact) que só aceitam chamadas do uid do pacote da NWD. O de portas é
 *   uma instância separada (descritor ICanRemoteModelCallback, tx 1 = byte[]); a inscrição de portas (11) é melhor
 *   esforço: se falhar, o CarInfo segue e o motivo aparece em {@link #stateDetail()}. Cancelada (12) em {@link #stop()}.
 * Efeito colateral CONHECIDO (ADR-006): a inscrição 27 liga o modo CarInfo tipado do serviço para TODOS os clientes
 * enquanto estivermos inscritos; é desfeita em {@link #stop()} (cancelamentos 18 e 28) ou quando o processo morre.
 * Verificação: código descompilado CONFIRMADO; comportamento na central NÃO VERIFICADO.
 */
public final class NwdCanBinderLink implements NwdCanLink {
    static final String TAG = "308os.nwdcan";
    static final String PKG = "com.nwd.can.setting";
    static final String CLS = "com.nwd.can.service.CanService";
    static final String ACTION = "com.nwd.can.service.ACTION_CAN_SERVICE";
    /** Descritor e códigos do callback (ICanRemoteModelCallback): chamadas RECEBIDAS do serviço. */
    static final String CB_DESCRIPTOR = "com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback";
    static final int CB_CAN_DATA = 1, CB_CAR_INFO = 2;
    private static final long PRESENT_CACHE_MS = 5000;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();

    private volatile State state = State.IDLE;
    private volatile String detail = "";
    private Sink sink;
    private IBinder service;
    private CarInfoCallback callback;
    private DoorCallback doorCallback;
    private ExecutorService exec;
    private boolean reg17, reg27, linked;
    private int generation;
    private long presentAt;
    private boolean presentVal;

    public NwdCanBinderLink(Context ctx) { this.app = ctx.getApplicationContext(); }

    private static Intent intent() {
        return new Intent(ACTION).setComponent(new ComponentName(PKG, CLS));
    }

    @Override public boolean servicePresent() {
        long now = System.currentTimeMillis();
        synchronized (lock) {
            if (now - presentAt < PRESENT_CACHE_MS && presentAt != 0) return presentVal;
        }
        boolean v;
        try {
            v = app.getPackageManager().resolveService(intent(), 0) != null;
        } catch (RuntimeException e) {
            v = false;
        }
        synchronized (lock) { presentAt = now; presentVal = v; }
        return v;
    }

    @Override public State state() {
        State s = state;
        return s == State.IDLE && !servicePresent() ? State.ABSENT : s;
    }

    @Override public String stateDetail() { return detail; }

    private final IBinder.DeathRecipient death = new IBinder.DeathRecipient() {
        @Override public void binderDied() {
            synchronized (lock) {
                if (state == State.CONNECTED || state == State.BINDING) {
                    state = State.DISCONNECTED;
                    detail = "binder do serviço morreu";
                }
                reg17 = false;
                reg27 = false;
                linked = false;
                service = null;
                if (doorCallback != null) doorCallback.sub.forget();   // inscrição de portas morreu com o serviço (por sessão)
            }
            Log.d(TAG, "binderDied");
        }
    };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, final IBinder binder) {
            final int gen;
            final CarInfoCallback cb;
            final DoorCallback dcb;
            final ExecutorService ex;
            synchronized (lock) {
                if (state == State.IDLE) return;                 // chegou depois de stop()
                gen = generation;
                cb = callback;
                dcb = doorCallback;
                ex = exec;
            }
            if (binder == null || cb == null || dcb == null || ex == null) { fail("binder nulo"); return; }
            try {
                ex.execute(new Runnable() { @Override public void run() { register(binder, cb, dcb, gen); } });
            } catch (RuntimeException e) {
                fail("executor encerrado");
            }
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            synchronized (lock) {
                if (state == State.IDLE) return;
                state = State.DISCONNECTED;
                detail = "serviço desconectado";
                reg17 = false;
                reg27 = false;
                linked = false;
                service = null;
                if (doorCallback != null) doorCallback.sub.forget();
            }
            Log.d(TAG, "onServiceDisconnected");
        }
    };

    private void fail(String why) {
        synchronized (lock) {
            if (state == State.IDLE) return;
            state = State.FAILED;
            detail = why;
        }
        Log.w(TAG, "falha: " + why);
    }

    @Override public void start(Sink s) {
        synchronized (lock) {
            if (state != State.IDLE) return;                      // já ligado/ligando/falho: stop() antes de religar
        }
        if (!servicePresent()) {
            synchronized (lock) { state = State.IDLE; detail = "serviço não encontrado"; }
            return;
        }
        int uid;
        try {
            uid = app.getPackageManager().getApplicationInfo(PKG, 0).uid;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            synchronized (lock) { state = State.FAILED; detail = "pacote da NWD não encontrado"; }
            return;
        }
        synchronized (lock) {
            sink = s;
            generation++;
            callback = new CarInfoCallback(uid, s);
            doorCallback = new DoorCallback(new NwdDoorReceiver(uid, s));
            exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
                @Override public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "nwdcan-link");
                    t.setDaemon(true);
                    return t;
                }
            });
            state = State.BINDING;
            detail = "bindService em andamento";
            reg17 = false;
            reg27 = false;
        }
        boolean ok;
        try {
            ok = app.bindService(intent(), conn, 0);              // flags 0: sem BIND_AUTO_CREATE
        } catch (SecurityException e) {
            ok = false;
        }
        Log.d(TAG, "bindService -> " + ok);
        if (!ok) {
            try { app.unbindService(conn); } catch (RuntimeException ignored) { /* nada a soltar */ }
            fail("bindService recusado");
        }
    }

    @Override public void stop() {
        final IBinder b;
        final boolean r17, r27, wasLinked;
        final ExecutorService ex;
        final CarInfoCallback cb;
        final DoorCallback dcb;
        synchronized (lock) {
            if (state == State.IDLE) return;
            cb = callback;
            dcb = doorCallback;
            if (cb != null) cb.enabled = false;
            if (dcb != null) dcb.receiver.disable();
            generation++;
            b = service;
            r17 = reg17;
            r27 = reg27;
            wasLinked = linked;
            ex = exec;
            service = null;
            reg17 = false;
            reg27 = false;
            linked = false;
            sink = null;
            callback = null;
            doorCallback = null;
            exec = null;
            state = State.IDLE;
            detail = "encerrado";
        }
        Runnable cleanup = new Runnable() {
            @Override public void run() {
                if (b != null) unregister(b, cb, dcb, r17, r27, wasLinked);
                main.post(new Runnable() {
                    @Override public void run() {
                        try { app.unbindService(conn); } catch (RuntimeException ignored) { /* já solto */ }
                    }
                });
            }
        };
        if (ex != null) {
            try {
                ex.execute(cleanup);
            } catch (RuntimeException e) {
                cleanup.run();
            }
            ex.shutdown();
        } else {
            cleanup.run();
        }
    }

    /** Inscreve (17 e 27) em thread de fundo. Qualquer recusa/erro: desfaz o que foi feito e marca FAILED. */
    private void register(IBinder binder, CarInfoCallback cb, DoorCallback dcb, int gen) {
        boolean attempted = false;
        try {
            synchronized (lock) { if (gen != generation) return; service = binder; }
            binder.linkToDeath(death, 0);
            synchronized (lock) { linked = true; }
            attempted = true;
            call(binder, NwdTxGuard.TX_ADD_CAR_INFO_CALLBACK, cb);
            synchronized (lock) { if (gen == generation) reg17 = true; }
            call(binder, NwdTxGuard.TX_ADD_CAN_CAR_INFO_CALLBACK, cb);
            boolean superseded;
            synchronized (lock) {
                superseded = gen != generation;
                if (!superseded) {
                    reg27 = true;
                    state = State.CONNECTED;
                    detail = "inscrito (17+27)";
                }
            }
            if (superseded) {            // stop() ocorreu durante a inscrição: desfaz agora (stop não viu as flags)
                unregister(binder, cb, dcb, true, true, true);
                return;
            }
            Log.d(TAG, "inscrito: addCarInfoCallBack + addCanCarInfoCallBack");
            registerDoors(binder, dcb, gen);
        } catch (RemoteException | RuntimeException e) {
            synchronized (lock) { reg17 = false; reg27 = false; }
            if (attempted) {             // cancela ambos mesmo sem saber qual foi aceito (cancelar o que não existe é inofensivo)
                try { unregister(binder, cb, dcb, true, true, true); } catch (RuntimeException ignored) { /* melhor esforço */ }
            }
            fail("inscrição falhou: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage()));
        }
    }

    /**
     * Inscreve o callback de PORTAS (tx 11), depois do CarInfo, em melhor esforço: falha não derruba o link (o motivo vai
     * para {@link #stateDetail()}). Se stop() ocorreu durante a inscrição, cancela (12) agora.
     */
    private void registerDoors(IBinder binder, DoorCallback dcb, int gen) {
        synchronized (lock) { if (gen != generation) return; }
        boolean ok = dcb.sub.subscribe(doorOps(binder, dcb));
        boolean superseded;
        synchronized (lock) {
            superseded = gen != generation;
            if (!superseded && state == State.CONNECTED) {
                detail = ok ? "inscrito (17+27+portas 11)" : "inscrito (17+27); portas 11 falhou: " + dcb.sub.error();
            }
        }
        if (superseded) { dcb.sub.unsubscribe(doorOps(binder, dcb)); return; }
        Log.d(TAG, ok ? "inscrito: addDoorCallBack" : "portas não inscritas: " + dcb.sub.error());
    }

    /** Operações de inscrição de portas: sempre pelo {@link #call} (guard antes do Parcel). */
    private static NwdDoorSubscription.Ops doorOps(final IBinder binder, final DoorCallback dcb) {
        return new NwdDoorSubscription.Ops() {
            @Override public void add() throws RemoteException { call(binder, NwdTxGuard.TX_ADD_DOOR_CALLBACK, dcb); }

            @Override public void remove() throws RemoteException { call(binder, NwdTxGuard.TX_REMOVE_DOOR_CALLBACK, dcb); }
        };
    }

    /** Cancela as inscrições (12, 18 e 28) e solta o linkToDeath; melhor esforço, nunca lança. */
    private void unregister(IBinder binder, CarInfoCallback cb, DoorCallback dcb, boolean r17, boolean r27, boolean wasLinked) {
        if (dcb != null && dcb.sub.unsubscribe(doorOps(binder, dcb))) Log.d(TAG, "cancelamento 12 (portas) enviado");
        if (r27) {
            try { call(binder, NwdTxGuard.TX_REMOVE_CAN_CAR_INFO_CALLBACK, cb); } catch (RemoteException | RuntimeException e) { Log.w(TAG, "cancelamento 28: " + e); }
        }
        if (r17) {
            try { call(binder, NwdTxGuard.TX_REMOVE_CAR_INFO_CALLBACK, cb); } catch (RemoteException | RuntimeException e) { Log.w(TAG, "cancelamento 18: " + e); }
        }
        if (wasLinked) {
            try { binder.unlinkToDeath(death, 0); } catch (RuntimeException ignored) { /* já desfeito */ }
        }
        Log.d(TAG, "inscrições canceladas");
    }

    /**
     * ÚNICO ponto de envio ao serviço da NWD. A lista de permissões é exigida ANTES de montar o Parcel; um código
     * fora dela lança {@link NwdTxGuard.Refused} e nada é enviado. O corpo é só o token + o Binder do callback.
     */
    private static void call(IBinder remote, int code, Binder callbackToken) throws RemoteException {
        NwdTxGuard.require(code);
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(NwdTxGuard.DESCRIPTOR);
            data.writeStrongBinder(callbackToken);
            remote.transact(code, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    // ---- recepção (thread de Binder)
    private final class CarInfoCallback extends Binder {
        volatile boolean enabled = true;
        private final int serviceUid;
        private final Sink sink;

        CarInfoCallback(int serviceUid, Sink sink) {
            this.serviceUid = serviceUid;
            this.sink = sink;
        }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == IBinder.INTERFACE_TRANSACTION) {
                reply.writeString(CB_DESCRIPTOR);
                return true;
            }
            if (code != CB_CAN_DATA && code != CB_CAR_INFO) return super.onTransact(code, data, reply, flags);
            if (Binder.getCallingUid() != serviceUid) {
                Log.w(TAG, "chamada recusada: uid " + Binder.getCallingUid() + " != " + serviceUid);
                throw new SecurityException("callback do NWD CAN aceita apenas o uid do serviço");
            }
            data.enforceInterface(CB_DESCRIPTOR);
            long now = System.currentTimeMillis();
            if (enabled && sink != null) {
                if (code == CB_CAN_DATA) {
                    byte[] b = data.createByteArray();
                    int len = b == null ? 0 : b.length;
                    Log.d(TAG, "bytes legados len=" + len + (len > 0 ? " b0=" + (b[0] & 255) : "") + " (não decodificado)");
                    sink.onLegacyBytes(len, now);
                } else if (data.readInt() == 0) {
                    Log.d(TAG, "carinfo nulo");
                } else {
                    try {
                        NwdCarInfo c = NwdCarInfoParser.parse(new ParcelReader(data), now);
                        Log.d(TAG, "carinfo " + c.summary());
                        sink.onCarInfo(c);
                    } catch (RuntimeException e) {          // inclui NwdParseException
                        Log.w(TAG, "carinfo rejeitado: " + e.getMessage());
                        sink.onLayoutError(String.valueOf(e.getMessage()), now);
                    }
                }
            }
            if ((flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
            return true;
        }
    }

    /**
     * Callback de PORTAS (ICanRemoteModelCallback; só a tx 1 onDistributeCanData(byte[]) é aceita). O uid do chamador é
     * conferido ANTES de ler o Parcel; chamada síncrona do CanService: só decodifica/publica, sem trabalho pesado.
     */
    private static final class DoorCallback extends Binder {
        final NwdDoorReceiver receiver;
        /** Inscrição POR SESSÃO (por instância do callback): um stop() antigo nunca desfaz/mascara o start() seguinte. */
        final NwdDoorSubscription sub = new NwdDoorSubscription();

        DoorCallback(NwdDoorReceiver receiver) { this.receiver = receiver; }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == IBinder.INTERFACE_TRANSACTION) {
                reply.writeString(CB_DESCRIPTOR);
                return true;
            }
            if (code != CB_CAN_DATA) return super.onTransact(code, data, reply, flags);
            int uid = Binder.getCallingUid();
            try {
                receiver.authorize(uid);                        // uid estranho: recusa ANTES de ler o Parcel
            } catch (SecurityException e) {
                Log.w(TAG, "callback de portas recusou uid " + uid);
                throw e;
            }
            data.enforceInterface(CB_DESCRIPTOR);
            byte[] frame;
            try {
                frame = data.createByteArray();
            } catch (RuntimeException e) {
                frame = null;                                   // Parcel malformado: vira "desconhecido", nunca "fechado"
            }
            receiver.receive(uid, frame, System.currentTimeMillis());
            if ((flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
            return true;
        }
    }

    private static final class ParcelReader implements NwdParcelReader {
        private final Parcel p;

        ParcelReader(Parcel p) { this.p = p; }

        private void need(int n) { if (p.dataAvail() < n) throw new NwdParseException("dados insuficientes"); }

        @Override public int readInt() { need(4); return p.readInt(); }

        @Override public byte readByte() { need(4); return p.readByte(); }

        @Override public float readFloat() { need(4); return p.readFloat(); }

        @Override public String readString() { need(4); return p.readString(); }

        @Override public int remaining() { return p.dataAvail(); }
    }
}
