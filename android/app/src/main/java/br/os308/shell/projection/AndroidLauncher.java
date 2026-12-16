package br.os308.shell.projection;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import br.os308.shell.navigation.BcReturnPolicy;

/** Launcher real: só getLaunchIntentForPackage + startActivity (nenhuma permissão nova; sem Toast). */
public final class AndroidLauncher implements ExternalReceiverProjection.Launcher {
    private final Context ctx;

    public AndroidLauncher(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    @Override public boolean installed(String pkg) { return ctx.getPackageManager().getLaunchIntentForPackage(pkg) != null; }

    @Override
    public boolean launch(String pkg) {
        BcReturnPolicy.noteShellLaunched(pkg, android.os.SystemClock.elapsedRealtime());   // C12: aberto pelo Shell, não pelo botão do BC
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
