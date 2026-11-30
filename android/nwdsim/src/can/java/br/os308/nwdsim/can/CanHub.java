package br.os308.nwdsim.can;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import br.os308.nwdsim.ParcelOut;
import br.os308.nwdsim.SettingsBridge;
import br.os308.nwdsim.SimBus;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.sim.CarInfoWire;
import br.os308.nwdsim.sim.DoorFrame;
import br.os308.nwdsim.sim.ReplayScript;
import br.os308.nwdsim.sim.SimMaps;
import br.os308.nwdsim.sim.SimState;

/**
 * Hub do simulador (vive no processo do app CAN): estado sintético do carro, listas de callbacks inscritos pelo Shell
 * (17/27/11), cadência do CarInfo (dois objetos alternados), broadcasts de estado, escrita de Settings.System, replay.
 * Toda mutação roda na thread "nwdsim-hub". Nada aqui é dado real: tudo vem de {@link SimState}.
 */
public final class CanHub {
    static final String CB_DESCRIPTOR = "com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback";
    static final int CB_CAN_DATA = 1, CB_CAR_INFO = 2;
    static final int TX_ADD_CAR = 17, TX_REMOVE_CAR = 18, TX_ADD_TYPED = 27, TX_REMOVE_TYPED = 28, TX_ADD_DOOR = 11, TX_REMOVE_DOOR = 12;

    static final String ACTION_BACKCAR = "com.android.action.ACTION_BACKCAR_STATE_CHANGE", EXTRA_BACKCAR = "extra_back_state";
    static final String ACTION_ILL = "com.nwd.ACTION_ILL_STATE_CHANGE", EXTRA_ILL = "extra_ill_state";
    static final String ACTION_DOOR_NOTICE = "com.nwd.ACTION_CAN_DOOR_STATE_CHANGE", EXTRA_DOOR_NOTICE = "extra_can_door_state";

    private static CanHub instance;

    public static synchronized CanHub get(Context ctx) {
        if (instance == null) instance = new CanHub(ctx.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final HandlerThread thread = new HandlerThread("nwdsim-hub");
    private final Handler h;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private final List<IBinder> carCbs = new ArrayList<>(), typedCbs = new ArrayList<>(), doorCbs = new ArrayList<>();
    private final List<IBinder.DeathRecipient> deaths = new ArrayList<>();
    private final List<IBinder> deathOwners = new ArrayList<>();
    private final CopyOnWriteArrayList<Runnable> stateListeners = new CopyOnWriteArrayList<>();

    private volatile SimState state = new SimState();
    private volatile boolean carInfoOn = true, doorsOnRegister = true;
    private boolean sendB;
    private boolean legacyWarned;
    private volatile int sentA, sentB, sentDoors;

    private ReplayScript replay;
    private long replayStart;
    private volatile String replayStatus = "parado";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try {
                tickOnce();
            } catch (RuntimeException e) {
                SimLog.post(app, SimLog.WARN, "can", "tick: " + e);
            }
            h.postDelayed(this, 500);
        }
    };

    private final Runnable doorNoticeOff = new Runnable() {
        @Override public void run() { noticeDoor(false); }
    };

    private CanHub(Context app) {
        this.app = app;
        SimLog.setHubLocal(true);
        thread.start();
        h = new Handler(thread.getLooper());
        h.post(new Runnable() {
            @Override public void run() {
                seedSettings();
                SimLog.post(CanHub.this.app, SimLog.INFO, "can", "hub iniciado (dados SINTÉTICOS; só emulador)");
            }
        });
        h.postDelayed(tick, 500);
    }

    // ---- API da UI/serviço (qualquer thread)

    public SimState snapshot() { return state; }

    public void addStateListener(Runnable r) { stateListeners.add(r); }

    public void removeStateListener(Runnable r) { stateListeners.remove(r); }

    public void set(final String key, final double value) {
        h.post(new Runnable() {
            @Override public void run() { applySet(key, value, false); }
        });
    }

