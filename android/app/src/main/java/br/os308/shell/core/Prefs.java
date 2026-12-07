package br.os308.shell.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

public final class Prefs implements KeyValueStore.Writable {
    public static final String THEME_DAY = "day", THEME_NIGHT = "night", THEME_AUTO = "auto";
    /** Chave de debug: log compacto de mudanças do CarInfo da NWD (tag 308os.carinfo); sempre ligado no flavor eval. */
    public static final String KEY_CARINFO_LOG = "debug_carinfo_log";
    private final SharedPreferences sp;

    private Profiles profiles;

    public Prefs(Context c) { sp = c.getSharedPreferences("os308", Context.MODE_PRIVATE); }

    /** Acesso cru (sem escopo de perfil): é onde a lista de perfis mora. */
    private final Profiles.Store raw = new Profiles.Store() {
        @Override public String getString(String k, String d) { return sp.getString(k, d); }
        @Override public int getInt(String k, int d) { return sp.getInt(k, d); }
        @Override public boolean getBool(String k, boolean d) { return sp.getBoolean(k, d); }
        @Override public void putString(String k, String v) { sp.edit().putString(k, v).apply(); }
    };

    public synchronized Profiles profiles() {
        if (profiles == null) profiles = new Profiles(raw);
        return profiles;
    }

    /** Chave efetiva para escrita (pessoais vão para o perfil ativo). */
    private String w(String k) { return Profiles.scoped(k, profiles().active().id); }

    /** Chave efetiva para leitura: a do perfil, se existir; senão a global (herança das configurações antigas). */
    private String r(String k) {
        String s = w(k);
        return s.equals(k) || sp.contains(s) ? s : k;
    }

    /** Modo leve: sem transições nem pista animada. */
    public boolean aaAutoConnect() { return getBool(br.os308.shell.projection.AaAutoConnect.KEY, true); }

    // Modo de apresentação do Android Auto (0.6.0): padrão MINIMIZADO; a sessão nasce neste modo (ver AaModeController)
    public String aaMode() { return getString(br.os308.shell.projection.AaModeController.KEY_MODE, br.os308.shell.projection.AaMode.MINIMIZED.id); }
    public void setAaMode(String id) { putString(br.os308.shell.projection.AaModeController.KEY_MODE, br.os308.shell.projection.AaMode.fromId(id).id); }
    public boolean aaSplitInverted() { return getBool(br.os308.shell.projection.AaModeController.KEY_SPLIT_INVERTED, false); }
    public void setAaSplitInverted(boolean v) { putBool(br.os308.shell.projection.AaModeController.KEY_SPLIT_INVERTED, v); }
    /** Coluna do dividido do AA: "bordo" (padrão) ou "motor" (OBD). Qualquer outro valor vale "bordo". */
    public static final String KEY_AA_TC_VIEW = "aa_tc_view";
    public boolean aaTcMotor() { return "motor".equals(getString(KEY_AA_TC_VIEW, "bordo")); }
    public void setAaTcMotor(boolean motor) { putString(KEY_AA_TC_VIEW, motor ? "motor" : "bordo"); }
    /** Aba da coluna do AA: "bordo" (computador de bordo, Trip A), "viagem" (Minha viagem) ou "motor" (OBD); outro valor vale "bordo". */
    public String aaTcView() { String v = getString(KEY_AA_TC_VIEW, "bordo"); return "motor".equals(v) || "viagem".equals(v) ? v : "bordo"; }
    public void setAaTcView(String v) { putString(KEY_AA_TC_VIEW, "motor".equals(v) || "viagem".equals(v) ? v : "bordo"); }
    /** Chave alternativa (campo): "keep" mantém o foco de vídeo no minimizado; padrão "release". */
    public String aaMinFocus() { return getString(br.os308.shell.projection.AaModeController.KEY_FOCUS, "release"); }
    /** Chave alternativa (campo): "scale" usa letterbox escalado no dividido; padrão "crop". */
    public String aaSplitFit() { return getString(br.os308.shell.projection.AaModeController.KEY_SPLIT_FIT, "crop"); }
    /** Carrega as preferências do AA no controlador de modo (não altera o modo de uma sessão em curso). */
    public void applyAaMode() {
        br.os308.shell.projection.AaModeController.get().configure(aaMode(), aaSplitInverted(), aaMinFocus(), aaSplitFit());
    }

