package br.os308.shell.core;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;

/**
 * NATIVE-01: acessos explícitos às configurações originais (hora, menu do carro NWD CAN, tela/ajustes da central NWD).
 * Evidência estática: {@code docs/research/NATIVE01_PAINEL_ORIGINAL.md} §2. Cada entrada tem candidatos ORDENADOS; o primeiro
 * que resolve abre. Se nenhum resolve: mensagem clara e NENHUMA outra tela é aberta em silêncio. O fallback genérico
 * (Configurações do Android) só aparece quando declarado na entrada e com aviso. Abrir um menu não altera nada na central.
 * A lógica de escolha ({@link #pick}) é pura (sem Android) para teste na JVM.
 */
public final class NativeSettings {
    private NativeSettings() {}

    /** Candidato: componente explícito (pkg+cls), launcher do pacote (cls null, action null) ou ação implícita (pkg null). */
    public static final class Target {
        public final String pkg, cls, action, note;
        Target(String pkg, String cls, String action, String note) { this.pkg = pkg; this.cls = cls; this.action = action; this.note = note; }
        static Target component(String pkg, String cls) { return new Target(pkg, cls, null, null); }
        static Target launcher(String pkg) { return new Target(pkg, null, null, null); }
        static Target action(String action, String note) { return new Target(null, null, action, note); }
        /** Ação implícita do Android (sem pacote): nunca é o painel/menu da NWD. */
        public boolean isAndroidFallback() { return pkg == null && action != null; }
        public boolean isLauncher() { return pkg != null && cls == null && action == null; }
        @Override public String toString() { return action != null ? action : (cls != null ? pkg + "/" + cls : pkg); }
    }

    public static final class Entry {
        public final String id, label, missing;
        public final Target[] targets;
        Entry(String id, String label, String missing, Target... targets) { this.id = id; this.label = label; this.missing = missing; this.targets = targets; }
    }

    /** Hora e data do Android (o próprio launcher da NWD abre este componente). Último recurso: Configurações, com aviso. */
    public static final Entry CLOCK = new Entry("clock", "Hora da central (Android)", "Ajuste de hora não encontrado neste sistema",
            Target.component("com.android.settings", "com.android.settings.Settings$DateTimeSettingsActivity"),
            Target.action("android.settings.DATE_SETTINGS", null),
            Target.action(android.provider.Settings.ACTION_SETTINGS, "Abra \"Data e hora\" nas Configurações"));
    /** Menu do carro (caixa Raise Peugeot): abas Viagem, Central (painel/instrumentos), Velocidade… Sem deep link de aba. */
    public static final Entry CAR = new Entry("car", "Menu do carro (Peugeot · NWD CAN)", "Menu do carro (NWD CAN) não instalado",
            Target.launcher(Apps.NWD_CAN),
            Target.component(Apps.NWD_CAN, "com.nwd.can.setting.ui.MainActivity"));
    /** Ajustes da central NWD (brilho/desligar tela, áudio, volante). NÃO é o menu do carro. */
    public static final Entry HEADUNIT = new Entry("headunit", "Tela e ajustes da central (NWD)", "Ajustes da central NWD não encontrados",
            Target.component(Apps.CAR_SETTING, "com.android.car.setting.home_horizontalActivity"),
            Target.launcher(Apps.CAR_SETTING),
            Target.action("android.settings.DISPLAY_SETTINGS", "Tela do Android: não é o painel NWD"));

    public static final Entry[] ALL = {CLOCK, CAR, HEADUNIT};

    /** Abstração da resolução (PackageManager no aparelho; fake nos testes). */
    public interface Resolver { boolean resolves(Target t); }

    /** Primeiro candidato que resolve, ou null (= não abrir nada). */
    public static Target pick(Entry e, Resolver r) {
        for (Target t : e.targets) if (r.resolves(t)) return t;
        return null;
    }

    static Intent intentFor(Context c, Target t) {
        if (t.isLauncher()) return c.getPackageManager().getLaunchIntentForPackage(t.pkg);
        if (t.action != null) return new Intent(t.action);
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(new ComponentName(t.pkg, t.cls));
        return i;
    }

    /** Abre a entrada. Retorna false (com mensagem) se nada resolver ou o lançamento falhar; nunca abre outra tela em silêncio. */
    public static boolean open(final Context c, Entry e) {
        final PackageManager pm = c.getPackageManager();
        Target t = pick(e, x -> {
            Intent i = intentFor(c, x);
            return i != null && i.resolveActivity(pm) != null;
        });
        if (t == null) {
            Toast.makeText(c, e.missing, Toast.LENGTH_LONG).show();
            return false;
        }
        if (t.note != null) Toast.makeText(c, t.note, Toast.LENGTH_LONG).show();
        return Apps.start(c, intentFor(c, t));
    }
}
