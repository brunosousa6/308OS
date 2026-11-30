package br.os308.nwdsim.setting;

import android.os.Parcel;
import android.os.RemoteException;

import br.os308.nwdsim.SettingsBridge;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.SimServiceBase;
import br.os308.nwdsim.sim.SimMaps;

/**
 * SettingFeature SIMULADO (descritor com.nwd.setting.service.SettingFeature). Só o que o Shell usa:
 * tx 6 setAudioParam(int tipo, int valor) e tx 31 setDspAudio(byte banda, byte valor). Registra o que chegou, confere as
 * precondições do ADR-008 (arm_ctrl_ic==1, tipo permitido, valor dentro de 0..max) e reflete o valor na chave de
 * Settings.System correspondente (via hub), como o EQ real faz. As bandas DSP (tx 31) ficam só em memória/log.
 */
public class SettingSimService extends SimServiceBase {
    static final String DESCRIPTOR = "com.nwd.setting.service.SettingFeature";

    private final int[] dspBands = new int[10];     // bandas 11..20

    @Override protected String tag() { return "setting"; }

    @Override protected String descriptor() { return DESCRIPTOR; }

    @Override protected boolean handle(int code, Parcel data, Parcel reply, String caller) throws RemoteException {
        switch (code) {
            case 6: {
                int type = data.readInt(), value = data.readInt();
                SimLog.post(this, SimLog.CMD, "setting", "tx6 setAudioParam(tipo=" + type + ", valor=" + value + ") de " + caller);
                String key = SimMaps.eqKeyOfType(type);
                int max = SimMaps.eqMax(type);
                if (key == null) {
                    SimLog.post(this, SimLog.VIOL, "setting", "tipo " + type + " fora do escopo do Shell {0,1,2,5,7,12,13,17}");
                } else if (value < 0 || value > max) {
                    SimLog.post(this, SimLog.VIOL, "setting", "valor " + value + " fora de 0.." + max + " para o tipo " + type);
                }
                armCheck();
                if (key != null) SettingsBridge.put(this, false, key, String.valueOf(value));
                reply.writeNoException();
                return true;
            }
            case 31: {
                int band = data.readByte(), value = data.readByte();
                SimLog.post(this, SimLog.CMD, "setting", "tx31 setDspAudio(banda=" + band + ", valor=" + value + ") de " + caller);
                if (band < 11 || band > 20) SimLog.post(this, SimLog.VIOL, "setting", "banda " + band + " fora de 11..20");
                else dspBands[band - 11] = value;
                if (value < 0 || value > 14) SimLog.post(this, SimLog.VIOL, "setting", "valor DSP " + value + " fora de 0..14 (dsp_max_eq sintético)");
                armCheck();
                reply.writeNoException();
                return true;
            }
            default:
                return false;
        }
    }

    private void armCheck() {
        int arm = SettingsBridge.getInt(this, SimMaps.K_ARM_IC, -1);
        if (arm != 1) SimLog.post(this, SimLog.VIOL, "setting", "EQ enviado com arm_ctrl_ic=" + arm + " (esperado 1)");
    }
}
