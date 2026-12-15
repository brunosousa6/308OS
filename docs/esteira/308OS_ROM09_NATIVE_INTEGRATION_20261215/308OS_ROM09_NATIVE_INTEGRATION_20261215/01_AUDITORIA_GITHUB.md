# Auditoria da base e oportunidades de integracao

## Fotografia auditada

- `main`: `653004474736ae97c668f351eab4c8500905a89c`, 15/12/2026, 08:17 de Brasilia; confirmar HEAD novamente antes de criar branch.
- 2.593 caminhos no Git (tree recursiva, nao truncada); `rom/` 158 caminhos; `android/app/src/main/java/br/os308/shell/` 409; testes Android app 262 caminhos; documentacao NWD com grafo de 497 nos e 2.111 arestas.
- Em campo: APK vc50 `0.14.8-alpha` sobre ROM 0.8 (a revisao de 15/12 registra). OBD recupera apos reboot; travamento SPP nao corrigido.
- CI do HEAD vermelho: **Python** falha; Android e PowerShell passam. Primeiro corrigir esta falha e preservar testes congelados. Veja `https://github.com/brunosousa6/308OS/actions/runs/49527653056`.

## Subsistemas e arquivos-base

| Frente | Codigo/dados existentes | Gaps a fechar |
|---|---|---|
| ROM | `rom/308os-7.1-0.8-integrado.json`, `rom/make_recipe_08.py`, `rom/build_08.sh`, `rom/inject_plan.py`, `rom/check_images.sh`, `rom/ota/stage_08.py` | receita 0.9, op de patch binario estritamente controlada, testes de reversao |
| Backup e recovery | `docs/recovery/RECOVERY_READINESS.md`, `docs/firmware/BOOTCHAIN_PRESERVATION.md`, `scripts/07_backup_partitions.ps1`, `08_verify_backups.ps1` | R2 recovery e retorno offline precisam prova antes de flash mais invasivo |
| Bluetooth vendor | `docs/research/OBD_SPP_CELULAR_20261215.md`, `NWD_BT_SPP_OBD.md`, `XR829_BT_INIT.md`, `rom/a10/drivers/xr829/bt/` | desassemblagem do handler, reproducao, patch ou plano B testavel |
| BT no 308OS | `screens/BluetoothScreen.java`, `media/BtAutoReconnect.java`, `BtDevicePrefs.java`, `vehicle/BluetoothTransport.java`, `GocSppGate.java` | UI por funcao, deteccao de SPP stuck, pareamento real sem interface OEM, recuperacao nao destrutiva |
| Audio nativo | `screens/EqScreen.java`, `media/NativeAudioStateRepository.java`, `NativeAudioBootCoordinator.java`, `NwdMediaControl.java`, `NwdMediaGuard.java` | visao unica de audio; esconder UI NWD sem desativar servicos, leitura real e persistencia |
| Audio DSP | `android/audiodsp/`, `audio/DspSettings.java`, `AudioEngine.java`, `screens/audio/*` | rotas por fonte, controle seguro de loudness e boost, evitar equalizacao em cascata |
| MCU/CAN/veiculo | `com.nwd.kernel`, `com.nwd.can.setting` (dependencias), `NwdCanProvider.java`, `NwdTxGuard.java` | manter integridade de leitura, re, volante e configuracoes de fabrica |
| Radio e AA | `NwdRadioCommands.java`, `RadioScreen.java`, `android/aaengine/`, `EmbeddedAaProjection.java` | preservar audio, AA e origem correta durante transicoes de fontes |
| UX | `screens/CockpitV3Layout.java`, `screens/BluetoothScreen.java`, `screens/EqScreen.java`, `screens/SettingsScreen.java` | telas Conexoes e 308 Audio em 1024 x 600, sem cortar texto |

## Evidencias de capacidade

- `rom/308os-7.1-0.8-integrado.json` inclui somente `add_app`, `add_file` e `set_prop`; nao remove componentes NWD, nao altera boot, recovery ou MCU.
- `rom/inject_plan.py` limita `add_file` a `system/etc/`, e nega alteracoes indiscriminadas no sistema. O patch do daemon Bluetooth precisa de novo contrato de build, nao de um bypass da guarda.
- `docs/firmware/NWD_DEPENDENCY_GRAPH.md`: `com.nwd.audioset`, `com.nwd.setting.service`, `com.bt.bc03`, `com.nwd.kernel`, `com.nwd.backcar`, `com.nwd.radio.service`, `com.nwd.can.setting` sao protegidos. `com.android.launcher` e HOME de contingencia.
- Hardware: DTB identifica PT2313 em I2C-1 0x44, tuner QN8035 em I2C-1 0x10, XR829 em UART1 `/dev/ttyS1` via `gocsdk_xr829`; detalhes em `docs/firmware/K2001N_HARDWARE_MATRIX.md`.
- `AUDIO_NATIVE_PATH.md` reporta `arm_ctrl_ic=1`, `arm_ctrl_dsp=0`, `sys.nwd.hw.has.dsp=0`. 10 bandas `tx31` sao aproximadas para graves/agudos no ramo de controle ARM; nao correspondem a 31 pontos do usuario ou a DSP nativo de 32 bandas.

## Acao obrigatoria inicial

Criar `docs/rom09/AUDIT_BASELINE.md`: commit fixo, interfaces existentes, binarios de firmware usados e hashes, status CI e resultados de cada experimento. **Nao** alterar `STATUS.md` com sucesso antecipado.
