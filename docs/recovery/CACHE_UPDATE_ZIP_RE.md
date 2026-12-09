# /cache/update.zip e `adb reboot recovery` — engenharia reversa estática (NWD K2001N, S212101)

Data: 2026-11-30. Escopo: análise estática SOMENTE local (sem ADB, sem a central). Nenhum código/dump saiu da máquina.
Classificação: **[C]** confirmado (evidência direta em arquivo/endereço) · **[P]** provável (inferência sólida, parte não vista) · **[N]** não verificado.

> **Nota de reconciliação 2026-12-09 (O-10):** este documento é a evidência dos pontos 6 e 9 de `RECOVERY_READINESS.md` §6. RECOVERY_PLAN e RECOVERY_CHECKLIST, que diziam que o recovery "reage" a `/cache/update.zip`/`onlywipedata`/`otaupdateandwipedata`, foram corrigidos para este §3.3-3.4. Correção própria: só `nand.ko` está no ramdisk (ver linha dos módulos no §3). A chave de `/res/keys` agora é conhecida (= testkey do `otacerts`, provável AOSP); a aceitação de pacote continua [N].

## 1. Veredito curto

**Seguro condicionado**: o zip sozinho não dispara nada; abortar o ensaio se `/cache/recovery/command` tiver `--update_package`/`--wipe_data`, se o campo `recovery` do BCB não estiver zerado, se a cmdline tiver `boot_mode=` / `nwd_boot_mode` estiver em `recovery_boot`, ou se houver pendrive/cartão plugado (§7).

O recovery da NWD **não procura nem instala `/cache/update.zip` sozinho**. A instalação só começa se houver um *argumento* (`--update_package=…` ou `--update_usb`) vindo de uma destas fontes, nesta ordem: argv → `/usbhost/nwd_update_param.xml` (pendrive) → BCB (`misc`) → `/cache/recovery/command`. Sem argumento, o recovery mostra "no command", espera ~5 s e reinicia no Android.
O ensaio `adb reboot recovery` só dispara instalação/wipe se **uma dessas quatro fontes já contiver argumentos**. A mais perigosa e desconhecida hoje é `/cache/recovery/command` (diretório existe, conteúdo desconhecido). O `adb reboot recovery` em si **não escreve argumentos** (vide §4), mas **preserva** argumentos já gravados no BCB.

Efeito colateral importante (não é instalação): o recovery limpa o BCB e **apaga `/cache/recovery/command`** ao terminar (§3.5) — é o único dado do `/cache` que o ensaio altera mesmo "sem fazer nada".

## 2. Binários e hashes

| Arquivo | SHA-256 (prefixo) | Observação |
|---|---|---|
| `firmware/extracted/S212101/recovery/rd/sbin/recovery` | `cc948eb2b709e6a35e084216ead6340da39a16333d63dc0945e0c33ae04dd22e` | ELF ARM32 EXEC estático, stripped, código Thumb-2; .text 0x8140..0xbf028, .rodata 0xc31c0 (file off 0xbb1c0). Android 7.1 "recovery.cpp" modificado pela NWD. |
| `.../recovery/rd/init` = `.../boot/rd/init` | `6fe23669ca5f3d27…` | idênticos (`cmp`) |
| `.../boot/kernel` (= kernel do recovery) | `140cdeca71abe974…` | Image ARM, base VA 0xC0008000 |
| `.../system/lib/libcutils.so` | `129187908c98606e…` | `write_misc` exportado |
| `backups/session_20261127_175531/misc.img` | `080acf35a507ac9849cfcba47dc2ad83e01b75663a516279c8b9d243b719643e` | 16 MiB, **todo zero** [C] (backup de 2026-11-27, não reflete hoje) |

Ferramentas: WSL `arm-linux-gnueabihf-objdump -M force-thumb`, scripts Python locais (resolução `ldr [pc]`+`add pc` → string). Endereços abaixo são VA do ELF (== VA do .text); strings em `.rodata`.

## 3. recovery (`/sbin/recovery`) — `main` = 0xC418..0xEBC0

