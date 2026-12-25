package br.os308.shell;

import android.app.Application;

import br.os308.shell.diagnostics.CrashLog;

/** Só instala o registro de fechamentos, nos dois processos (Shell e :aa). Nada mais é iniciado aqui. */
public final class ShellApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
    }
}
