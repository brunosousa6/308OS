package br.os308.shell.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

public final class Prefs implements KeyValueStore {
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
    public boolean lightEffects() { return getBool("effects_light", false); }
    public void setLightEffects(boolean l) { putBool("effects_light", l); }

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
    public void putString(String k, String v) { sp.edit().putString(w(k), v).apply(); }
    @Override public int getInt(String k, int d) { return sp.getInt(r(k), d); }
    public void putInt(String k, int v) { sp.edit().putInt(w(k), v).apply(); }
    @Override public boolean getBool(String k, boolean d) { return sp.getBoolean(r(k), d); }
    public void putBool(String k, boolean v) { sp.edit().putBoolean(w(k), v).apply(); }
}
