package br.os308.shell.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

public final class Prefs implements KeyValueStore {
    public static final String THEME_DAY = "day", THEME_NIGHT = "night", THEME_AUTO = "auto";
    /** Chave de debug: log compacto de mudanças do CarInfo da NWD (tag 308os.carinfo); sempre ligado no flavor eval. */
    public static final String KEY_CARINFO_LOG = "debug_carinfo_log";
    private final SharedPreferences sp;

    public Prefs(Context c) { sp = c.getSharedPreferences("os308", Context.MODE_PRIVATE); }

    public String theme() { return sp.getString("theme", THEME_AUTO); }
    public void setTheme(String t) { sp.edit().putString("theme", t).apply(); }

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

    public String homeAddress() { return sp.getString("addr_home", ""); }
    public String workAddress() { return sp.getString("addr_work", ""); }
    public void setAddresses(String home, String work) { sp.edit().putString("addr_home", home).putString("addr_work", work).apply(); }

    @Override public String getString(String k, String d) { return sp.getString(k, d); }
    public void putString(String k, String v) { sp.edit().putString(k, v).apply(); }
    @Override public int getInt(String k, int d) { return sp.getInt(k, d); }
    public void putInt(String k, int v) { sp.edit().putInt(k, v).apply(); }
    @Override public boolean getBool(String k, boolean d) { return sp.getBoolean(k, d); }
    public void putBool(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }
}
