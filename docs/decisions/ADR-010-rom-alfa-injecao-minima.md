# ADR-010 — ROM alfa 308 OS 7.1: injeção mínima numa cópia da imagem original

**Status:** aceito pelo arquiteto em 2026-11-30, a pedido do usuário ("vamos trabalhar nessa rom", "siga com toda a preparação offline"). Vale só para a **preparação offline**. Gravar qualquer partição na central continua proibido pela regra 2 do CLAUDE.md, até cumprir os portões abaixo e haver decisão explícita do usuário.

## Contexto
- Como app comum, o 308 OS bate num teto: não troca fonte sem o kernel NWD, não desativa componentes NWD, não força parada de processos e não corrige o GPS (ver `SESSION_HANDOFF`).
- Não existe firmware de terceiros confiável para a K2001N (`FIRMWARE_CATALOG`). A base só pode ser o backup próprio `session_20261127_175531`, ÍNTEGRO 12/12, com uma cópia verificada em `C:\308OS_BACKUP_COPIA1`. *[Nota de reconciliação 2026-12-09: "ÍNTEGRO 12/12" = os 12 arquivos conferem com o manifesto (`lab-check`, rc 0); o estado de R0 é PARCIAL (D1 só por execução; nenhuma cópia independente existe hoje neste PC, `copies: []`). A decisão abaixo não muda.]*
- O `system.img` é ext4 cru de 2 GiB, montado `ro`. O `fstab` não tem `verify`, então não há dm-verity (confirmado em `boot/rd/fstab.sun8iw11p1`). O SELinux está desativado no kernel.
- A extração pelo 7-Zip no Windows **não preserva** dono, grupo, modo, symlinks nem xattrs (capabilities). Uma imagem reconstruída a partir dessa árvore teria o `/system` quebrado.

## Decisão
1. **Mudança mínima (alfa):**
   - acrescentar `system/priv-app/Os308Shell/Os308Shell.apk`, assinado com a **mesma** chave do APK já instalado em `/data` (a atualização em `/data` continua válida);
   - definir `persist.nwd.launcher.default=br.os308.shell` (redundante hoje, porque o valor em `/data` prevalece; serve de padrão após reset de fábrica) e `ro.308os.rom=7.1-alpha` no `build.prop`.

   Nada da NWD é removido ou substituído. Receita: `rom/308os-7.1-alpha.json`.
2. **Revisão na árvore extraída:** a árvore do Windows (`firmware/extracted/S212101`) e a cópia de trabalho (`firmware/modified/…`) servem **só para revisar e conferir o diff**. Nunca geram imagem.
3. **Imagem candidata** (`rom/inject_alpha.sh`, executado em 2026-11-30 no WSL): cópia do `system.img` original, com **injeção pontual** via `debugfs -w` (e2fsprogs, em Linux/WSL):
   - criar o diretório e gravar o APK (0644 root:root);
   - regravar o `build.prop` preservando modo e dono.

   Todo o resto fica **byte a byte** igual ao original. Verificação obrigatória:
   - `e2fsck -fn` limpo;
   - lista de arquivos e metadados (`debugfs stat`) igual ao original, exceto os 2 caminhos alterados;
   - SHA-256 registrado.
4. **O que a priv-app ganha no 7.1:** permissões com o bit `privileged` (0x10), conferidas no `framework-res.apk` do próprio S212101 com `aapt dump xmltree` (confirmado), sem a assinatura da plataforma. Exemplos: `WRITE_SECURE_SETTINGS`, `CHANGE_COMPONENT_ENABLED_STATE`, `FORCE_STOP_PACKAGES`, `MANAGE_USB`, `MODIFY_AUDIO_ROUTING`, `REAL_GET_TASKS`, além de `android:persistent`. Não ganha o que é só `signature` (por exemplo, `INJECT_EVENTS` = 0x2, uid system). **O alfa não usa nenhuma delas:** o manifesto atual do Shell não as declara. O alfa é um ensaio do caminho gravar → voltar. Cada recurso novo entra depois, com ADR próprio, mudança no manifesto e ajuste dos testes de varredura e guarda.

