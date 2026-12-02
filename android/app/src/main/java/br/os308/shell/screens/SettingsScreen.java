package br.os308.shell.screens;

import android.content.Intent;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.core.Apps;
import br.os308.shell.core.Prefs;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.BtBonded;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Configurações do 308 OS. Campos de texto só com o veículo parado (redução de distração). */
public final class SettingsScreen extends Screen {
    private EditText home, work;
    private TextView moving;
    private LinearLayout sourceBox, btBox;
    private TextView obdStatus;
    private final java.util.Map<VehicleProvider, TextView> sourceButtons = new java.util.LinkedHashMap<>();

    public SettingsScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Destaca só o provider ativo (pode ter mudado no clique ou fora desta tela). */
    private void refreshSourceButtons() {
        VehicleProvider active = VehicleApi.get().active();
        for (java.util.Map.Entry<VehicleProvider, TextView> e : sourceButtons.entrySet()) {
            ui.setPrimary(e.getValue(), e.getKey() == active);
            e.getValue().setAlpha(e.getKey().status() == VehicleProvider.Status.AVAILABLE ? 1f : 0.55f);
        }
    }

    @Override public String title() { return "Ajustes"; }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        LinearLayout left = ui.card();
        left.addView(ui.title("Aparência"));
        LinearLayout th = ui.row();
        String[][] themes = {{"Dia", Prefs.THEME_DAY}, {"Noite", Prefs.THEME_NIGHT}, {"Auto", Prefs.THEME_AUTO}};
        for (String[] t : themes) {
            boolean on = host.prefs().theme().equals(t[1]);
            th.addView(ui.button(t[0], on, v -> { host.prefs().setTheme(t[1]); host.applyTheme(); }), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        left.addView(th, ui.margins(ui.matchW(), 0, 10, 0, 8));
        TextView fx = ui.button("", host.prefs().lightEffects(), null);
        fx.setText(host.prefs().lightEffects() ? "Animações: modo leve" : "Animações: completas");
        fx.setOnClickListener(v -> {
            boolean l = !host.prefs().lightEffects();
            host.prefs().setLightEffects(l);
            br.os308.shell.core.Motion.setLight(l);
            fx.setText(l ? "Animações: modo leve" : "Animações: completas");
            ui.setPrimary(fx, l);
        });
        left.addView(fx, ui.margins(ui.matchW(), 0, 0, 0, 8));
        left.addView(ui.button("Personalizar aparência (tema)", false, v -> host.show("theme")), ui.margins(ui.matchW(), 0, 0, 0, 12));
        android.graphics.Bitmap logo = br.os308.shell.core.BrandPack.get().logo(ui.p.night);
        if (ui.theme.logoAbout && logo != null) {   // Sobre: logo do pacote de marca local, quando existir
            android.widget.ImageView iv = new android.widget.ImageView(ui.ctx());
            iv.setImageBitmap(logo);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
            left.addView(iv, ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(48)), 0, 0, 0, 8));
        }

