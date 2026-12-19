# S217953 — análise offline (card C45)

Data: 2026-12-19. Somente leitura: nada foi gravado em dispositivo, nenhum script do pacote foi executado.
Arquivo: `firmware/terceiros/S217953/K2001N_NWD_S217953-20250827.zip` (fora do Git). Extração parcial em scratchpad
(~91 MB: metadados, config, boot/recovery/fex, `CanAllInOne.apk`, `framework-res.apk`), nunca em pasta versionada.
Legenda: **C** confirmado (lido no arquivo) · **P** provável · **N** não verificado.

## 1. Identidade do arquivo
| Item | Valor | Nível |
|---|---|---|
| SHA-256 | `608eb007c6d8320ca09ead3eb6f773a5dd8c43537820bc553013ccaa846592a8` | C |
| Tamanho / entradas | 911,5 MB / 2707 entradas; `testzip` = sem erro | C |
| Formato | `android-update-zip` (OTA por recovery, `ota-type=FILE`); **não** é IMAGEWTY/PhoenixSuit | C |
| Assinatura | JAR assinado (`MANIFEST.MF`, `CERT.SF`, `CERT.RSA`, `otacert`). O `otacert` é **idêntico** (1675 B, mesmo hash) ao `testkey.x509.pem` do `otacerts.zip` de F0, e o `CERT.RSA` o contém: o recovery stock de F0 **aceitaria** o pacote (a assinatura não é barreira) | C |
| Origem | arquivo recebido do usuário; a URL original continua desconhecida | N |
| Data | build.prop 2025-06-20; display id `...20250827.104547` (a "2024-10" do catálogo estava errada) | C |

Conteúdo: `boot.img`, `recovery.img`, `boot-resource.fex`, `env.fex`, `boot0_nand.fex`, `boot0_sdcard.fex`, `sunxi.fex` (DTB),
`sys_config.fex` (texto, `;sun8iw11p1 application`), `file_contexts.bin` e a árvore `system/` (69 APKs em `app`+`priv-app`, mais `framework-res.apk`). **Não há** `sunxi_mbr.fex`
nem tabela de partições (o pacote não redefine o layout) e **não há** imagem de firmware de MCU para atualização (C, por nomes).
`martianFW.bin`, `miniBL.bin` e `r2_xin100.bin` em `system/bin` têm hash idêntico aos de F0; função não verificada (N).

## 2. F0 (S212101, instalado) x S217953
| Item | F0 `K2001N_LTDZ_S212101.20230220.092923` | S217953 `K2001N_NWD_S217953.20250827.104547` | Obs. |
|---|---|---|---|
| `ro.product.device` / `ro.board.platform` / `ro.product.board` | t3-k2001-nwd / t3 / exdroid | idêntico | C |
| `ro.product.platform` (guarda do OTA) | K2001N | K2001N | C |
| SoC (`sys_config`) | sun8iw11p1 (R40) | sun8iw11p1 | C (F0 por diagnóstico) |
| Android / SDK / build id / patch | 7.1.1 / 25 / NMF27D / 2017-03-05 | idêntico (coerente) | C |
| Fingerprint | `...NMF27D/20221228:user/test-keys` | `...NMF27D/20250620:user/test-keys` | C |
| Compilado | 2022-12-28, usuário `fangxy` | 2025-06-20, usuário `zhangja`, host `NWD-SERVER-N254` | C |
| Kernel | 3.10.65 `#1 SMP PREEMPT Wed Dec 28 11:46:41 CST 2022` (13 015 256 B) | 3.10.65 `#1 SMP PREEMPT Fri Jun 20 17:32:12 CST 2025` (13 409 624 B) | C |
| boot.img (endereços, page 2048, os_version 7.1.1) | igual | igual; cmdline vazia em ambos (bootargs vêm do `env`) | C |
| Tela / DPI | 1024×600 / 160 | `lcd0` 1024×600, `ro.sf.lcd_density=160` (há perfis alternativos 1024×768 e 1280×480 em `lcd0_suspend`) | C |
| DRAM no **boot0** (cabeçalho +0x38, `dramparams.parse_boot0`) | boot0 da eMMC da central (0x2000): clk **600**, type **3 (DDR3)**, mr0 0x1c70, mr3 0, para1 0x10e41104, para2 0x8000001, tpr13 0xc40989d0; DCDC5 por tipo: DDR3 1500 mV | `boot0_sdcard.fex` e `boot0_nand.fex`: clk **648**, type **7 (LPDDR3)**, mr0 0x1840, mr3 2, para1 0x10e410e4, para2 0x1000, tpr13 0x40989d0; DCDC5 LPDDR3 1250 mV; checksums válidos | C — **o cabeçalho DRAM difere materialmente** (a autodetecção de tipo do boot0 roda nos dois, ver `DRAM_PMIC_REPORT.md` §2; o resultado real na central é N) |
| DRAM no `sys_config.fex` do pacote | — | clk 648, type 7 (= o cabeçalho do boot0 do pacote e o nó `dram` do DTB vivo, que o boot0 **não** lê) | C |
| fstab / default.prop do ramdisk | `system` ro sem verity; `carconfig` -> `/nwdappconfig`; `ro.secure=1`, `ro.debuggable=1` | igual | C |
| Verified boot / dm-verity | sem flag `verify` no fstab; boot0 eGON.BT0 sem cadeia assinada (`BOOTCHAIN_PRESERVATION.md`) | igual no fstab; assinatura só do zip | C |
| `env.fex` | n/d | `enforcing=1` e `selinux=permissive` (ambos presentes), `cma=300M`, `vmalloc=384MB`, `mmc_root=/dev/mmcblk0p7`, `bootcmd=run setargs_nand boot_normal` | C (F0 não comparado) |
| Props só no S217953 | — | `persist.sys.bt.aic8800`, `persist.sys.nwd.dsp.*`, `persist.zlink.agc.tts`, `rw.zlink.audiostream.*`, `ro.boot.wificountrycode=cn`, `sys.nwd.quicksetting.screenoff`; `ro.nwd.base-date.utc` 2024-11-18 (F0: 2022-11-16) | C |
| Apps (`app`+`priv-app`) | 66 APKs | 69 APKs (+ `framework-res.apk`) | 4 novos, 1 removido, ver abaixo |

