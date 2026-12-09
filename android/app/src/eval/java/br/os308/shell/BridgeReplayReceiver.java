package br.os308.shell;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import br.os308.shell.vehicle.RaiseObservation;

/**
 * SÓ no flavor eval (src/eval): alimenta a Vehicle Bridge (modo observação) com quadros FD SINTÉTICOS de um asset de teste, para
 * exercitar o painel "Raise (observação)" no AVD. Sempre SIMULADO; nunca toca o cockpit/Trip (a ponte só vai ao Diagnóstico).
 * Não existe no APK launcher (a classe e a declaração do manifest estão no source set eval). Zero TX: só lê um asset do próprio APK.
 *
 * <p>Uso (AVD, root): {@code adb root; adb shell am broadcast -n br.os308.shell.eval/br.os308.shell.BridgeReplayReceiver
 * -a br.os308.shell.action.BRIDGE_REPLAY --es name basic}. {@code name} escolhe entre os assets permitidos ({@link #NAMES}); sem
 * {@code name} usa "basic". Passar {@code --es hex FD09...} replica um único quadro hexadecimal.
 */
public final class BridgeReplayReceiver extends BroadcastReceiver {
    public static final String ACTION = "br.os308.shell.action.BRIDGE_REPLAY";
    static final String TAG = "308os.bridge";
    /** Lista fechada (sem caminho vindo do intent). */
    static final String[] NAMES = {"basic", "sentinel", "mixed"};

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        String hex = intent.getStringExtra("hex");
        String text;
        if (hex != null && !hex.trim().isEmpty()) {
            text = hex;
        } else {
            String name = intent.getStringExtra("name");
            if (name == null) name = "basic";
            boolean ok = false;
            for (String n : NAMES) if (n.equals(name)) ok = true;
            if (!ok) {
                Log.w(TAG, "replay: nome recusado (use basic|sentinel|mixed)");
                setResultData("replay=refused(name)");
                return;
            }
            try {
                text = readAsset(context, "bridge/replay_" + name + ".txt");
            } catch (IOException e) {
                Log.w(TAG, "replay: asset ilegível: " + e);
                setResultData("replay=error(asset)");
                return;
            }
        }
        RaiseObservation.ReplayResult r = RaiseObservation.get().replay(text);
        Log.i(TAG, r.text);
        setResultData(r.refused ? "replay=refused(launcher)" : "replay=ok;lines=" + r.lines + ";accepted=" + r.accepted + ";rejected=" + r.rejected);
    }

    private static String readAsset(Context c, String path) throws IOException {
        InputStream in = c.getAssets().open(path);
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[512];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally {
            in.close();
        }
    }
}