    public void setCarInfoOn(boolean on) {
        carInfoOn = on;
        SimLog.post(app, SimLog.INFO, "can", "CarInfo " + (on ? "ligado" : "DESLIGADO (teste de dados desatualizados)"));
        notifyUi();
    }

    public boolean carInfoOn() { return carInfoOn; }

    public void setDoorsOnRegister(boolean on) { doorsOnRegister = on; notifyUi(); }

    public boolean doorsOnRegister() { return doorsOnRegister; }

    public String status() {
        synchronized (lock) {
            return "17:" + carCbs.size() + " 27:" + typedCbs.size() + " portas(11):" + doorCbs.size() + "  enviados A=" + sentA
                    + " B=" + sentB + " portas=" + sentDoors;
        }
    }

    public String replayStatus() { return replayStatus; }

    public void resendDoors() {
        h.post(new Runnable() {
            @Override public void run() { pushDoors(DoorFrame.encode(state), "reenvio manual"); }
        });
    }

    /** Falha de propósito: quadro de portas com terminador errado (o Shell deve mostrar portas desconhecidas). */
    public void sendBadDoorFrame() {
        h.post(new Runnable() {
            @Override public void run() { pushDoors(DoorFrame.encodeInvalid(), "quadro INVÁLIDO de propósito"); }
        });
    }

    /** Falha de propósito: CarInfo truncado (o Shell deve rejeitar e mostrar erro de layout). */
    public void sendBadCarInfo() {
        h.post(new Runnable() {
            @Override public void run() { pushCarInfo(CarInfoWire.objectB(state), 20, "CarInfo TRUNCADO (20 de 142 campos) de propósito"); }
        });
    }

    // ---- inscrições (thread de Binder)

    /** Registra/cancela um callback do Shell. {@code code}: 17/18, 27/28, 11/12. */
    public void register(final int code, final IBinder cb, final String who) {
        if (cb == null) {
            SimLog.post(app, SimLog.VIOL, "can", "tx " + code + " sem Binder de callback, de " + who);
            return;
        }
        boolean add = code == TX_ADD_CAR || code == TX_ADD_TYPED || code == TX_ADD_DOOR;
        List<IBinder> list = code == TX_ADD_CAR || code == TX_REMOVE_CAR ? carCbs : code == TX_ADD_TYPED || code == TX_REMOVE_TYPED ? typedCbs : doorCbs;
        boolean changed;
        synchronized (lock) {
            if (add) {
                changed = !list.contains(cb);
                if (changed) list.add(cb);
            } else {
                changed = list.remove(cb);
            }
        }
        if (add && changed) linkDeath(cb);
        String name = code == TX_ADD_CAR ? "addCarInfoCallBack(17)" : code == TX_REMOVE_CAR ? "removeCarInfoCallBack(18)"
                : code == TX_ADD_TYPED ? "addCanCarInfoCallBack(27)" : code == TX_REMOVE_TYPED ? "removeCanCarInfoCallBack(28)"
                : code == TX_ADD_DOOR ? "addDoorCallBack(11)" : "removeDoorCallBack(12)";
        SimLog.post(app, SimLog.CMD, "can", name + " de " + who + (changed ? "" : " (sem mudança)"));
        notifyUi();
        if (add && changed && code == TX_ADD_DOOR && doorsOnRegister) {
            h.post(new Runnable() {
                @Override public void run() { pushDoors(DoorFrame.encode(state), "ao inscrever (conveniência do simulador; NÃO VERIFICADO na NWD)"); }
            });
        }
    }

    private void linkDeath(final IBinder cb) {
        IBinder.DeathRecipient d = new IBinder.DeathRecipient() {
            @Override public void binderDied() { drop(cb, "binder do Shell morreu"); }
        };
        try {
            cb.linkToDeath(d, 0);
            synchronized (lock) { deaths.add(d); deathOwners.add(cb); }
        } catch (RemoteException e) {
            drop(cb, "binder já morto");
        }
    }