### Apps NWD (C)
| Pacote | F0 | S217953 |
|---|---|---|
| `com.nwd.can.setting` (CanAllInOne) | `v.22.12.29A` (221229), sha `a7f72eb8...` | `v.25.08.12A` (25081218), sha `55e1f56a42e3db49e675f967adb67a0dacc4af4a5bd9ac3c8fc206f0ff0eec1a` |
| CanAllInOne **instalado hoje** (`backups/canallinone_26.10.30A`) | — | `v.26.10.30A` (26103024), sha `5d5eb076...`: **mais novo que o do S217953** |
| 8925 KernelService / RadioService / SettingService | VP1.8.4 / VP2.0.1 / VP3.3.8 | VP2.1.1 / VP2.1.8 / VP4.1.2 |
| A20CarkitBackcarService / BC03BT HdLink | VP1.6.9 / VP2.0.7 | VP1.7.6 / VP2.4.2 |
| DspAdjust1 / GPS_Monitor / New_Factory_Setting | VP1.3.4 / VP2.9.8 / VP2.9.6 | VP1.6.9 / VP3.0.0 / VP3.5.8 |
| Novos | — | `zlink5-nuoweida-t3-release-v5.3.49` (projeção, P), `WWEasyConnect.NV20.6.5.4`, `CheckAppVersion`, `YouTube17.34.35`, `CalendarProvider` |
| Removidos | `CarStoreService` | — |
| `NwdBackgroundManagerService` | presente em `boot-framework.oat` e `services.odex` | presente nos mesmos arquivos (C, por string; comportamento não comparado) |

Config (`system/config/app`): `BackgroundManager.ini` cresce de 57 para 95 linhas (mais `white:` de apps; **sem** regra para Spotify nos dois),
`FactoryConfig.ini` muda `default_fun` 4104 -> 21000, `DeviceInfoConfig.ini` ganha `firmware_version=10` + `display_packages` (rótulo de exibição para
CPU-Z/AnTuTu; o SDK real segue 25; efeito exato N), `CanRuleConfig.xml` ganha `*_feedback_dislay`. F0 traz recursos específicos de cliente LT
(`boot_logo.bmp`, `panel/A20_LT_TY_3.txt`, `remote_control/REMOTE_LT*.txt`); o S217953 traz perfis genéricos NWD (`panel/*`, `RDFK001.txt`).

Comparação por hash dos arquivos de `system/`: `bin` 146 iguais / 8 diferentes; `lib` 435 / 6; `etc` 527 / 4; `framework` 22 / 78; `app` 23 / 48;
`priv-app` 3 / 43; `vendor` 38 / 18 (symlinks do F0 em `bin`/`lib` não existem no zip, criados pelo `updater-script`).
Os `.ko` de `vendor/modules` (mali, xr829_core, touch `gt9xx`/`cyttsp5`/`hyn_cst3xx`, `nwd_ad_key`, `si4754`...) e `audio.primary.t3.so`, `camera.t3.so` **diferem** (C):
o kernel foi recompilado, então módulos e kernel de versões diferentes não podem ser misturados (P, vermagic não lido).

