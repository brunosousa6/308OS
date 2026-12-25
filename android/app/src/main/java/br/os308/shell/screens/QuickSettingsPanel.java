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
import android.widget.TextView;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.DriveMode;
import br.os308.shell.core.GlobalSettingsPort;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.widget.Icon;
import br.os308.shell.widget.PillSlider;

/** Configurações rápidas: Wi-Fi, Bluetooth, volume, brilho, dia/noite. */
public final class QuickSettingsPanel extends Screen {
    public QuickSettingsPanel(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Controles rápidos"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        root.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(20));
        root.addView(ui.title("Controles rápidos"));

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
        r1.addView(toggle(Icon.Kind.WIFI, "Wi-Fi", wifi != null && wifi.isWifiEnabled(), allowed, port::setWifi), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        r1.addView(toggle(Icon.Kind.BT, "Bluetooth", bt != null && bt.isEnabled(), allowed, port::setBluetooth), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        String next = host.prefs().isNight() ? Prefs.THEME_DAY : Prefs.THEME_NIGHT;
        if (ui.theme.hasDayLook()) r1.addView(ui.quickTile(host.prefs().isNight() ? Icon.Kind.SUN : Icon.Kind.MOON, host.prefs().isNight() ? "Dia" : "Noite", false,
                v -> { host.prefs().setTheme(next); host.applyTheme(); }), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        r1.addView(ui.quickTile(Icon.Kind.ALERT, "Falha", false, v -> {   // Caixa-preta: marca o momento, também dirigindo
            host.closePanel();
            br.os308.shell.screens.diag.BlackBoxScreen.markFailure(host);
        }), Ui.weight(1));
        root.addView(r1, ui.margins(ui.matchW(), 0, 14, 0, 0));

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
        PillSlider vol = new PillSlider(ui, Icon.Kind.VOLUME, "Volume de mídia", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                am.getStreamVolume(AudioManager.STREAM_MUSIC), port::setMusicVolume);
        vol.setEnabled(allowed);
        root.addView(vol, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)), 0, 16, 0, 0));

        int cur = 160;
        try { cur = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS); } catch (Settings.SettingNotFoundException ignored) { }
        PillSlider br = new PillSlider(ui, Icon.Kind.BRIGHTNESS, "Brilho", 255, cur, port::setBrightness);
        br.setEnabled(allowed);
        root.addView(br, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(60)), 0, 10, 0, 0));
        if (allowed && !Settings.System.canWrite(host)) {
            root.addView(ui.button("Permitir ajuste de brilho do sistema", false, v -> Apps.start(host,
                    new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName())))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        ScrollView scroll = new ScrollView(ui.ctx());   // com o aviso do eval e o botão de permissão, a soma passa de 600 px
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

    private View toggle(Icon.Kind kind, String label, boolean initial, boolean enabled, BoolSink sink) {
        final boolean[] state = {initial};
        final TextView b = ui.quickTile(kind, label, initial, null);
        b.setContentDescription(label + (initial ? ": ligado" : ": desligado"));
        if (!enabled) { b.setEnabled(false); return b; }   // sem listener: nada a acionar
        b.setOnClickListener(v -> {
            state[0] = !state[0];
            sink.set(state[0]);
            ui.setPrimary(b, state[0]);
            ((Icon) b.getCompoundDrawables()[1]).setColor(state[0] ? ui.onPrimary() : ui.p.text);
            b.setContentDescription(label + (state[0] ? ": ligado" : ": desligado"));
        });
        return b;
    }
}
