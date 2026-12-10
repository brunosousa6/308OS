# RECOVERY_READINESS — prontidão de recuperação da K2001N (O-10, análise offline, 2026-12-09)

> Somente leitura e offline: nada foi executado na central, nenhuma imagem foi gravada, nenhum doc de decisão foi editado.
> Classes: **[C]** confirmado (arquivo/cálculo local) · **[P]** provável · **[N]** não verificado. "Comprovado" = exercitado com resultado registrado.
> Extrações e listagens ficam em `firmware/extracted/recovery_audit_20261209/` (ignorado pelo Git: regra `firmware/extracted/*`). A pasta pedida originalmente, `firmware/recovery_audit_20261209/`, **não** é ignorada (`git check-ignore` rc=1), por isso não foi usada.

## 0. Veredito

> **Atualização 2026-12-09 (campo, posterior à análise abaixo):** a ROM 0.4-minimo foi gravada por pacote assinado no recovery NWD e relida idêntica
> ([procedimento](../firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md)). O quadro passa a ser:
>
> | Item | Estado |
> |---|---|
> | Pacote assinado aceito pelo recovery NWD, com o Android funcionando para entregar o comando | **PASSOU_CAMPO** [C] |
> | Gravação de `/system` com releitura idêntica e boot normal | **PASSOU_CAMPO** [C], uma vez (0.4-minimo) |
> | Restaurar o `system.img` original (`3_RESTAURAR_original.zip`) | **NÃO ENSAIADO** [N] |
> | Entrar no recovery **sem** Android/ADB (bootloop, teclas) | **NÃO COMPROVADO** [N]: é o risco que sobra |
> | R2 e R3 | **não aprovados** |
>
> O texto abaixo é a análise offline anterior à instalação e fica como histórico.

**Método de instalação de `system.img` nesta K2001N: BLOQUEADO.** Não há canal validado (entrada no recovery, ADB no recovery) nem método de pacote validado.
Fato novo desta análise: a chave de `/res/keys` do recovery **é a mesma** do `otacerts.zip` do `system` e tem as características da chave pública de teste do AOSP (§2). Isso muda a pergunta
de "qual chave?" para "o recovery da NWD aceita pacote assinado com ela, e como entregar os argumentos?", que continua **[N]**. R2 e R3 seguem **não comprovados**; R0 e R1 têm evidência (§7).

## 1. recovery.img extraído (leitura de `backups/session_20261127_175531/recovery.img`)

| Componente | Tamanho | SHA-256 |
|---|---|---|
| `recovery.img` (partição, 32 MiB) | 33 554 432 | `a1488f447ac3ae67ecc69afdccd9aa12c6b52ea1b806f3128676ede0c377256d` (= manifesto) |
| kernel | 13 015 256 (0xc698d8) | `140cdeca71abe9745c8f8b6d011192c297cf94a1ebe6f2692f003adb3ebbbca5` (= kernel do `boot.img`) |
| ramdisk (gzip) | 4 986 130 (0x4c1512) | `aa8d34386704d94f56851e75fbd0fa44a5ae5045f7dff3f2144a322757c25ab6` |
| ramdisk (cpio newc) | 8 024 832, 153 entradas | `a92667679b9f23df14bd79f076d33e35b775ac88590c43d66d1933f7ac1d973d` |

Cabeçalho [C]: `ANDROID!` v0, página 2048, kernel 0x40008000, ramdisk 0x41000000, second 0 (0x40f00000), tags 0x40000100, cmdline e nome vazios, `os_version` 7.1.1 patch 2017-03, `id` (SHA-1 de kernel+ramdisk) recalculado = gravado (`6ddd1fd6…8364`). Conteúdo termina em 18 006 016 B; os 15 548 416 B finais são zero.
Arquivos do ramdisk (SHA-256): `init.rc` `fff24a16…7815` · `init.recovery.sun8iw11p1.rc` `a69aa4a2…c8d1` · `default.prop` `6f9cc2ad…f3` · `sbin/recovery` `cc948eb2…d22e` · `sbin/adbd` `d5b70509…180d` · `sbin/busybox` `99a35553…2571` · `etc/recovery.fstab` `64dd6274…f63` · `res/keys` `cd078800…98df` · `verity_key` `6260ba0d…03bd`. Também no ramdisk: `make_ext4fs`, `usb_modeswitch-ec`, `healthd`, `nand.ko`, `gt82x.ko`, `sw-device.ko`, `sepolicy`.