    private void drop(IBinder cb, String why) {
        synchronized (lock) {
            carCbs.remove(cb);
            typedCbs.remove(cb);
            doorCbs.remove(cb);
        }
        SimLog.post(app, SimLog.INFO, "can", "callback removido: " + why);
        notifyUi();
    }

    private IBinder[] copy(List<IBinder> l) {
        synchronized (lock) { return l.toArray(new IBinder[0]); }
    }

    // ---- comandos dos outros simuladores (startService -> hub)

    public void onHubCommand(final Intent i) {
        final String cmd = i.getStringExtra(SimBus.X_CMD);
        if (cmd == null) return;
        final int level = i.getIntExtra(SimBus.X_LEVEL, SimLog.INFO);
        final String src = i.getStringExtra(SimBus.X_SRC), text = i.getStringExtra(SimBus.X_TEXT);
        final String key = i.getStringExtra(SimBus.X_KEY), value = i.getStringExtra(SimBus.X_VALUE);
        h.post(new Runnable() {
            @Override public void run() {
                if ("log".equals(cmd)) {
                    SimLog.add(level, src == null ? "?" : src, text == null ? "" : text);
                } else if ("put".equals(cmd) && key != null && value != null) {
                    SettingsBridge.put(app, true, key, value);
                } else if ("set".equals(cmd) && key != null && value != null) {
                    // roteiros por adb: am startservice ... --es cmd set --es key door_fl --es value 1 (com todos os efeitos)
                    try {
                        applySet(key, Double.parseDouble(value), false);
                    } catch (RuntimeException e) {
                        SimLog.post(app, SimLog.WARN, "can", "set inválido " + key + "=" + value);
                    }
                } else if ("replay".equals(cmd) && key != null) {
                    startReplay(key, "1".equals(value));
                } else if ("stopreplay".equals(cmd)) {
                    stopReplay();
                } else if ("state".equals(cmd) && key != null && value != null) {
                    try {
                        applySet(key, Double.parseDouble(value), true);
                    } catch (RuntimeException e) {
                        SimLog.post(app, SimLog.WARN, "can", "estado inválido " + key + "=" + value);
                    }
                }
            }
        });
    }

    // ---- aplicação do estado (thread do hub)

    private void seedSettings() {
        for (String[] kv : SimMaps.seeds()) SettingsBridge.put(app, true, kv[0], kv[1]);
        // alinha chaves ao estado inicial
        SimState s = state;
        SettingsBridge.put(app, true, SimMaps.K_BT_A2DP, String.valueOf(s.intVal("a2dp")));
    }

    private void applySet(String key, double value, boolean fromMedia) {
        SimState next = state.copy();
        if (!next.set(key, value)) return;
        state = next;
        publishEffects(key, next, fromMedia);
        notifyUi();
    }

    private void publishEffects(String key, SimState s, boolean fromMedia) {
        switch (key) {
            case "door_fl": case "door_fr": case "door_bl": case "door_br": case "trunk": case "hood":
                pushDoors(DoorFrame.encode(s), "mudança de porta");
                noticeDoor(true);
                h.removeCallbacks(doorNoticeOff);
                h.postDelayed(doorNoticeOff, 4500);
                break;
            case "reverse":
                SettingsBridge.put(app, true, SimMaps.K_BACKCAR, s.bool("reverse") ? "1" : "0");
                bcast(ACTION_BACKCAR, EXTRA_BACKCAR, s.bool("reverse"));
                break;
            case "ill":
                SettingsBridge.put(app, true, SimMaps.K_NO_SOURCE, s.bool("ill") ? "2" : "0");
                bcast(ACTION_ILL, EXTRA_ILL, s.bool("ill"));
                break;
            case "source":
                SettingsBridge.put(app, true, SimMaps.K_SOURCE, String.valueOf(s.intVal("source")));
                if (s.intVal("source") == 4) radioCmd("emit", s);
                break;
            case "mcu_state": SettingsBridge.put(app, true, SimMaps.K_MCU_STATE, String.valueOf(s.intVal(key))); break;
            case "arm_ic": SettingsBridge.put(app, true, SimMaps.K_ARM_IC, String.valueOf(s.intVal(key))); break;
            case "bt_call": SettingsBridge.put(app, true, SimMaps.K_BT_STATE, String.valueOf(s.intVal(key))); break;
            case "a2dp":
                SettingsBridge.put(app, true, SimMaps.K_BT_A2DP, String.valueOf(s.intVal(key)));
                if (!fromMedia) {
                    SimBus.toMedia(app, SimBus.PKG_BT, SimBus.CLS_BT, new Intent().putExtra(SimBus.X_CMD, "a2dp").putExtra(SimBus.X_NUM, s.intVal(key)));
                }
                break;
            case "radio_freq": case "radio_band":
                if (!fromMedia) radioCmd("tune", s);
                break;
            default: break;
        }
    }