### 3.1 Como o recovery é iniciado [C]
- `recovery/rd/init.rc:89` `service recovery /sbin/recovery` — **sem argumentos**, sem `disabled`; iniciado por `class_start default` (`init.rc:51`). Logo `argc==1` ao entrar.
- `recovery/rd/init.rc:97-100` e `init.recovery.sun8iw11p1.rc:14-19`: com `ro.debuggable=1` (`recovery/rd/default.prop:8`) sobem `adbd` e um `console` (shell root `busybox sh`, `init.recovery…rc:7-12`).
- Módulos que o `init.recovery.sun8iw11p1.rc:2-5` **tenta** carregar (`insmod`): `nand.ko`, `auto_detect.ko`, `disp.ko`, `lcd.ko`. **[Corrigido 2026-12-09, `RECOVERY_READINESS.md` §3]** só `nand.ko` existe no ramdisk (`disp2` é `=y` no kernel); os outros três `insmod` falham; tela e toque no recovery: não verificado; `init.rc:47` só faz `ifup lo`. **Sem driver Wi-Fi** → adb TCP (`service.adb.tcp.port=5555`, default.prop:100) inalcançável; só USB-gadget (idVendor 18D1/idProduct D001, `init.rc:37-44`) [C para o init.rc; P para a consequência prática].
- `ro.adb.secure`: aparece `=1` (default.prop:6) e depois `=0` (default.prop:101). Em `init` AOSP propriedades `ro.*` não são sobrescritas, então o valor efetivo provável é 1 e a chave do PC teria de estar em `/adb_keys` (não existe no rd) ou `/data/misc/adb/adb_keys` (string em 0xC18BC; /data não é montado no início) → `adb devices` pode mostrar `unauthorized` [P/N].
- `/etc/recovery.fstab`: `/cache` ext4 by-name/cache (linha 7), `/misc` emmc by-name/misc (11), `/usbhost` vfat `sda1`/`sda` (17-18) [C]. `/usbhost` = **somente pendrive USB**.

### 3.2 Origem dos argumentos (get_args inlinado em main) [C]
Opções reconhecidas (tabela `OPTIONS` em 0xE32E8, 16 B/entrada): `send_intent`, `update_package`(u), `retry_count`(n), `wipe_data`(w), `wipe_cache`(c), `format_data`(f), `force_update_lcdparm`(F), `fota_update`, `update_usb`, `show_text`(t), `sideload`(s), `sideload_auto_reboot`(a), `just_exit`(x), `locale`(l), `stages`(g), `shutdown_after`(p), `reason`(r), `security`(e), `wipe_ab`, `wipe_package_size`. Switch `tbb` em 0xCBD8 (índice = val-0x61). `update_usb` seta a flag em `[sp+0xDC]` (0xCD68); `update_package` grava `[sp+0xCC]` (0xCC84); `wipe_data` → `[sp+0xE0]` (0xCD10).

Ordem (todas condicionadas a `argc<=1`, `cmp sl,#1; bgt` em 0xC7CC / 0xC8C6 / 0xC998):
1. **argv** — vazio no init.rc.
2. **`/usbhost/nwd_update_param.xml`** (0xC7D8..0xC8E8): `sleep(3)` (0xC7F0), `ensure_path_mounted(path)` (bl 0x10098), `access(path,F_OK)`; se existir, lê linha-a-linha como argumentos ("I:Got arguments from %s", 0xC88E). Só com pendrive vfat. [C]
3. **BCB** (`misc`): `get_bootloader_message` (0x13EE4); só é aceito se `boot.recovery` começa por `recovery\n` (strcmp em 0xC910); senão "E:Bad boot message" (0xC92C) e segue. Depois o recovery **regrava** o BCB com `boot-recovery` + `recovery\n<args>` (0xCA30-0xCA90) para retomar se interrompido (padrão AOSP). [C]
4. **`/cache/recovery/command`** (0xC9AA..0xCA2C): só se `[0xE701C]` (has_cache) ≠ 0. Mesmo parser (`0xC32C` = fopen_path, split por `\n`). [C]

