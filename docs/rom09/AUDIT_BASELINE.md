# ROM 0.9 — Baseline da auditoria (R09-00)

Plano: `docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/`. Branch: `feat/rom09-native-integration-bt-audio`.
Estado: **PLANO EM EXECUÇÃO OFFLINE**. Nenhum patch de firmware feito; nenhum flash autorizado.

## Commit congelado

| Item | Valor |
|---|---|
| `main` auditado | `653004474736ae97c668f351eab4c8500905a89c` (2026-12-15, igual a `origin/main` no `git fetch`) |
| Em campo | APK `0.14.8-alpha` vc50 sobre ROM 0.8 (Android 7.1.1, T3/K2001N, firmware NWD S212101) |
| Primeiro commit da branch | `66925dd` `test(rom09): baseline green and frozen-paths audit` |

## CI

| Suite | `main` 6530044 (run 49527653056) | Branch `66925dd` |
|---|---|---|
| Python | **vermelho** (2 falhas) | verde: 922 testes local (4 pulados) e CI run 49536168034 |
| PowerShell | verde | verde (CI run 49536168034) |
| Android | verde | verde (CI run 49536168034) |

Causa das falhas e correção (nenhuma mascara teste):

1. `test_fe_frozen_paths.test_caminhos_congelados_sem_alteracao`: `android/version.properties` mudou desde `5a4af52`
   pelos bumps vc49 (`bd4c88e`) e vc50 (`186a82f`), ambos instalados na central. `git diff --name-only 5a4af52 6530044`
   nos caminhos congelados retorna só esse arquivo. `BASE` movida para `6530044`; registrado em
   `docs/ui/offline-2026-12/DECISOES_UI.md` (UD-08k).
2. `test_v6_static_security.test_mapa_do_volante_desativado_na_producao`: a vc49 trocou `SteeringKeyMap.disabled()` por
   `SteeringKeyMap.production()` com três pares vistos em campo (5/6/7, tipo 2; `docs/research/NWD_AUDIO_KEYS_CONTRACT.md`
   seção 4). O teste agora aceita `production()` **e fixa o corpo exato** desse método (só os três pares; volume/mudo
   continuam nativos) e `TYPE_STEERING = 2`; `disabled()` continua obrigatoriamente vazio.

## Binários de firmware da base

Árvore local (fora do Git): `firmware/extracted/S212101/`. A receita 0.8 (`rom/308os-7.1-0.8-integrado.json`) só tem
`add_app`, `add_file` e `set_prop`, então estes arquivos são os mesmos na ROM 0.8 (CONFIRMADO_EM_FONTE pela receita;
**não** relido na central).

| Arquivo | SHA-256 | Observação |
|---|---|---|
| `system/bin/gocsdk_xr829` | `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17` | ELF32 ARM EABI5, PIE, stripped; serviço `gocsdk_xr829 /dev/ttyS1 1500000` (`boot/rd/init.sun8iw11p1.rc:221`). Cópia em `firmware/modified/308os-7.1-alpha_*` tem o mesmo hash |
| `system/bin/gocsdk` | `e2a3537cdb47f36c27bf1db00f283946513c78bc41991e8baffb24e05cc53830` | variante BC03 (`/dev/ttyS1 500000`, `init.sun8iw11p1.rc:215`) |
| `com.bt.bc03` | `0c34a554eecba016a3d3957486809832d4db6bd64b517560571d3924888f7c76` | `BC03BTService_AT+_HdLink_VP2.0.7.apk` |
| `com.nwd.audioset` | `707e04aa353b1b26c749fd5396f947bff6fd87d5a6761271079e32bc356a8550` | `DspAdjust1_VP1.3.4.apk` |
| `com.nwd.setting.service` | `38c5eed1d4841f8b8fcaa6092d43a9417f89f89192745761409e89f63f179620` | `8925_Carkit_SettingService_VP3.3.8.apk` |
| Imagens ROM 0.8 | `ENTREGA_ROM_08/SHA256SUMS_ROM_08.txt` | candidato `96a64a1b…`, original `ed8562d8…` |

Inventário completo (66 APKs, binários e serviços de init): `docs/rom09/NWD_RUNTIME_DEPENDENCIES.md`, gerado por
`python tools/rom09_inventory.py firmware/extracted/S212101/system --out-md docs/rom09/NWD_RUNTIME_DEPENDENCIES.md`.

## Interfaces existentes que a 0.9 reaproveita

Conexões: `screens/BluetoothScreen.java`, `media/BtAutoReconnect.java`, `BtDevicePrefs.java`, `BtPresence.java`,
`vehicle/BluetoothTransport.java`, `GocSppGate.java`, `ObdLink.java`, `projection/EmbeddedAaProjection.java`.
Áudio: `screens/EqScreen.java`, `media/NativeAudioStateRepository.java`, `NativeAudioBootCoordinator.java`,
`NativeAudioBootPolicy.java`, `NwdMediaControl.java`, `NwdMediaGuard.java`, `audio/*`, módulo `android/audiodsp/`.
ROM: `rom/make_recipe_08.py`, `rom/build_08.sh`, `rom/inject_plan.py`, `rom/check_images.sh`, `rom/ota/stage_08.py`.

## Conflito previsto: caminhos congelados × ROM 0.9

`tests/test_fe_frozen_paths.py` congela caminhos que R09-07/08/11 podem precisar:

| Caminho congelado | Quem pode precisar | Política |
|---|---|---|
| `android/audiodsp/` | Bass Boost/limiter digital (R09-08) | Encapsular por arquivos novos; se for inevitável, mover `BASE` no mesmo commit com motivo por arquivo |
| `audio/AudioEngine.java`, `audio/AudioPolicy.java` | 308 Audio (R09-07) | idem |
| `media/NwdMediaGuard.java`, `core/Prefs.java` | perfil de áudio | idem |
| `AndroidManifest.xml` | nova Activity/atalho | idem |
| `android/version.properties` | qualquer APK > vc50 | bump move `BASE` no mesmo commit (nova linha UD-08) |

Regra: a lista `ARQUIVOS` do teste nunca encolhe em silêncio; cada movimento de `BASE` ganha linha UD-08 em
`DECISOES_UI.md`.

## Limites desta execução (offline)

Dependem da central e **não** podem passar aqui: G06 (5 boots), G07 (regressão física), G09 (recovery na unidade),
G11 (20 reconexões), G12 (30 min), G13 (liberação). O mecanismo "SPP 1 fecha o fd da instância 0" só vira
CONFIRMADO_EM_FONTE com desmontagem; reprodução na central é outra prova (CONFIRMADO_EM_CAMPO).

## Resultados dos experimentos

| ID | Experimento | Resultado | Rótulo |
|---|---|---|---|
| R09-00 | CI Python | 2 falhas de deriva corrigidas, 922 OK local | CONFIRMADO_EM_FONTE |
| G00 | CI da branch (`workflow_dispatch`) | run 49536168034: python, powershell e android verdes | CONFIRMADO_EM_FONTE |
| R09-01 | Inventário | 66 APKs, 57 classificados pelo grafo, `gocsdk_xr829` hash fixado | CONFIRMADO_EM_FONTE |
