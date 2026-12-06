package br.os308.shell.core;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/**
 * Inicia o serviço do rádio da NWD quando o USUÁRIO abre a tela Rádio e o serviço não está rodando (campo 2026-12-06:
 * com o 308 OS como HOME ninguém o iniciava; quem o iniciava era o kernel NWD ao trocar para a fonte 4). Só ação explícita
 * do usuário, uma tentativa por abertura da tela, nunca em segundo plano/boot. Sem startService o bind entrega um Binder
 * sem kernel (NWD_REVERSE_ENGINEERING.md §12.2), por isso o start precede o bind do NwdMediaBinderLink.
 * Fica fora de media/ de propósito: a varredura read-only (NwdReadOnlySweepTest) proíbe startService lá.
 */
public final class RadioServiceStarter {
    private RadioServiceStarter() {}

    public static final String PKG = "com.nwd.radio.service";
    /** Equivale a {@code am startservice -n com.nwd.radio.service/.RadioService -a ACTION} (validado em campo 12-06). */
    public static final String CLASS = "com.nwd.radio.service.RadioService";
    public static final String ACTION = "com.nwd.radio.service.ACTION_RADIO_SERVICE";

    public enum Decision { START, SKIP_NOT_USER, SKIP_RUNNING, SKIP_ALREADY_TRIED }

    /**
     * Política pura. A troca de fonte (ADR-009) é aceita pela NWD mas NÃO inicia o RadioService (campo 12-06: "radio is not
     * open"), então o start explícito não depende da fonte: só de ação do usuário, serviço parado e 1 tentativa por abertura.
     */
    public static Decision decide(boolean userInitiated, boolean running, boolean triedThisOpening) {
        if (!userInitiated) return Decision.SKIP_NOT_USER;
        if (triedThisOpening) return Decision.SKIP_ALREADY_TRIED;
        if (running) return Decision.SKIP_RUNNING;
        return Decision.START;
    }

    /** Algum serviço do pacote do rádio da NWD está rodando (API 25 ainda lista serviços de outros apps). */
    public static boolean isRunning(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningServiceInfo> l = am == null ? null : am.getRunningServices(Integer.MAX_VALUE);
            if (l == null) return false;
            for (ActivityManager.RunningServiceInfo i : l) {
                if (i.service != null && PKG.equals(i.service.getPackageName())) return true;
            }
        } catch (RuntimeException ignored) { /* sem lista: tratado como não rodando */ }
        return false;
    }

    /** startService da ação do rádio, limitado ao pacote da NWD. Devolve null se aceito, ou o motivo da falha. */
    public static String start(Context ctx) {
        try {
            Intent i = new Intent(ACTION).setComponent(new android.content.ComponentName(PKG, CLASS));
            return ctx.getApplicationContext().startService(i) != null ? null : "serviço do rádio da NWD não encontrado";
        } catch (RuntimeException e) {
            return "não foi possível iniciar o serviço do rádio da NWD (" + e.getClass().getSimpleName() + ")";
        }
    }
}