### 3.3 O que dispara instalação [C]
`0xD122`: `tst r6,#1 ; it eq ; cmpeq r8,#0 ; beq 0xD4F8`, com r6 = flag `update_usb` e r8 = `update_package`.
- `--update_package=X` → r8=X (prefixo `CACHE:` vira `/cache/`, 0xCF72-0xCFEA).
- `--update_usb` → r8=`/usbhost/update.zip` (string 0xC411B carregada em 0xD1C2/0xD1CA; `movne r8,r0`).
- r6==0 e r8==0 → vai para 0xD4F8 (wipe_data → format_data → wipe_cache → sideload → "sem comando"). **Nenhum caminho olha `/cache/update.zip` sem argumento.**

`/cache/update.zip` aparece **uma única vez** no binário: xref em 0xDCDC (string 0xC4202), dentro de `0xDCD0..0xDCE0`:
```
dcd0 ldr r0,[sp,#220]        ; flag update_usb
dcd4 ands.w r8,r0,#1         ; r8 = flag&1
dcd8 ldr r0,=/cache/update.zip ; dcdc add r0,pc
dcde it ne ; dce0 movne r8,r0 ; r8 = "/cache/update.zip" SE update_usb
```
Alcançado por `0xD732-0xD73E` (status de install ≠ 5/RETRY ou retry>3, i.e. falha) e então `0xDCEA` imprime "status = %d, update_package = %s" e, se `r8!=0`, `bne 0xD110` ("goto COMMAND." 0xC42A2) → **nova tentativa com `/cache/update.zip`**. Ou seja: `--update_usb` que **falha** em `/usbhost/update.zip` cai em fallback para `/cache/update.zip`. Isso é o desenho "os_update_mode=1: copiar para o cache e então atualizar" (§5). Sem `--update_usb` r8 vira 0 e não há fallback. [C]

### 3.4 Gatilhos que NÃO existem [C]
- `/cache/onlyotaupdate`, `/cache/onlywipedata`, `/cache/otaupdateandwipedata` (0xC4C5A/0xC4C7F/0xC4CAD) **não são entradas**: só xrefs em 0xE30C-0xE43A (bloco "record recovery status"). O recovery os **cria** após sucesso (status = flag_ota + flag_wipe: 1=só OTA, 2=só wipe, 3=ambos; `[0xE5C34]` setado em 0xD878, `[0xE5C38]=2` em 0xD86C/0xD902) e antes **apaga versões antigas** (`access`+`unlink`, 0xE382-0xE44A). Ausência dos flags hoje ⇒ nenhuma instalação/wipe concluída pelo recovery desde que o Android (`update_config.sh:106-108`) os removeu.
- `/usbhost/recovery_wait_to_debug` (0xC4DA8, xref 0xE540): **se existir, o recovery trava num loop** ("recovery wait to debug...", 0xE610-0xE630) — útil para depurar, não dispara nada.
- `/usbhost/recovery.nwd` (0xC488C): se existir é **apagado** (0xD8A6-0xD8CE) e logado "is exist, delete it!". Não dispara.
- `/usbhost/skip_check_date_limit_upgrade.ini`, `skip_check_s12s2_limit_upgrade.ini`, `force_format_lcdparm.ini`, `skip_check_and_format_lcdparm_partition.ini`, `recovery_log_to_console`: só modificam validações/log; não iniciam instalação.
- `K2001N_NWD_S112908` (0xD3248): sem xref nas rotas analisadas [N].

