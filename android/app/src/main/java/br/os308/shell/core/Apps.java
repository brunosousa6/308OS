package br.os308.shell.core;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

import br.os308.shell.navigation.BcReturnPolicy;

/** Lançamento de apps/intents com verificação de instalação. Nada é instalado ou removido. */
public final class Apps {
    public static final String MAPS = "com.google.android.apps.maps";
    public static final String WAZE = "com.waze";
    public static final String IGO = "com.nng.igoprimoisr2013march24.javaclient";
    public static final String MIUDRIVE = "com.didi365.miudrive.navi";
    public static final String SPOTIFY = "com.spotify.music";
    public static final String YT_MUSIC = "com.google.android.apps.youtube.music";
    public static final String HUR = "gb.xxy.hr";
    public static final String VIPER = "com.pittvandewitt.viperfx";
    public static final String NWD_RADIO = "com.nwd.radio";
    public static final String NWD_BT_MUSIC = "com.nwd.bt.music";
    public static final String NWD_PHONE = "com.nwd.android.phone";
    public static final String NWD_CAN = "com.nwd.can.setting";
    public static final String NWD_AUDIO = "com.nwd.audioset";
    public static final String NWD_MYCAR = "com.nwd.mycar";
    public static final String CAR_SETTING = "com.android.car.setting";
    public static final String TORQUE = "org.prowl.torque";

    private Apps() {}

    public static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean launch(Context c, String pkg) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Toast.makeText(c, "Não instalado: " + pkg, Toast.LENGTH_SHORT).show();
            return false;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return start(c, i);
    }

    public static boolean start(Context c, Intent i) {
        // C12: marca o que o próprio Shell abre (Apps.launch/NativeSettings/AppsScreen passam por aqui) — BcReturnPolicy não devolve o que o usuário abriu
        if (i != null) BcReturnPolicy.noteShellLaunched(i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage(),
                android.os.SystemClock.elapsedRealtime());
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(c, "Não foi possível abrir: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    /** Navegação até um endereço: Google Maps (google.navigation:) → Waze → geo: genérico. */
    public static boolean navigate(Context c, String address) {
        if (address == null || address.trim().isEmpty()) {
            Toast.makeText(c, "Endereço não configurado (Configurações)", Toast.LENGTH_SHORT).show();
            return false;
        }
        String q = Uri.encode(address.trim());
        if (installed(c, MAPS)) return start(c, new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + q)).setPackage(MAPS));
        if (installed(c, WAZE)) return start(c, new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?navigate=yes&q=" + q)).setPackage(WAZE));
        return start(c, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + q)));
    }

    /** Abre o app ao lado (tela dividida) quando o sistema estiver em multi-janela; senão abre normalmente. */
    public static boolean launchAdjacent(Context c, String pkg, boolean inMultiWindow) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return launch(c, pkg);
        if (inMultiWindow) i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        return start(c, i);
    }
}