**`install-recovery.sh` [C]:** `/system/bin/install-recovery.sh` (serviço `flash_recovery`, `boot/rd/init.rc:714`, roda em todo boot normal) faz `applypatch -c` em `recovery:18006016:f5a3dcef…cf5d`. Recalculado: `SHA-1(recovery.img[:18006016]) = f5a3dcefd97ceb81867ce04a4f1f02d631a0cf5d` e `SHA-1(boot.img[:15603712]) = 3c0bb56d37f1468ef846723d6cf05f44d582f6cf` (os dois conferem). Logo o recovery do backup é o que o Android considera "já instalado"; se divergir, o Android o **regrava** a partir de `boot` + `recovery-from-boot.p`.

## 2. `/res/keys`

| Item | Valor | Classe |
|---|---|---|
| Formato | texto libmincrypt, uma linha `{64,0xc926ad21,{N[64]},{RR[64]}}`, sem expoente explícito (= expoente 3); 1 387 B, **1 chave** | C |
| Chave | RSA-2048, `n0inv` e `RR` recalculados batem com o módulo | C |
| Arquivo | SHA-256 `cd0788004cfa998c7bbede4811b791187139504a01415b9d30df5609458398df` · SHA-1 `c2324c638b3febfbca0e98617c0968833ed4095c` | C |
| Módulo | SHA-256 (256 B big-endian) `9be0d75bd0a4947485e874b0b8ca5be4cc938a3cb9b0594d724acaa75aa81ef7` | C |
| Comparação com o projeto | módulo **idêntico** ao de `system/etc/security/otacerts.zip` → `testkey.x509.pem` (SHA-256 do PEM `a4384ba8…dbde`); expoente do certificado = 3; `sha1WithRSAEncryption` | C |
| Certificado | `C=US ST=California L=Mountain View O=Android OU=Android CN=Android emailAddress=android@android.com`, válido 2008-02-29 a 2035-07-17, serial `936EACBE07F201DF`, SHA-256 do cert `A4:0D:A8:0A:…:F5:DC` | C |
| É a chave de teste pública do AOSP | subject, serial e datas coincidem com o que se conhece dela; **não** foi comparada com cópia de referência (sem download) | P |
| `verity_key` (524 B) | outra chave (formato mincrypt binário); `system` sem verity (sem `verify` no fstab) | C |
| O recovery da NWD **aceita** pacote assinado com essa chave | `sbin/recovery` tem a verificação AOSP 7.1 (strings `/res/keys`, "whole-file signature verified against RSA key %zu"), mas há camadas NWD por cima (checagem de data `ro.nwd.base-date.utc=1668600000`, `skip_check_*`, opção `--security`) | N |

Consequências: (1) `ro.build.tags=test-keys` (recovery `default.prop:53`, `system/build.prop:19`) **não** provava a chave OTA; a prova é o módulo idêntico ao `otacerts`, e mesmo ela só diz qual chave está no recovery, não que o pacote será aceito. (2) A chave privada correspondente é pública no AOSP; qualquer pessoa com acesso físico + pendrive com `nwd_update_param.xml` (§4) tem caminho plausível de instalação sem ADB: tratar como **risco de segurança do aparelho**, não só como oportunidade. (3) Assinar OTA (`sign_ota`) segue em `BLOCKED_OPS`; nada foi assinado nem gerado.

## 3. init, adbd e console do recovery

