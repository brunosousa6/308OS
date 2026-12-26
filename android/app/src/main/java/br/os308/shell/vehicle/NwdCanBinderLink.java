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
    /** Sessão atual (null = parado). TODO callback de ciclo de vida confere se a SUA sessão ainda é esta. */
    private Session cur;
    private long presentAt;
    private boolean presentVal;

    public NwdCanBinderLink(Context ctx) { this.app = ctx.getApplicationContext(); }

    private static Intent intent() {
        return new Intent(ACTION).setComponent(new ComponentName(PKG, CLS));
    }

    /**
     * Uma sessão start()..stop(): cada uma tem o SEU ServiceConnection, DeathRecipient, callbacks e executor. Assim um
     * stop() seguido de start() rápido nunca solta o bind novo (unbindService do conn antigo) nem desfaz o linkToDeath
     * novo, e eventos tardios da sessão antiga (onServiceConnected/Disconnected, binderDied) são ignorados por identidade.
     * Campos mutáveis abaixo: guardados por {@link #lock}.
     */
    private final class Session {
        final Sink sink;
        final CarInfoCallback callback;
        final DoorCallback doorCallback;
        final ExecutorService exec;
        IBinder service;
        /** Death recipient do binder ATUAL (um por registro): a morte tardia de um binder antigo não derruba a sessão religada. */
        IBinder.DeathRecipient death;
        boolean reg17, reg27, linked;

        final ServiceConnection conn = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, final IBinder binder) {
                synchronized (lock) {
                    if (cur != Session.this) return;             // chegou depois de stop()/de uma sessão nova
                }
                if (binder == null) { fail(Session.this, "binder nulo"); return; }
                try {
                    exec.execute(new Runnable() { @Override public void run() { register(binder, Session.this); } });
                } catch (RuntimeException e) {
                    fail(Session.this, "executor encerrado");
                }
            }

            @Override public void onServiceDisconnected(ComponentName name) {
                linkLost(Session.this, "serviço desconectado", false, null);
                Log.d(TAG, "onServiceDisconnected");
            }
        };

        Session(int uid, Sink s) {
            sink = s;
            callback = new CarInfoCallback(uid, s);
            doorCallback = new DoorCallback(new NwdDoorReceiver(uid, s));
            exec = Executors.newSingleThreadExecutor(new ThreadFactory() {
                @Override public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "nwdcan-link");
                    t.setDaemon(true);
                    return t;
                }
            });
        }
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

    /**
     * C41: Binder ATUAL do CanService (null = sem sessão/serviço). Só entrega a referência já ligada; não liga, não inicia
     * serviço e não envia nada. Consumido apenas pela consulta Trip (D6), que passa pela guarda NwdQueryGuard.
     */
    public IBinder serviceBinder() {
        synchronized (lock) { return cur == null || state != State.CONNECTED ? null : cur.service; }
    }

    /**
     * Serviço caiu (binder morreu ou onServiceDisconnected) NA SESSÃO ATUAL; de outra sessão: ignorado. A inscrição de
     * portas morreu com o serviço. forget() e o sink são chamados FORA do lock: a thread de inscrição segura o monitor
     * da inscrição durante o transact, e a main thread entra no lock por servicePresent().
     */
    private void linkLost(Session ss, String why, boolean onlyIfLive, IBinder dead) {
        Sink sink;
        synchronized (lock) {
            if (cur != ss || state == State.IDLE) return;
            if (dead != null && ss.service != dead) return;     // morte tardia de um binder antigo (já religado ou já perdido)
            if (!onlyIfLive || state == State.CONNECTED || state == State.BINDING) {
                state = State.DISCONNECTED;
                detail = why;
            }
            ss.reg17 = false;
            ss.reg27 = false;
            ss.linked = false;
            ss.service = null;
            sink = ss.sink;
        }
        ss.doorCallback.sub.forget();                   // inscrição de portas morreu com o serviço (por sessão)
        if (sink != null) sink.onLinkLost();
    }

    private void fail(Session ss, String why) {
        synchronized (lock) {
            if (cur != ss || state == State.IDLE) return;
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
        final Session ss = new Session(uid, s);
        synchronized (lock) {
            if (state != State.IDLE) { ss.exec.shutdown(); return; }   // start() concorrente
            cur = ss;
            state = State.BINDING;
            detail = "bindService em andamento";
        }
        boolean ok;
        try {
            ok = app.bindService(intent(), ss.conn, 0);           // flags 0: sem BIND_AUTO_CREATE
        } catch (SecurityException e) {
            ok = false;
        }
        Log.d(TAG, "bindService -> " + ok);
        if (!ok) {
            try { app.unbindService(ss.conn); } catch (RuntimeException ignored) { /* nada a soltar */ }
            fail(ss, "bindService recusado");
        }
    }

    @Override public void stop() {
        final Session ss;
        final IBinder b;
        final boolean r17, r27, wasLinked;
        synchronized (lock) {
            if (state == State.IDLE) return;
            ss = cur;
            cur = null;                                           // eventos tardios desta sessão passam a ser ignorados
            state = State.IDLE;
            detail = "encerrado";
            if (ss == null) return;
            ss.callback.enabled = false;
            ss.doorCallback.receiver.disable();
            b = ss.service;
            r17 = ss.reg17;
            r27 = ss.reg27;
            wasLinked = ss.linked;
            ss.service = null;
            ss.reg17 = false;
            ss.reg27 = false;
            ss.linked = false;
        }
        Runnable cleanup = new Runnable() {
            @Override public void run() {
                if (b != null) unregister(b, ss, r17, r27, wasLinked);
                main.post(new Runnable() {
                    @Override public void run() {
                        try { app.unbindService(ss.conn); } catch (RuntimeException ignored) { /* já solto */ }
                    }
                });
            }
        };
        try {
            ss.exec.execute(cleanup);
        } catch (RuntimeException e) {
            cleanup.run();
        }
        ss.exec.shutdown();
    }

    /** Inscreve (17 e 27) em thread de fundo. Qualquer recusa/erro: desfaz o que foi feito e marca FAILED. */
    private void register(IBinder binder, Session ss) {
        boolean attempted = false;
        try {
            final IBinder.DeathRecipient dr = new IBinder.DeathRecipient() {
                @Override public void binderDied() {
                    linkLost(ss, "binder do serviço morreu", true, binder);
                    Log.d(TAG, "binderDied");
                }
            };
            synchronized (lock) { if (cur != ss) return; ss.service = binder; ss.death = dr; }
            binder.linkToDeath(dr, 0);
            synchronized (lock) { ss.linked = true; }
            attempted = true;
            call(binder, NwdTxGuard.TX_ADD_CAR_INFO_CALLBACK, ss.callback);
            synchronized (lock) { if (cur == ss) ss.reg17 = true; }
            call(binder, NwdTxGuard.TX_ADD_CAN_CAR_INFO_CALLBACK, ss.callback);
            boolean superseded;
            synchronized (lock) {
                superseded = cur != ss;
                if (!superseded) {
                    ss.reg27 = true;
                    state = State.CONNECTED;
                    detail = "inscrito (17+27)";
                }
            }
            if (superseded) {            // stop() ocorreu durante a inscrição: desfaz agora (stop não viu as flags)
                unregister(binder, ss, true, true, true);
                return;
            }
            Log.d(TAG, "inscrito: addCarInfoCallBack + addCanCarInfoCallBack");
            registerDoors(binder, ss);
        } catch (RemoteException | RuntimeException e) {
            synchronized (lock) { ss.reg17 = false; ss.reg27 = false; }
            if (attempted) {             // cancela ambos mesmo sem saber qual foi aceito (cancelar o que não existe é inofensivo)
                try { unregister(binder, ss, true, true, true); } catch (RuntimeException ignored) { /* melhor esforço */ }
            }
            fail(ss, "inscrição falhou: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage()));
        }
    }

    /**
     * Inscreve o callback de PORTAS (tx 11), depois do CarInfo, em melhor esforço: falha não derruba o link (o motivo vai
     * para {@link #stateDetail()}). Se stop() ocorreu durante a inscrição, cancela (12) agora.
     */
    private void registerDoors(IBinder binder, Session ss) {
        synchronized (lock) { if (cur != ss) return; }
        DoorCallback dcb = ss.doorCallback;
        boolean ok = dcb.sub.subscribe(doorOps(binder, dcb));
        String err = ok ? "" : dcb.sub.error();             // lido FORA do lock (o monitor da inscrição pode estar em transact)
        boolean superseded;
        synchronized (lock) {
            superseded = cur != ss;
            if (!superseded && state == State.CONNECTED) {
                detail = ok ? "inscrito (17+27+portas 11)" : "inscrito (17+27); portas 11 falhou: " + err;
            }
        }
        if (superseded) { dcb.sub.unsubscribe(doorOps(binder, dcb)); return; }
        Log.d(TAG, ok ? "inscrito: addDoorCallBack" : "portas não inscritas: " + err);
    }

    /** Operações de inscrição de portas: sempre pelo {@link #call} (guard antes do Parcel). */
    private static NwdDoorSubscription.Ops doorOps(final IBinder binder, final DoorCallback dcb) {
        return new NwdDoorSubscription.Ops() {
            @Override public void add() throws RemoteException { call(binder, NwdTxGuard.TX_ADD_DOOR_CALLBACK, dcb); }

            @Override public void remove() throws RemoteException { call(binder, NwdTxGuard.TX_REMOVE_DOOR_CALLBACK, dcb); }
        };
    }

    /** Cancela as inscrições (12, 18 e 28) e solta o linkToDeath; melhor esforço, nunca lança. */
    private void unregister(IBinder binder, Session ss, boolean r17, boolean r27, boolean wasLinked) {
        DoorCallback dcb = ss.doorCallback;
        CarInfoCallback cb = ss.callback;
        if (dcb.sub.unsubscribe(doorOps(binder, dcb))) Log.d(TAG, "cancelamento 12 (portas) enviado");
        if (r27) {
            try { call(binder, NwdTxGuard.TX_REMOVE_CAN_CAR_INFO_CALLBACK, cb); } catch (RemoteException | RuntimeException e) { Log.w(TAG, "cancelamento 28: " + e); }
        }
        if (r17) {
            try { call(binder, NwdTxGuard.TX_REMOVE_CAR_INFO_CALLBACK, cb); } catch (RemoteException | RuntimeException e) { Log.w(TAG, "cancelamento 18: " + e); }
        }
        if (wasLinked) {
            IBinder.DeathRecipient dr;
            synchronized (lock) { dr = ss.death; }
            if (dr != null) {
                try { binder.unlinkToDeath(dr, 0); } catch (RuntimeException ignored) { /* já desfeito */ }
            }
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
            int uid = Binder.getCallingUid();
            if (uid != serviceUid) {
                if (enabled && sink != null) sink.onUidRefused(false, uid, serviceUid);   // só contagem (diagnóstico)
                Log.w(TAG, "chamada recusada: uid " + uid + " != " + serviceUid);
                throw new SecurityException("callback do NWD CAN aceita apenas o uid do serviço");
            }
            data.enforceInterface(CB_DESCRIPTOR);
            long now = System.currentTimeMillis();
            long mono = MonoClock.ELAPSED.nowMs();
            if (code == CB_CAR_INFO && CanLatencyProbe.on) CanLatencyProbe.get().onCallback(mono);   // CAN-01 T0-A
            if (enabled && sink != null) {
                if (code == CB_CAN_DATA) {
                    byte[] b = data.createByteArray();
                    int len = b == null ? 0 : b.length;
                    if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "bytes legados len=" + len + (len > 0 ? " b0=" + (b[0] & 255) : "") + " (não decodificado)");
                    sink.onLegacyBytes(len, now);
                } else if (data.readInt() == 0) {
                    if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "carinfo nulo");
                } else {
                    try {
                        NwdCarInfo c = parseEitherLayout(data, mono);   // validade: relógio monotônico
                        c.receivedWallMs = now;
                        if (CanLatencyProbe.on || Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "carinfo " + c.summary());   // CAN-01: mesmo flag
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
                Log.w(TAG, "callback de portas recusou uid " + uid + " (esperado " + receiver.serviceUid() + ", total "
                        + receiver.uidRefused() + ")");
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

    /**
     * Tenta o layout v26.10/v26.12 (com mEngineOil) e, se não fechar exatamente, o v26.01. Um campo de diferença = 4 bytes, então
     * no máximo um dos dois termina sem sobra. Erro do segundo é o que sobe (mensagem do layout antigo, como antes).
     */
    private static NwdCarInfo parseEitherLayout(Parcel data, long mono) {
        int start = data.dataPosition();
        try {
            return NwdCarInfoParser.parse(new ParcelReader(data), mono, true);
        } catch (RuntimeException first) {
            data.setDataPosition(start);
            return NwdCarInfoParser.parse(new ParcelReader(data), mono, false);
        }
    }

    private static final class ParcelReader implements NwdParcelReader {
        private final Parcel p;

        ParcelReader(Parcel p) { this.p = p; }

        private void need(int n) { if (p.dataAvail() < n) throw new NwdParseException("dados insuficientes"); }

        @Override public int readInt() { need(4); return p.readInt(); }

        @Override public byte readByte() { need(4); return p.readByte(); }

        @Override public float readFloat() { need(4); return p.readFloat(); }

        /**
         * Parcel.readString além do fim devolve null (e consome o que houver) sem exceção: antes de ler confere o tamanho
         * declarado (int de caracteres UTF-16; -1 = null) contra o que sobra, para que um CarInfo truncado seja REJEITADO
         * em vez de virar string nula. Layout: int n, depois (n+1) chars de 2 bytes (com terminador), alinhado a 4 bytes.
         */
        @Override public String readString() {
            need(4);
            int pos = p.dataPosition();
            int n = p.readInt();
            p.setDataPosition(pos);
            if (n == -1) return p.readString();
            if (n < 0 || n > 4096) throw new NwdParseException("string com tamanho inválido: " + n);
            int bytes = (((n + 1) * 2) + 3) & ~3;
            need(4 + bytes);
            return p.readString();
        }

        @Override public int remaining() { return p.dataAvail(); }
    }
}