### 3.5 Sem argumentos: fim da execução [C]
`0xDD94-0xDDB4`: `sl=3` (INSTALL_NONE), `ui->SetBackground(3)` (no_command_text), `ui->ShowText(true)`. Em `0xE5B6`: `cmp sl,#0 ; beq` → status ≠ 0 ⇒ mostra texto e **`sleep(5)`** ("sleep 5s", 0xE608-0xE60E; ou `sleep(50)` se `sys.limit.upgrade.failed=true`, 0xE6E4). **Não há `prompt_and_wait`/menu** no caminho (os itens de menu existem em .rodata, mas o fluxo de `main` sai direto). Em seguida (finish_recovery inlinado 0xE7AE-0xE88C): copia logs (0xF1F8), **limpa o BCB** (0x13EE4 com buffer zerado), `ensure_path_mounted("/cache")` + **`unlink("/cache/recovery/command")`** (0xE806-0xE82E) + `sys.powerctl=reboot,` (0xE884-0xE888) → reinicia no Android.
Janela do adbd/console no recovery ≈ tempo de boot + 3 s (espera USB) + ~5 s ⇒ **poucos segundos**, salvo `/usbhost/recovery_wait_to_debug` (pendrive) [P para a duração].

### 3.6 Depois de instalar, apaga o zip? [C/N]
Não. O recovery só chama a rotina de remoção (0xF608) em: `/usbhost/recovery.nwd` (0xD8CE), `/cache/bootanimation.zip` (0xDC0C), `/data/update` (0xDC1E, só com `--fota_update`) e flags falhas (0xE3BE/0xE402/0xE446); `rm -rf` (0xFD64) em `/data/...` (0xD972, 0xDE24). `/cache/update.zip` **não** é removido pelo binário [C]. `wipe_cache` só roda por `--wipe_cache`/script do pacote (0xF16C: chamadores 0xD82A, 0xD884, 0xDD50, 0xE232) [C]. O `updater-binary` dentro do zip pode apagar algo [N]. Compatível com o zip de 768 MB permanecendo após updates anteriores [P].
Validações na instalação (se algum dia disparada): assinatura contra `/res/keys` (1,4 KiB, existe no rd), data: `ro.nwd.base-date.utc=1668600000` (= 2022-11-16 11:20 UTC; `recovery/rd/default.prop:86`, `system/build.prop:52`) vs data de build do OTA ("ota is too old, please use the latest version", 0xC39F9; bypass por `/usbhost/skip_check_date_limit_upgrade.ini` ou metadado `ota-skip_check_date_limit_upgrade=yes`). Um OTA com build anterior a 2022-11-16 seria recusado — **mas o conteúdo/data de build do zip é desconhecido [N]**; não confiar nisso como mitigação.

## 4. `adb reboot recovery` neste Android 7.1.1 NWD

Cadeia (as duas últimas etapas são específicas do vendor e **confirmadas por desassembly**):
1. `adb reboot recovery` → `reboot,recovery` (`sys.powerctl`). `services.odex` contém `reboot,recovery` (0x56AA77) e **não** contém `pre-recovery` (grep em `system`, `boot`, `recovery`: 0 ocorrências) ⇒ sem serviço `uncrypt --reboot`; sem escrita de `/cache/recovery/command` [C para a ausência de `pre-recovery`; P para o restante da cadeia AOSP 7.1 — não decompilei o ODEX].
2. `init` (static, `boot/rd/init` 0xA4F72 "android_reboot: reboot to recovery!!!!") chama `android_reboot_with_callback(RESTART2, "recovery")`, e para RESTART2 chama **`write_misc(arg)`** antes do syscall `reboot`. Desassembly da cópia em `system/lib/libcutils.so`: `android_reboot_with_callback` 0x9709 (ramo `cmp sl,#0xDEAD0003`, 0x9976-0x9982), `write_misc` 0xA311 (480 B). A cópia no `init` tem as mesmas strings na mesma ordem (0xA4F72..0xA5124) — [P]-alto que a lógica é idêntica (não desassemblei a do init).
3. `write_misc(reason)` (0xA310-0xA4EC) [C]:
   - lê o BCB atual de `/dev/block/by-name/misc`;
   - se `strtok(bcb.recovery,"\n") == "recovery"` ⇒ **não regrava** ("E:Got arguments from boot message", 0xA41C) — **argumentos já existentes no BCB são preservados**;
   - senão grava BCB novo: `command = (reason=="recovery") ? "boot-recovery" : reason`, `stage` copiado, **campo `recovery` vazio** (buffer zerado em 0xA36A, só `strcpy` em command), `fopen(misc,"wb")` + `fwrite(1088)` + `sync` + releitura/`memcmp`.
   Portanto `adb reboot recovery` entra no recovery com **BCB sem argumentos** (se estava vazio/zerado) ⇒ o recovery cai para `/cache/recovery/command`. O comando de reboot **não** grava `--update_package`/`--wipe_data`.
