# RECOVERY_PLAN — plano de recuperação

> Regra: **nenhum firmware ou modificação de partição é considerado pronto sem um procedimento de recuperação TESTADO.**
> O acesso root **não** garante recuperação: se o bootloader ou o boot falharem, o ADB some.

## Cenários e respostas (falha → nível; **a escala R0–R4 é definida UMA vez em `RECOVERY_CHECKLIST.md`**)
| Falha | Exemplo | Nível e recuperação | Status |
|---|---|---|---|
| Nível R1 — app | 308 OS trava como HOME | reinstalar o APK anterior com `adb install -r -d`, ou escolher outro HOME; modo seguro. `adb uninstall` só em último caso: **apaga viagens, abastecimentos e ajustes** | ✅ disponível |
| Nível R2 — /system alterado, boot ok | arquivo de sistema alterado | restaurar a imagem `system` do backup pelo recovery; restaurar arquivo por ADB root exige remount rw | ⛔ remount proibido nesta fase; recovery não verificado |
| Nível R2 — boot quebrado, recovery ok | boot.img inválido | recovery NWD (`ro.recovery.mode=mcu`?) + pacote oficial | ⚪ não verificado |
| Nível R3 — sem boot | bootloader/boot corrompidos | **FEL** (BootROM Allwinner, USB `1f3a:efe8` — recurso da família, provável) + PhoenixSuit/sunxi-fel com imagem compatível ou backup | ⚪ não verificado: FEL depende de acesso a **USB OTG e da placa**; porta OTG **ainda não identificada** nesta central (cabo A–A falhou) |
| Nível R4 / MCU | sem boot, sem recovery e sem FEL; ou atualização de MCU falhou | sem procedimento conhecido (MCU não é nível: é **proibido**) | ⛔ por isso a atualização do MCU é proibida |

## O que precisa existir antes da fase 6 (ROM)
1. Backup B0–B3 verificado em duas cópias (BACKUP_PLAN.md).
2. Caminho físico para o FEL identificado: botão, ponto de teste ou boot por SD, com `sunxi-fel ver` respondendo.
3. ~~Ensaio de restauração em bancada~~: retirado por decisão do Bruno em 25/12/2026. O pacote `3_RESTAURAR_original.zip` existe e **nunca foi ensaiado**; não é mais portão da ROM.
4. Imagem IMAGEWTY de recuperação montada a partir do backup próprio e validada pelo toolkit (`fw identify`, `recovery`).
5. Este documento atualizado com o procedimento passo a passo **testado**.

## Fatos de armazenamento que afetam a recuperação (coleta real session_20261127_121524_full)
| Fato | Status | Fonte |
|---|---|---|
| eMMC com `mmcblk0boot0` e `mmcblk0boot1` (4 MiB cada) e `mmcblk0p3` (1 KiB; provável contêiner estendido) | confirmado | `partitions/proc_partitions.txt:6,21-22` |
| by-name com 16 partições; `boot` p6 (16 MiB), `recovery` p14 (32 MiB), `bootloader` p2, `env` p5, `misc` p13 | confirmado | `partitions/byname.txt`, `kernel/cmdline.txt` |
| `carconfig` (p8) montada **rw** em `/nwdappconfig`; configuração do veículo exposta a escrita acidental | confirmado | `partitions/mounts.txt:15` |
| Kernel 3.10.65 sem SELinux compilado (`# CONFIG_SECURITY is not set`) e SELinux `Disabled` | confirmado | `kernel/config.gz:3368`, `kernel/selinux.txt:1`, `hardware/getprop.txt:177` |
| FEL: recurso da família Allwinner, dependente de USB OTG e da placa; porta OTG não identificada | provável (família) / não verificado (placa) | `docs/hardware/HARDWARE.md:42,55` |

Consequências: (1) boot0/boot1 do eMMC **não** são cobertos por backup by-name. **[Reconciliado 2026-12-09]** já foram lidos em 2026-11-30 (`backups/boot_regions_20261130_175057/`: boot0/boot1 = 4 MiB de zero cada; boot0 real em 0x2000/0x20000 do user area, dentro do `head_64MiB`, SHA-256 `ffbebbb8…7d54`); resta `mmcblk0p3`;
(2) `carconfig` merece backup próprio verificado antes de qualquer experimento (conteúdo provável: configuração do veículo, pelo nome; não inspecionado); (3) R3/R4 permanecem **não verificados** até o OTG ser localizado e
`sunxi-fel ver` responder em bancada; (4) `recovery` (p14) é a primeira linha de R2: tamanho de 32 MiB e conteúdo ainda não inspecionados.

## Laboratório de recuperação (offline, fixtures artificiais)
`toolkit.rombuilder.run_lab()` reproduz o ciclo inventariar → extrair → modificar → reconstruir → comparar para boot/recovery Android v0–v2 e sparse (reconstrói **fixtures**),
e apenas inspeção/comparação para ext4 e IMAGEWTY. Serve para validar o **toolkit**, não para provar recuperação: nenhuma imagem real, nenhum boot validado,
nenhuma chave substituída. Uma imagem de recuperação real continua exigindo ADR, backup verificado e ensaio em bancada (lista acima). Detalhes e tabela por formato: `docs/firmware/ROM_BUILD_PLAN.md`.