    private void radioCmd(String cmd, SimState s) {
        SimBus.toMedia(app, SimBus.PKG_RADIO, SimBus.CLS_RADIO, new Intent().putExtra(SimBus.X_CMD, cmd)
                .putExtra(SimBus.X_KEY, s.intVal("radio_band")).putExtra(SimBus.X_NUM, s.intVal("radio_freq")));
    }

    private void bcast(String action, String extra, boolean on) {
        app.sendBroadcast(new Intent(action).putExtra(extra, (byte) (on ? 1 : 0)));   // Byte, como a NWD (getByteExtra)
        SimLog.post(app, SimLog.INFO, "can", "broadcast " + action + " " + extra + "=" + (on ? 1 : 0));
    }

    private void noticeDoor(boolean show) {
        SettingsBridge.put(app, true, SimMaps.K_DOOR_NOTICE, show ? "1" : "0");
        app.sendBroadcast(new Intent(ACTION_DOOR_NOTICE).putExtra(EXTRA_DOOR_NOTICE, (byte) (show ? 1 : 0)));
    }

    // ---- envio aos callbacks (thread do hub; transact síncrono, sem segurar o lock)

    private void pushDoors(byte[] frame, String why) {
        IBinder[] cbs = copy(doorCbs);
        if (cbs.length == 0) return;
        for (IBinder cb : cbs) {
            Parcel d = Parcel.obtain();
            Parcel r = Parcel.obtain();
            try {
                d.writeInterfaceToken(CB_DESCRIPTOR);
                d.writeByteArray(frame);
                cb.transact(CB_CAN_DATA, d, r, 0);
                r.readException();
                sentDoors++;
            } catch (RemoteException e) {
                drop(cb, "RemoteException em portas");
            } catch (RuntimeException e) {
                SimLog.post(app, SimLog.VIOL, "can", "o Shell recusou o quadro de portas: " + e);
            } finally {
                r.recycle();
                d.recycle();
            }
        }
        SimLog.post(app, SimLog.INFO, "can", "quadro de portas enviado (" + why + "): " + hex(frame));
        notifyUi();
    }

