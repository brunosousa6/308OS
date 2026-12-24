package br.os308.shell.screens;

import android.content.Intent;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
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
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.ExtendedDiag;
import br.os308.shell.vehicle.FuelLog;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProfile;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.vehicle.MyTripService;
import br.os308.shell.widget.AskPanel;

/** Configurações do 308 OS. Campos de texto só com o veículo parado (redução de distração). */
public final class SettingsScreen extends Screen {
    private EditText home, work;
    private EditText fuelLiters, fuelOdo, fuelPrice;
    private boolean fuelFull = true;
    private br.os308.shell.widget.FuelPicker fuelPick;
    private TextView fuelTitle, fuelSummary, backupInfo, applyVe;
    private TextView moving;
    private LinearLayout sourceBox, btBox;
    private TextView obdStatus;
    private final java.util.Map<VehicleProvider, TextView> sourceButtons = new java.util.LinkedHashMap<>();
    private CategoryLayout leftCategory, rightCategory;
    private LinearLayout settingsColumns;
    private ScrollView leftScroll, rightScroll;
    private LinearLayout soundCategory;
    private String selectedCategory = "appearance";
    private TextView[] categoryButtons;
    private LinearLayout fuelFixBox;
    private TextView tripPriceText, tripPriceFromFuel, repriceBtn, repriceUndoBtn, tripIdleText;
    private boolean repriceArmed, repriceBusy;

    private AskPanel askPanel;

    public SettingsScreen(MainActivity h, Ui ui) { super(h, ui); }