## 3. O que o `updater-script` faria (não executar)
1. Guardas: `ro.product.platform == K2001N`; `check_limitupgrade_by_ddrsize`; `check_limitupgrade_by_display_id` (mensagem: "haiwai project do not upgrade in guonei project machine"); `assert_boot_version(0)`; `handle_lcdparm()`.
2. **`burnboot()`** (strings do `update-binary`, sem executar): `burnSdBoot0` em `mmcblk0` (`/sys/block/mmcblk0boot0/force_ro`, `/dev/block/mmcblk0boot0` aparecem), `burnSdUboot`/`burnNandUboot`, arquivo temporário `/tmp/tmp_boot.fex` e `/dev/block/by-name/bootloader` (C). Grava **boot0** a partir de `boot0_sdcard.fex` (`66f51024...`; para `nand`: `39c2a7bc...`), ambos diferentes do boot0 da eMMC da central (`36f4cde5...`, em 0x2000 e 0x20000). O pacote **não contém** `u-boot`/`toc1`/`boot_package`; a origem do U-Boot gravado pelo `burnboot` é N (provável: cópia a partir da partição `bootloader`, cujo conteúdo o script depois substitui por `boot-resource.fex`). Contradiz a regra de preservar boot0/DRAM/PMIC (`BOOTCHAIN_PRESERVATION.md`).
3. `format ext4 /dev/block/by-name/system` e extração de `system/`; grava `boot`, `recovery`, `bootloader` (`boot-resource.fex`) e `env`.
4. Não menciona `carconfig` (`/nwdappconfig`) nem `data` (C, 0 ocorrências). Se `handle_lcdparm()` ou o recovery tocam `carconfig`: N (ver C44 parte 2).
5. Os apps instalados em `/data` (APK LAB, vc10x) e a atualização do CanAllInOne para 26.10.30A ficariam sob um `system` mais antigo (downgrade de `/system/app/CanAllInOne.apk`).

## 4. Riscos
| Risco | Nível | Motivo |
|---|---|---|
| Regravação de boot0 (brick) | **Alto** | `burnboot()` grava boot0 com cabeçalho DRAM LPDDR3/648 MHz contra DDR3/600 MHz da central; chip DRAM não identificado (Tipo D); sem acesso FEL/UART confirmado |
| Variante comercial (LTDZ x NWD genérico, projeto "haiwai/guonei") | Alto | guarda de display id; F0 tem recursos de cliente LT; semântica da guarda N |
| MCU/serviços Carkit em versões diferentes (KernelService 1.8.4 -> 2.1.1) | Médio | protocolo MCU não documentado; não há imagem de MCU no pacote, mas o par app/MCU instalado pode divergir (N) |
| Perda de customização (CanAllInOne 26.10.30A, ajustes de calibração, `/system` modificado) | Médio | `format system` |
| Módulos/kernel e HAL diferentes | Médio | só funciona como conjunto; não misturar com F0 |
| Parâmetros de DRAM/painel | Médio | `sys_config` regravado via `burnboot`; não comparado byte a byte com o da central |
| Assinatura do zip | Nenhum (não protege) | `testkey` de F0 aceita o pacote (C); o bloqueio tem de vir de processo, não da assinatura |

## 5. Mesmo SoC/placa/variante? (conclusão)
- Mesmo SoC e placa (`t3-k2001-nwd`, sun8iw11p1, 1024×600@160, Android 7.1.1 API 25 coerente): **confirmado** nas props/`sys_config`; `toolkit.recovery.check_compat` dá "compatível (mesma identidade)" quando `ro.hardware=sun8iw11p1` é fornecido (essa prop não está no `build.prop`; o ramdisk tem `init.sun8iw11p1.rc` e `fstab.sun8iw11p1`, resolvidos por `ro.hardware` no init/fs_mgr: P forte).
- Mesma variante K2001N: sim na plataforma; **LTDZ x NWD genérico não é a mesma build comercial** (nome `K2001N_NWD_...`, sem recursos LT).
- Android não é mais novo: **mesmo 7.1.1** com patch 2017-03; só o build (2025) e os apps NWD são mais novos.
- MCU: mesmo contrato apenas presumido; sem prova de compatibilidade.

## 6. Recomendação
- **Não usar como base de ROM nem gravar** (sem ADR e sem procedimento de recuperação: ADR/rombuilder bloqueados; `burnboot` viola a regra de boot0).
- **Usar como fonte de comparação** (somente leitura): APKs/libs NWD mais novos (Carkit 2.x/4.x, `zlink5`, `BackgroundManager.ini`, `CanRuleConfig.xml`), kernel 3.10.65 de 2025 para `nwd-re` e para o C46 (regra de background); o CanAllInOne do S217953 é **mais antigo** que o instalado, então não serve para o C40/C44.
- Pendências: semântica de `check_limitupgrade_by_display_id` e `handle_lcdparm`; comparar `env.fex` e `sys_config` com os da central; vermagic dos `.ko`; origem/URL do arquivo. Qualquer decisão de compatibilidade ou reconstrução: arquiteto.
