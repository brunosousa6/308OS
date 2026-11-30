# Simulador NWD (somente emulador)

Módulo `android/nwdsim`: quatro apps de teste que fazem o papel dos serviços da NWD que o 308 OS Shell liga por bind, para
testar o Shell de ponta a ponta no emulador **sem a central**. O Shell (`android/app`) não é alterado. Todo dado é
**sintético** (faixas "Faixa de Teste N", artistas "Artista Sintético X"; nenhum título, GPS ou valor de log real).

## Pacotes (flavors)

| Flavor | applicationId | O que o Shell liga | Transações simuladas |
|---|---|---|---|
| `can` | `com.nwd.can.setting` | `CanService` (classe `com.nwd.can.service.CanService`, ação `...ACTION_CAN_SERVICE`) + **painel** | 17/18, 27/28 (CarInfo), 11/12 (portas) |
| `bt` | `com.bt.bc03` | ação `com.bt.ACTION_START_SERVICE` (`com.bt.BTFeature`) | 23 `playControl(int)`, 24 `isBTMusicPlaying` |
| `setting` | `com.nwd.setting.service` | ação `...ACTION_SETTING_SERVICE` (`SettingFeature`) | 6 `setAudioParam(int,int)`, 31 `setDspAudio(byte,byte)` |
| `radio` | `com.nwd.radio.service` | ação `...ACTION_RADIO_SERVICE` (`RadioFeature`) + receiver dos broadcasts | 3 seek, 4 search, 5 changeBand, 26 prefeb |

Qualquer outra transação recebida é registrada como **VIOLAÇÃO** (o Shell nunca deveria enviá-la) e respondida com exceção.

## O que simula

- CarInfo (Parcel de 142 campos) alternando **dois objetos** como a NWD (A: só `mstrOuttemp`; B: demais campos; campos não
  preenchidos no padrão do construtor, -1 nos 53 campos) a cada 500 ms; quadro de portas `6E 03 01 <bits> FF` só para os
  binders inscritos via tx 11; broadcasts de ré, ILL e aviso de porta (extras `byte`); ID3 (Strings) só com A2DP >= 2;
  frequência (`Integer`) e banda (`Byte`) do rádio só com fonte 4.
- Settings.System que o Shell lê: `mcu_current_source`, `mcu_state`, `mcu_backcar_state`, `mcu_no_source_device_state`,
  `can_door_show_state`, `key_bt_state`, `key_bt_a2dp_state`, `arm_ctrl_ic`, `mcu_max_*`, `dsp_max_eq`, `mcu_eq/treble/...`
  (escritos pelo hub = app `can`; os outros apps pedem ao hub).
- Comandos do Shell **registrados** (logcat tag `nwdsim` + lista à direita do painel) com conferência das precondições do
  ADR-008 lidas de Settings (violação = o guarda do Shell falhou). Refletidos no estado: próxima/anterior troca a faixa e
  reemite ID3; play/pausa alterna A2DP 2/3; EQ tx 6 reflete na chave `mcu_*` (observado dentro da janela de 800 ms que o Shell espera); seek/search/band/prefab mudam a
  frequência e emitem o broadcast.
- Falhas de propósito (aba Sistema): CarInfo desligado (dados desatualizados após 30 s), CarInfo truncado, quadro de portas
  inválido, sem quadro de portas ao inscrever.
- Replay roteirizado `assets/replay/trajeto_curto.json` (80 s: portas, faróis, ré, aceleração, setas, rádio).

## O que NÃO simula

MCU/UART reais, protocolo CAN do carro, timing real do CarInfo (a NWD pode enviar em outro ritmo: NÃO VERIFICADO), áudio
(nenhum som; o EQ só muda chaves), GPS lento, GPU Mali/driver do T3, comportamento do kernel NWD na troca de fonte (ADR-009),
sessões de mídia do Android, Android Auto/USB. Enviar o quadro de portas ao inscrever é conveniência do simulador (NÃO
VERIFICADO na NWD; desligável). Capô: o Shell o ignora (ADR-007), o simulador envia o bit mesmo assim. Layout dos objetos
A/B e escalas dos valores seguem o que o Shell decodifica, não dado cru da caixa CAN.

## Limitação de evidência (leia antes de usar capturas)