## Ferramentas
- `python -m toolkit recovery`: catálogo de backups, verificação e tabela de procedimentos.
- `recovery.check_compat()`: compara build.prop de um firmware com o hardware (device/hardware/plataforma/ABI/coerência da versão).
- **Sem** função de flash no toolkit nem nos scripts (decisão de projeto desta fase).

## Fatos do backup S212101 (análise offline, 2026-11-30)
Fonte: `backups/session_20261127_175531` (env, boot, recovery), extraídos em `firmware/extracted/S212101/` (fora do Git).
| Fato | Classe | Evidência |
|---|---|---|
| u-boot tem `boot_recovery` (lê a partição `recovery`) e `boot_fastboot=fastboot` | confirmado (no env) | `env.img`: `boot_recovery=sunxi_flash read 40007800 recovery;boota 40007800` |
| Entrada por tecla ADC ao ligar: recovery 0x10–0x13, fastboot 0x2–0x8 | provável (env padrão sunxi; qual botão físico gera esses valores: **não verificado**) | `env.img`: `recovery_key_value_min/max`, `fastboot_key_value_min/max`; `bootdelay=0` |
| Recovery da NWD inicia `adbd` (com `--root_seclabel`) e um console busybox na serial | confirmado que **inicia** (no ramdisk); se o PC é **autorizado**: não verificado | `recovery/rd/init.rc:92`, `init.recovery.sun8iw11p1.rc` |
| O `default.prop` do recovery tem `ro.adb.secure=1` (linha 6) **e** `ro.adb.secure=0` (linha 101). Propriedades `ro.*` são de escrita única, então a primeira provavelmente vale. O ramdisk não tem `/adb_keys`; o adb do recovery pode ficar `unauthorized`, a menos que leia `/data/misc/adb/adb_keys` | provável | `recovery/rd/default.prop:6,101`; ausência de `rd/adb_keys` |
| Console serial: `console=ttyS0,115200` no `env`, e o recovery roda `busybox sh` como console → shell root pela UART0 se os pinos forem achados | provável | `env.img`; `init.recovery.sun8iw11p1.rc` |
| O adb do recovery é só por USB (sem Wi-Fi no ramdisk do recovery) | provável | nenhum `wpa_supplicant`/módulo Wi-Fi no ramdisk |
| O recovery procura um pendrive em `/usbhost`: `update.zip`, `recovery_wait_to_debug`, `recovery_log_to_console`, `recovery.nwd`, `nwd_update_param.xml` | confirmado (strings do `sbin/recovery`); comportamento **não verificado** | strings de `recovery/rd/sbin/recovery` |
| O recovery tem `make_ext4fs` e `busybox` (dá para regravar uma partição com `dd` a partir do backup) | confirmado (binários presentes) | `recovery/rd/sbin/` |
| `system` sem dm-verity (o `fstab` não tem `verify`); SELinux desativado no kernel | confirmado | `boot/rd/fstab.sun8iw11p1` |
| Boot normal e recovery são partições separadas: uma ROM que só mexe em `system` não toca no recovery | confirmado (layout) | `env.img`, by-name |

**Rollback previsto para a ROM alfa (ADR-010):** entrar no recovery (tecla ADC ou `adb reboot recovery`) → `adb` por USB (se autorizado) ou console UART → regravar `system` com o `system.img` do backup e conferir o sha1. Alternativa: `fastboot flash system`. **Nada disso foi testado ainda.**
**Ensaio na próxima visita (sem gravar nada):** (1) `adb reboot recovery` com o sistema funcionando e ver se o recovery aparece na tela; (2) achar a porta USB OTG e confirmar que `adb devices` mostra `recovery` (não `unauthorized`); (3) testar qual botão do painel ao ligar leva ao recovery ou ao fastboot; (4) sair com `reboot`.
**Cuidado no ensaio [reconciliado 2026-12-09]:** `/cache/update.zip`, `/cache/onlywipedata` e `/cache/otaupdateandwipedata` **não** são gatilhos de entrada do recovery (são flags gravados após agir; `update.zip` só é fallback de `--update_usb`); os gatilhos reais são `/cache/recovery/command`, o BCB em `misc`, `/usbhost/nwd_update_param.xml` e `--update_usb` (`CACHE_UPDATE_ZIP_RE.md` §3.3-3.4). Antes do passo 1: `ls -la /cache`, `cat /cache/recovery/command` e o SHA-1 de `misc` (zeros esperado) sem argumentos pendentes, e nenhum pendrive ligado. Se algum existir, o ensaio é cancelado.
**Lacuna do backup (FEL_RESEARCH item 31) [reconciliado 2026-12-09]:** o backup **by-name** não cobre `mmcblk0boot0`/`mmcblk0boot1` nem a área antes da 1ª partição (setores 16 e 256, onde a BootROM procura o boot0), mas essas regiões **foram lidas em 2026-11-30** (`backups/boot_regions_20261130_175057/`, conferidas com o manifesto em 2026-12-09). Lacuna restante: `mmcblk0p3` (1 KiB) e `cache`/`metadata`/`private`/`UDISK`; e falta **cópia independente** do `head_64MiB` (`COPIA_INDEPENDENTE.md`). Qualquer nova leitura só com sua autorização na hora.
