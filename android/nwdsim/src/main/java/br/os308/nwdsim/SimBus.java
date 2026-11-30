package br.os308.nwdsim;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Pacotes/classes dos quatro simuladores e o "barramento" entre eles: startService explícito (os pacotes de simulação
 * nascem em estado "parado", onde broadcasts não chegam, mas startService explícito chega e o acorda).
 * O hub é o app CAN: único que escreve Settings.System e guarda o log.
 */
public final class SimBus {
    private SimBus() {}

    public static final String PKG_CAN = "com.nwd.can.setting";
    public static final String CLS_CAN = "com.nwd.can.service.CanService";
    public static final String PKG_BT = "com.bt.bc03";
    public static final String CLS_BT = "br.os308.nwdsim.bt.BtSimService";
    public static final String PKG_SETTING = "com.nwd.setting.service";
    public static final String CLS_SETTING = "br.os308.nwdsim.setting.SettingSimService";
    public static final String PKG_RADIO = "com.nwd.radio.service";
    public static final String CLS_RADIO = "br.os308.nwdsim.radio.RadioSimService";

    /** Ação de comando do hub (painel) para os simuladores de mídia. */
    public static final String ACTION_CONTROL = "br.os308.nwdsim.action.CONTROL";
    /** Ação dos simuladores de mídia para o hub: log, escrita de Settings, mudança de estado. */
    public static final String ACTION_HUB = "br.os308.nwdsim.action.HUB";

    public static final String X_CMD = "cmd", X_KEY = "key", X_VALUE = "value", X_SRC = "src", X_TEXT = "text",
            X_LEVEL = "level", X_TITLE = "title", X_ARTIST = "artist", X_NUM = "num";

    private static final String TAG = "nwdsim";

    public static final String[][] MEDIA_SERVICES = {{PKG_BT, CLS_BT}, {PKG_SETTING, CLS_SETTING}, {PKG_RADIO, CLS_RADIO}};

    /** startService explícito; engole falhas (pacote não instalado etc.). Devolve true se o sistema aceitou. */
    public static boolean start(Context ctx, String pkg, String cls, Intent i) {
        try {
            i.setComponent(new ComponentName(pkg, cls));
            return ctx.startService(i) != null;
        } catch (RuntimeException e) {
            Log.w(TAG, "startService " + pkg + " falhou: " + e);
            return false;
        }
    }

    public static boolean toHub(Context ctx, Intent i) {
        i.setAction(ACTION_HUB);
        return start(ctx, PKG_CAN, CLS_CAN, i);
    }

    public static boolean toMedia(Context ctx, String pkg, String cls, Intent i) {
        i.setAction(ACTION_CONTROL);
        return start(ctx, pkg, cls, i);
    }
}
