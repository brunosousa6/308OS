package br.os308.shell.media;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.function.IntSupplier;

/**
 * Cliente Binder CRU (sem AIDL) dos serviços da NWD usados pelo ADR-008: BTFeature, SettingFeature e RadioFeature.
 * ÚNICO ponto de transact de mídia: só aceita um {@link NwdMediaGuard.Verdict} APROVADO e escreve o Parcel a partir do
 * comando aprovado (o que foi checado é o que é enviado). Deve ser chamado em THREAD DE FUNDO (bloqueia até
 * {@link #CONNECT_WAIT_MS} esperando a conexão e durante o transact); nunca na main.
 *
 * Bind: Intent explícito (ação + pacote) e flags 0, SEM BIND_AUTO_CREATE e SEM startService: o Shell não cria nem inicia
 * serviços da NWD. Se o serviço não estiver rodando, onServiceConnected não chega e o comando falha com mensagem honesta.
 *  - BT: ação com.bt.ACTION_START_SERVICE (BTConstant.java:9; manifesto de com.bt.bc03). O serviço é iniciado no boot
 *    (BootReceiver.java:20-21, startService) e seu onCreate tem efeitos colaterais (serviço BT (com.bt.bc03):121-136); o onBind faz
 *    initData (7 consultas AT#, aceito no ADR-008). Não é iniciado por nós.
 *  - Ajustes: ação com.nwd.setting.service.ACTION_SETTING_SERVICE (SettingConstant.java:20); a NWD o liga com
 *    BIND_AUTO_CREATE a partir do BT (serviço BT (com.bt.bc03):217-221), então roda junto.
 *  - Rádio: ação com.nwd.radio.service.ACTION_RADIO_SERVICE (manifesto); o onBind só devolve o RadioFeature e NÃO chama
 *    InitFM/registCallback (serviço de rádio (com.nwd.radio.service):221-224). Quem inicia é o kernel na fonte 4 (MCUDeviceManager, §13.1).
 * Nunca é feita a transação registCallback nem qualquer outra fora da lista do guarda.
 * Verificação: descritores/tx CONFIRMADOS no jadx; comportamento na central NÃO VERIFICADO.
 */
final class NwdMediaBinderLink {
    private static final String TAG = "308os.nwdmedia";
    static final long CONNECT_WAIT_MS = 2000;
    static final long RECONNECT_WAIT_MS = 600;

    /** Resultado de uma chamada. {@code value}: retorno booleano do BT (tx 23/24), quando houver. */
    static final class Result {
        final boolean ok;
        final boolean value;
        final String error;
        /** BT tx 38: {MAC, nome} do aparelho conectado (null = nenhum). */
        final String[] device;
        /** BT tx 52: estado da chamada. Setting tx 7: parâmetro de áudio. */
        final int number;

        private Result(boolean ok, boolean value, String error, String[] device, int number) {
            this.ok = ok;
            this.value = value;
            this.error = error;
            this.device = device;
            this.number = number;
        }

        private Result(boolean ok, boolean value, String error) { this(ok, value, error, null, 0); }

        static Result fail(String why) { return new Result(false, false, why); }
    }

    private static final class Conn implements ServiceConnection {
        final String action, pkg, name;
        volatile IBinder binder;
        boolean bound;          // bindService aceito e ainda não desfeito (guardado por this)
        boolean everConnected;

        Conn(String name, String action, String pkg) {
            this.name = name;
            this.action = action;
            this.pkg = pkg;
        }

        @Override public synchronized void onServiceConnected(ComponentName n, IBinder b) {
            binder = b;
            everConnected = true;
            notifyAll();
        }

        @Override public synchronized void onServiceDisconnected(ComponentName n) {
            binder = null;
        }
    }

    private final Context app;
    private final Conn bt = new Conn("Bluetooth", "com.bt.ACTION_START_SERVICE", "com.bt.bc03");
    private final Conn setting = new Conn("ajustes de áudio", "com.nwd.setting.service.ACTION_SETTING_SERVICE", "com.nwd.setting.service");
    private final Conn radio = new Conn("rádio", "com.nwd.radio.service.ACTION_RADIO_SERVICE", "com.nwd.radio.service");

    NwdMediaBinderLink(Context ctx) { this.app = ctx.getApplicationContext(); }

    private Conn connFor(String descriptor) {
        if (NwdMediaGuard.DESC_BT.equals(descriptor)) return bt;
        if (NwdMediaGuard.DESC_SETTING.equals(descriptor)) return setting;
        if (NwdMediaGuard.DESC_RADIO.equals(descriptor)) return radio;
        return null;
    }