## Portões antes de qualquer gravação (todos obrigatórios)
1. Backup em 2 meios fisicamente distintos. ✅ 2026-11-30 (**[reconciliado 2026-12-09: não verificável hoje; `C:\308OS_BACKUP_COPIA1` e `D:\308OS_BACKUP` não existem neste PC e `lab-check` retorna `copies: []`; a cópia no SSD não é meio independente; o `head_64MiB` (boot0/TOC1) não estava coberto por nenhuma cópia verificada; este portão continua NÃO cumprido, ver `docs/recovery/COPIA_INDEPENDENTE.md`]**): original + cópia no SSD (`C:\308OS_BACKUP_COPIA1`) + pendrive `D:\308OS_BACKUP` (FAT32), ambas ÍNTEGRAS 12/12 pelo SHA-256 do manifesto.
2. Caminho de volta **testado na central, sem gravar nada**:
   - (a) `adb reboot recovery` a partir do sistema funcionando, confirmando que o recovery da NWD sobe e que `adb devices` o mostra como `recovery`, não `unauthorized` (porta USB OTG a identificar; o `ro.adb.secure` do recovery é ambíguo, ver RECOVERY_PLAN);
   - (b) achar a tecla do recovery/fastboot (`env`: `recovery_key_value` 0x10–0x13, `fastboot_key_value` 0x2–0x8; ver `RECOVERY_PLAN`).
3. Imagem candidata verificada (item 3 da decisão) e revisada. ✅ gerada em 2026-11-30: `firmware/builds/system_308os-7.1-alpha.img`, SHA-256 `7293c38a60e9b9d3c921a4162cd218738f744721d1337b8adb255fa935d4328b` (original `ed8562d8…`, APK `11b28f87…`). e2fsck limpo; metadados de `/build.prop` (0644 0 0), `/priv-app/Os308Shell` (0755 0 0) e do APK (0644 0 0) conferidos; conteúdo dos 2 arquivos igual ao esperado; arquivos de controle sem mudança; 262 blocos de 4 KiB diferentes do original (informativo). Falta só a revisão humana.
4. Decisão explícita do usuário, registrada, liberando a regra 2 **só para gravar a partição `system`**. `boot`, `bootloader`, `env` e MCU continuam proibidos.

## Consequências
- O risco fica concentrado em uma partição, com rollback = regravar o `system.img` do backup pelo recovery ou fastboot.
- Depende de WSL ou outro Linux com e2fsprogs. Ubuntu instalado no WSL em 2026-11-30, com autorização do usuário ("pode instalar o que for necessário"); e2fsprogs 1.47.2.
- O `e2fsck -fn` do `system.img` original acusa só "Padding at end of inode bitmap is not set" (artefato do `make_ext4fs`; estado `clean`). O script tolera esse aviso; a candidata pode ter o mesmo ou nenhum, nunca um novo.
- Fora do alfa e em ADRs futuros: correção do GPS (driver `gps.zkwAT6558R.so` em `/dev/ttyS2`), debloat (Chrome, YouTube) e desativar o launcher NWD.

## Adendo 2026-12-05 noite — candidata 0.2 (decisões do arquiteto, revisáveis)
- **Local do app:** `/system/app` (não `priv-app`). Menor privilégio; o manifesto só pediria `READ_LOGS` (nível 0x32), que o 308 OS não precisa para operar. Substitui o item 4 deste ADR. Receita: `rom/308os-7.1-0.2.json` + `rom/inject.sh` (parametrizada por APK; restaura `security.selinux`, modos de 16 bits corretos). A alfa antiga perdia o xattr SELinux nos inodes novos: **não usar a alfa como base**.
- **APK da candidata:** 0.5.1-alpha (vc 14), o que já rodou no carro; a 0.5.2 nunca foi instalada e misturaria o ensaio gravar/voltar com troca de app.
- **Piso de versão:** com o app em `/system`, um `adb install -r -d` de versão menor que a do sistema (vc 14) provavelmente não sobrevive ao reboot (não verificado). A reversão de app passa a ser: versão ≥ vc 14 por `install -r`, ou restaurar o `system` original. `ROLLBACK.md` da candidata e runbook devem refletir isso antes de qualquer gravação.
- **`persist.nwd.launcher.default=br.os308.shell`:** mantido na candidata (após limpar `/data` o Shell continua HOME); reverte com o `system` original. Reavaliar no portão de gravação.
- Gravação continua bloqueada pelos portões 2 e 4 deste ADR (recuperação comprovada + autorização expressa).