        left.addView(ui.title("Fonte de dados do veículo"));
        sourceBox = ui.col();
        left.addView(sourceBox, ui.matchW());
        buildSourceButtons();
        left.addView(ui.title("Motor (para estimar o consumo)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        LinearLayout eng = ui.row();
        int[] ccs = {1600, 2000};
        TextView[] engBtn = new TextView[ccs.length];
        for (int i = 0; i < ccs.length; i++) {
            final int cc = ccs[i];
            engBtn[i] = ui.button(cc == 1600 ? "1.6" : "2.0", host.prefs().getInt(BoardFeed.KEY_ENGINE_CC, BoardFeed.DEFAULT_CC) == cc, v -> {
                host.prefs().putInt(BoardFeed.KEY_ENGINE_CC, cc);
                BoardFeed.get().applyEngine(host.prefs());
                BoardFeed.get().resetTrip();   // a média antiga usava outra cilindrada
                for (int k = 0; k < ccs.length; k++) ui.setPrimary(engBtn[k], ccs[k] == cc);
            });
            eng.addView(engBtn[i], ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        left.addView(eng, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.title("Combustível no tanque"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        LinearLayout fuel = ui.row();
        int[] pcts = {BoardFeed.FUEL_GASOLINE, BoardFeed.FUEL_MIX, BoardFeed.FUEL_ETHANOL};
        String[] fuelNames = {"Gasolina", "Meio a meio", "Etanol"};
        TextView[] fuelBtn = new TextView[pcts.length];
        for (int i = 0; i < pcts.length; i++) {
            final int pct = pcts[i];
            fuelBtn[i] = ui.button(fuelNames[i], host.prefs().getInt(BoardFeed.KEY_FUEL, BoardFeed.FUEL_GASOLINE) == pct, v -> {
                host.prefs().putInt(BoardFeed.KEY_FUEL, pct);
                BoardFeed.get().applyEngine(host.prefs());
                for (int k = 0; k < pcts.length; k++) ui.setPrimary(fuelBtn[k], pcts[k] == pct);
            });
            fuelBtn[i].setTextSize(16);
            fuelBtn[i].setPadding(ui.dp(4), 0, ui.dp(4), 0);
            fuel.addView(fuelBtn[i], ui.margins(Ui.weight(1), 0, 0, 8, 0));
        }
        left.addView(fuel, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Usado só quando o carro não informa a mistura."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // Adaptador OBD-II (ELM327) por Bluetooth: só dispositivos JÁ pareados; nunca pareia nem mexe no Bluetooth do sistema
        left.addView(ui.title("Adaptador OBD-II (ELM327)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        obdStatus = ui.label("");
        left.addView(obdStatus, ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(ui.button("Escolher adaptador Bluetooth (pareados)", false, v -> showBondedList()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        btBox = ui.col();
        left.addView(btBox, ui.matchW());
        refreshObdStatus();
        left.addView(ui.title("Viagem original (NWD)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView tl = ui.button("", host.prefs().getBool(br.os308.shell.vehicle.NwdTripLog.KEY, false), null);
        Runnable paint = () -> {
            boolean on = host.prefs().getBool(br.os308.shell.vehicle.NwdTripLog.KEY, false);
            tl.setText(!on ? "Ler quadros: desligado" : !br.os308.shell.vehicle.NwdTripLog.granted(host) ? "Ler quadros: falta permissão" : "Ler quadros: ligado");
            ui.setPrimary(tl, on);
        };
        tl.setOnClickListener(v -> {
            boolean on = !host.prefs().getBool(br.os308.shell.vehicle.NwdTripLog.KEY, false);
            host.prefs().putBool(br.os308.shell.vehicle.NwdTripLog.KEY, on);
            br.os308.shell.vehicle.NwdTripLog.apply(host.getApplicationContext(), on);
            paint.run();
        });
        paint.run();
        left.addView(tl, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Só leitura. Exige o log CAN da NWD ligado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        if (BuildConfig.SIM_PANEL) {   // laboratório (eval): painel de simulação manual; não existe no launcher
            left.addView(ui.button("Painel de simulação (SIMULADO)", false, v -> host.show("simpanel")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        ScrollView sl = new ScrollView(ui.ctx());
        sl.addView(left);
        root.addView(sl, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout right = ui.card();
        right.addView(ui.title("Destinos"));
        moving = ui.text("", 14, ui.p.warn, true);
        right.addView(moving);
        home = field("Endereço de casa", host.prefs().homeAddress());
        work = field("Endereço do trabalho", host.prefs().workAddress());
        right.addView(home, ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(work, ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Salvar destinos", false, v -> {
            host.prefs().setAddresses(home.getText().toString(), work.getText().toString());
            Toast.makeText(host, "Salvo", Toast.LENGTH_SHORT).show();
        }), ui.margins(ui.matchW(), 0, 8, 0, 16));
        right.addView(ui.title("Sistema"));
        right.addView(ui.button("Perfis (quem dirige)", true, v -> host.show("profiles")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Definir 308 OS como tela inicial", true, v -> Apps.start(host, new Intent(Settings.ACTION_HOME_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Configurações do Android", false, v -> Apps.start(host, new Intent(Settings.ACTION_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Ajustes do veículo (NWD)", false, v -> Apps.launch(host, Apps.CAR_SETTING)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Áudio do sistema (NWD)", false, v -> Apps.launch(host, Apps.NWD_AUDIO)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.label("308 OS Shell " + BuildConfig.VERSION_NAME + " · API mínima 25 · ARMv7"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        ScrollView sr = new ScrollView(ui.ctx());
        sr.addView(right);
        root.addView(sr, Ui.weight(1));
        return root;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(ui.ctx());
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        e.setTextColor(ui.p.text);
        e.setHintTextColor(ui.p.textDim);
        e.setTextSize(18);
        return e;
    }

    /** (Re)cria os botões de fonte: a view fica em cache e o provedor OBD-II é trocado ao escolher o adaptador. */
    private void buildSourceButtons() {
        sourceBox.removeAllViews();
        sourceButtons.clear();
        for (VehicleProvider p : VehicleApi.get().providers()) {
            boolean active = VehicleApi.get().active() == p;
            TextView b = ui.button(p.description(), active, v -> {
                if (!VehicleApi.get().select(p.id())) Toast.makeText(host, "Indisponível: " + p.description(), Toast.LENGTH_LONG).show();
                else host.prefs().setVehicleSource(p.id());
                refreshSourceButtons();   // o destaque precisa ser reaplicado
            });
            sourceButtons.put(p, b);
            b.setAlpha(p.status() == VehicleProvider.Status.AVAILABLE ? 1f : 0.55f);
            sourceBox.addView(b, ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
    }

    private void refreshObdStatus() {
        Prefs pr = host.prefs();
        String kind = pr.getString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP);
        String addr = pr.getString(Obd2VehicleProvider.KEY_BT_ADDR, "");
        if (Obd2VehicleProvider.TRANSPORT_BT.equals(kind) && BluetoothTransport.isValidAddress(addr))
            obdStatus.setText("Escolhido: Bluetooth " + BluetoothTransport.maskAddress(addr)
                    + ". Depois, toque em OBD-II acima para usar. Feche outros apps OBD (ex.: TouchScan) antes.");
        else obdStatus.setText("Nenhum adaptador Bluetooth escolhido.");
    }

    private void showBondedList() {
        btBox.removeAllViews();
        BtBonded.Result r = BtBonded.list();
        if (r.error != null) {   // sem Bluetooth / desligado / nada pareado: só informa, não altera nada
            Toast.makeText(host, r.error, Toast.LENGTH_LONG).show();
            btBox.addView(ui.label(r.error), ui.margins(ui.matchW(), 0, 6, 0, 0));
            return;
        }
        for (BtBonded.Entry e : r.devices) {
            btBox.addView(ui.button(e.label(), false, v -> chooseAdapter(e)), ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        btBox.addView(ui.button("Desativar adaptador Bluetooth", false, v -> clearAdapter()), ui.margins(ui.matchW(), 0, 6, 0, 0));
    }

    private void chooseAdapter(BtBonded.Entry e) {
        host.prefs().putString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_BT);
        host.prefs().putString(Obd2VehicleProvider.KEY_BT_ADDR, e.address);
        applyObdChange("Adaptador selecionado: " + e.label());
    }

    private void clearAdapter() {
        host.prefs().putString(Obd2VehicleProvider.KEY_TRANSPORT, Obd2VehicleProvider.TRANSPORT_TCP);
        host.prefs().putString(Obd2VehicleProvider.KEY_BT_ADDR, "");
        applyObdChange("Adaptador Bluetooth desativado");
    }

    private void applyObdChange(String msg) {
        VehicleApi.get().reloadObd();
        btBox.removeAllViews();
        buildSourceButtons();
        refreshSourceButtons();
        refreshObdStatus();
        Toast.makeText(host, msg, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onShow() { if (sourceBox == null) return; buildSourceButtons(); refreshSourceButtons(); refreshObdStatus(); }

    @Override
    public void onVehicle(VehicleSnapshot s) {
        boolean m = s.isMoving();
        home.setEnabled(!m);
        work.setEnabled(!m);
        moving.setText(m ? "Edição disponível com o veículo parado" : "");
    }
}
