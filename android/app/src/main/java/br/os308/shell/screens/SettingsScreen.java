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
    private final java.util.Map<VehicleProvider, Ui.DataRow> sourceButtons = new java.util.LinkedHashMap<>();
    private CategoryLayout leftCategory, rightCategory;
    private LinearLayout settingsColumns;
    private ScrollView leftScroll, rightScroll;
    private LinearLayout soundCategory;
    private String selectedCategory = "appearance";
    private Ui.Choice tabs;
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
        for (java.util.Map.Entry<VehicleProvider, Ui.DataRow> e : sourceButtons.entrySet()) {
            Ui.DataRow r = e.getValue();
            boolean on = e.getKey() == active;
            r.value.setText(on ? "Em uso" : "");
            r.view.setSelected(on);
            r.view.setBackground(on ? ui.round(br.os308.shell.core.Palette.withAlpha(ui.p.accent, 0x33), 10) : null);
            r.view.setAlpha(e.getKey().status() == VehicleProvider.Status.AVAILABLE ? 1f : 0.55f);
        }
    }

    @Override public String title() { return "Ajustes"; }

    @Override
    protected View build() {
        LinearLayout root = ui.col();
        String[] categoryNames = {"Aparência", "Conexões", "Viagens", "Som", "Originais", "Avançado"};
        tabs = ui.choice(categoryNames, -1, i -> selectCategory(CATEGORY_IDS[i]));
        for (int i = 0; i < CATEGORY_IDS.length; i++) tabs.view.getChildAt(i).getLayoutParams().height = ui.dp(60);   // alvo dirigindo; 2 linhas sem corte
        root.addView(tabs.view, ui.margins(ui.matchW(), 0, 0, 0, 8));
        soundCategory = ui.card();
        soundCategory.addView(ui.section("Som"));
        soundCategory.addView(ui.label("Veja qual fonte está em uso e se o processamento do 308 OS foi confirmado."), ui.margins(ui.matchW(), 0, 6, 0, 8));
        soundCategory.addView(ui.button("Abrir resumo de som", true, v -> host.show("eq")), ui.matchW());
        root.addView(soundCategory, ui.margins(ui.matchW(), 0, 0, 0, 8));
        soundCategory.setVisibility(View.GONE);
        LinearLayout columns = settingsColumns = ui.row();
        CategoryLayout left = new CategoryLayout(), right = new CategoryLayout();
        leftCategory = left;
        rightCategory = right;

        // ---- Aparência
        LinearLayout look = left.card("appearance", "Aparência");
        String[] themes = {Prefs.THEME_DAY, Prefs.THEME_NIGHT, Prefs.THEME_AUTO};
        int theme = -1;
        for (int i = 0; i < themes.length; i++) if (host.prefs().theme().equals(themes[i])) theme = i;
        if (ui.theme.hasDayLook()) look.addView(ui.choice(new String[] {"Dia", "Noite", "Auto"}, theme, i -> { host.prefs().setTheme(themes[i]); host.applyTheme(); }).view, ui.matchW());
        caption(look, "Animações");
        Ui.Choice[] fx = new Ui.Choice[1];
        fx[0] = ui.choice(new String[] {"Completas", "Modo leve"}, host.prefs().lightEffects() ? 1 : 0, i -> {
            boolean l = i == 1;
            host.prefs().setLightEffects(l);
            br.os308.shell.core.Motion.setLight(l);
            fx[0].set(i);
        });
        look.addView(fx[0].view, ui.matchW());
        action(look, "Personalizar aparência (tema)", v -> host.show("theme"));
        android.graphics.Bitmap logo = br.os308.shell.core.BrandPack.get().logo(ui.p.dark);
        if (ui.theme.logoAbout && logo != null) {   // Sobre: logo do pacote de marca local, quando existir
            android.widget.ImageView iv = new android.widget.ImageView(ui.ctx());
            iv.setImageBitmap(logo);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_START);
            look.addView(iv, ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(48)), 0, 10, 0, 0));
        }

        // ---- Conexões
        LinearLayout src = left.card("connections", "Fonte de dados do veículo");
        sourceBox = ui.col();
        src.addView(sourceBox, ui.matchW());
        buildSourceButtons();
        refreshSourceButtons();

        // Adaptador OBD-II (ELM327) por Bluetooth: só dispositivos JÁ pareados; nunca pareia nem mexe no Bluetooth do sistema
        LinearLayout obd = right.card("connections", "Adaptador OBD-II (ELM327)");
        obdStatus = ui.label("");
        obd.addView(obdStatus, ui.matchW());
        action(obd, "Escolher adaptador Bluetooth (pareados)", v -> showBondedList());
        btBox = ui.col();
        obd.addView(btBox, ui.matchW());
        refreshObdStatus();
        boolToggle(obd, "Pausar OBD durante chamadas",
                "Libera o Bluetooth do OBD enquanto há chamada e reabre 10 s depois (evita derrubar o Bluetooth da central).",
                Obd2VehicleProvider.KEY_PAUSE_ON_CALL, true);

        LinearLayout aa = right.card("connections", "Android Auto");
        toggle(aa, "Conectar sozinho (motor embutido)", "Ao abrir o Shell e ao plugar o telefone por USB. Desconectar manualmente pausa até replugar.",
                () -> host.prefs().aaAutoConnect(),
                () -> host.prefs().putBool(br.os308.shell.projection.AaAutoConnect.KEY, !host.prefs().aaAutoConnect()));

        // ---- Viagens
        LinearLayout engine = left.card("trips", "Motor (para estimar o consumo)");
        // 1.6 = a cilindrada do perfil do veículo (1587 cm³, documento oficial); 2.0 fica para outros carros
        int[] ccs = {BoardFeed.defaultCc(), 2000};
        int cc = -1;
        for (int i = ccs.length - 1; i >= 0; i--) if (host.prefs().getInt(BoardFeed.KEY_ENGINE_CC, BoardFeed.defaultCc()) == ccs[i]) cc = i;
        Ui.Choice[] eng = new Ui.Choice[1];
        eng[0] = ui.choice(new String[] {VehicleProfile.get().displacementLabel(), "2.0"}, cc, i -> {
            host.prefs().putInt(BoardFeed.KEY_ENGINE_CC, ccs[i]);
            BoardFeed.get().applyEngine(host.prefs());
            BoardFeed.get().resetTrip();   // a média antiga usava outra cilindrada
            eng[0].set(i);
        });
        engine.addView(eng[0].view, ui.matchW());
        caption(engine, "Combustível no tanque");
        int[] pcts = {BoardFeed.fuelGasoline(), BoardFeed.fuelMix(), BoardFeed.fuelEthanol()};
        int mix = -1;
        for (int i = 0; i < pcts.length; i++) if (host.prefs().getInt(BoardFeed.KEY_FUEL, BoardFeed.fuelGasoline()) == pcts[i]) mix = i;
        Ui.Choice[] fuel = new Ui.Choice[1];
        fuel[0] = ui.choice(new String[] {"Gasolina", "Meio a meio", "Etanol"}, mix, i -> {
            host.prefs().putInt(BoardFeed.KEY_FUEL, pcts[i]);
            BoardFeed.get().applyEngine(host.prefs());
            fuel[0].set(i);
        });
        engine.addView(fuel[0].view, ui.matchW());
        engine.addView(ui.label("Usado só quando o carro não informa a mistura."), ui.margins(ui.matchW(), 0, 4, 0, 0));
        caption(engine, "Consumo parado");
        Ui.Choice[] stopped = new Ui.Choice[1];
        stopped[0] = ui.choice(new String[] {"média km/L", "L/h"},
                host.prefs().getBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG, true) ? 0 : 1, i -> {
            host.prefs().putBool(br.os308.shell.vehicle.ConsumptionDisplay.KEY_STOPPED_AVG, i == 0);
            stopped[0].set(i);
        });
        engine.addView(stopped[0].view, ui.matchW());

        // ---- Avançado, coluna esquerda
        // Diagnóstico ampliado (experimental): ATDPN, modo 09 (00/04/0A), modo 07 e 0A; só leitura; DESLIGADO por padrão
        LinearLayout diag = left.card("advanced", "Diagnóstico OBD");
        toggle(diag, "Diagnóstico ampliado (experimental)",
                "Só leitura (ATDPN, modo 09, DTC pendentes 07 e permanentes 0A). Não verificado no carro; nunca apaga códigos.",
                () -> ExtendedDiag.enabled(host.prefs()),
                () -> host.prefs().putBool(ExtendedDiag.KEY, !ExtendedDiag.enabled(host.prefs())));
        // Tempo adaptativo do ELM (experimental, R3): ATAT1 no lugar de ATAT0 só na PRÓXIMA conexão; desligado por padrão
        boolToggle(diag, "Tempo adaptativo do ELM (experimental)",
                "Desligado mantém ATAT0. Ligado usa ATAT1 ao iniciar uma nova conexão. Pode não funcionar com clones. Reinicie a conexão para aplicar.",
                Obd2VehicleProvider.KEY_ADAPTIVE_TIMING_TRIAL, false);

        LinearLayout nwd = left.card("advanced", "Viagem original (NWD)");
        Ui.ToggleRow tl = ui.toggleRow("Ler quadros", null, false, null);
        Runnable paint = () -> {
            boolean on = br.os308.shell.vehicle.NwdTripLog.wanted(host, host.prefs());
            boolean ok = br.os308.shell.vehicle.NwdTripLog.granted(host);
            tl.set(on && ok);
            tl.note((ok ? "" : "Falta permissão. ")
                    + "Computador de bordo original do carro (autonomia, Trip A/B). Só leitura; liga sozinho com a permissão de logs e o log CAN da NWD ligado.");
        };
        tl.view.setOnClickListener(v -> {
            boolean on = !br.os308.shell.vehicle.NwdTripLog.wanted(host, host.prefs());
            host.prefs().putBool(br.os308.shell.vehicle.NwdTripLog.KEY, on);
            br.os308.shell.vehicle.NwdTripLog.apply(host.getApplicationContext(), on);
            paint.run();
        });
        paint.run();
        nwd.addView(tl.view, ui.matchW());

        // C39 (chave desligada de fábrica, contrato 1.1.0): ligada, a tela Caixa CAN mostra os quadros ao vivo
        LinearLayout can = left.card("advanced", "Caixa CAN");
        toggle(can, "Caixa CAN (somente leitura)",
                "Em Carro > Mais: um cartão por tipo de quadro da caixa Raise. Somente leitura; desligada, nada é gravado.",
                () -> host.prefs().canBoxEnabled(),
                () -> {
                    boolean on = !host.prefs().canBoxEnabled();
                    host.prefs().setCanBoxEnabled(on);
                    CanBoxScreen.applyBookSwitch(on);   // aplica na hora: desligada, o leitor PARA de gravar imediatamente
                });
        // C41 (D6, desligada de fábrica): botão "Atualizar Trip e autonomia" na tela Caixa CAN (3 pedidos FD 04 8F 33/34/35)
        can.addView(ui.divider());
        toggle(can, "Consulta Trip e autonomia",
                "Mostra, na tela Caixa CAN, o botão que pede à caixa os 3 quadros de Trip (0x33, 0x34, 0x35), só com o carro parado e uma confirmação. Desligada, o botão não aparece e nada é enviado.",
                () -> host.prefs().tripQueryEnabled(),
                () -> host.prefs().setTripQueryEnabled(!host.prefs().tripQueryEnabled()));

        // C24 item 2 (chave desligada de fábrica, contrato 1.1.0 REV02): aviso do diário do carro na Home
        LinearLayout upkeep = left.card("advanced", "Manutenção");
        toggle(upkeep, "Aviso de manutenção na Home",
                "Com a chave ligada e o carro parado, a Home mostra um chip quando um serviço está a 500 km "
                        + "ou 15 dias do vencimento (ou vencido). Tocar no chip abre a tela Manutenção.",
                () -> host.prefs().diaryHomeEnabled(),
                () -> host.prefs().setDiaryHomeEnabled(!host.prefs().diaryHomeEnabled()));

        // C22 (chave desligada de fábrica, contrato 1.1.0 REV02, D3): base de radares offline (Pardal, ODbL) lida do cartão
        LinearLayout radar = left.card("advanced", "Radares");
        toggle(radar, "Radares (base offline)",
                "Lê a base preparada no PC (tools/radar_pack.py) em 308os/radares do cartão; a central não baixa nada. "
                        + "Sem a base, nada aparece. A data e a quantidade ficam na tela Navegar. " + br.os308.shell.radar.RadarStore.ATTRIBUTION + ".",
                () -> host.prefs().radarEnabled(),
                () -> host.prefs().setRadarEnabled(!host.prefs().radarEnabled()));

        // K03–K05: medidas de condução e saúde do motor, só com o que o OBD já lê
        LinearLayout drive = left.card("advanced", "Desempenho e saúde do motor");
        toggle(drive, "Medir desempenho e saúde do motor",
                "Usa só o que o OBD já lê. Os resultados ficam em Carro > Mais. Desligar vale na próxima abertura do app.",
                () -> host.prefs().drivingEnabled(),
                () -> {
                    boolean on = !host.prefs().drivingEnabled();
                    host.prefs().putBool(br.os308.shell.core.Prefs.KEY_DRIVING_ENABLED, on);
                    if (on) br.os308.shell.vehicle.DrivingFeed.get().attach(host.getApplicationContext());
                });

        // K07: escuta do kit (módulos ESP32); desligado = nenhum soquete e nenhuma thread
        LinearLayout kitCard = left.card("advanced", "Kit do carro");
        toggle(kitCard, "Kit do carro", "Só escuta os módulos do kit na rede do carro. Nada é enviado ao carro.",
                () -> br.os308.shell.kit.KitHub.enabled(host.prefs()),
                () -> {
                    host.prefs().putBool(br.os308.shell.kit.KitHub.KEY_ENABLED, !br.os308.shell.kit.KitHub.enabled(host.prefs()));
                    br.os308.shell.kit.KitHub.get(host.getApplicationContext()).refresh();
                });
        EditText kitHost = ui.field("Endereço do leitor (vazio = procurar na rede)");
        kitHost.setText(host.prefs().getString(br.os308.shell.kit.KitHub.KEY_HOST, ""));
        kitCard.addView(kitHost, ui.margins(ui.matchW(), 0, 6, 0, 0));
        action(kitCard, "Gravar endereço do leitor", v -> {
            host.prefs().putString(br.os308.shell.kit.KitHub.KEY_HOST, kitHost.getText().toString().trim());
            br.os308.shell.kit.KitHub.get(host.getApplicationContext()).refresh();
        });
        // K15: aviso de carro chegando por trás; desligado de fábrica nas duas versões
        Ui.ToggleRow rear = ui.toggleRow("Aviso de carro chegando por trás", null, false, null);
        Runnable rearPaint = () -> {
            boolean on = br.os308.shell.adas.RearHub.enabled(host.prefs());
            br.os308.shell.kit.KitHub hub = br.os308.shell.kit.KitHub.peek();
            boolean live = hub != null && hub.running() && hub.store().rearTargets(br.os308.shell.vehicle.MonoClock.ELAPSED.nowMs(),
                    br.os308.shell.adas.RearWatch.MAX_AGE_MS) != null;
            rear.set(on);
            rear.note((on && !live ? br.os308.shell.adas.RearHub.NO_SIGNAL + " · " : "")
                    + "Ajuda, não substitui o espelho. Não vê quem anda parado ao seu lado.");
            rear.note.setTextColor(on && !live ? ui.p.warn : ui.p.textDim);
        };
        rear.view.setOnClickListener(v -> {
            host.prefs().putBool(br.os308.shell.adas.RearHub.KEY_ENABLED, !br.os308.shell.adas.RearHub.enabled(host.prefs()));
            rearPaint.run();
        });
        rearPaint.run();
        kitCard.addView(rear.view, ui.margins(ui.matchW(), 0, 10, 0, 0));

        // C38 (chave desligada de fábrica, contrato 1.1.0 REV02, D5, só código): leitura da BSI pela tomada de diagnóstico
        LinearLayout bsi = left.card("advanced", "Leitura da BSI");
        Ui.ToggleRow bss = ui.toggleRow("Leitura da BSI (tanque, óleo, bateria, revisão)", null, false, null);
        Runnable bssPaint = () -> {
            boolean on = host.prefs().bsiEnabled();
            bss.set(on);
            bss.note((on ? br.os308.shell.vehicle.BoardFeed.get().bsi().statusText() + ". " : "")
                    + "Só com o carro parado, no máximo uma leitura ao ligar e uma ao abrir o Painel, e só os 4 pedidos da ADR-026. "
                    + "Exige o cabo PSA DIAG (ainda não provado no carro); sem ele diz \"aguarda cabo PSA DIAG\" e não envia nada.");
        };
        bss.view.setOnClickListener(v -> {
            host.prefs().setBsiEnabled(!host.prefs().bsiEnabled());
            bssPaint.run();
        });
        bssPaint.run();
        bsi.addView(bss.view, ui.matchW());

        // C13 (chave desligada de fábrica, contrato 1.1.0 REV02, D1): ponte com o celular (KDE Connect). Desligada: nenhum serviço, thread ou socket.
        LinearLayout phone = left.card("advanced", "Celular (ponte)");
        toggle(phone, "Celular (ponte)",
                "Recebe as notificações do WhatsApp do celular pela rede Wi-Fi/hotspot, com o app KDE Connect. "
                        + "Desligada, a central não abre nenhuma conexão com o celular.",
                () -> host.prefs().phoneLinkEnabled(),
                () -> PhoneScreen.setSwitch(host, !host.prefs().phoneLinkEnabled()));
        action(phone, "Abrir a tela Celular (parear, testar, esquecer)", v -> host.show("phone"));

        // ---- Avançado, coluna direita
        LinearLayout places = right.card("advanced", "Destinos");
        moving = ui.text("", 14, ui.p.warn, true);
        places.addView(moving);
        home = field("Endereço de casa", host.prefs().homeAddress());
        work = field("Endereço do trabalho", host.prefs().workAddress());
        places.addView(home, ui.margins(ui.matchW(), 0, 4, 0, 0));
        places.addView(work, ui.margins(ui.matchW(), 0, 8, 0, 0));
        action(places, "Salvar destinos", v -> {
            host.prefs().setAddresses(home.getText().toString(), work.getText().toString());
            Toast.makeText(host, "Salvo", Toast.LENGTH_SHORT).show();
        });

        // ---- Viagens, coluna direita
        buildFuelSection(right);
        buildTripSettings(right);

        buildDriveSection(right);
        buildShortcutsSection(right);

        LinearLayout system = right.card("advanced", "Sistema");
        action(system, "Perfis (quem dirige)", v -> host.show("profiles"));
        system.addView(ui.button("Definir 308 OS como tela inicial", true, v -> Apps.start(host, new Intent(Settings.ACTION_HOME_SETTINGS))), ui.margins(ui.matchW(), 0, 8, 0, 0));
        action(system, "Configurações do Android", v -> Apps.start(host, new Intent(Settings.ACTION_SETTINGS)));
        if (BuildConfig.SIM_PANEL) {   // laboratório (eval): painel de simulação manual; não existe no launcher
            action(system, "Painel de simulação (SIMULADO)", v -> host.show("simpanel"));
        }
        // NATIVE-01: configurações originais, entradas separadas e rotuladas (docs/research/NATIVE01_PAINEL_ORIGINAL.md)
        LinearLayout nativeCard = right.card("native", "Configurações originais do carro");
        for (br.os308.shell.core.NativeSettings.Entry e : br.os308.shell.core.NativeSettings.ALL) {
            action(nativeCard, e.label, v -> br.os308.shell.core.NativeSettings.open(host, e));
        }
        nativeCard.addView(ui.label("Abre o menu original; volte pelo botão Início. Nada é alterado automaticamente."), ui.margins(ui.matchW(), 0, 6, 0, 0));
        LinearLayout backup = right.card("advanced", "Configurações (backup)");
        action(backup, "Exportar configurações", v -> exportSettings());
        action(backup, "Importar o backup mais recente", v -> importSettings());
        backupInfo = ui.label("Arquivo em Android/data/…/files/backup (adb pull). Contém endereços e MACs: não compartilhe.");
        backup.addView(backupInfo, ui.margins(ui.matchW(), 0, 6, 0, 0));
        backup.addView(ui.label("308 OS Shell " + BuildConfig.VERSION_NAME + " · API mínima 25 · ARMv7"), ui.margins(ui.matchW(), 0, 12, 0, 0));

        ScrollView sl = leftScroll = new ScrollView(ui.ctx());
        sl.addView(left);
        columns.addView(sl, ui.margins(Ui.weight(1), 0, 0, 12, 0));
        ScrollView sr = rightScroll = new ScrollView(ui.ctx());
        sr.addView(right);
        columns.addView(sr, Ui.weight(1));
        columns.setFocusableInTouchMode(true);   // sem isto o foco caía no primeiro campo e a aba abria já rolada
        columns.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        root.addView(columns, Ui.vweight(1));
        selectCategory(selectedCategory);
        return root;
    }

    private static final String[] CATEGORY_IDS = {"appearance", "connections", "trips", "sound", "native", "advanced"};

    private interface Flag { boolean get(); }

    /** Interruptor no cartão: {@code flip} grava a preferência e a chave é relida dela. */
    private void toggle(LinearLayout card, String name, String note, Flag state, Runnable flip) {
        Ui.ToggleRow r = ui.toggleRow(name, note, state.get(), null);
        r.view.setOnClickListener(v -> { flip.run(); r.set(state.get()); });
        card.addView(r.view, ui.matchW());
    }

    private void action(LinearLayout card, String label, View.OnClickListener l) {
        card.addView(ui.button(label, false, l), ui.margins(ui.matchW(), 0, 8, 0, 0));
    }

    private void caption(LinearLayout card, String text) {
        card.addView(ui.body(text), ui.margins(ui.matchW(), 0, 14, 0, 6));
    }

    private void selectCategory(String id) {
        selectedCategory = id;
        if (tabs != null) for (int i = 0; i < CATEGORY_IDS.length; i++) if (CATEGORY_IDS[i].equals(id)) tabs.set(i);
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
     * Botão que só aparece em certas condições: caixa própria guarda as margens e a visibilidade (campo 21/12: botão sem texto em Viagens).
     */
    private LinearLayout optional(View button, int top, int bottom) {
        LinearLayout box = ui.col();
        button.setVisibility(View.GONE);
        box.addView(button, ui.margins(ui.matchW(), 0, top, 0, bottom));
        return box;
    }

    /** Preferências da Minha viagem ficam em Ajustes → Viagens, sem alterar a persistência existente. */
    private void buildTripSettings(CategoryLayout column) {
        LinearLayout right = column.card("trips", "Viagens");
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

    /** Coluna de cartões; cada cartão pertence a uma categoria. */
    private final class CategoryLayout extends LinearLayout {
        private final java.util.Map<View, String> categories = new java.util.IdentityHashMap<>();

        CategoryLayout() {
            super(ui.ctx());
            setOrientation(VERTICAL);
        }

        LinearLayout card(String category, String title) {
            LinearLayout card = ui.card();
            card.addView(ui.section(title), ui.margins(ui.matchW(), 0, 0, 0, 8));
            categories.put(card, category);
            addView(card, ui.margins(ui.matchW(), 0, 0, 0, 10));
            return card;
        }

        void showCategory(String id) {
            boolean any = false;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                boolean mine = id.equals(categories.get(child));
                child.setVisibility(mine ? View.VISIBLE : View.GONE);
                any |= mine;
            }
            setVisibility(any ? View.VISIBLE : View.GONE);   // categoria sem opções neste lado: a outra coluna ocupa a largura
        }
    }

    /** Modo condução (onda 4b): modo, esconder notificações e bloquear edição ao dirigir. Padrões seguros. */
    private void buildDriveSection(CategoryLayout column) {
        LinearLayout card = column.card("advanced", "Modo condução");
        int[] modes = {br.os308.shell.core.DriveMode.AUTO, br.os308.shell.core.DriveMode.ON, br.os308.shell.core.DriveMode.OFF};
        int current = 0;
        for (int i = 0; i < modes.length; i++) if (modes[i] == br.os308.shell.core.DriveMode.sanitizeMode(host.prefs().driveMode())) current = i;
        Ui.Choice[] mode = new Ui.Choice[1];
        mode[0] = ui.choice(new String[] {"Automático", "Ligado", "Desligado"}, current, i -> {
            host.prefs().setDriveMode(modes[i]);
            host.refreshDriveMode();
            mode[0].set(i);
        });
        card.addView(mode[0].view, ui.matchW());
        card.addView(ui.label("Automático liga acima de 8 km/h."), ui.margins(ui.matchW(), 0, 4, 0, 4));
        boolToggle(card, "Esconder texto das notificações ao dirigir", null, br.os308.shell.core.DriveMode.KEY_HIDE_NOTIF, true);
        boolToggle(card, "Bloquear Ajustes e Tema ao dirigir", null, br.os308.shell.core.DriveMode.KEY_BLOCK_CONFIG, true);
        card.addView(ui.label("Nunca afeta a câmera de ré nem os alertas de portas. Sem leitura de velocidade confiável, mantém o estado atual. "
                + "O modo também pode ser trocado nas Configurações rápidas."), ui.margins(ui.matchW(), 0, 4, 0, 0));
    }

    private void boolToggle(LinearLayout card, String label, String note, String key, boolean def) {
        toggle(card, label, note, () -> host.prefs().getBool(key, def), () -> host.prefs().putBool(key, !host.prefs().getBool(key, def)));
    }

    private LinearLayout shortcutsBox;

    /** Atalhos da Início: ordenar, remover, adicionar tela ou app. Máximo {@link br.os308.shell.core.Shortcuts#MAX}. */
    private void buildShortcutsSection(CategoryLayout column) {
        LinearLayout left = column.card("advanced", "Atalhos da Início");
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
    private void buildFuelSection(CategoryLayout column) {
        LinearLayout right = column.card("trips", fuelSectionTitle(host.prefs().tankEnabled()));
        fuelTitle = (TextView) ((LinearLayout) right.getChildAt(0)).getChildAt(1);   // texto do section()
        // C36 desligado de fábrica (contrato 1.1.0): tanque calculado só entra com a chave
        toggle(right, "Tanque calculado", null, () -> host.prefs().tankEnabled(), () -> {
            host.prefs().setTankEnabled(!host.prefs().tankEnabled());
            refreshFuelSummary();
        });
        fuelLiters = numField("Litros abastecidos");
        fuelOdo = numField("Hodômetro (km)");
        fuelPrice = numField("Preço por litro, R$ (opcional)");
        right.addView(fuelLiters, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(fuelOdo, ui.margins(ui.matchW(), 0, 4, 0, 0));
        right.addView(fuelPrice, ui.margins(ui.matchW(), 0, 4, 0, 0));
        Ui.ToggleRow full = ui.toggleRow("Tanque cheio", fuelFull ? "Sim" : "Não (parcial)", fuelFull, null);
        full.view.setOnClickListener(v -> {
            fuelFull = !fuelFull;
            full.set(fuelFull);
            full.note(fuelFull ? "Sim" : "Não (parcial)");
        });
        right.addView(full.view, ui.margins(ui.matchW(), 0, 8, 0, 0));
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
        java.util.List<java.io.File> all = br.os308.shell.core.SettingsBackup.all(host);
        if (all.isEmpty()) {
            Toast.makeText(host, "Nenhum backup encontrado na pasta do app", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            java.io.File f = br.os308.shell.core.SettingsBackup.firstValid(all);
            int n = br.os308.shell.core.SettingsBackup.importFrom(f, host.prefs(), BoardFeed.get().fuelLog());
            BoardFeed.get().reloadFrom(host.prefs());
            refreshFuelSummary();
            backupInfo.setText("Importado: " + f.getName() + " (" + n + " chaves). Reabra o app para aplicar tema e perfis."
                    + (f.equals(all.get(0)) ? "" : " O backup mais novo estava danificado; foi usado o anterior."));
            Toast.makeText(host, "Configurações importadas", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(host, "Backup rejeitado: " + e.getMessage(), Toast.LENGTH_LONG).show();   // nada foi gravado
        }
    }

    private EditText field(String hint, String value) {
        EditText e = ui.field(hint);
        e.setText(value);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        return e;
    }

    /** (Re)cria os botões de fonte: a view fica em cache e o provedor OBD-II é trocado ao escolher o adaptador. */
    private void buildSourceButtons() {
        sourceBox.removeAllViews();
        sourceButtons.clear();
        for (VehicleProvider p : VehicleApi.get().providers()) {
            // descrições longas não cabem em pílulas: uma linha por fonte, com o detalhe na nota
            String d = p.description();
            int dash = d.indexOf(" — ");
            Ui.DataRow r = ui.dataRow(dash < 0 ? d : d.substring(0, dash));
            if (dash >= 0) {
                r.note.setText(d.substring(dash + 3));
                r.note.setVisibility(View.VISIBLE);
            }
            ui.scaleText(r.value, 16);
            r.value.setTextColor(ui.p.accent);
            r.view.setMinimumHeight(ui.dp(56));
            r.view.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
            r.view.setClickable(true);
            r.view.setFocusable(true);
            r.view.setOnClickListener(v -> {
                if (!VehicleApi.get().select(p.id())) Toast.makeText(host, "Indisponível: " + p.description(), Toast.LENGTH_LONG).show();
                else host.prefs().setVehicleSource(p.id());
                refreshSourceButtons();   // o destaque precisa ser reaplicado
            });
            sourceButtons.put(p, r);
            sourceBox.addView(r.view, ui.matchW());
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