4. U-Boot escolhe `boot_recovery=sunxi_flash read 40007800 recovery;boota 40007800` (`env.img`; `bootcmd=run setargs_nand boot_normal`). **Como o U-Boot decide recovery vs normal** (BCB, flag de RTC/PMIC via `sun8i_restart`, tecla ADC `recovery_key_value_min/max=0x10/0x13`) não foi verificado [N]; o `bootloader.img` não expõe strings úteis.

### 4.1 Driver de kernel "bootwork" (risco separado) [C para o código; N para o gatilho em campo]
`boot/kernel`: strings em 0x8EB4D8-0x8EB665 (VA 0xC08F34D8…). Função `write_misc` do kernel em 0xC034D720: grava BCB `command="boot-recovery"` e
`recovery = "recovery\n--wipe_data\n--update_usb\n--locale=en_US\n"` (literal em 0x8EB596, ponteiro em 0xC034D820; abre `/dev/block/by-name/misc`, 0xC034D828) e reinicia (`0xC034D830`: "enter reboot recovery func" → write_misc → "system will reboot from recovery" → chamada `0xC003A374(0)`, provável `kernel_restart(NULL)` [P]).
Agendamento: `bootwork_module_init` (0xC0A48AD0): cria `reboot_wq`; se `*(0xC0D3C9D8+4) == 0xFF` ("system should reboot from recovery", 0xC0A48B80) agenda a rotina com atraso de 8 000 ms; senão "this is normal boot". `0xC0D3C9D8+4` ("next work value", msg 0xC08F3472) é preenchido pelo handler 0xC0A48A18 (`str r2,[r3,#4]` em 0xC0A48A58), registrado em `.init.setup` como **`"boot_mode="`** (entrada em 0xC0A8DB98; `"en_360view="` → 0xC0A48A74 em 0xC0A8DBA4) [C]; `setargs_nand` do env tem `boot_mode=${boot_mode}`; a variável está em .bss (default 0). A cmdline real capturada na central (`docs/firmware/K2001N_HARDWARE_MATRIX.md:156`) **não contém `boot_mode=`** ⇒ boot normal [P]. **Se algum dia o U-Boot passar `boot_mode=255` (0xFF), o kernel grava `--wipe_data --update_usb` no BCB 8 s após o boot e o recovery apaga dados e tenta instalar `/usbhost/update.zip` → fallback `/cache/update.zip`.** Quando o U-Boot define `boot_mode` (ex.: após `reboot recovery`, tecla, MCU) é desconhecido [N]. É um caminho **independente do `/cache/recovery/command`**.
Ligação possível com `nwd_boot_mode`: a ferramenta de produção grava `recovery_boot` em `/sys/kernel/nwd_config/nwd_boot_mode` logo após copiar o `update.zip` para o `/cache` (`ProduceToolsManager.java:188-195`). O nó **não foi encontrado** no `boot/kernel`, nos 51 `.ko` extraídos nem em `*.rc` (grep `nwd_config`/`nwd_boot_mode`/`recovery_boot`: só `New_Factory_Setting_VP2.9.6.odex` o cita) ⇒ quem o implementa (U-Boot/RTC/módulo fora do firmware extraído) e se ele resulta em `boot_mode=0xFF` é [N]. Ler o valor do nó é uma checagem só-leitura útil.

## 5. O que o /system (Android) faz com `/cache/update.zip`

