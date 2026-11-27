# NEXT_CONNECTION — roteiro da próxima conexão com a central

Objetivo: **levantar tudo em modo somente leitura**, sair com backups verificados e não alterar nada na central.
Tempo estimado: 45 a 90 minutos (o backup de partições ocupa a maior parte).

## 0. Antes de ir até o carro (no PC)
- [ ] `git pull` / conferir `TASKS.md`.
- [ ] `pwsh tools/setup_environment.ps1`: adb ok, espaço livre ≥ 35 GB se for fazer backup completo **sem** UDISK
      (system ≈ 2 GB + demais partições). Hoje há cerca de 16 GB livres, o que **não basta** para todas as partições: liberar espaço ou usar um disco externo (`-OutDir E:\308os_backup`).
- [ ] `pwsh tests/test_scripts.ps1` e `python -m unittest discover -s tests` passando.
- [ ] Cabo USB A–A ou OTG, se a central expuser ADB por USB (a Wi-Fi foi intermitente). Pendrive FAT32 vazio (só para leitura de logs, nunca para atualização).
- [ ] Motor ligado ou carregador de bateria: a sessão é longa e a central pode desligar com o ACC.

## 1. Conexão (5 min)
```powershell
pwsh scripts/01_connect.ps1 -Ip <IP mostrado na tela de Status>   # NÃO presumir 10.218.76.34
```
- [ ] Estado `device`, `device=t3-k2001-nwd`, `root=True`. Se aparecer `unauthorized`, aceitar o prompt na tela da central.
- [ ] Anotar à mão (foto): tela **Sobre** (versões MCU/MP5/CAN), etiqueta da caixa CAN, etiqueta da placa e conectores.

## 2. Diagnóstico completo, só leitura (10–20 min)
```powershell
pwsh scripts/run_diagnostics.ps1 -Ip <IP>
```
Executa as etapas 01→06 e 09. Gera `diagnostics/session_*/REPORT.md`.
- [ ] Revisar `REPORT.md`: kernel (`uname`), tipo de armazenamento (nand/eMMC), mapa by-name, UARTs, SELinux.
- [ ] **Anotar o MapHash** exibido pelo passo 03.
- [ ] Confirmar se `apks/` contém os APKs NWD. Se algum vier sem `classes.dex` (odexado), coletar também `oat/arm/*.odex` (listado em `packages.json → dir_listing`).

## 3. Revisão do mapa e backup de partições (20–60 min) — exige decisão do usuário
Somente depois de revisar o mapa de partições do REPORT:
```powershell
pwsh scripts/run_diagnostics.ps1 -Ip <IP> -SessionDir diagnostics\session_<...> -SkipTo 7 -Backup -Authorize -MapHash <hash> [-Partitions boot,env,...]
```
- [ ] Ordem sugerida: partições pequenas e críticas primeiro (boot0/uboot/boot-resource/env/boot/recovery/misc/private/frp), depois `system`.
- [ ] `UDISK`/`/data` fica de fora por padrão (dados pessoais e 25 GB).
- [ ] O passo 08 precisa terminar **ÍNTEGRO**. Partições `ok-unverified` (sem sha256sum na central) devem ser lidas **duas vezes** e comparadas: `python -m toolkit fw compare-images a.img b.img`.
- [ ] Copiar o diretório de backup para **dois** meios offline. Nunca enviar a repositório.

## 4. Engenharia reversa NWD, só observação (10 min)
Comandos somente leitura, digitados com `Invoke-308Shell` ou `adb shell`:
- [ ] `dumpsys activity services com.nwd` → serviços em execução.
- [ ] `ls -l /proc/<pid>/fd` dos processos `com.nwd.*` (via `ps -A | grep nwd`) → **qual /dev/ttyS* o MCU usa**.
- [ ] `logcat -d -b all | grep -i -E "nwd|mcu|can"` durante: engatar a ré, usar os botões do volante, girar o volume, abrir uma porta. **Não** usar `am broadcast`/`input`.
- [ ] `dumpsys media_session` → o rádio/BT NWD publicam MediaSession?
- [ ] `iw list` ou `cat /proc/net/wireless`, mais as bandas do XR829 → confirmar 2,4 vs 5 GHz.
- [ ] `getprop | grep -i multiwindow` e `settings get global enable_freeform_support` → suporte a tela dividida.

## 5. Teste do APK 308 OS (opcional, 10 min, reversível)
- [ ] `adb install android/app/build/outputs/apk/debug/app-debug.apk` (app comum, removível).
- [ ] Abrir pelo ícone **sem** defini-lo como HOME. Validar escala a 1024×600, fluidez e memória (tela Diagnóstico).
- [ ] Testar a ré com o 308 OS em primeiro plano: a câmera precisa continuar aparecendo.
- [ ] Remover depois, se preferir: `adb uninstall br.os308.shell`.

## Proibido nesta conexão
flash, erase, format, `dd of=`, remount rw, `setprop`, `pm disable/uninstall` de apps NWD, atualização de MCU, desbloqueio de bootloader e
`am broadcast` para o MCU. As ferramentas bloqueiam esses comandos; não contorne a proteção.

## Depois da conexão
`python -m toolkit nwd-re diagnostics/session_X/apks --jadx` → atualizar `docs/research/NWD_REVERSE_ENGINEERING.md`,
`FIRMWARE_CATALOG.md` (entrada F0 com checksums), `KERNEL_RESEARCH.md` e `TASKS.md`.