    private void pushCarInfo(Object[] vals, int truncateAt, String label) {
        IBinder[] cbs = copy(carCbs);
        boolean typed;
        synchronized (lock) { typed = !typedCbs.isEmpty(); }
        for (IBinder cb : cbs) {
            Parcel d = Parcel.obtain();
            Parcel r = Parcel.obtain();
            try {
                d.writeInterfaceToken(CB_DESCRIPTOR);
                if (typed || truncateAt >= 0) {
                    d.writeInt(1);                                   // marca "não-nulo" do tipo composto
                    if (truncateAt >= 0) CarInfoWire.writeTruncated(new ParcelOut(d), vals, truncateAt);
                    else CarInfoWire.write(new ParcelOut(d), vals);
                    cb.transact(CB_CAR_INFO, d, r, 0);
                } else {                                             // sem inscrição 27: serviço só manda bytes legados
                    d.writeByteArray(new byte[] {0});
                    cb.transact(CB_CAN_DATA, d, r, 0);
                    if (!legacyWarned) {
                        legacyWarned = true;
                        SimLog.post(app, SimLog.WARN, "can", "sem inscrição 27: enviando só bytes legados (tx 1), sem CarInfo tipado");
                    }
                }
                r.readException();
            } catch (RemoteException e) {
                drop(cb, "RemoteException em CarInfo");
            } catch (RuntimeException e) {
                SimLog.post(app, SimLog.VIOL, "can", "o Shell recusou o CarInfo: " + e);
            } finally {
                r.recycle();
                d.recycle();
            }
        }
        if (label != null) SimLog.post(app, SimLog.INFO, "can", label);
    }

    private void tickOnce() {
        if (replay != null) replayStep();
        if (!carInfoOn) return;
        boolean b = sendB;
        sendB = !sendB;
        SimState s = state;
        boolean any;
        synchronized (lock) { any = !carCbs.isEmpty(); }
        if (!any) return;
        pushCarInfo(b ? CarInfoWire.objectB(s) : CarInfoWire.objectA(s), -1, null);
        if (b) sentB++; else sentA++;
        if ((sentA + sentB) % 8 == 0) notifyUi();
    }

    // ---- replay

    public List<String> replayNames() {
        List<String> l = new ArrayList<>();
        try {
            String[] a = app.getAssets().list("replay");
            if (a != null) for (String n : a) if (n.endsWith(".json")) l.add(n);
        } catch (IOException ignored) { /* sem assets */ }
        return l;
    }

    public void startReplay(final String assetName, final boolean forceLoop) {
        h.post(new Runnable() {
            @Override public void run() {
                try {
                    ReplayScript r = ReplayScript.parse(readAsset("replay/" + assetName));
                    replay = r;
                    replayStart = System.currentTimeMillis();
                    loopOverride = forceLoop;
                    SimLog.post(app, SimLog.INFO, "can", "replay iniciado: " + r.name + " (" + (int) r.duration() + " s, SINTÉTICO)");
                } catch (IOException | RuntimeException e) {
                    replay = null;
                    replayStatus = "erro: " + e.getMessage();
                    SimLog.post(app, SimLog.WARN, "can", "replay falhou: " + e.getMessage());
                }
                notifyUi();
            }
        });
    }

    private volatile boolean loopOverride;

    public void stopReplay() {
        h.post(new Runnable() {
            @Override public void run() {
                if (replay != null) SimLog.post(app, SimLog.INFO, "can", "replay parado");
                replay = null;
                replayStatus = "parado";
                notifyUi();
            }
        });
    }

    private void replayStep() {
        ReplayScript r = replay;
        double t = (System.currentTimeMillis() - replayStart) / 1000.0;
        if (t > r.duration()) {
            if (r.loop || loopOverride) {
                replayStart = System.currentTimeMillis();
                t = 0;
            } else {
                replay = null;
                replayStatus = "terminado";
                SimLog.post(app, SimLog.INFO, "can", "replay terminado");
                notifyUi();
                return;
            }
        }
        for (Map.Entry<String, Double> e : r.at(t).entrySet()) applySet(e.getKey(), e.getValue().doubleValue(), false);
        replayStatus = String.format(java.util.Locale.ROOT, "%s  t=%.0f/%.0f s", r.name, t, r.duration());
    }

    private String readAsset(String path) throws IOException {
        try (InputStream in = app.getAssets().open(path)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }

    // ---- util

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02X ", x & 0xFF));
        return s.toString().trim();
    }

    private void notifyUi() {
        ui.removeCallbacks(notifier);
        ui.postDelayed(notifier, 120);
    }

    private final Runnable notifier = new Runnable() {
        @Override public void run() { for (Runnable r : stateListeners) r.run(); }
    };
}