Quem **cria** o zip e **dispara** o recovery (todos em `diagnostics/nwd_re/session_20261127_121524_full/jadx/…`):
- `com.android.car.setting/.../SystemUpdater.java:58` `NEW_EXTERNAL_UPDATE="/cache/update.zip"`; `:211-227` procura `update.zip` em USB/SD; `CopyFileEx` copia para `/cache/update.zip` (261-330); `:503-519` `SendSucessMessage()` → broadcast `android.intent.action.MASTER_CLEAR` com extra `recovery="/cache/update.zip"` (:508-510) [C]. O receptor (`MasterClearReceiver` em `services.odex`, patchado) não foi decompilado — a conversão em `--update_package` + `--wipe_data` + `reboot,recovery` é [P] (strings `--update_package=` 0x5ED6D3 e `--wipe_data` 0x5ED6FF em `boot-framework.oat`; `ACTION_NWD_REBOOT_RECOVERY` 0x5F4673).
- `com.nwd.mycar/.../SysMcuUpgradeHandler.java`: copia para `/cache/update.zip` (:159) ou `/cache/update_ota.zip` (:156); **escreve `/cache/recovery/command`** (`writeCmdFile4Recovery`, :443-472) com `--update_package=<zip>\n--locale=…[\n--wipe_data][\n--fota_update]\n--platform=…` (:426, 446-464) e depois `PowerManager.reboot("recovery")` (:137) [C]. É o caminho que deixa um `command` armado.
  - **Armamento residual concreto**: `IsUpdateFileValid()` (`SysMcuUpgradeHandler.java:417-441`) chama `writeCmdFile4Recovery` (:423/:426) **antes** de comparar o MD5 (:429-439). Se o MD5 falhar (retorna `false` → msg 8, :174), o app **não reinicia**, mas o `command` com `--update_package=/cache/update.zip … --wipe_data` já ficou gravado e o Android segue rodando [C no código]. É o cenário 'zip grande + `command` armado' que o ensaio executaria.
  - Limpeza no boot: `handleAftermath` (AOSP `RecoverySystem`, apaga `/cache/recovery/*` exceto `last_*`) existe em `boot-framework.oat` (0x774DBF, 0xE5005F) mas **não** em `services.odex`; o chamador não foi identificado ⇒ **não** assumir que um `command` residual é apagado no boot [N].
- `com.nwd.factory.setting/.../ProduceToolsManager.java:692` copia para `/cache/update.zip`; `:489` `mMasterClearIntent.putExtra("recovery","/cache/update.zip")`; `:195` escreve `/sys/kernel/nwd_config/nwd_boot_mode`=`recovery_boot` [C]. `CopyFileThread.java:732-747` idem.
- `system/bin/memtester.sh:17-19`: **apenas `chmod 644 /cache/update.zip`** se existir (não instala) [C].
- `system/bin/update_config.sh:15-18,42,76-108`: no boot do Android **lê** `/cache/otaupdateandwipedata|onlywipedata|onlyotaupdate` (criados pelo recovery) para reinicializar `/nwdappconfig`, depois **os remove** (`rm -rf` :106-108); cria `/cache/otaupdatesuccess` [C]. Não toca em `update.zip`.
- Nada no boot normal chama `RecoverySystem.installPackage` sobre `/cache/update.zip` sozinho [P] (varri `jadx` e `system/bin`; `services.odex` não decompilado).

`UpdateConfig.ini`: `os_update_mode=1` ("copiar para o cache e então atualizar") ↔ a UI copia USB→`/cache/update.zip` e só então dispara o recovery (SystemUpdater/SysMcuUpgradeHandler) [C no fluxo; INI em si não relido aqui].

## 6. Resposta direta para o ensaio