    /** Painel de confirmação próprio (C35): criado na primeira pergunta; recriado junto com a tela (tema). */
    private AskPanel askPanel() {
        if (askPanel == null) askPanel = new AskPanel(host, ui);
        return askPanel;
    }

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
        LinearLayout root = ui.col();
        LinearLayout categories = ui.row();
        String[][] categoryNames = {{"appearance", "Aparência"}, {"connections", "Conexões"}, {"trips", "Viagens"},
                {"sound", "Som"}, {"native", "Configurações originais"}, {"advanced", "Avançado"}};
        categoryButtons = new TextView[categoryNames.length];
        for (int i = 0; i < categoryNames.length; i++) {
            final String id = categoryNames[i][0];
            TextView b = ui.button(categoryNames[i][1], id.equals(selectedCategory), v -> selectCategory(id));
            b.setTextSize(15);
            b.setMinHeight(ui.dp(64));
            b.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
            categories.addView(b, ui.margins(Ui.weight(1), 0, 0, 6, 0));
            categoryButtons[i] = b;
        }
        root.addView(categories, ui.margins(ui.matchW(), 0, 0, 0, 8));
        soundCategory = ui.card();
        soundCategory.addView(ui.title("Som"));
        soundCategory.addView(ui.label("Veja qual fonte está em uso e se o processamento do 308 OS foi confirmado."), ui.margins(ui.matchW(), 0, 6, 0, 8));
        soundCategory.addView(ui.button("Abrir resumo de som", true, v -> host.show("eq")), ui.margins(ui.matchW(), 0, 0, 0, 8));
        root.addView(soundCategory, ui.margins(ui.matchW(), 0, 0, 0, 8));
        soundCategory.setVisibility(View.GONE);
        LinearLayout columns = settingsColumns = ui.row();
        LinearLayout left = leftCategory = new CategoryLayout();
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
        android.graphics.Bitmap logo = br.os308.shell.core.BrandPack.get().logo(ui.p.dark);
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
        // 1.6 = a cilindrada do perfil do veículo (1587 cm³, documento oficial); 2.0 fica para outros carros
        int[] ccs = {BoardFeed.defaultCc(), 2000};
        TextView[] engBtn = new TextView[ccs.length];
        for (int i = 0; i < ccs.length; i++) {
            final int cc = ccs[i];
            engBtn[i] = ui.button(i == 0 ? VehicleProfile.get().displacementLabel() : "2.0", host.prefs().getInt(BoardFeed.KEY_ENGINE_CC, BoardFeed.defaultCc()) == cc, v -> {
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
        int[] pcts = {BoardFeed.fuelGasoline(), BoardFeed.fuelMix(), BoardFeed.fuelEthanol()};
        String[] fuelNames = {"Gasolina", "Meio a meio", "Etanol"};
        TextView[] fuelBtn = new TextView[pcts.length];
        for (int i = 0; i < pcts.length; i++) {
            final int pct = pcts[i];
            fuelBtn[i] = ui.button(fuelNames[i], host.prefs().getInt(BoardFeed.KEY_FUEL, BoardFeed.fuelGasoline()) == pct, v -> {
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
        TextView cs = ui.button("", true, null);
        Runnable csPaint = () -> {
            boolean avgPref = host.prefs().getBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG, true);
            cs.setText("Consumo parado: " + (avgPref ? "média km/L" : "L/h"));
            ui.setPrimary(cs, avgPref);
        };
        cs.setOnClickListener(v -> {
            host.prefs().putBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG,
                    !host.prefs().getBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG, true));
            csPaint.run();
        });
        csPaint.run();
        left.addView(cs, ui.margins(ui.matchW(), 0, 8, 0, 0));
        // Adaptador OBD-II (ELM327) por Bluetooth: só dispositivos JÁ pareados; nunca pareia nem mexe no Bluetooth do sistema
        left.addView(ui.title("Adaptador OBD-II (ELM327)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        obdStatus = ui.label("");
        left.addView(obdStatus, ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(ui.button("Escolher adaptador Bluetooth (pareados)", false, v -> showBondedList()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        btBox = ui.col();
        left.addView(btBox, ui.matchW());
        refreshObdStatus();
        left.addView(boolToggle("Pausar OBD durante chamadas", Obd2VehicleProvider.KEY_PAUSE_ON_CALL, true), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Libera o Bluetooth do OBD enquanto há chamada e reabre 10 s depois (evita derrubar o Bluetooth da central)."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // Diagnóstico ampliado (experimental): ATDPN, modo 09 (00/04/0A), modo 07 e 0A; só leitura; DESLIGADO por padrão
        TextView xd = ui.button("", ExtendedDiag.enabled(host.prefs()), null);
        Runnable xdPaint = () -> {
            boolean on = ExtendedDiag.enabled(host.prefs());
            xd.setText("Diagnóstico ampliado (experimental): " + (on ? "ligado" : "desligado"));
            ui.setPrimary(xd, on);
        };
        xd.setOnClickListener(v -> {
            host.prefs().putBool(ExtendedDiag.KEY, !ExtendedDiag.enabled(host.prefs()));
            xdPaint.run();
        });
        xdPaint.run();
        left.addView(xd, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Só leitura (ATDPN, modo 09, DTC pendentes 07 e permanentes 0A). Não verificado no carro; nunca apaga códigos."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // Tempo adaptativo do ELM (experimental, R3): ATAT1 no lugar de ATAT0 só na PRÓXIMA conexão; desligado por padrão
        left.addView(boolToggle("Tempo adaptativo do ELM (experimental)", Obd2VehicleProvider.KEY_ADAPTIVE_TIMING_TRIAL, false), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Desligado mantém ATAT0. Ligado usa ATAT1 ao iniciar uma nova conexão. Pode não funcionar com clones. Reinicie a conexão para aplicar."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(ui.title("Viagem original (NWD)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView tl = ui.button("", br.os308.shell.vehicle.NwdTripLog.wanted(host, host.prefs()), null);
        Runnable paint = () -> {
            boolean on = br.os308.shell.vehicle.NwdTripLog.wanted(host, host.prefs());
            boolean ok = br.os308.shell.vehicle.NwdTripLog.granted(host);
            tl.setText(!ok ? "Ler quadros: falta permissão" : on ? "Ler quadros: ligado" : "Ler quadros: desligado");
            ui.setPrimary(tl, on && ok);
        };
        tl.setOnClickListener(v -> {
            boolean on = !br.os308.shell.vehicle.NwdTripLog.wanted(host, host.prefs());
            host.prefs().putBool(br.os308.shell.vehicle.NwdTripLog.KEY, on);
            br.os308.shell.vehicle.NwdTripLog.apply(host.getApplicationContext(), on);
            paint.run();
        });
        paint.run();
        left.addView(tl, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Computador de bordo original do carro (autonomia, Trip A/B). Só leitura; liga sozinho com a permissão de logs e o log CAN da NWD ligado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C39 (chave desligada de fábrica, contrato 1.1.0): ligada, a aba Caixa CAN mostra os quadros ao vivo
        left.addView(ui.title("Caixa CAN"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView cbs = ui.button("", host.prefs().canBoxEnabled(), null);
        Runnable cbsPaint = () -> {
            boolean on = host.prefs().canBoxEnabled();
            cbs.setText("Caixa CAN (somente leitura): " + (on ? "ligada" : "desligada"));
            ui.setPrimary(cbs, on);
        };
        cbs.setOnClickListener(v -> {
            boolean on = !host.prefs().canBoxEnabled();
            host.prefs().setCanBoxEnabled(on);
            CanBoxScreen.applyBookSwitch(on);   // aplica na hora: desligada, o leitor PARA de gravar imediatamente
            cbsPaint.run();
        });
        cbsPaint.run();
        left.addView(cbs, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Aba Caixa CAN (Carro): um cartão por tipo de quadro da caixa Raise. Somente leitura; desligada, nada é gravado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C41 (D6, desligada de fábrica): botão "Atualizar Trip e autonomia" na tela Caixa CAN (3 pedidos FD 04 8F 33/34/35)
        TextView tqs = ui.button("", host.prefs().tripQueryEnabled(), null);
        Runnable tqsPaint = () -> {
            boolean on = host.prefs().tripQueryEnabled();
            tqs.setText("Consulta Trip e autonomia: " + (on ? "ligada" : "desligada"));
            ui.setPrimary(tqs, on);
        };
        tqs.setOnClickListener(v -> {
            host.prefs().setTripQueryEnabled(!host.prefs().tripQueryEnabled());
            tqsPaint.run();
        });
        tqsPaint.run();
        left.addView(tqs, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Mostra, na tela Caixa CAN, o botão que pede à caixa os 3 quadros de Trip (0x33, 0x34, 0x35), só com o carro parado e uma confirmação. Desligada, o botão não aparece e nada é enviado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C24 item 2 (chave desligada de fábrica, contrato 1.1.0 REV02): aviso do diário do carro na Home; button = ≥ 56 dp
        left.addView(ui.title("Manutenção"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView dbs = ui.button("", host.prefs().diaryHomeEnabled(), null);
        Runnable dbsPaint = () -> {
            boolean on = host.prefs().diaryHomeEnabled();
            dbs.setText("Aviso de manutenção na Home: " + (on ? "ligado" : "desligado"));
            ui.setPrimary(dbs, on);
        };
        dbs.setOnClickListener(v -> {
            host.prefs().setDiaryHomeEnabled(!host.prefs().diaryHomeEnabled());
            dbsPaint.run();
        });
        dbsPaint.run();
        left.addView(dbs, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Com a chave ligada e o carro parado, a Home mostra um chip quando um serviço está a 500 km "
                + "ou 15 dias do vencimento (ou vencido). Tocar no chip abre a tela Manutenção."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C22 (chave desligada de fábrica, contrato 1.1.0 REV02, D3): base de radares offline (Pardal, ODbL) lida do cartão
        left.addView(ui.title("Radares"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView rds = ui.button("", host.prefs().radarEnabled(), null);
        Runnable rdsPaint = () -> {
            boolean on = host.prefs().radarEnabled();
            rds.setText("Radares (base offline): " + (on ? "ligado" : "desligado"));
            ui.setPrimary(rds, on);
        };
        rds.setOnClickListener(v -> {
            host.prefs().setRadarEnabled(!host.prefs().radarEnabled());
            rdsPaint.run();
        });
        rdsPaint.run();
        left.addView(rds, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Lê a base preparada no PC (tools/radar_pack.py) em 308os/radares do cartão; a central não baixa nada. "
                + "Sem a base, nada aparece. A data e a quantidade ficam na tela Navegar. " + br.os308.shell.radar.RadarStore.ATTRIBUTION + "."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // K03–K05: medidas de condução e saúde do motor, só com o que o OBD já lê
        left.addView(ui.title("Desempenho e saúde do motor"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView drv = ui.button("", host.prefs().drivingEnabled(), null);
        Runnable drvPaint = () -> {
            boolean on = host.prefs().drivingEnabled();
            drv.setText("Medir desempenho e saúde do motor: " + (on ? "ligado" : "desligado"));
            ui.setPrimary(drv, on);
        };
        drv.setOnClickListener(v -> {
            boolean on = !host.prefs().drivingEnabled();
            host.prefs().putBool(br.os308.shell.core.Prefs.KEY_DRIVING_ENABLED, on);
            if (on) br.os308.shell.vehicle.DrivingFeed.get().attach(host.getApplicationContext());
            drvPaint.run();
        });
        drvPaint.run();
        left.addView(drv, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Usa só o que o OBD já lê. Os resultados ficam em Carro > Mais > Diagnóstico. Desligar vale na próxima "
                + "abertura do app."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // K07: escuta do kit (módulos ESP32); desligado = nenhum soquete e nenhuma thread
        left.addView(ui.title("Kit do carro"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView kit = ui.button("", br.os308.shell.kit.KitHub.enabled(host.prefs()), null);
        Runnable kitPaint = () -> {
            boolean on = br.os308.shell.kit.KitHub.enabled(host.prefs());
            kit.setText("Kit do carro: " + (on ? "ligado" : "desligado"));
            ui.setPrimary(kit, on);
        };
        kit.setOnClickListener(v -> {
            host.prefs().putBool(br.os308.shell.kit.KitHub.KEY_ENABLED, !br.os308.shell.kit.KitHub.enabled(host.prefs()));
            br.os308.shell.kit.KitHub.get(host.getApplicationContext()).refresh();
            kitPaint.run();
        });
        kitPaint.run();
        left.addView(kit, ui.margins(ui.matchW(), 0, 8, 0, 0));
        android.widget.EditText kitHost = new android.widget.EditText(ui.ctx());
        kitHost.setSingleLine(true);
        kitHost.setTextColor(ui.p.text);
        kitHost.setHintTextColor(ui.p.textDim);
        kitHost.setHint("Endereço do leitor (vazio = procurar na rede)");
        kitHost.setText(host.prefs().getString(br.os308.shell.kit.KitHub.KEY_HOST, ""));
        left.addView(kitHost, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.button("Gravar endereço do leitor", false, v -> {
            host.prefs().putString(br.os308.shell.kit.KitHub.KEY_HOST, kitHost.getText().toString().trim());
            br.os308.shell.kit.KitHub.get(host.getApplicationContext()).refresh();
        }), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Só escuta os módulos do kit na rede do carro. Nada é enviado ao carro."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // K15: aviso de carro chegando por trás; desligado de fábrica nas duas versões
        TextView rear = ui.button("", br.os308.shell.adas.RearHub.enabled(host.prefs()), null);
        Runnable rearPaint = () -> {
            boolean on = br.os308.shell.adas.RearHub.enabled(host.prefs());
            br.os308.shell.kit.KitHub hub = br.os308.shell.kit.KitHub.peek();
            boolean live = hub != null && hub.running() && hub.store().rearTargets(br.os308.shell.vehicle.MonoClock.ELAPSED.nowMs(),
                    br.os308.shell.adas.RearWatch.MAX_AGE_MS) != null;
            rear.setText("Aviso de carro chegando por trás: " + (on ? "ligado" : "desligado")
                    + (on && !live ? " · " + br.os308.shell.adas.RearHub.NO_SIGNAL : ""));
            ui.setPrimary(rear, on);
        };
        rear.setOnClickListener(v -> {
            host.prefs().putBool(br.os308.shell.adas.RearHub.KEY_ENABLED, !br.os308.shell.adas.RearHub.enabled(host.prefs()));
            rearPaint.run();
        });
        rearPaint.run();
        left.addView(rear, ui.margins(ui.matchW(), 0, 12, 0, 0));
        left.addView(ui.label("Ajuda, não substitui o espelho. Não vê quem anda parado ao seu lado."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C38 (chave desligada de fábrica, contrato 1.1.0 REV02, D5, só código): leitura da BSI pela tomada de diagnóstico
        left.addView(ui.title("Leitura da BSI"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView bss = ui.button("", host.prefs().bsiEnabled(), null);
        Runnable bssPaint = () -> {
            boolean on = host.prefs().bsiEnabled();
            bss.setText("Leitura da BSI (tanque, óleo, bateria, revisão): " + (on ? "ligada" : "desligada")
                    + (on ? " · " + br.os308.shell.vehicle.BoardFeed.get().bsi().statusText() : ""));
            ui.setPrimary(bss, on);
        };
        bss.setOnClickListener(v -> {
            host.prefs().setBsiEnabled(!host.prefs().bsiEnabled());
            bssPaint.run();
        });
        bssPaint.run();
        left.addView(bss, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Só com o carro parado, no máximo uma leitura ao ligar e uma ao abrir o Painel, e só os 4 pedidos da ADR-026. "
                + "Exige o cabo PSA DIAG (ainda não provado no carro); sem ele diz \"aguarda cabo PSA DIAG\" e não envia nada."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C13 (chave desligada de fábrica, contrato 1.1.0 REV02, D1): ponte com o celular (KDE Connect). Desligada: nenhum serviço, thread ou socket.
        left.addView(ui.title("Celular (ponte)"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView phs = ui.button("", host.prefs().phoneLinkEnabled(), null);
        Runnable phsPaint = () -> {
            boolean on = host.prefs().phoneLinkEnabled();
            phs.setText("Celular (ponte): " + (on ? "ligada" : "desligada"));
            ui.setPrimary(phs, on);
        };
        phs.setOnClickListener(v -> {
            PhoneScreen.setSwitch(host, !host.prefs().phoneLinkEnabled());
            phsPaint.run();
        });
        phsPaint.run();
        left.addView(phs, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.button("Abrir a tela Celular (parear, testar, esquecer)", false, v -> host.show("phone")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Recebe as notificações do WhatsApp do celular pela rede Wi-Fi/hotspot, com o app KDE Connect. "
                + "Desligada, a central não abre nenhuma conexão com o celular."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        left.addView(ui.title("Android Auto"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView aac = ui.button("", host.prefs().aaAutoConnect(), null);
        Runnable aacPaint = () -> {
            boolean on = host.prefs().aaAutoConnect();
            aac.setText("Conectar sozinho (motor embutido): " + (on ? "ligado" : "desligado"));
            ui.setPrimary(aac, on);
        };
        aac.setOnClickListener(v -> {
            host.prefs().putBool(br.os308.shell.projection.AaAutoConnect.KEY, !host.prefs().aaAutoConnect());
            aacPaint.run();
        });
        aacPaint.run();
        left.addView(aac, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Ao abrir o Shell e ao plugar o telefone por USB. Desconectar manualmente pausa até replugar."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        buildDriveSection(left);
        buildShortcutsSection(left);
        if (BuildConfig.SIM_PANEL) {   // laboratório (eval): painel de simulação manual; não existe no launcher
            left.addView(ui.button("Painel de simulação (SIMULADO)", false, v -> host.show("simpanel")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        ScrollView sl = leftScroll = new ScrollView(ui.ctx());
        sl.addView(left);
        columns.addView(sl, ui.margins(Ui.weight(1), 0, 0, 12, 0));

        LinearLayout right = rightCategory = new CategoryLayout();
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
        buildFuelSection(right);
        buildTripSettings(right);
        right.addView(ui.title("Sistema"));
        right.addView(ui.button("Perfis (quem dirige)", true, v -> host.show("profiles")), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Definir 308 OS como tela inicial", true, v -> Apps.start(host, new Intent(Settings.ACTION_HOME_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Configurações do Android", false, v -> Apps.start(host, new Intent(Settings.ACTION_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        // NATIVE-01: configurações originais, entradas separadas e rotuladas (docs/research/NATIVE01_PAINEL_ORIGINAL.md)
        right.addView(ui.title("Configurações originais do carro"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        for (br.os308.shell.core.NativeSettings.Entry e : br.os308.shell.core.NativeSettings.ALL) {
            right.addView(ui.button(e.label, false, v -> br.os308.shell.core.NativeSettings.open(host, e)), ui.margins(ui.matchW(), 0, 8, 0, 0));
        }
        right.addView(ui.label("Abre o menu original; volte pelo botão Início. Nada é alterado automaticamente."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.title("Configurações (backup)"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        right.addView(ui.button("Exportar configurações", false, v -> exportSettings()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Importar o backup mais recente", false, v -> importSettings()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        backupInfo = ui.label("Arquivo em Android/data/…/files/backup (adb pull). Contém endereços e MACs: não compartilhe.");
        right.addView(backupInfo, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.label("308 OS Shell " + BuildConfig.VERSION_NAME + " · API mínima 25 · ARMv7"), ui.margins(ui.matchW(), 0, 12, 0, 0));
        ScrollView sr = rightScroll = new ScrollView(ui.ctx());
        sr.addView(right);
        columns.addView(sr, Ui.weight(1));
        root.addView(columns, Ui.vweight(1));
        selectCategory(selectedCategory);
        return root;
    }

    private void selectCategory(String id) {
        selectedCategory = id;
        if (categoryButtons != null) {
            String[] ids = {"appearance", "connections", "trips", "sound", "native", "advanced"};
            for (int i = 0; i < categoryButtons.length; i++) ui.setPrimary(categoryButtons[i], ids[i].equals(id));
        }
        if (leftCategory != null) leftCategory.showCategory(id);
        if (rightCategory != null) rightCategory.showCategory(id);
        boolean sound = "sound".equals(id);
        if (settingsColumns != null) settingsColumns.setVisibility(sound ? View.GONE : View.VISIBLE);
        if (soundCategory != null) soundCategory.setVisibility(sound ? View.VISIBLE : View.GONE);
        if (leftScroll != null) leftScroll.scrollTo(0, 0);
        if (rightScroll != null) rightScroll.scrollTo(0, 0);
        layoutColumns();
    }

    /**
     * Duas colunas só quando as duas têm opções na categoria; com uma vazia, a outra ocupa a largura toda (sem metade direita
     * vazia e sem moldura de enchimento). Só mexe em visibilidade/margem; roda ao trocar de categoria.
     */
    private void layoutColumns() {
        if (leftScroll == null || rightScroll == null || leftCategory == null || rightCategory == null) return;
        boolean l = leftCategory.getVisibility() == View.VISIBLE, r = rightCategory.getVisibility() == View.VISIBLE;
        leftScroll.setVisibility(l ? View.VISIBLE : View.GONE);
        rightScroll.setVisibility(r ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) leftScroll.getLayoutParams();
        int gap = r ? ui.dp(12) : 0;
        if (lp.rightMargin != gap) {
            lp.rightMargin = gap;
            leftScroll.setLayoutParams(lp);
        }
    }

    /**
     * Botão que só aparece em certas condições. {@link CategoryLayout} mostra ou esconde os filhos diretos ao trocar de categoria;
     * dentro de uma caixa própria, a visibilidade do botão não é sobrescrita (campo 21/12: botão sem texto em Viagens).
     */
    private LinearLayout optional(View button, int top, int bottom) {
        LinearLayout box = ui.col();
        button.setVisibility(View.GONE);
        box.addView(button, ui.margins(ui.matchW(), 0, top, 0, bottom));
        return box;
    }

    /** Preferências da Minha viagem ficam em Ajustes → Viagens, sem alterar a persistência existente. */
    private void buildTripSettings(LinearLayout right) {
        right.addView(ui.title("Viagens"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        LinearLayout priceRow = ui.row();
        priceRow.addView(ui.text("Preço por litro", 17, ui.p.text, true), Ui.weight(1));
        priceRow.addView(ui.button("−", false, v -> adjustTripPrice(-0.10)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 4, 0, 4, 0));
        priceRow.addView(ui.button("+", false, v -> adjustTripPrice(0.10)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        tripPriceText = ui.label("");
        right.addView(tripPriceText, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(priceRow, ui.margins(ui.matchW(), 0, 0, 0, 8));
        tripPriceFromFuel = ui.button("", false, v -> { MyTripService.get().setUserPrice(0); updateTripSettings(); });
        right.addView(optional(tripPriceFromFuel, 0, 8), ui.matchW());
        repriceBtn = ui.button("", false, v -> onReprice());
        repriceUndoBtn = ui.button("Desfazer a correção do custo", false, v -> runReprice(() -> MyTripService.get().undoReprice()));
        right.addView(optional(repriceBtn, 0, 8), ui.matchW());
        right.addView(optional(repriceUndoBtn, 0, 8), ui.matchW());
        LinearLayout idleRow = ui.row();
        idleRow.addView(ui.text("Fim sem ignição", 17, ui.p.text, true), Ui.weight(1));
        idleRow.addView(ui.button("−", false, v -> adjustIdleMinutes(-1)), ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 4, 0, 4, 0));
        idleRow.addView(ui.button("+", false, v -> adjustIdleMinutes(1)), new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)));
        tripIdleText = ui.label("");
        right.addView(tripIdleText, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(idleRow, ui.margins(ui.matchW(), 0, 0, 0, 8));
        updateTripSettings();
    }

    private void updateTripSettings() {
        if (tripPriceText == null || tripIdleText == null) return;
        MyTripService svc = MyTripService.get();
        Double last = BoardFeed.get().lastPricePerL();
        tripPriceText.setText(priceStatusText(svc.tripPrice(last), svc.userPrice() > 0));
        String use = useFuelPriceText(last, svc.userPrice());
        tripPriceFromFuel.setVisibility(use == null ? View.GONE : View.VISIBLE);
        if (use != null) tripPriceFromFuel.setText(use);
        refreshReprice();
        tripIdleText.setText("Encerra após " + svc.idleMinutes() + " min sem ignição");
    }

    /** Texto do preço vigente: sem preço de usuário/abastecimento = indisponível (nunca o R$ 6,00 padrão como se fosse preço). */
    static String priceStatusText(Double tripPrice, boolean userDefined) {
        if (tripPrice == null) return "Sem preço cadastrado · custos indisponíveis. Toque em + ou − para informar o valor.";
        return "R$ " + BoardModel.formatDec(tripPrice, 2) + (userDefined ? " · personalizado" : " · último abastecimento");
    }

    /** Último abastecimento com preço; null = nenhum. */
    private static FuelLog.Entry lastPricedFueling() {
        FuelLog log = BoardFeed.get().fuelLog();
        if (log == null) return null;
        java.util.List<FuelLog.Entry> es = log.entries();
        for (int i = es.size() - 1; i >= 0; i--) if (es.get(i).pricePerL != null) return es.get(i);
        return null;
    }

    /** Texto do botão de correção; null (escondido) quando não há viagem a corrigir. */
    static String repriceText(int trips, double before, double after, boolean armed) {
        if (trips <= 0) return null;
        String sums = "R$ " + BoardModel.formatDec(before, 2) + " para R$ " + BoardModel.formatDec(after, 2);
        return armed ? "Toque de novo para confirmar: " + sums : "Corrigir o custo de " + trips + (trips == 1 ? " viagem" : " viagens") + " desde o abastecimento (" + sums + ")";
    }

    /** Conta as viagens fora da thread principal e mostra os botões que se aplicam. */
    private void refreshReprice() {
        final FuelLog.Entry e = lastPricedFueling();
        final boolean armed = repriceArmed;
        new Thread(() -> {
            final br.os308.shell.vehicle.TripReprice.Plan p = e == null ? null : MyTripService.get().repricePlan(e.atMs, e.pricePerL);
            final boolean undo = MyTripService.get().canUndoReprice();
            host.runOnUiThread(() -> {
                String t = p == null ? null : repriceText(p.size(), p.costBefore, p.costAfter, armed);
                repriceBtn.setVisibility(t == null ? View.GONE : View.VISIBLE);
                if (t != null) repriceBtn.setText(t);
                repriceUndoBtn.setVisibility(undo ? View.VISIBLE : View.GONE);
            });
        }, "trip-reprice-read").start();
    }

    /** Primeiro toque arma por 5 s; o segundo corrige. */
    private void onReprice() {
        final FuelLog.Entry e = lastPricedFueling();
        if (e == null || repriceBusy) return;
        if (!repriceArmed) {
            repriceArmed = true;
            refreshReprice();
            repriceBtn.postDelayed(() -> { if (repriceArmed) { repriceArmed = false; refreshReprice(); } }, 5000);
            return;
        }
        repriceArmed = false;
        runReprice(() -> MyTripService.get().applyReprice(host.getApplicationContext(), e.atMs, e.pricePerL));
    }

    private void runReprice(final java.util.concurrent.Callable<String> job) {
        if (repriceBusy) return;
        repriceBusy = true;
        new Thread(() -> {
            String m;
            try { m = job.call(); } catch (Exception ex) { m = "Falha ao corrigir: " + ex.getClass().getSimpleName(); }
            final String msg = m;
            host.runOnUiThread(() -> {
                repriceBusy = false;
                Toast.makeText(host, msg, Toast.LENGTH_LONG).show();
                refreshReprice();
            });
        }, "trip-reprice").start();
    }

    /** Botão que volta ao preço do último abastecimento; null (escondido) sem preço digitado por cima ou sem abastecimento com preço. */
    static String useFuelPriceText(Double lastFuelPrice, double userPrice) {
        if (lastFuelPrice == null || userPrice <= 0) return null;
        return "Usar o preço do último abastecimento (R$ " + BoardModel.formatDec(lastFuelPrice, 2) + ")";
    }

    /** Novo preço a partir da base vigente ± delta (limites 0,50–30); null quando não há base (pedir o valor ao usuário). */
    static Double adjustedPrice(Double base, double delta) {
        if (base == null) return null;
        double value = Math.round((base + delta) * 100) / 100.0;
        return Math.max(0.5, Math.min(30, value));
    }

    private void adjustTripPrice(double delta) {
        MyTripService svc = MyTripService.get();
        Double value = adjustedPrice(svc.tripPrice(BoardFeed.get().lastPricePerL()), delta);
        if (value == null) { askTripPrice(); return; }
        svc.setUserPrice(value);
        updateTripSettings();
    }

    /** Sem base de preço: pede o valor (R$/L) em vez de partir de um número inventado. */
    private void askTripPrice() {
        final EditText in = numField("Preço por litro, R$ (0,50 a 30)");
        askPanel().ask("Informar preço por litro", "Preço por litro em reais, de 0,50 a 30.", "Salvar", "Cancelar",
                in, false, () -> {
                    Double v = parseNum(in);
                    if (v == null || v < 0.5 || v > 30) {
                        Toast.makeText(host, "Preço inválido (R$ 0,50 a 30)", Toast.LENGTH_LONG).show();
                        return;
                    }
                    MyTripService.get().setUserPrice(Math.round(v * 100) / 100.0);
                    updateTripSettings();
                });
    }

    private void adjustIdleMinutes(int direction) {
        MyTripService svc = MyTripService.get();
        int[] choices = MyTripService.IDLE_CHOICES_MIN;
        int index = 0;
        for (int i = 0; i < choices.length; i++) if (choices[i] <= svc.idleMinutes()) index = i;
        svc.setIdleMinutes(choices[Math.max(0, Math.min(choices.length - 1, index + direction))]);
        updateTripSettings();
    }

    private final class CategoryLayout extends LinearLayout {
        private final java.util.Map<View, String> categories = new java.util.IdentityHashMap<>();
        private String current = "advanced", selected = "appearance";

        CategoryLayout() {
            super(ui.ctx());
            setOrientation(VERTICAL);
            setBackground(ui.cardBg(ui.p.surface));
            setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14));
        }

        @Override public void addView(View child, int index, ViewGroup.LayoutParams params) {
            if (child instanceof TextView) {
                String title = String.valueOf(((TextView) child).getText()).toLowerCase(java.util.Locale.ROOT);
                if (title.startsWith("aparência")) current = "appearance";
                else if (title.startsWith("adaptador obd") || title.startsWith("android auto") || title.startsWith("fonte de dados")) current = "connections";
                else if (title.startsWith("motor (") || title.startsWith("combustível") || title.startsWith("abastecimento")
                        || title.equals("viagens")) current = "trips";
                else if (title.startsWith("configurações originais")) current = "native";
                else if (title.startsWith("viagem original") || title.startsWith("diagnóstico ampliado")
                        || title.startsWith("modo condução") || title.startsWith("atalhos") || title.startsWith("destinos")
                        || title.equals("sistema") || title.startsWith("configurações (backup)")) current = "advanced";
            }
            categories.put(child, current);
            child.setVisibility(current.equals(selected) ? View.VISIBLE : View.GONE);
            super.addView(child, index, params);
        }

        void showCategory(String id) {
            selected = id;
            boolean any = false;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                boolean mine = id.equals(categories.get(child));
                child.setVisibility(mine ? View.VISIBLE : View.GONE);
                any |= mine;
            }
            setVisibility(any ? View.VISIBLE : View.GONE);   // categoria sem opções neste lado: sem moldura/padding vazios
        }
    }

    /** Modo condução (onda 4b): modo, esconder notificações e bloquear edição ao dirigir. Padrões seguros. */
    private void buildDriveSection(LinearLayout left) {
        left.addView(ui.title("Modo condução"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        TextView mode = ui.button("", true, null);
        Runnable paint = () -> { String t = "Modo: " + br.os308.shell.core.DriveMode.modeLabel(host.prefs().driveMode()); mode.setText(t); };
        mode.setOnClickListener(v -> {
            host.prefs().setDriveMode(br.os308.shell.core.DriveMode.nextMode(host.prefs().driveMode()));
            host.refreshDriveMode();
            paint.run();
        });
        paint.run();
        left.addView(mode, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(boolToggle("Esconder texto das notificações ao dirigir", br.os308.shell.core.DriveMode.KEY_HIDE_NOTIF, true), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(boolToggle("Bloquear Ajustes e Tema ao dirigir", br.os308.shell.core.DriveMode.KEY_BLOCK_CONFIG, true), ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Nunca afeta a câmera de ré nem os alertas de portas. Sem leitura de velocidade confiável, mantém o estado atual. "
                + "O modo também pode ser trocado nas Configurações rápidas."), ui.margins(ui.matchW(), 0, 4, 0, 0));
    }

    private TextView boolToggle(String label, String key, boolean def) {
        TextView b = ui.button("", host.prefs().getBool(key, def), null);
        Runnable paint = () -> {
            boolean on = host.prefs().getBool(key, def);
            String t = label + ": " + (on ? "ligado" : "desligado");
            b.setText(t);
            ui.setPrimary(b, on);
        };
        b.setOnClickListener(v -> { host.prefs().putBool(key, !host.prefs().getBool(key, def)); paint.run(); });
        paint.run();
        return b;
    }

    private LinearLayout shortcutsBox;

    /** Atalhos da Início: ordenar, remover, adicionar tela ou app. Máximo {@link br.os308.shell.core.Shortcuts#MAX}. */
    private void buildShortcutsSection(LinearLayout left) {
        left.addView(ui.title("Atalhos da Início"), ui.margins(ui.matchW(), 0, 16, 0, 0));
        shortcutsBox = ui.col();
        left.addView(shortcutsBox, ui.margins(ui.matchW(), 0, 4, 0, 0));
        LinearLayout row = ui.row();
        row.addView(ui.button("+ Tela", false, v -> pickScreen()), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        row.addView(ui.button("+ App", false, v -> pickApp()), ui.margins(Ui.weight(1), 0, 0, 8, 0));
        row.addView(ui.button("Padrão", false, v -> { host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.defaults()); renderShortcuts(); }), Ui.weight(1));
        left.addView(row, ui.margins(ui.matchW(), 0, 8, 0, 0));
        left.addView(ui.label("Segurar um app em Aplicativos também o fixa aqui. Lista vazia esconde a faixa."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        renderShortcuts();
    }

    private String shortcutLabel(String id) {
        String t = br.os308.shell.core.Shortcuts.target(id);
        if (!br.os308.shell.core.Shortcuts.isApp(id)) return br.os308.shell.core.Shortcuts.screenLabel(t);
        try {
            android.content.pm.PackageManager pm = host.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(t, 0)).toString();
        } catch (Exception e) { return t + " (não instalado)"; }
    }

    private void renderShortcuts() {
        shortcutsBox.removeAllViews();
        final java.util.List<String> cur = host.prefs().shortcuts();
        if (cur.isEmpty()) shortcutsBox.addView(ui.label("Nenhum atalho (a faixa fica oculta)"));
        for (final String id : cur) {
            LinearLayout r = ui.row();
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            r.addView(ui.text(shortcutLabel(id), 18, ui.p.text, true), Ui.weight(1));
            r.addView(ui.button("▲", false, v -> { host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.move(cur, id, -1)); renderShortcuts(); }),
                    ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 4, 0, 0, 0));
            r.addView(ui.button("▼", false, v -> { host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.move(cur, id, 1)); renderShortcuts(); }),
                    ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 4, 0, 0, 0));
            r.addView(ui.button("✕", false, v -> { host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.remove(cur, id)); renderShortcuts(); }),
                    ui.margins(new LinearLayout.LayoutParams(ui.dp(64), ui.dp(64)), 4, 0, 0, 0));
            shortcutsBox.addView(r, ui.margins(ui.matchW(), 0, 4, 0, 0));
        }
    }

    private boolean shortcutsFull() {
        if (host.prefs().shortcuts().size() < br.os308.shell.core.Shortcuts.MAX) return false;
        android.widget.Toast.makeText(host, "Atalhos cheios (máx. " + br.os308.shell.core.Shortcuts.MAX + "): remova um", android.widget.Toast.LENGTH_SHORT).show();
        return true;
    }

    private void pickScreen() {
        if (shortcutsFull()) return;
        final java.util.List<String> keys = new java.util.ArrayList<>();
        final java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<String> cur = host.prefs().shortcuts();
        for (String k : br.os308.shell.core.Shortcuts.screenKeys()) {
            if (cur.contains(br.os308.shell.core.Shortcuts.screenId(k))) continue;
            keys.add(k);
            names.add(br.os308.shell.core.Shortcuts.screenLabel(k));
        }
        askPanel().choose("Adicionar tela", "Escolha a tela para fixar na faixa da Início.", names, i -> {
            host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.add(host.prefs().shortcuts(), br.os308.shell.core.Shortcuts.screenId(keys.get(i))));
            renderShortcuts();
        });
    }

    private void pickApp() {
        if (shortcutsFull()) return;
        final android.content.pm.PackageManager pm = host.getPackageManager();
        android.content.Intent q = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        final java.util.List<android.content.pm.ResolveInfo> apps = pm.queryIntentActivities(q, 0);
        java.util.Collections.sort(apps, new android.content.pm.ResolveInfo.DisplayNameComparator(pm));
        final String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm).toString();
        askPanel().choose("Adicionar app", "Escolha o app para fixar na faixa da Início.", java.util.Arrays.asList(names), i -> {
            host.prefs().setShortcuts(br.os308.shell.core.Shortcuts.add(host.prefs().shortcuts(),
                    br.os308.shell.core.Shortcuts.appId(apps.get(i).activityInfo.packageName)));
            renderShortcuts();
        });
    }

    private EditText numField(String hint) {
        EditText e = field(hint, "");
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    private static Double parseNum(EditText e) {
        String t = e.getText().toString().trim().replace(',', '.');
        if (t.isEmpty()) return null;
        try {
            double d = Double.parseDouble(t);
            return Double.isNaN(d) || Double.isInfinite(d) ? null : Double.valueOf(d);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String pt(double v, int dec) { return BoardModel.formatDec(v, dec); }

    /** Lançamento de abastecimento (calibra a VE) e resumo; dados simulados nunca entram. */
    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    private void buildFuelSection(LinearLayout right) {
        fuelTitle = ui.title(fuelSectionTitle(host.prefs().tankEnabled()));
        right.addView(fuelTitle, ui.margins(ui.matchW(), 0, 4, 0, 0));
        // C36 desligado de fábrica (contrato 1.1.0): tanque calculado só entra com a chave
        TextView tankSwitch = ui.button("", host.prefs().tankEnabled(), null);
        Runnable tankPaint = () -> {
            boolean on = host.prefs().tankEnabled();
            tankSwitch.setText("Tanque calculado: " + (on ? "ligado" : "desligado"));
            ui.setPrimary(tankSwitch, on);
        };
        tankSwitch.setOnClickListener(v -> {
            host.prefs().setTankEnabled(!host.prefs().tankEnabled());
            tankPaint.run();
            refreshFuelSummary();
        });
        tankPaint.run();
        right.addView(tankSwitch, ui.margins(ui.matchW(), 0, 8, 0, 0));
        fuelLiters = numField("Litros abastecidos");
        fuelOdo = numField("Hodômetro (km)");
        fuelPrice = numField("Preço por litro, R$ (opcional)");
        right.addView(fuelLiters, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(fuelOdo, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(fuelPrice, ui.margins(ui.matchW(), 0, 4, 0, 0));
        TextView full = ui.button("", fuelFull, null);
        full.setText(fuelFull ? "Tanque cheio: sim" : "Tanque cheio: não (parcial)");
        full.setOnClickListener(v -> {
            fuelFull = !fuelFull;
            full.setText(fuelFull ? "Tanque cheio: sim" : "Tanque cheio: não (parcial)");
            ui.setPrimary(full, fuelFull);
        });
        right.addView(full, ui.margins(ui.matchW(), 0, 8, 0, 0));
        FuelLog saved = BoardFeed.get().fuelLog();
        // campo 21/12: o padrão era o último lançamento (gasolina, errado) com o tanque em etanol; vale o ajuste do tanque
        fuelPick = new br.os308.shell.widget.FuelPicker(ui, br.os308.shell.vehicle.FuelChoice.forTank(
                host.prefs().getInt(BoardFeed.KEY_FUEL, -1), saved == null ? null : saved.entries()));
        right.addView(ui.label("Combustível abastecido"), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(fuelPick.view, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(ui.button("Registrar abastecimento", true, v -> registerFueling()), ui.margins(ui.matchW(), 0, 8, 0, 0));
        right.addView(ui.button("Desfazer último lançamento", false, v -> {
            FuelLog log = BoardFeed.get().fuelLog();
            if (log != null && log.removeLast()) { refreshFuelSummary(); updateTripSettings(); }
        }), ui.margins(ui.matchW(), 0, 8, 0, 0));
        fuelSummary = ui.label("");
        right.addView(fuelSummary, ui.margins(ui.matchW(), 0, 6, 0, 0));
        fuelFixBox = ui.col();
        right.addView(fuelFixBox, ui.margins(ui.matchW(), 0, 4, 0, 0));
        applyVe = ui.button("", false, v -> applyCalibration());
        right.addView(optional(applyVe, 8, 0), ui.matchW());
        right.addView(ui.button("Voltar a VE ao padrão (sem calibração)", false, v -> {
            BoardFeed.get().applyVeFactor(host.prefs(), null);
            refreshFuelSummary();
        }), ui.margins(ui.matchW(), 0, 8, 0, 8));
        refreshFuelSummary();
    }

    /** Título da seção: só promete o tanque com a chave C36 ligada (desligada = o texto da 1.0). */
    private static String fuelSectionTitle(boolean tankEnabled) {
        return tankEnabled ? "Abastecimento (calibra o consumo e o tanque)" : "Abastecimento (calibra o consumo)";
    }

    private void registerFueling() {
        FuelLog log = BoardFeed.get().fuelLog();
        Double l = parseNum(fuelLiters), o = parseNum(fuelOdo), pr = parseNum(fuelPrice);
        if (log == null || l == null || o == null) {
            Toast.makeText(host, "Informe litros e hodômetro", Toast.LENGTH_LONG).show();
            return;
        }
        boolean sim = VehicleApi.get().active().isSimulated();   // fonte simulada ativa: nunca vira histórico real
        FuelLog.AddResult r = BoardFeed.get().recordFueling(l, o, fuelFull, pr, fuelPick.pct(),
                System.currentTimeMillis(), sim);
        String msg;
        switch (r) {
            case OK: msg = "Abastecimento registrado"; break;
            case SIMULATED: msg = "Fonte simulada ativa: não registrado"; break;
            case ODOMETER_NOT_INCREASING: msg = "O hodômetro precisa ser maior que o do último lançamento"; break;
            case DATE_BEFORE_LAST: msg = "Data anterior ao último lançamento"; break;
            default: msg = "Valores inválidos (litros 1 a " + Math.round(VehicleProfile.get().tankL() * 1.25) + ", preço R$ 0,50 a 30)";
        }
        Toast.makeText(host, msg, Toast.LENGTH_LONG).show();
        if (r == FuelLog.AddResult.OK) {
            fuelLiters.setText("");
            fuelOdo.setText("");
            fuelPrice.setText("");
            refreshFuelSummary();
            updateTripSettings();
        }
    }

    private static String day(long ms) { return new java.text.SimpleDateFormat("dd/MM", java.util.Locale.US).format(new java.util.Date(ms)); }

    static String suspiciousText(FuelLog.Interval i) {
        return "Atenção: de " + day(i.from.atMs) + " a " + day(i.to.atMs) + " a conta dá " + pt(i.realKmPerL, 1)
                + " km/L e não fecha. Confira se o tanque estava cheio nas duas vezes.";
    }

    static String entryText(FuelLog.Entry e) {
        return day(e.atMs) + " · " + pt(e.liters, 1) + " L · " + br.os308.shell.vehicle.FuelChoice.name(e.ethanolPct) + " · " + (e.full ? "tanque cheio (tocar = parcial)" : "parcial (tocar = tanque cheio)");
    }

    private void applyCalibration() {
        FuelLog log = BoardFeed.get().fuelLog();
        FuelLog.Calibration c = log == null ? null : log.calibration();
        if (c == null || c.factor == null) return;   // só com pelo menos 1 intervalo válido
        BoardFeed.get().applyVeFactor(host.prefs(), c.factor);
        BoardFeed.get().resetTrip();   // a média antiga usava outra VE
        refreshFuelSummary();
    }

    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    private void refreshFuelSummary() {
        if (fuelSummary == null) return;
        fuelTitle.setText(fuelSectionTitle(host.prefs().tankEnabled()));   // desligado: sem promessa de tanque no título
        FuelLog log = BoardFeed.get().fuelLog();
        fuelFixBox.removeAllViews();
        if (log == null) { fuelSummary.setText("Registro indisponível"); applyVe.setVisibility(View.GONE); return; }
        FuelLog.Calibration c = log.calibration();
        StringBuilder sb = new StringBuilder();
        sb.append(log.size()).append(" lançamento(s)");
        if (c.realKmPerL != null) sb.append(" · real ").append(pt(c.realKmPerL, 1)).append(" km/L");
        if (c.costPerKm != null) sb.append(" · R$ ").append(pt(c.costPerKm, 2)).append("/km");
        double cur = BoardFeed.veFactor(host.prefs());
        sb.append("\nFator da VE em uso: ").append(pt(cur, 2)).append(cur == 1.0 ? " (padrão, premissa)" : " (calibrado)");
        if (host.prefs().tankEnabled()) {   // desligado: o resumo do tanque some (Ajustes como na 1.0)
            br.os308.shell.fuel.TankEstimator.Level lvl = BoardFeed.get().tank().level();
            sb.append("\nTanque: ").append(lvl != null ? lvl.label()
                    : "sem tanque cheio conhecido; registre um abastecimento completo para criar o nível");
        }
        if (c.factor == null) sb.append("\nCalibração: precisa de 2 tanques cheios (≥ ")
                .append(Math.round(VehicleProfile.get().num("calibration.min_interval_km"))).append(" km) com a estimativa por MAP ligada.");
        else sb.append("\nCalibração sugerida: ").append(pt(c.factor, 2)).append(c.clamped ? " (limitada; bruto " + pt(c.rawFactor, 2) + ")" : "")
                .append(" · ").append(c.validIntervals).append(" trecho(s) válido(s)");
        FuelLog.Interval bad = log.suspicious();
        if (bad != null) sb.append("\n").append(suspiciousText(bad));
        fuelSummary.setText(sb.toString());
        java.util.List<FuelLog.Entry> fix = log.fixable();
        for (int i = fix.size() - 1; i >= Math.max(0, fix.size() - 3); i--) {   // os 3 mais recentes bastam para corrigir um engano
            final FuelLog.Entry e = fix.get(i);
            fuelFixBox.addView(ui.button(entryText(e), false, v -> { log.setFull(e.atMs, !e.full); refreshFuelSummary(); }), ui.margins(ui.matchW(), 0, 0, 0, 8));
        }
        applyVe.setVisibility(c.factor == null ? View.GONE : View.VISIBLE);
        if (c.factor != null) applyVe.setText("Aplicar fator da VE " + pt(c.factor, 2));
    }

    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    private void exportSettings() {
        try {
            java.io.File f = br.os308.shell.core.SettingsBackup.exportTo(host, host.prefs(), BoardFeed.get().fuelLog(), BuildConfig.VERSION_NAME);
            backupInfo.setText("Exportado: " + f.getAbsolutePath());
            Toast.makeText(host, "Configurações exportadas", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(host, "Falha ao exportar: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @android.annotation.SuppressLint("SetTextI18n")   // app só em pt-BR, sem recursos de string (como o resto das telas)
    private void importSettings() {
        java.io.File f = br.os308.shell.core.SettingsBackup.newest(host);
        if (f == null) {
            Toast.makeText(host, "Nenhum backup encontrado na pasta do app", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            int n = br.os308.shell.core.SettingsBackup.importFrom(f, host.prefs(), BoardFeed.get().fuelLog());
            BoardFeed.get().reloadFrom(host.prefs());
            refreshFuelSummary();
            backupInfo.setText("Importado: " + f.getName() + " (" + n + " chaves). Reabra o app para aplicar tema e perfis.");
            Toast.makeText(host, "Configurações importadas", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(host, "Backup rejeitado: " + e.getMessage(), Toast.LENGTH_LONG).show();   // nada foi gravado
        }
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
    public void onShow() { int fuelNext = br.os308.shell.vehicle.FuelChoice.takePending(); if (fuelNext >= 0 && fuelPick != null) fuelPick.select(fuelNext); if (sourceBox == null) return; buildSourceButtons(); refreshSourceButtons(); refreshObdStatus(); refreshFuelSummary(); updateTripSettings(); }

    @Override
    public void onHide() { if (askPanel != null) askPanel.dismiss(); }   // C35: o painel nunca sobrevive à tela

    @Override
    public void onVehicle(VehicleSnapshot s) {
        boolean m = s.isMoving();
        home.setEnabled(!m);
        work.setEnabled(!m);
        fuelLiters.setEnabled(!m);
        fuelOdo.setEnabled(!m);
        fuelPrice.setEnabled(!m);
        moving.setText(m ? "Edição disponível com o veículo parado" : "");
    }
}
