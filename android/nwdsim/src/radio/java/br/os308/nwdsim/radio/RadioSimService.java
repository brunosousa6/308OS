package br.os308.nwdsim.radio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Parcel;
import android.os.RemoteException;

import br.os308.nwdsim.SettingsBridge;
import br.os308.nwdsim.SimBus;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.SimServiceBase;
import br.os308.nwdsim.sim.RadioModel;
import br.os308.nwdsim.sim.SimMaps;

/**
 * RadioFeature SIMULADO (descritor com.nwd.radio.service.RadioFeature): tx 3 seek, 4 search, 26 prefeb (int 0/1) e
 * tx 5 changeBand. Também registra, em tempo de execução (como a NWD), os dois broadcasts que o Shell envia a este pacote:
 * pedido de frequência e sintonia direta. A frequência (Integer) e a banda (Byte) saem em ACTION_SEND_RADIO_FREQUENCE_NEW
 * só com a fonte 4 (mcu_current_source). Estações FICTÍCIAS.
 */
public class RadioSimService extends SimServiceBase {
    static final String DESCRIPTOR = "com.nwd.radio.service.RadioFeature";
    static final String ACTION_REQUEST = "com.nwd.action.radiowidget_request_frequence";
    static final String ACTION_SET = "com.nwd.action.ACTION_SET_RADIO_FREQUENCE";
    static final String EXTRA_SET = "extra_radio_frequence";
    static final String ACTION_FREQ = "com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW";
    static final String EXTRA_FREQ = "extra_frequence", EXTRA_BAND = "extra_band";

    private final RadioModel radio = new RadioModel();
    private BroadcastReceiver receiver;

    @Override protected String tag() { return "radio"; }

    @Override protected String descriptor() { return DESCRIPTOR; }

    @Override protected void onReady() {
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (ACTION_REQUEST.equals(i.getAction())) {
                    SimLog.post(c, SimLog.CMD, "radio", "broadcast radiowidget_request_frequence (pedido de frequência)");
                    emit("pedido do Shell");
                } else if (ACTION_SET.equals(i.getAction())) {
                    int f = i.getIntExtra(EXTRA_SET, -1);
                    SimLog.post(c, SimLog.CMD, "radio", "broadcast ACTION_SET_RADIO_FREQUENCE extra=" + f);
                    if (SettingsBridge.getInt(c, SimMaps.K_SOURCE, -1) != 4) {
                        SimLog.post(c, SimLog.VIOL, "radio", "sintonia enviada com fonte != 4");
                    }
                    if (radio.fm() && radio.set(radio.band(), f)) {
                        report();
                        emit("sintonia direta");
                    } else {
                        SimLog.post(c, SimLog.WARN, "radio", "sintonia recusada (banda não FM ou fora de 8750..10800)");
                    }
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(ACTION_REQUEST);
        f.addAction(ACTION_SET);
        registerReceiver(receiver, f);
    }

    @Override protected void onShutdown() {
        if (receiver != null) {
            try { unregisterReceiver(receiver); } catch (RuntimeException ignored) { /* já solto */ }
            receiver = null;
        }
    }

    @Override protected boolean handle(int code, Parcel data, Parcel reply, String caller) throws RemoteException {
        switch (code) {
            case 3: case 4: case 26: {
                int arg = data.readInt();
                SimLog.post(this, SimLog.CMD, "radio", "tx" + code + " " + (code == 3 ? "seek" : code == 4 ? "search" : "prefeb") + "(" + arg + ") de " + caller);
                if (arg != 0 && arg != 1) SimLog.post(this, SimLog.VIOL, "radio", "argumento " + arg + " fora de {0,1}");
                sourceCheck();
                if (code == 3) radio.seek(arg == 1);
                else if (code == 4) radio.search(arg == 1);
                else radio.prefab(arg == 1);
                finish(reply);
                return true;
            }
            case 5:
                SimLog.post(this, SimLog.CMD, "radio", "tx5 changeBand de " + caller);
                sourceCheck();
                radio.changeBand();
                finish(reply);
                return true;
            default:
                return false;
        }
    }

    private void finish(Parcel reply) {
        reply.writeNoException();
        report();
        emit("após comando");
    }

    private void sourceCheck() {
        int src = SettingsBridge.getInt(this, SimMaps.K_SOURCE, -1);
        if (src != 4) SimLog.post(this, SimLog.VIOL, "radio", "comando de rádio com fonte=" + src + " (esperado 4)");
    }

    /** Avisa o hub do novo estado (painel). */
    private void report() {
        SimBus.toHub(this, new Intent().putExtra(SimBus.X_CMD, "state").putExtra(SimBus.X_KEY, "radio_band").putExtra(SimBus.X_VALUE, String.valueOf(radio.band())));
        SimBus.toHub(this, new Intent().putExtra(SimBus.X_CMD, "state").putExtra(SimBus.X_KEY, "radio_freq").putExtra(SimBus.X_VALUE, String.valueOf(radio.freq())));
    }

    /** Broadcast de frequência: Integer + Byte, só com a fonte 4. */
    private void emit(String why) {
        if (SettingsBridge.getInt(this, SimMaps.K_SOURCE, -1) != 4) {
            SimLog.post(this, SimLog.INFO, "radio", "frequência não emitida (fonte != 4)");
            return;
        }
        sendBroadcast(new Intent(ACTION_FREQ).putExtra(EXTRA_FREQ, Integer.valueOf(radio.freq())).putExtra(EXTRA_BAND, Byte.valueOf((byte) radio.band())));
        SimLog.post(this, SimLog.INFO, "radio", "frequência emitida (" + why + "): banda " + radio.band() + " freq " + radio.freq());
    }

    @Override protected void onControl(Intent i) {
        if (!SimBus.ACTION_CONTROL.equals(i.getAction())) return;
        String cmd = i.getStringExtra(SimBus.X_CMD);
        if ("tune".equals(cmd)) {
            if (!radio.set(i.getIntExtra(SimBus.X_KEY, 0), i.getIntExtra(SimBus.X_NUM, 0))) {
                SimLog.post(this, SimLog.WARN, "radio", "banda/frequência do painel fora da faixa; ignorado");
                return;
            }
            emit("painel");
        } else if ("emit".equals(cmd)) {
            radio.set(i.getIntExtra(SimBus.X_KEY, 0), i.getIntExtra(SimBus.X_NUM, 0));
            emit("fonte mudou para rádio");
        }
    }
}