Pergunta: "`adb reboot recovery` com `/cache/update.zip` presente instala/wipe sozinho?"
- **Não por causa do zip** [C]: o recovery não o consulta sem `--update_package`/`--update_usb`.
- **Sim, se existir armamento** [C para a mecânica]: (a) `/cache/recovery/command` com `--update_package`/`--update_usb`/`--wipe_data` (conteúdo desconhecido); (b) BCB com `recovery\n--…` já gravado (preservado pelo `write_misc`); (c) pendrive com `nwd_update_param.xml` na porta USB; (d) `boot_mode=255` na cmdline do boot de recovery (bootwork) [N].
- `--wipe_data` junto de `--update_package` no `command` é exatamente o que o `SysMcuUpgradeHandler` escreve (`isWipeData` ligado em updates não-OTA, :426) ⇒ um `command` residual significaria **instalar e apagar dados**.
- Estado observado: sem flags `/cache/only*`/`otaupdateandwipedata` [relato do usuário]. Isso **não prova** ausência de `command` (os flags são apagados a cada boot por `update_config.sh:106-108` e só dizem que não houve instalação concluída antes do último boot).

## 7. Mitigações (só descritas; nada executado)

Pré-condições read-only (ADB já existente, sem escrever), **abortar o ensaio se qualquer uma falhar**:
1. `ls -la /cache/recovery/` e `cat /cache/recovery/command` (se existir e tiver `--update_package`/`--wipe_data` → NÃO fazer `reboot recovery`).
2. Ler BCB: `dd if=/dev/block/by-name/misc bs=2048 count=1 | xxd | head` (esperado: tudo zero; `recovery` não pode começar por `recovery\n--`).
3. `cat /proc/cmdline` e confirmar ausência de `boot_mode=` (esperado, conforme matriz de HW).
3b. `cat /sys/kernel/nwd_config/nwd_boot_mode` (valor normal esperado: diferente de `recovery_boot`; nó de origem desconhecida, só leitura).
4. Sem pendrive/cartão na central (nenhum `nwd_update_param.xml`); não plugar o pendrive de debug com `recovery_wait_to_debug` junto de `update.zip`.
5. Considerar que Wi-Fi/adb TCP **não existem no recovery**: o ensaio só observa algo via USB-device (cabo ao PC) e por ~8 s. Valor baixo para o risco; alternativa sem risco é ler `recovery.img` offline (já feito aqui).
Mitigação mínima (escrita, não executar sem ADR/autorização): se `command` existir, a remoção/renomeação seria o único modo de "desarmar", mas isso é escrita no `/cache` → exigir ADR.

Nota operacional: se a ignição cair durante o recovery, o BCB regravado em 0xCA30 (só quando havia argumentos) faria a central voltar ao recovery no próximo boot; **sem argumentos** o BCB nem é regravado com args e o caminho é no-command → limpa BCB → Android (benigno).

## 8. Evidência que falta

- Conteúdo de `/cache/recovery/` (`command`, `last_install`, `last_log`) e BCB atual da central (somente leitura).
- Data de build/metadados do `/cache/update.zip` (768 191 510 B) — para saber se a checagem de data (§3.6) o recusaria; hash do zip vs. firmware S212101.
- Como o U-Boot trata `reboot recovery` e se define `boot_mode=` (bootloader.img não legível por strings; exigiria análise do U-Boot ou captura serial/cmdline do boot de recovery).
- Quem chama `handleAftermath` (e se o `/cache/recovery/command` residual sobrevive a um boot completo do Android).
- Origem do nó `/sys/kernel/nwd_config/nwd_boot_mode` e seu efeito em `boot_mode=`.
- Decompilação de `MasterClearReceiver`/`PowerManagerService` no `services.odex` para fechar a cadeia Java→`--update_package` (hoje [P]).
- Desassembly da cópia de `write_misc` dentro de `boot/rd/init` (hoje só strings iguais).
- `ro.adb.secure` efetivo e autorização do adbd no recovery.

## 9. Reprodução (offline)
```
wsl arm-linux-gnueabihf-objdump -d -M force-thumb --no-show-raw-insn -j .text recovery > thumb.dis
# resolver ldr [pc,#]+add pc  -> strings .rodata (0xC31C0..0xDD4B0); main = 0xC418..0xEBC0
wsl arm-linux-gnueabihf-objdump -D -b binary -m arm --adjust-vma=0xC0008000 --start-address=0xC034D5C0 --stop-address=0xC034D900 kernel
```