O Shell mostra os dados do simulador como "Fonte: NWD CAN (somente leitura)", **sem a faixa SIMULADO** (o Shell não foi
alterado). Por isso capturas de tela, logs e conclusões desta bancada **nunca** são evidência de comportamento da central
(regra 3 do CLAUDE.md): provam apenas que o Shell decodifica/envia o que o código dele promete, contra um contrato copiado do
jadx (CONFIRMADO no código, NÃO VERIFICADO em hardware).

## Segurança

- **Trava de runtime** (`SimGuard`/`SimGuardLogic`, 1ª coisa no `onCreate` de todo serviço e da activity; o `onBind` devolve
  `null`): bloqueia se `Build.DEVICE` ou `ro.product.device` contiver `k2001` ou `t3`, ou `Build.HARDWARE` contiver `sun8i`,
  e também se não houver evidência de emulador (ranchu/goldfish, `ro.kernel.qemu=1`, fingerprint `generic`+`sdk`). Bloqueado:
  não registra nada, não escreve Settings, não responde a bind.
- **Assinatura**: os pacotes têm o mesmo nome dos da NWD, mas são assinados pela chave debug local. Os quatro nomes constam
  na lista de pacotes coletada da central (`docs/diagnostico_inicial.md:127-131`; **confirmado**: estão instalados lá). Com o
  pacote já instalado com a assinatura da NWD, o Android recusa instalar/atualizar (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`):
  **provável** (regra padrão do PackageManager), **não testado na central** (fase offline). Nunca incluir estes APKs em
  ROM/imagem (ADR-010). A trava de runtime é a defesa independente da assinatura.
- `scripts/lib/Adb308.psm1` **não tem lista de instalação permitida**: `Invoke-308Adb` só aceita
  connect/disconnect/devices/get-state/get-serialno/version/start-server (linha 348) e `pm install` já cai em "pm destrutivo"
  (linha 108). Nada foi alterado. A instalação abaixo é manual, com serial de emulador explícito.
- `targetSdk 22` (modelo antigo de permissões): é o que permite escrever as chaves `mcu_*` em Settings.System sem conceder
  `WRITE_SETTINGS` à mão no Android 7.1. Consequência: só instala em emulador Android <= 13. Os receivers/serviços são
  `exported` (o Shell é outro app): qualquer app do emulador pode mandar comandos ao simulador; irrelevante em emulador isolado.

## Build e instalação (AVD `os308_t3_71`: API 25 x86, 1024x600, 160 dpi)

```
cd android
JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
./gradlew :app:assembleEvalDebug :nwdsim:assembleCanDebug :nwdsim:assembleBtDebug :nwdsim:assembleSettingDebug :nwdsim:assembleRadioDebug
./gradlew :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest
```

Confira o serial com `adb devices` e use **sempre** `-s emulator-XXXX` (nunca `adb connect`; nunca um serial `host:porta`):

```
adb -s emulator-XXXX install -r app/build/outputs/apk/eval/debug/app-eval-debug.apk
adb -s emulator-XXXX install -r nwdsim/build/outputs/apk/{can,bt,setting,radio}/debug/nwdsim-<flavor>-debug.apk
adb -s emulator-XXXX shell am start -n com.nwd.can.setting/br.os308.nwdsim.can.PanelActivity
```

O painel inicia os 4 serviços ("Iniciar serviços" refaz isso). O Shell liga com flags 0 e só encontra serviço **já em
execução**; depois de reiniciar o emulador, abra o painel de novo.

## Roteiro de teste

Legenda: **[AVD]** = rodado no AVD com o Shell eval em 2026-11-30; **[JVM]** = coberto só por teste JVM ou por inspeção,
**não** rodado no AVD.

1. **[AVD]** No Shell (eval): Ajustes > fonte de dados "NWD CAN" (equivale a `vehicle_source=nwd_can` nas preferências
   `os308`, que foi o que se fez). O painel mostra `17:1 27:1 portas(11):1` e o log `addCarInfoCallBack(17) de
   br.os308.shell.eval`. A tela de Diagnóstico **[não rodada]**: pelo código deve exibir "inscrito (17+27+portas 11)".
2. **[AVD]** Painel Corpo: abrir portas -> Início/Carro mostram "aberturas abertas" e a porta certa (FL+BR testadas); capô
   fica "desconhecida" (Carro).
3. **[AVD]** Ré/Faróis -> "Ré: inativa/ativa" e "Faróis: ligado" no Carro (via replay e `set`). Com ré ligada, "próxima" da
   Música foi **recusado** pelo guarda do Shell ("marcha à ré engatada").
4. **[AVD]** Motor: velocidade/rpm/temperatura acompanham o replay no Carro (43 km/h, 2321 rpm, 73 °C; origem nwd_can).
   **[JVM]** Sistema: desligar CarInfo (dados desatualizados após 30 s), "CarInfo TRUNCADO" (erro de layout), "Portas INVÁLIDO"
   (portas desconhecidas), "sem quadro ao inscrever".
5. **[AVD]** Mídia: A2DP 3 + ID3 -> título/artista no cartão; próxima/pausa no Shell -> `tx23 playControl(2)`/`(1)` no log e a
   faixa muda. Fonte 4 -> "FM 97,7/97,8 MHz"; seek no Shell -> `tx3 seek(1)` + pedido de frequência.
   **[JVM]** search/banda/predefinida (`tx4/5/26`) e sintonia direta por broadcast.
6. **[AVD]** Música > Equalizador (agudos): `tx6 setAudioParam(tipo=0, valor=6)` e `mcu_treble=6` refletido. **[JVM]** tx 31
   (`BB`) e as demais faixas.
7. **[AVD]** Replay de 80 s iniciado por adb (`cmd replay`); a aba Replay do painel não foi tocada. `viol=0` no topo do painel
   = nenhum comando fora da lista (visto no AVD).

Observado e **não investigado**: após desligar a ré, o primeiro toque em "próxima" no Início não gerou tx 23 (os seguintes sim);
pode ser comportamento do Shell (aviso de recusa em tela, intervalo mínimo ou toque perdido).

Por adb (roteiros sem tocar a tela; só emulador): `adb -s emulator-XXXX shell am startservice -n
com.nwd.can.setting/com.nwd.can.service.CanService -a br.os308.nwdsim.action.HUB --es cmd set --es key door_fl --es value 1`
(chaves: ids de `SimState`; `--es cmd replay --es key trajeto_curto.json --es value 0|1`; `--es cmd stopreplay`).
Logs: `adb -s emulator-XXXX logcat -s nwdsim`.

## Limpeza do AVD

`adb -s emulator-XXXX uninstall` dos 4 pacotes e `adb -s emulator-XXXX shell settings delete system <chave>` para cada chave
listada na aba Sistema (`SimMaps.seeds()`).

## Testes JVM

`src/test` (e `src/test<Flavor>`): os testes compilam as classes **puras e inalteradas** do Shell (`compileShellPure`) e
verificam: tabela de 142 campos e os 53 `-1` iguais ao `NwdCarInfoParser`; round-trip do Parcel (objetos A/B consumidos por
completo, truncado/sobra rejeitados); quadro de portas via `NwdDoorDecode`; mapa de EQ, chaves, descritores, ações e extras
iguais aos do Shell; comandos aprovados pelo `NwdMediaGuard` batem com os layouts lidos pelos serviços; trava; modelos BT/rádio;
replay. Se o Shell mudar um formato, estes testes falham de propósito.

## Atualização do arquiteto (2026-11-30)
- **Regra 3 resolvida:** o Shell agora marca o snapshot do provider NWD como `simulated` quando roda em emulador (`core/Emulator`: `Build.HARDWARE` ranchu/goldfish ou fingerprint genérico; a central — `sun8iw11p1`/`k2001` — nunca é emulador; `EmulatorTest`). A barra superior mostra o selo SIMULAÇÃO.
- AVD da ROM: `os308_t3_71` na **porta 5676** (`emulator-5676`), porque as portas 5554–5585 caem nas faixas reservadas pelo WSL. Ver `docs/TEST_PLAN.md`.
- Com o Shell **launcher** (não só o eval), a fonte padrão é "nenhuma": escolher "NWD CAN" em Ajustes.
- minSdk/targetSdk 22 no nwdsim aceito pelo arquiteto: é só para o emulador (escrever `mcu_*` em Settings.System sem concessão manual).