    private IBinder obtain(Conn c) {
        IBinder b = c.binder;
        if (b != null && b.isBinderAlive()) return b;
        synchronized (c) {
            if (!c.bound) {
                boolean ok;
                try {
                    ok = app.bindService(new Intent(c.action).setPackage(c.pkg), c, 0);   // flags 0: sem BIND_AUTO_CREATE
                } catch (SecurityException e) {
                    ok = false;
                }
                Log.d(TAG, "bindService " + c.name + " -> " + ok);
                if (!ok) {
                    try { app.unbindService(c); } catch (RuntimeException ignored) { /* nada a soltar */ }
                    return null;
                }
                c.bound = true;
            }
            long wait = c.everConnected ? RECONNECT_WAIT_MS : CONNECT_WAIT_MS;
            long end = System.currentTimeMillis() + wait;
            while (c.binder == null) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                try {
                    c.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            return c.binder;
        }
    }

    /** O serviço de ajustes da NWD está de pé? Só liga com flags 0 (não o inicia) e não faz transação. Thread de fundo: pode esperar até 2 s. */
    boolean settingServiceRunning() {
        IBinder b = obtain(setting);
        return b != null && b.isBinderAlive();
    }

    /** Envia o comando APROVADO. Thread de fundo. */
    Result call(NwdMediaGuard.Verdict v) {
        if (v == null || !v.allowed || v.command.kind != NwdMediaGuard.Kind.BINDER || v.layout == null) {
            throw new IllegalArgumentException("link: só comando Binder aprovado pelo NwdMediaGuard");
        }
        final NwdMediaGuard.Command cmd = v.command;
        Conn c = connFor(cmd.target);
        if (c == null) throw new IllegalArgumentException("link: descritor sem serviço");
        IBinder b = obtain(c);
        if (b == null) {
            return Result.fail("serviço da NWD (" + c.name + ") não está rodando; o Shell não o inicia");
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(cmd.target);
            int ai = 0;
            for (int i = 0; i < v.layout.length(); i++) {
                char k = v.layout.charAt(i);
                if (k == 'S') data.writeString(cmd.str);
                else if (k == 'D') writeBtDevice(data, cmd.str);
                else if (k == 'B') data.writeByte((byte) cmd.arg(ai++));
                else data.writeInt(cmd.arg(ai++));
            }
            b.transact(cmd.tx, data, reply, 0);
            reply.readException();
            if (NwdMediaGuard.DESC_SETTING.equals(cmd.target) && cmd.tx == 7) {
                return readSettingInt(reply.dataAvail(), reply::readInt);
            }
            boolean bt = NwdMediaGuard.DESC_BT.equals(cmd.target);
            if (bt && cmd.tx == 38) {        // BTDevice: int presente, MAC, nome, (classe, serviço, pareado, índice, senha OBD)
                String[] dev = null;
                if (reply.readInt() != 0) dev = new String[] {reply.readString(), reply.readString()};
                return new Result(true, dev != null, null, dev, 0);
            }
            if (bt && cmd.tx == 52) return new Result(true, true, null, null, reply.readInt());
            boolean val = false;
            if (bt) val = reply.readInt() != 0;
            return new Result(true, val, null);
        } catch (RemoteException | RuntimeException e) {
            return Result.fail("falha no serviço da NWD: " + e.getClass().getSimpleName());
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static Result readSettingInt(int availableBytes, IntSupplier readInt) {
        if (availableBytes < Integer.BYTES) return Result.fail("resposta curta do getAudioParam (tx 7): int ausente");
        return new Result(true, false, null, null, readInt.getAsInt());
    }

    /**
     * BTDevice.writeToParcel (com.bt.bc03, jadx): marcador 1, endereço, nome, classe, serviço, pareado, índice, senha OBD.
     * Índice -1 e classe 0 fazem o connectDevice_BC conectar pelo endereço (BTManager.connectDevice_BC).
     */
    private static void writeBtDevice(Parcel p, String mac) {
        p.writeInt(1);
        p.writeString(mac);
        p.writeString("");
        p.writeInt(0);
        p.writeInt(0);
        p.writeInt(1);
        p.writeInt(-1);
        p.writeString("");
    }

    /** Solta os binds (idempotente). */
    void release() {
        Conn[] all = {bt, setting, radio};
        for (Conn c : all) {
            synchronized (c) {
                if (c.bound) {
                    try { app.unbindService(c); } catch (RuntimeException ignored) { /* já solto */ }
                    c.bound = false;
                }
                c.binder = null;
            }
        }
    }
}
