package br.os308.nwdsim.bt;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import br.os308.nwdsim.SettingsBridge;
import br.os308.nwdsim.SimBus;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.SimServiceBase;
import br.os308.nwdsim.sim.BtModel;
import br.os308.nwdsim.sim.SimMaps;

/**
 * BTFeature SIMULADO (descritor com.bt.BTFeature). Só o que o Shell usa: tx 23 playControl(int) e tx 24 isBTMusicPlaying.
 * Ambas respondem writeNoException + int (1 = true), como o Shell espera. Quando a faixa/estado mudam, emite o broadcast
 * ID3 (Strings) só com A2DP conectado. Faixas FICTÍCIAS. O que o Shell enviou fica no log, com a checagem das
 * precondições do ADR-008 lidas de Settings (violação = o guarda do Shell falhou).
 */
public class BtSimService extends SimServiceBase {
    static final String DESCRIPTOR = "com.bt.BTFeature";
    static final String ACTION_ID3 = "com.bt.ACTION_AVRCP_MUSIC_ID3";
    static final String EXTRA_TITLE = "extra_avrcp_id3_title", EXTRA_ARTIST = "extra_avrcp_id3_artist";

    private final BtModel model = new BtModel();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override protected String tag() { return "bt"; }

    @Override protected String descriptor() { return DESCRIPTOR; }

    @Override protected boolean handle(int code, Parcel data, Parcel reply, String caller) throws RemoteException {
        switch (code) {
            case 23: {
                int arg = data.readInt();
                String bad = preconditions();
                SimLog.post(this, SimLog.CMD, "bt", "tx23 playControl(" + arg + ") de " + caller);
                if (bad != null) SimLog.post(this, SimLog.VIOL, "bt", "tx23 com precondição violada: " + bad);
                int before = model.a2dp(), idx = model.index();
                boolean ok = model.playControl(arg);
                if (ok) afterControl(before, idx);
                else SimLog.post(this, SimLog.WARN, "bt", "playControl recusado (arg inválido ou A2DP < 2): devolvendo false");
                reply.writeNoException();
                reply.writeInt(ok ? 1 : 0);
                return true;
            }
            case 24:
                SimLog.post(this, SimLog.CMD, "bt", "tx24 isBTMusicPlaying de " + caller + " -> " + model.playing());
                reply.writeNoException();
                reply.writeInt(model.playing() ? 1 : 0);
                return true;
            default:
                return false;
        }
    }

    /** Precondições do Shell (ADR-008) conforme Settings.System; null = todas atendidas. */
    private String preconditions() {
        int src = SettingsBridge.getInt(this, SimMaps.K_SOURCE, -1);
        int mcu = SettingsBridge.getInt(this, SimMaps.K_MCU_STATE, -1);
        int rev = SettingsBridge.getInt(this, SimMaps.K_BACKCAR, -1);
        int call = SettingsBridge.getInt(this, SimMaps.K_BT_STATE, -1);
        int a2dp = SettingsBridge.getInt(this, SimMaps.K_BT_A2DP, -1);
        StringBuilder b = new StringBuilder();
        if (src != 0) b.append("fonte=").append(src).append(" (esperado 0) ");
        if (mcu != 1) b.append("mcu_state=").append(mcu).append(" ");
        if (rev == 1) b.append("ré engatada ");
        if (call == 5) b.append("em chamada ");
        if (a2dp < 2) b.append("a2dp=").append(a2dp).append(" ");
        return b.length() == 0 ? null : b.toString().trim();
    }

    private void afterControl(int beforeA2dp, int beforeIdx) {
        if (model.a2dp() != beforeA2dp) report("a2dp", model.a2dp());
        SimLog.post(this, SimLog.INFO, "bt", "estado: a2dp=" + model.a2dp() + " faixa=" + model.title());
        sendId3("após playControl");
    }

    private void report(String key, int value) {
        SimBus.toHub(this, new Intent().putExtra(SimBus.X_CMD, "state").putExtra(SimBus.X_KEY, key).putExtra(SimBus.X_VALUE, String.valueOf(value)));
    }

    private void sendId3(String why) {
        if (!model.connected()) {
            SimLog.post(this, SimLog.INFO, "bt", "ID3 não enviado (A2DP < 2)");
            return;
        }
        sendBroadcast(new Intent(ACTION_ID3).putExtra(EXTRA_TITLE, model.title()).putExtra(EXTRA_ARTIST, model.artist()));
        SimLog.post(this, SimLog.INFO, "bt", "ID3 enviado (" + why + "): " + model.title() + " / " + model.artist());
    }

    @Override protected void onControl(final Intent i) {
        if (!SimBus.ACTION_CONTROL.equals(i.getAction())) return;
        String cmd = i.getStringExtra(SimBus.X_CMD);
        if (cmd == null) return;
        switch (cmd) {
            case "a2dp":
                model.setA2dp(i.getIntExtra(SimBus.X_NUM, 2));
                // o Shell apaga o título quando o A2DP não está conectado; reemite depois que a chave chegou
                main.postDelayed(new Runnable() {
                    @Override public void run() { sendId3("A2DP mudou"); }
                }, 400);
                break;
            case "track":
                model.setTrack(i.getIntExtra(SimBus.X_NUM, 0));
                sendId3("faixa escolhida no painel");
                break;
            case "title":
                model.setText(i.getStringExtra(SimBus.X_TITLE), i.getStringExtra(SimBus.X_ARTIST));
                sendId3("texto do painel");
                break;
            case "resend":
                sendId3("reenvio manual");
                break;
            default:
                break;
        }
    }
}
