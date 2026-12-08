# ROTAS do Shell (FE-01, inventário offline)

Fonte: `android/app/src/main/java/br/os308/shell/MainActivity.java` (registro em `screens.put`, linhas 194-218), `widget/SegmentBar.java:19-21`, grep direcionado nos `screens/`. Apenas leitura de código; nada executado no carro. "Não verificado" = não confirmado lendo o código.

Barra superior: sino -> `NotificationsPanel` (MainActivity:249), rápido -> `QuickSettingsPanel` (:253); painéis recuam com ré confirmada (:425-432). Dock (rótulos em :273-281): home, trip, history, nav, music, apps, auto, eq, diag. Segmentos: Carro = bordo / trip / tripab / car_more; Mídia = music / radio / bluetooth / eq / player (SegmentBar:19-21); chaves obd/charts/maint/diag/bordoraw/parking agrupadas em Carro (SegmentBar:55-56).

## Telas (31 classes em screens/; 26 chaves em screens.put + sim)

| Classe | Chegada | Pai / retorno | Vazio/indisponível | Eval-only |
|---|---|---|---|---|
| HomeScreen (home) | dock | raiz | sim ("—", SEM DADOS; HomeScreen:36) | não |
| TripScreen (trip) | dock/segmento Veículo; Home:107; ParkingScreen:61 | Carro | sim (17 ocorrências) | não |
| BordoScreen (bordo) | segmento Painel | Carro | parcial (5) | não |
| TripAbScreen (tripab) | segmento Computador | Carro | sim ("—"/"sem dado", :60-62) | não |
| HistoryScreen (history) | dock; Home:238 | Carro | sim (22) | não |
| ObdScreen (obd) | car_more (não verificado o botão exato) | Carro | sim (9) | não |
| ChartsScreen (charts) | car_more (não verificado) | Carro | sim (5) | não |
| MaintenanceScreen (maint) | car_more (não verificado) | Carro | sim (9) | não |
| DiagScreen (diag) | dock; TripScreen:202 | Carro | sim (17) | não |
| ParkingScreen (parking) | DiagScreen:72; TripScreen:201 | Diag/Carro | sim (5) | não |
| BoardScreen (bordoraw) | BordoScreen:57; DiagScreen:85 | Painel/Diag | sim (8) | não |
| MapScreen (nav) | dock; Home:194; NavScreen:51 | raiz | sim (8) | não |
| SplitScreen (splitmedia) | NavScreen:52 | navapps/nav | parcial (5) | não |
| NavScreen (navapps) | SplitScreen:116 | nav | NÃO | não |
| MusicScreen (music) | dock/segmento Mídia | Mídia | fraca (2) | não |
| RadioScreen (radio) | segmento; MusicScreen:72 | Mídia | sim (6) | não |
| BluetoothScreen (bluetooth) | segmento | Mídia | sim (4) | não |
| EqScreen (eq) | dock/segmento Som; RadioScreen:108; SettingsScreen:84 | Mídia | sim (11) | não |
| PlayerScreen (player) | segmento Arquivos; MusicScreen:48 | Mídia | sim (:30, :219) | não |
| AppsScreen (apps) | dock | raiz | fraca (1) | não |
| AutoScreen (auto) | dock; Home:273; AppsScreen:119 | raiz | sim (9) | não |
| SettingsScreen (settings) | QuickSettings:55 | raiz | parcial (13) | não |
| ThemeEditorScreen (theme) | SettingsScreen:108 | Settings | parcial (:89, :180) | não |
| ProfilesScreen (profiles) | Home:84; SettingsScreen:247 | Home/Settings | fraca (:126) | não |
| SimPanelScreen (simpanel) | DiagScreen:73; SettingsScreen:226 | Diag/Settings | n/a | SIM (BuildConfig.SIM_PANEL, MainActivity:218) |
| NotificationsPanel | sino (:249) | overlay | parcial (2) | não |
| QuickSettingsPanel | ícone (:253) | overlay | parcial (2) | não |
| AlertOverlay, BootOverlay | automático (MainActivity:170) | overlay | n/a | não |
| ObdPause, TripBarChart | helpers (não são rotas) | - | - | - |
| screens/audio/* | estúdio de áudio (rota não verificada) | EqScreen? não verificado | - | não verificado |

## Diagrama
```
barra: [sino]->Notif  [rápido]->QuickSettings->Settings->{theme,profiles,eq,simpanel*}
dock: home | trip | history | nav | music | apps | auto | eq | diag
Carro: bordo - trip - tripab - car_more(obd,charts,maint,diag,bordoraw,parking)
Mídia: music - radio - bluetooth - eq - player
nav -> navapps -> splitmedia     (* = só eval)
```

## Duplicidades
1. Abrir "auto"/AA: dock + HomeScreen:273 (cartão AA) + AppsScreen:119 (item "Android Auto"). Na Home, o cartão AA (aaCard, :55) e o atalho "Android Auto" da faixa de atalhos (HomeScreen:313, `Shortcuts` configurável) podem coexistir (não verificado se o padrão inclui auto).
2. `bordoraw`: BordoScreen:57 ("Dados brutos") e DiagScreen:85 ("Bordo (CAN)").
3. `parking`: DiagScreen:72 e TripScreen:201; `diag`: dock e TripScreen:202.
4. `eq`: dock, segmento Som, RadioScreen:108, SettingsScreen:84 (4 caminhos).
5. `nav`: dock, HomeScreen:194, NavScreen:51; `profiles`: HomeScreen:84 e SettingsScreen:247; `simpanel`: DiagScreen:73 e SettingsScreen:226 (eval).

## Sem estado vazio (ou fraco)
- NavScreen.java (1 ocorrência, só comentário :14; lista de apps/destinos sem texto vazio verificado).
- AppsScreen.java (:101 trata só "sem o app" do HUR; grade vazia não verificado).
- MusicScreen.java (2 ocorrências, nenhuma de "sem player"; não verificado).
- ProfilesScreen.java:126 (só "sem nome"; lista vazia não verificado).
- ThemeEditorScreen.java, SplitScreen.java: parciais.
Contagem por grep de "Sem/sem/indispon/Aguardando/vazi/—": é heurística, não prova.
