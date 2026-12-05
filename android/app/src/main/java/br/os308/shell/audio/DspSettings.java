package br.os308.shell.audio;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.CopyOnWriteArrayList;

import br.os308.audiodsp.DspConfig;

/**
 * Configuração do 308 OS Audio DSP, por perfil de motorista (Complemento 3). Arquivo próprio de SharedPreferences
 * ({@code 308os_dsp}), separado do {@code Prefs}, para o player e o motor AA lerem a mesma fonte. Padrão: plano e
 * conservador ({@link DspConfig#defaults()}). O processo {@code :aa} recebe a config por Binder (JSON), não lê este arquivo.
 */
public final class DspSettings {
    public interface Listener { void onDspConfig(DspConfig cfg); }

    static final String FILE = "308os_dsp";
    static final String KEY_PREFIX = "dsp_cfg_";

    private static DspSettings instance;

    private final SharedPreferences sp;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile String profileId = "default";
    private volatile DspConfig current;

    public static synchronized DspSettings get(Context ctx) {
        if (instance == null) instance = new DspSettings(ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE));
        return instance;
    }

    DspSettings(SharedPreferences sp) {
        this.sp = sp;
        this.current = load(profileId);
    }

    static String key(String profileId) { return KEY_PREFIX + (profileId == null || profileId.isEmpty() ? "default" : profileId); }

    private DspConfig load(String id) {
        String json = sp.getString(key(id), null);
        if (json == null) return DspConfig.defaults();
        try { return DspConfig.fromJson(json); } catch (RuntimeException e) { return DspConfig.defaults(); }
    }

    /** Troca de perfil: carrega a config do perfil (ou o padrão plano) e avisa os ouvintes. */
    public void setProfile(String id) {
        profileId = id == null || id.isEmpty() ? "default" : id;
        current = load(profileId);
        notifyAll(current);
    }

    public DspConfig config() { return current; }

    /** Salva para o perfil ativo e avisa os ouvintes (player, ponte do motor AA, Audio Studio). */
    public void save(DspConfig cfg) {
        if (cfg == null) cfg = DspConfig.defaults();
        current = cfg;
        sp.edit().putString(key(profileId), cfg.toJson()).apply();
        notifyAll(cfg);
    }

    public void addListener(Listener l) { if (l != null) listeners.addIfAbsent(l); }
    public void removeListener(Listener l) { listeners.remove(l); }

    private void notifyAll(DspConfig cfg) { for (Listener l : listeners) l.onDspConfig(cfg); }
}
