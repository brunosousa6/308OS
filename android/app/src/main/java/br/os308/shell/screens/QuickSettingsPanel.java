package br.os308.shell.screens;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.DriveMode;
import br.os308.shell.core.GlobalSettingsPort;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;

/** Configurações rápidas: Wi-Fi, Bluetooth, volume, brilho, dia/noite. */
public final class QuickSettingsPanel extends Screen {
    public QuickSettingsPanel(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Configurações rápidas"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        root.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        root.addView(ui.title("Configurações rápidas"));

        // Eval (laboratório): controles de estado GLOBAL ficam informativos/desabilitados; toda ação passa pelo gate
        final boolean allowed = GlobalSettingsPort.allowed(BuildConfig.IS_LAUNCHER);
        final GlobalSettingsPort port = new GlobalSettingsPort.Gated(new SystemPort(), allowed);
        final WifiManager wifi = (WifiManager) host.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (!allowed) {
            TextView why = ui.text(GlobalSettingsPort.EVAL_REASON, 14, ui.p.warn, false);
            root.addView(why, ui.margins(ui.matchW(), 0, 10, 0, 0));
        }
        LinearLayout r1 = ui.row();
        r1.addView(toggle("Wi-Fi", wifi != null && wifi.isWifiEnabled(), allowed, port::setWifi), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        r1.addView(toggle("Bluetooth", bt != null && bt.isEnabled(), allowed, port::setBluetooth), Ui.weight(1));
        root.addView(r1, ui.margins(ui.matchW(), 0, 14, 0, 0));

        LinearLayout r2 = ui.row();
        String next = host.prefs().isNight() ? Prefs.THEME_DAY : Prefs.THEME_NIGHT;
        if (ui.theme.hasDayLook()) r2.addView(ui.button(host.prefs().isNight() ? "Modo dia" : "Modo noite", false, v -> { host.prefs().setTheme(next); host.applyTheme(); }), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        r2.addView(ui.button("Ajustes", false, v -> { host.closePanel(); host.show("settings"); }), Ui.weight(1));   // bloqueado ao dirigir (show)
        root.addView(r2, ui.margins(ui.matchW(), 0, 10, 0, 0));

        // Modo condução: sempre acessível aqui (escape se a velocidade estiver errada); padrão automático
        final int[] modes = {DriveMode.AUTO, DriveMode.ON, DriveMode.OFF};
        final Ui.Choice[] dm = new Ui.Choice[1];
        final TextView dmNote = ui.label("");
        final Runnable dmPaint = () -> {
            int m = DriveMode.sanitizeMode(host.prefs().driveMode());
            for (int i = 0; i < modes.length; i++) if (modes[i] == m) dm[0].set(i);
            dmNote.setText((m == DriveMode.AUTO ? "Automático liga acima de 8 km/h" : "") + (host.driveActive() ? (m == DriveMode.AUTO ? " · ativo" : "Ativo") : ""));
            dmNote.setVisibility(dmNote.length() == 0 ? View.GONE : View.VISIBLE);
        };
        dm[0] = ui.choice(new String[] {"Automático", "Ligado", "Desligado"}, -1, i -> {
            host.prefs().setDriveMode(modes[i]);
            host.refreshDriveMode();
            dmPaint.run();
        });
        dmPaint.run();
        root.addView(ui.section("Modo condução"), ui.margins(ui.matchW(), 0, 12, 0, 6));
        root.addView(dm[0].view, ui.matchW());
        root.addView(dmNote, ui.margins(ui.matchW(), 0, 4, 0, 0));

        final AudioManager am = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
        root.addView(ui.label("Volume de mídia" + (allowed ? "" : " (somente leitura)")), ui.margins(ui.matchW(), 0, 10, 0, 0));
        SeekBar vol = new SeekBar(ui.ctx());
        vol.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        vol.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        vol.setEnabled(allowed);
        vol.setOnSeekBarChangeListener(simple(port::setMusicVolume));
        root.addView(vol, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)));

        root.addView(ui.label("Brilho" + (allowed ? "" : " (somente leitura)")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        SeekBar br = new SeekBar(ui.ctx());
        br.setMax(255);
        int cur = 160;
        try { cur = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS); } catch (Settings.SettingNotFoundException ignored) { }
        br.setProgress(cur);
        br.setEnabled(allowed);
        br.setOnSeekBarChangeListener(simple(port::setBrightness));
        root.addView(br, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)));
        if (allowed && !Settings.System.canWrite(host)) {
            root.addView(ui.button("Permitir ajuste de brilho do sistema", false, v -> Apps.start(host,
                    new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName())))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        ScrollView scroll = new ScrollView(ui.ctx());   // com o aviso do eval e o botão de permissão, a soma passa de 600 px
        scroll.setBackgroundColor(ui.p.bg);
        scroll.setFillViewport(true);
        scroll.addView(root);
        return scroll;
    }

    private interface BoolSink { void set(boolean on); }
    private interface IntSink { void set(int v); }

    /** Implementação real (Launcher): é a ÚNICA que toca WifiManager/BluetoothAdapter/AudioManager/Settings.System. */
    private final class SystemPort implements GlobalSettingsPort {
        @Override public void setWifi(boolean on) {
            WifiManager w = (WifiManager) host.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (w != null) w.setWifiEnabled(on);
        }
        @Override public void setBluetooth(boolean on) {
            BluetoothAdapter b = BluetoothAdapter.getDefaultAdapter();
            if (b == null) return;
            try { if (on) b.enable(); else b.disable(); } catch (SecurityException ignored) { }
        }
        @Override public void setMusicVolume(int v) {
            ((AudioManager) host.getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
            br.os308.shell.audio.SmartVolumeController.noteManualVolume();   // Smart Audio: nível do usuário = nova base (no-op se desligado)
        }
        @Override public void setBrightness(int v) {
            if (Settings.System.canWrite(host)) {
                Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(10, v));
            } else {   // sem permissão: ajusta só a janela do 308 OS
                WindowManager.LayoutParams lp = host.getWindow().getAttributes();
                lp.screenBrightness = Math.max(10, v) / 255f;
                host.getWindow().setAttributes(lp);
            }
        }
    }

    private View toggle(String label, boolean initial, boolean enabled, BoolSink sink) {
        final boolean[] state = {initial};
        final TextView b = ui.button(label + (initial ? " ✓" : "") + (enabled ? "" : " (bloqueado)"), initial, null);
        if (!enabled) { b.setEnabled(false); return b; }   // sem listener: nada a acionar
        b.setOnClickListener(v -> {
            state[0] = !state[0];
            sink.set(state[0]);
            b.setText(label + (state[0] ? " ✓" : ""));
            ui.setPrimary(b, state[0]);
        });
        return b;
    }

    private static SeekBar.OnSeekBarChangeListener simple(IntSink s) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) { if (fromUser) s.set(p); }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        };
    }
}
