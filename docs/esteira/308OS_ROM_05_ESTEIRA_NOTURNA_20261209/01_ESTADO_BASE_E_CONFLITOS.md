# 01 — Estado de partida, fatos e contradições

## HEAD conhecido ao elaborar este pacote

Repositório `brunosousa6/308OS`; HEAD da `main`: `ebe6d5aa9f6d1718400a10889400656bb82c8059` (`docs(rom): ROM 0.4-minimo installed...`, 2026-12-09 22:29:45 UTC). É **fotografia de referência**; o Claude deve verificar o HEAD local atual e não reverter commits posteriores.

### Confirmado por documentos e código (com graus de prova)

| Tema | Evidência | Grau |
|---|---|---|
| K2001N NWD T3/R40, Android 7.1.1 API25, 2GB, 1024x600 | `CLAUDE.md`, `docs/firmware/K2001N_HARDWARE_MATRIX.md` | hardware estudado |
| ROM 0.4-minimo, `system.img` 2 GiB, SHA `4d3c356a…fdffc` | `docs/reviews/APPROVAL_OFFLINE_0.4-minimo.md` | imagem offline |
| ROM 0.4 **instalada** por pacote OTA assinado; SHA da partição relida igual; HOME 308 OS; boot normal | `docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md` linhas 24-65; commit `ebe6d5aa` | campo real |
| OTA `/usbhost` em recovery NWD com assinatura testkey verificada, validado 1_TESTE e 2_INSTALAR | mesmo relatório, `rom/ota/build_ota.py`, `rom/ota/update-binary.sh` | instalado na central 0.4 |
| Pacote `3_RESTAURAR_original.zip` criado | mesmo relatório | **restauração não ensaiada** |
| Não há recuperação comprovada **sem inicializar Android/ADB** | mesmo relatório linha 59 | BLOQUEIO DE SEGURANÇA |
| vc34, eval + launcher, `fail-closed` OBD e Raise observação, passaram AVD API25 | `docs/field/PACOTE_APP_VC34.md`; `docs/reviews/RELATORIO_DECISOES_ARQUITETURA_2026-12-09.md` | **não instalados no carro** |
| `android/version.properties` no HEAD: VERSION_CODE 34, 0.8.4-alpha | arquivo versionado | confirmado Git |
| TouchScan conseguiu criar SPP pela GOC, depois houve falha de autenticação `HCI_ERROR_AUTH_FAIL` | `docs/research/NWD_BT_SPP_OBD.md` | campo real, causa ainda provável |
| OBD com adaptador anterior: ~38% de DATA 010C, maior gap 79s, ~6 reinits/5min | `docs/field/AUDIO_BORDO_2026-12-08.md` | campo real, não reproduzível offline |
| Teclas OEM via `com.nwd.action.ACTION_KEY_VALUE` | `KeyEventReceiver.java` e decompilação NWD | caminho implementado; confirmação física parcial |
| Raise 0x33/0x34/0x35; `TripInfo` fica no processo `com.nwd.can.setting` e não é exposto diretamente por API pública | `docs/research/NWD_CANSETTING_RE_2.md`, `NWD_TRIPINFO_RE.md` | RE e capturas reais |
| GOC daemon `gocsdk_xr829` em `/dev/ttyS1`; SPP padrão é encaminhado pela NWD | `NWD_BT_SPP_OBD.md`, `K2001N_HARDWARE_MATRIX.md` | confirmado no equipamento |
| Rádio QN8035 em I2C-1 endereço 0x10, áudio PT2313 em I2C-1 0x44 | `K2001N_HARDWARE_MATRIX.md` §0.1 | confirmado na placa, **sem direito a escrever I2C** |
| Rádio, EQ, fonte, A2DP e telefone já parcialmente integrados via Binder/broadcast protegido | `NwdMediaControl.java`, `NwdMediaBinderLink.java`, `NwdMediaGuard.java` | código existente, validação física desigual |

### Contradições que o Claude tem de resolver em N01

1. `STATUS.md` ainda inicia com estados antigos (ROM 0.4 não instalada; versões desatualizadas). `SESSION_HANDOFF.md` traz seções antigas que falam em flash bloqueado; a instalação posterior é fato novo. **Atualizar painel sem apagar seções históricas.**
2. `RECOVERY_READINESS.md` §0 informa método de instalação bloqueado porque foi escrito **antes** de 09/12 22:29. Atualizar a distinção: **instalação OTA em `/system` comprovada**; **recovery autônomo em bootloop e restauração funcional não comprovados**.
3. `docs/field/FILA_ENSAIOS_CAMPO.md` tem pré-condição antiga dizendo que vc34 não existia; ele existe no Git e há APKs locais registrados em `docs/field/PACOTE_APP_VC34.md`. **Não instalar os APKs na central por causa disso** — o usuário exige próxima entrega como ROM.
4. Backups: `0f4ee3e6` documentou uma cópia local verificada `C:\308OS_BACKUP_COPIA1` (108 arquivos), mas pode estar no **mesmo SSD** da origem. Ela não substitui cópia em mídia independente; verificar dispositivo físico antes de declarar dois backups.
5. `CLAUDE.md` no projeto ainda diz “Claude arquiteto/gestor, agentes executam” e “máx. 3”. **Regra do usuário mais recente:** o Claude **também executa**, Codex não participa, máximo **dois** subagentes simultâneos.
6. Documentos usam “Android mínimo”; significa *mudança mínima sobre a NWD*, não Android sem serviços. Não confundir com a proposta da ROM 0.5 integrada.
7. `android/app/build.gradle` usa targetSdk 34 com minSdk 25, e `-Pemu` remove .so ARMv7 apenas para AVD: **AVD não representa a GOC nem o MCU**, e um APK `-Pemu` nunca deve ir para a imagem real.
8. `rom/308os-7.1-0.4-minimo.json` conserva rótulo antigo “NÃO INSTALADA”; corrigir a documentação histórica apontando a instalação, sem modificar o hash da imagem congelada.

## Artefatos de referência que não podem ser alterados

- `backups/session_20261127_175531/system.img` original NWD; hash total registrado `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49`.
- `firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img` (confirmar caminho local e checksum antes de citar como arquivo existente).
- Cópias da 0.4 no pendrive F:; não sobrescrever, nem renomear como 0.5.
- `recovery.img`, `boot.img`, `carconfig.img`, `boot_regions_20261130_175057/mmcblk0_head_64MiB.img`; read-only.
- APKs anteriores `backups/apk/33_*`, `34_*` e `%USERPROFILE%\.android\debug.keystore` (não publicar nem substituir assinatura).

## Fontes locais de autoridade

`docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md` · `docs/field/PACOTE_APP_VC34.md` · `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md` · `docs/research/NWD_REVERSE_ENGINEERING.md` · `docs/research/NWD_CANSETTING_RE_2.md` · `docs/firmware/K2001N_HARDWARE_MATRIX.md`.

## Orientação para o Claude

Trate a evidência como **PASSOU_CAMPO**, **PASSOU_AVD**, **PASSOU_OFFLINE**, **PROVÁVEL** e **NÃO_TESTADO**. Nunca recalcule um hash ausente “de memória” e nunca crie uma marca de `OK` se não executou a verificação na sessão atual. A primeira validação é reconciliar existência e hashes dos arquivos na máquina real.