    public boolean lightEffects() { return getBool("effects_light", false); }
    public void setLightEffects(boolean l) { putBool("effects_light", l); }

    // Modo condução (onda 4b): padrão seguro = automático, esconde texto de notificações, bloqueia Ajustes/Tema ao dirigir
    public int driveMode() { return DriveMode.sanitizeMode(getInt(DriveMode.KEY_MODE, DriveMode.AUTO)); }
    public void setDriveMode(int m) { putInt(DriveMode.KEY_MODE, DriveMode.sanitizeMode(m)); }
    public boolean driveHideNotif() { return getBool(DriveMode.KEY_HIDE_NOTIF, true); }
    public boolean driveBlockConfig() { return getBool(DriveMode.KEY_BLOCK_CONFIG, true); }
    public java.util.List<String> shortcuts() { return Shortcuts.load(this); }
    public void setShortcuts(java.util.List<String> ids) { Shortcuts.save(this, ids); }

    public String theme() { return getString("theme", THEME_NIGHT); }
    public void setTheme(String t) { putString("theme", t); }

    /** Auto: noite entre 18h e 6h (ou quando o sinal de iluminação do painel estiver ativo — futuro). */
    public boolean isNight() {
        String t = theme();
        if (THEME_NIGHT.equals(t)) return true;
        if (THEME_DAY.equals(t)) return false;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 18 || h < 6;
    }

    public String vehicleSource() { return sp.getString("vehicle_source", "simulated"); }
    public void setVehicleSource(String s) { sp.edit().putString("vehicle_source", s).apply(); }

    public String homeAddress() { return getString("addr_home", ""); }
    public String workAddress() { return getString("addr_work", ""); }
    public void setAddresses(String home, String work) { putString("addr_home", home); putString("addr_work", work); }

    @Override public String getString(String k, String d) { return sp.getString(r(k), d); }
    @Override public void putString(String k, String v) { sp.edit().putString(w(k), v).apply(); }
    @Override public int getInt(String k, int d) { return sp.getInt(r(k), d); }
    @Override public void putInt(String k, int v) { sp.edit().putInt(w(k), v).apply(); }
    @Override public boolean getBool(String k, boolean d) { return sp.getBoolean(r(k), d); }
    @Override public void putBool(String k, boolean v) { sp.edit().putBoolean(w(k), v).apply(); }

    /** Cópia crua de TODAS as chaves (sem escopo de perfil), para a exportação das configurações. */
    public java.util.Map<String, ?> snapshotAll() { return new java.util.HashMap<>(sp.getAll()); }

    /**
     * Grava chaves cruas (já validadas por {@link SettingsBackup}); tipos aceitos: String, Integer, Long, Float, Boolean.
     * Não apaga as demais chaves (mescla).
     */
    public synchronized void putAllRaw(java.util.Map<String, Object> values) {
        SharedPreferences.Editor e = sp.edit();
        for (java.util.Map.Entry<String, Object> en : values.entrySet()) {
            Object v = en.getValue();
            if (v instanceof String) e.putString(en.getKey(), (String) v);
            else if (v instanceof Integer) e.putInt(en.getKey(), (Integer) v);
            else if (v instanceof Long) e.putLong(en.getKey(), (Long) v);
            else if (v instanceof Float) e.putFloat(en.getKey(), (Float) v);
            else if (v instanceof Boolean) e.putBoolean(en.getKey(), (Boolean) v);
        }
        e.apply();
        profiles = null;   // a lista de perfis pode ter mudado
    }
}