- `init.rc:89` `service recovery /sbin/recovery` (sem argumentos, classe default, iniciado em `on boot`). `init.rc:92-95` `adbd` com `--root_seclabel=u:r:su:s0`, `disabled`; `init.rc:97-100` e `init.recovery…rc:15-19`: com `ro.debuggable=1` sobe `adbd` e o serviço `console` (`/sbin/busybox sh`, user root, serial) [C que **iniciam**].
- Gadget USB do recovery (`init.rc:37-44`): VID:PID **18D1:D001**, função `adb` via FunctionFS (no Android normal o VID é 1f3a). Esse par é o critério visível no PC [C no script; P na enumeração real].
- `default.prop`: `ro.secure=1` (l.4), `ro.adb.secure=1` (l.6), `ro.debuggable=1` (l.8), depois `service.adb.tcp.port=5555`, `ro.adb.secure=0` (l.100-101). Qual vale: propriedades `ro.*` são escrita única, o valor efetivo provável é 1 (`unauthorized` sem `adb_keys`; o ramdisk não tem `/adb_keys`) [P]. Com `ro.secure=1` o adbd cai para o usuário shell sem `adb root` [P].
- Sem Wi-Fi no recovery: nenhum módulo/`wpa_supplicant`; só USB-gadget ou UART0 [P]. `init.recovery…rc:2-5` faz `insmod` de `nand.ko`, `auto_detect.ko`, `disp.ko`, `lcd.ko`; **só `nand.ko` existe no ramdisk** (e `disp2` é `=y` no kernel, `config.gz` da sessão 121524). Os outros três `insmod` falham; tela e toque no recovery: [N].
- `etc/recovery.fstab`: `/system` ext4 ro, `/cache`, `/data`=UDISK, `/nwdconfig`, `/boot`, `/misc`, `/recovery` (emmc), `/usbhost` = `sda1`/`sda` vfat [C].

## 4. Como o binário `recovery` trata gatilhos (detalhe em `CACHE_UPDATE_ZIP_RE.md`; aqui só o que decide R2)

