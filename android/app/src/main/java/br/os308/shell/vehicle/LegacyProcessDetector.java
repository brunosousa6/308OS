package br.os308.shell.vehicle;

import android.app.ActivityManager;
import android.content.Context;

import java.util.List;

/**
 * Detecção BEST-EFFORT de processo LEGADO (O-08 fail-closed): outro processo do MESMO pacote com o MESMO nome de processo e outro pid,
 * que não conhece a trava {@link ObdOwnership} (ex.: vc27 órfão visto em campo 2026-12-08, depois de {@code install -r}).
 * Só leitura; NUNCA mata processo.
 *
 * <p>Limites (PROVÁVEL, NÃO_TESTADO_CARRO): (1) no API 25 {@code getRunningAppProcesses()} só lista processos do MESMO UID (o app
 * e seus processos {@code :aa}); (2) só vê o que o ActivityManager ainda rastreia: um órfão que o AMS já esqueceu não aparece;
 * (3) um processo de versão NOVA que liberou a trava (PREPARE_UPDATE fase 2) também parece "legado" até morrer: o processo novo
 * espera (backoff) em vez de disputar o adaptador; (4) o processo {@code :aa} tem outro nome ({@code pkg:aa}) e nunca conta.
 * Não há como reproduzir no AVD sem um segundo processo de versão antiga: a lógica é coberta em JVM com lista sintética.
 */
public final class LegacyProcessDetector {
    private LegacyProcessDetector() { }

    /** Processo visto (pid + nome), desacoplado de {@code RunningAppProcessInfo} para teste em JVM. */
    public static final class Proc {
        public final int pid;
        public final String name;

        public Proc(int pid, String name) {
            this.pid = pid;
            this.name = name;
        }
    }

    /**
     * Lógica pura. O nome próprio vem da entrada com {@code pid == myPid} (o API 25 não tem {@code getProcessName()}), senão de
     * {@code fallbackName} (nome do pacote). Compara o nome EXATAMENTE. Devolve "pid N" do primeiro encontrado ou null.
     */
    public static String find(List<Proc> procs, int myPid, String fallbackName) {
        if (procs == null) return null;
        String mine = fallbackName;
        for (Proc p : procs) if (p != null && p.pid == myPid && p.name != null) mine = p.name;
        if (mine == null) return null;
        for (Proc p : procs) {
            if (p != null && p.pid != myPid && mine.equals(p.name)) return "pid " + p.pid;
        }
        return null;
    }

    /** Detector real sobre o ActivityManager (binder, ms). Lança se a lista vier null (detecção não verificada: não bloqueia). */
    public static ObdOwnership.LegacyDetector forContext(final Context ctx) {
        final Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        return new ObdOwnership.LegacyDetector() {
            @Override public String findLegacy() {
                ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
                List<ActivityManager.RunningAppProcessInfo> l = am == null ? null : am.getRunningAppProcesses();
                if (l == null) throw new IllegalStateException("getRunningAppProcesses=null");
                java.util.ArrayList<Proc> ps = new java.util.ArrayList<>(l.size());
                for (ActivityManager.RunningAppProcessInfo i : l) ps.add(new Proc(i.pid, i.processName));
                return find(ps, android.os.Process.myPid(), app.getPackageName());
            }
        };
    }
}