- Argumentos vêm só de: argv (vazio) → `/usbhost/nwd_update_param.xml` (pendrive) → BCB em `misc` (`recovery\n…`) → `/cache/recovery/command` [C, desmontagem]. Instalação exige `--update_package=` ou `--update_usb`; wipe por `--wipe_data`/`--format_data`/`--wipe_cache`. Opções reconhecidas incluem `sideload` e `sideload_auto_reboot` [C].
- `/cache/update.zip`, `/cache/onlywipedata`, `/cache/otaupdateandwipedata` **não** são gatilhos de entrada (os flags são gravados pelo recovery depois de agir; `/cache/update.zip` só é fallback de `--update_usb` que falhou) [C].
- Sem argumento: "no command", espera ~5 s, limpa BCB, apaga `/cache/recovery/command`, reinicia no Android [C]. A janela de ADB é de poucos segundos [P], salvo pendrive com `/usbhost/recovery_wait_to_debug` (loop) [C no código; N em campo].
- Código de sideload (`/sideload/package.zip`, `sideload-host:`) existe, mas só é alcançável com `--sideload` (não há menu no fluxo de `main`) [C]. Sideload **não** ignora a assinatura (doc AOSP; FEL_RESEARCH #21).
- Pacote de OTA exige data de build ≥ 2022-11-16 (`ro.nwd.base-date.utc`), salvo `skip_check_date_limit_upgrade.ini` ou metadado `ota-skip_check_date_limit_upgrade` [C]. Passa pelo `updater-binary`/edify do **próprio zip**: nenhum zip NWD compatível foi analisado [N].
- Escrita de argumentos de Android: `adb reboot recovery` → `write_misc` grava `boot-recovery` **sem** args e preserva args já existentes; `SysMcuUpgradeHandler` escreve `command` com `--update_package … --wipe_data` [C no código]. Driver `bootwork` do kernel pode gravar `--wipe_data --update_usb` se o U-Boot passar `boot_mode=255` [C no código; N quando].
- `misc.img` do backup (2026-11-27): 16 MiB só zero (SHA-256 `080acf35…643e`) [C]; estado **atual** do BCB e de `/cache/recovery/command`: [N].

## 5. Regiões de boot (reconciliação do manifesto `backups/boot_regions_20261130_175057/manifest.json`)

Recalculado hoje, local × manifesto: `mmcblk0boot0` e `mmcblk0boot1` 4 194 304 B, SHA-256 `bb9f8df61474d25e71fa00722318cd387396ca1736605e1248821cc0de3d3af8` (iguais, **só zeros**), SHA-1 local = origem `2bccbd2f…23f5`; `mmcblk0_head_64MiB.img` 67 108 864 B, SHA-256 `ffbebbb8330ae1032df64ca37f7075e446fe0a057b39cb15d35c9d7eec347d54` (`double_read_match: true`). **Todos conferem [C].** `sys_firmware_fdt.dtb` e `sensors_device.info`: `absent` no manifesto e no disco (coerente).
Conferido além do manifesto [C]: boot0 `eGON.BT0` em 0x2000 e 0x20000, cópias de 32 KiB idênticas; TOC1 em 0xC00000 e 0x1004000, itens U-Boot com SHA-256 `365499de…e846` e `71fc1b6a…5b4a` (= BOOTCHAIN_PRESERVATION §1); DTBs `fdt_13593600` (7d149baf…) e `fdt_17804288` (11b1e7c2…) idênticos às fatias do head; `sunxi_mbr` `softw411` em 0x1400000 (repete a cada 0x4000); `bootloader.img` do backup = fatia do head em 0x2400000 (36 MiB) e `env.img` em 0x3400000 (52 MiB, 12 MiB comparáveis iguais).
**Ponto de atenção [C]:** `bootloader.img` (by-name `bootloader`) é um volume **FAT16** (`BOOTLOGO.BMP`, `FONT24.SFT`, `FONT32.SFT`, `MAGIC.BIN`, `ANDROID/`), **não** o U-Boot. boot0 e U-Boot/TOC1 ficam entre 8 KiB e ~20 MiB, **fora de qualquer partição by-name**: sua única cópia local é o `head_64MiB` (que `lab-check` não confere nem copia). Para R3 esse arquivo é tão crítico quanto o `system.img`.
Lacuna que permanece: `mmcblk0p3` (1 KiB) e as partições `cache`, `metadata`, `private`, `UDISK` (4 das 16 by-name) não estão no backup [C].

## 6. Divergências entre documentos (valor correto e evidência)

> **Reconciliado em 2026-12-09:** #1, #2 (`toolkit/recovery_lab.py` reconhece `backups/boot_regions_*`, teste em `tests/test_recovery_lab.py::TestBootRegions`), #5-#9 e a parte textual de #3/#4/#7 foram corrigidos nos documentos citados (cada um traz nota datada). **Seguem abertos:** #3 (decisão D1 é do arquiteto) e #4 (cópia independente: procedimento em `COPIA_INDEPENDENTE.md` + `scripts/16_backup_copy.ps1`, ainda não executado). A coluna "Diz" abaixo descreve o texto **antes** da correção.

| # | Onde | Diz | Valor correto / evidência |
|---|---|---|---|
| 1 | RECOVERY_CHECKLIST:56 · RECOVERY_PLAN:31,63 · ROM_BUILD_PLAN:94-95 · FEL_RESEARCH:43,55,81 · K2001N_HARDWARE_MATRIX:47-48 (coleta "mínima para a próxima conexão") | boot0/boot1 e setores 16/256 **não cobertos / papel [N]** | Lidos em 2026-11-30: boot0/boot1 do eMMC = 4 MiB de zero cada; boot0 real em 0x2000/0x20000 do user area; head 64 MiB com SHA-256 `ffbebbb8…7d54`, dupla leitura igual (§5; HARDWARE_MATRIX §0.1:50-61 já diz isso). Resta `mmcblk0p3`. |
| 2 | `toolkit/recovery_lab.py:67,71,309-311` (código) | R3 "regiões fora do by-name cobertas" = falso, cita RECOVERY_PLAN:63 | O código só olha o manifesto da sessão 11-27 (`regions_outside_by_name`, ainda `included:false`) e ignora `backups/boot_regions_*`. `lab-check` de hoje (rc 0) continua imprimindo a lacuna. Fora do meu escopo editar sem sua decisão. |
| 3 | ADR-010:7,29 · ROM_BUILD_PLAN:8 · SESSION_HANDOFF:223 × RECOVERY_CHECKLIST:38,71 | "ÍNTEGRO 12/12" × "PARCIAL, cobertura 0/12, D1 pendente" | Os dois são verdade em escalas diferentes: hoje `lab-check` (rc 0, `fail: []`) confirma os 12 arquivos pelo SHA-256 do manifesto, mas dá 12× "PARCIAL (política de hash/D1)", `hash_policy: sha1-origin+sha256`, `double_read: false`, `recovery_status: não verificado`. STATUS.md:707 (diário 2026-11-27 18:05) registra D1=a aceito por execução (`-AcceptHashPolicy`); o padrão da ferramenta continua recusando (`toolkit/recovery.py:81`, RECOVERY_CHECKLIST:27 de 2026-12-05); STATUS.md:826 é uma entrada **anterior** (Fase 1B, mesmo dia) que dizia "D1 pendente". Estado vivo: aceite por execução, política padrão não alterada. Decisão D1 é sua. |
| 4 | ADR-010:29 · SESSION_HANDOFF:223 · STATUS:589 | segunda cópia em `C:\308OS_BACKUP_COPIA1` e pendrive `D:\308OS_BACKUP` | **Não verificável hoje:** nenhum dos dois caminhos existe neste PC (D: é outro volume; só há `F:\308OS_STAGING` com a ROM 0.4); `lab-check` retorna `copies: []`. STATUS:589 diz que a cópia 1 está no mesmo SSD. ADR-010:29 também tem um byte de controle 0x18 no lugar de `\30` nos caminhos (texto corrompido). ADR-010:7 fala em 1 cópia, :29 em 2. |
| 5 | BOOTCHAIN_PRESERVATION:14 | `sunxi_mbr` ("softw311") | Bytes reais: `softw411` em 0x1400008 (4 cópias, passo 0x4000). |
| 6 | RECOVERY_PLAN:62 · RECOVERY_CHECKLIST:51 | o recovery "reage a `/cache/update.zip`, `onlywipedata`, `otaupdateandwipedata`" | Não são gatilhos de entrada (§4; CACHE_UPDATE_ZIP_RE §3.3-3.4). Gatilhos são argumentos (`command`, BCB, XML do pendrive, `--update_usb`). A checagem prévia de `/cache` continua útil, mas o motivo é outro. |
| 7 | FEL_RESEARCH:34,56,68 · ROM_BUILD_PLAN:16 ("o dispositivo aceita test-keys") | identidade da chave [N] / aceitação dada como fato | Identidade resolvida (§2: = `otacerts` testkey, [P] AOSP). Aceitação continua **[N]**; ROM_BUILD_PLAN:16 está afirmando mais do que a evidência. |
| 8 | BOOTCHAIN_PRESERVATION §5, §9 item 4 (PoC gravada em `recovery`) | `recovery` como alvo seguro da PoC | `flash_recovery`/`install-recovery.sh` (§1) regrava o `recovery` original em todo boot do Android se o SHA-1 divergir: a PoC seria sobrescrita no primeiro boot normal (ROM_BUILD_PLAN:114 cita o serviço, o BOOTCHAIN não). Positivo para R2 (o recovery se auto-repara), negativo para a PoC. |
| 9 | CACHE_UPDATE_ZIP_RE:32 | `init.recovery` carrega `nand.ko`, `auto_detect.ko`, `disp.ko`, `lcd.ko` | Só `nand.ko` está no ramdisk; os outros três `insmod` falham (§3). |

## 7. Matriz R0–R3

| Nível | CONFIRMADO | PROVÁVEL | NÃO VERIFICADO |
|---|---|---|---|
| **R0** backup íntegro em 2 cópias | 12 imagens = manifesto (SHA-256, `lab-check` 2026-12-09, rc 0); `recovery.img` = SHA-1 de `install-recovery.sh`; boot_regions e head 64 MiB = manifesto (§5); candidata 0.2 com `input.sha256` = `system` do backup (CHECKLIST R0) | cópia 1 existiu em 2026-11-30 (ADR-010:29, STATUS:589) | cópia independente hoje (§6 #4); `head_64MiB` coberto por alguma cópia; D1; `mmcblk0p3`, `cache`/`metadata`/`private`/`UDISK` |
| **R1** reinstalar app (ADB) | atualização por ADB e desinstalação de eval/HUR em campo (STATUS 2026-12-05; vc33 em 2026-12-08) | — | HOME travado **sem** ADB |
| **R2** `system` por recovery | ramdisk com `adbd`, `console`, `busybox`, `make_ext4fs`; chave = testkey (§2); lógica de argumentos e verificação (§4); recovery auto-reparável por `flash_recovery` | USB-gadget 18D1:D001 sem Wi-Fi; `unauthorized` por `ro.adb.secure=1`; janela de ~8 s sem pendrive | entrada (tecla ADC ou `reboot recovery`) e tela; `adb devices` no recovery; porta OTG; aceitação de pacote assinado; conteúdo de `/cache/recovery/command` e do BCB hoje; `boot_mode=` |
| **R3** eMMC por bancada/FEL | boot0/TOC1/DTB/MBR preservados no head 64 MiB; boot0/boot1 do eMMC zerados | FEL é recurso da família (`1f3a:efe8`); BROM lê boot0 no setor 16/256 | FEL respondendo nesta placa; OTG; ponto/botão FEL; SPL com DRAM da placa (não existe público); `sunxi-fel ver` |

## 8. Validação física na próxima visita (cada uma exige autorização expressa; nada abaixo grava)

**Pré-leitura comum (passa na guarda; abortar a visita de recovery se qualquer item falhar):** `ls -la /cache`, `ls -la /cache/recovery`, `cat /cache/recovery/command`, `sha1sum /dev/block/by-name/misc` (passa na guarda; esperado `3b4417fc421cee30a9ad0fd9319220a8dae32da2` = 16 MiB de zero, o mesmo valor do SHA-256 `080acf35…643e` de `misc.img`; `sha256sum`/`md5sum` equivalentes, qual existe no toolbox 7.1: [N]. Igual = BCB zerado [C]; diferente = **abortar** e, só então, ler com `Invoke-308Shell -Raw` e analisar no PC, porque `misc` pode guardar outros dados da NWD. Não usar `dd` aqui: o texto redigido do `Invoke-308Shell` não preserva bytes nulos), `cat /proc/cmdline`, `cat /sys/kernel/nwd_config/nwd_boot_mode`, `logcat -d -b main -v time` (procurar "Recovery image already installed"). Abortar se: `command` existir com `--update_package`/`--wipe_data`/`--update_usb`; BCB com `boot-recovery`/`recovery\n`; `boot_mode=` na cmdline; `nwd_boot_mode` = `recovery_boot`; pendrive ligado; log mostrar "Installing new recovery image".

| # | Pergunta exata | Procedimento (não destrutivo) | Critério de aborto |
|---|---|---|---|
| Q1 | Qual tecla do painel dá valor ADC 0x10–0x13 (recovery) e entra no recovery? E 0x2–0x8 (fastboot)? | Pré-leitura OK; PC conectado só para observar `adb devices`/`lsusb`; ignição com **uma** tecla por vez, solta ~1 s após o logo; filmar a tela. Esperado: "no command" ~5 s e reinício. Não enviar nenhum comando fastboot. | Qualquer texto de "Wiping/Installing/Formatting"; tela preta >60 s (desligar ACC e religar); qualquer item da pré-leitura fora do esperado (nem iniciar). Risco residual não eliminável: `boot_mode=255` pelo U-Boot [N] — por isso só com pré-leitura limpa e, se possível, UART. |
| Q2 | O `adbd` do recovery responde e a chave do PC é autorizada? Enumera como 18D1:D001? | Em Q1, com cabo de dados na porta candidata (Q3): `adb devices` (só listar). Para alongar a janela: pendrive FAT32 **vazio** exceto o arquivo vazio `recovery_wait_to_debug` (sem `update.zip`, sem `nwd_update_param.xml`). Registrar estado (`recovery`/`unauthorized`/ausente). | `unauthorized`: registrar e parar (não gerar/instalar chaves). Pendrive com qualquer outro arquivo: não usar. Nenhum `adb shell` de escrita, `push`, `sideload`. **Saída obrigatória:** `recovery_wait_to_debug` faz o recovery ficar em loop até cortar a energia, e `finish_recovery` não roda; se a entrada foi por `reboot recovery` o BCB pode ficar com `boot-recovery`. Então: retirar o pendrive, ACC desligado e ligado, e já no Android repetir `sha1sum /dev/block/by-name/misc` (esperado o hash de zeros; se não, a central voltou ao recovery sem args e a passagem "no command" deve limpar o BCB: conferir de novo). |
| Q3 | Qual conector é o OTG (`usbc0`, `otg_id` PI18)? | Central **desligada**: fotos, continuidade D+/D−/ID com multímetro (FEL_RESEARCH:58-64). | Não aplicar tensão por cabo A–A (já falhou; não repetir); não abrir com alimentação ligada. |
| Q4 | A placa entra em FEL (`1f3a:efe8`)? | Só em **2ª unidade/bancada** (nunca no carro): localizar botão/pad FEL, listar dispositivos USB do PC, no máximo `sunxi-fel ver`. | Qualquer `sunxi-fel write/exec/uboot/spl`; VID:PID diferente de 1f3a:efe8; sem 2ª unidade, não fazer. |
| Q5 | O recovery aceita pacote assinado com a testkey? | **Não há procedimento não destrutivo**: instalar é escrita. Só em 2ª unidade, com ADR. | Fora de escopo até existir ADR e bancada. |

## 9. Conclusão

- **Instalação de `system.img` na K2001N = BLOQUEADA** enquanto não houver método validado: (1) entrada no recovery e ADB/UART no recovery nunca exercitados (Q1-Q3); (2) via pacote: chave provável (testkey) mas aceitação [N] (Q5), `sign_ota` bloqueado, sem ADR, sem `updater-binary` NWD analisado, e `system.img` num pendrive **não** é `update.zip`; (3) via `dd`/`make_ext4fs` no recovery: depende de ADB (Q2) e de escrita de partição, proibida sem ADR; (4) FEL: sem SPL de DRAM e sem OTG identificada.
- Decisões ao arquiteto: política D1; segunda cópia independente (incluindo `head_64MiB`); atualizar os docs divergentes (§6) e `toolkit/recovery_lab.py`; ajustar a PoC de `recovery` ao `flash_recovery`; tratar a testkey no recovery como risco de segurança; autorizar (ou não) a Q1/Q2.

## 10. Reprodução (somente leitura)

`python -X utf8 -I <script>` com `struct`/`gzip`/`hashlib` sobre `recovery.img` (header v0 → kernel/ramdisk → gzip → cpio newc) gravando só em `firmware/extracted/recovery_audit_20261209/`; módulo de `res/keys` comparado a `openssl x509 -modulus` do `otacerts`; hashes do manifesto por `hashlib` em streaming; `python -m toolkit recovery lab-check backups/session_20261127_175531 --json` (sem escrita).
