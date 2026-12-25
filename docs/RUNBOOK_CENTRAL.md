# RUNBOOK — próxima vez que a central estiver ligada

**Gatilho:** o usuário escreve algo como **"central ligada/conectada em <IP>"** (ou só "central ligada": usar o último IP, **10.90.252.34** — hotspot do celular, 2026-12-21; antes 10.170.112.34 e 192.168.1.127). O hotspot troca de faixa: se a porta 5555 estiver fechada, ver a faixa do Wi-Fi do PC (`Get-NetIPConfiguration`) e procurar a 5555 só nela.

> **Portões vigentes na V4.** O coordenador conecta com `scripts/01_connect.ps1`, verifica modelo, API, APK e HOME e usa os coletores protegidos em leitura. O roteiro de instalação e configuração abaixo é histórico. A instalação exige backup consistente conforme a versão instalada, hashes e assinatura conferidos, retorno documentado e autorização específica. Em vc27/28, resposta do PREPARE_UPDATE sem `trip_*` não comprova backup. Com o usuário dirigindo, somente coleta passiva preparada antes da partida. Siga o [roteiro por versão](testing/VISITA_0.8.X_V4.md) e o [relatório V4](plans/v4/RELATORIO_FINAL.md).

**Estado em 25/12/2026:** na central, ROM 1.0 e vc119 TESTE. Próximo APK: vc121 (`SESSION_HANDOFF.md`, primeira seção). Os passos numerados abaixo são o histórico das visitas antigas; para instalar, valem este parágrafo e o seguinte.

**Depois de cada `install -r`, com o carro parado:** a instalação volta o app a `interpret-only`, e a tela fica lenta. Rodar `adb shell cmd package compile -m speed -f br.os308.shell`, esperar `Success` e reabrir o app.

**Lição 2026-12-11 (vc45):** depois de cada `install -r`, `adb shell ps | grep "br.os308.shell$"` deve mostrar **um** processo. Com dois, o OBD fica `other_instance` (O-08). Correção: `am force-stop br.os308.shell` → HOME → `kill` no pid que sobrar fora do HOME.

**Lições da visita de 2026-11-30:**
- O logcat da central tem só **1 MB por buffer** e a NWD escreve muito: uma volta não fica no buffer. Para dirigir, **gravar no PC** (`adb logcat ... > arquivo`, em segundo plano) e conferir **antes** que a chave `debug_carinfo_log` está `true` nas prefs do app (o usuário liga em Diagnóstico → "Log 308os.carinfo"; sem isso não sai nenhuma linha `308os.carinfo`).
- `/cache/update.zip` (768 MB, 2021) existe nesta central. **Analisado offline em 2026-11-30** (`docs/recovery/CACHE_UPDATE_ZIP_RE.md`): o recovery da NWD só instala com argumento (`--update_package`/`--update_usb`) vindo de `/usbhost/nwd_update_param.xml` (pendrive), do BCB (misc) ou de `/cache/recovery/command`; sem argumento ele espera 5 s e volta ao Android. O zip sozinho **não** dispara instalação. Passo 8 passa a ser **seguro condicionado** às leituras abaixo — e de **baixo valor por Wi-Fi** (no recovery não há Wi-Fi; o adbd do recovery provavelmente fica `unauthorized` e só por cabo USB). Só fazer com notebook + cabo no carro.
- Passo 4 já feito (`backups/boot_regions_20261130_175057`, ÍNTEGRO); não repetir.
- **Desvio registrado:** em 2026-11-30 a coleta de hardware e os toques na tela (`uiautomator`, `input tap`, `am start` da tela da NWD, autorizados pelo usuário) foram feitos com `adb` direto, fora da guarda. Tudo foi leitura ou navegação, mas **daqui em diante a coleta de hardware é só pelo `scripts/12_collect_hw_a10.ps1`** (cat/ls/readlink pela guarda). Navegação de tela continua exigindo pedido explícito do usuário.
- Coleta de hardware para o A10: `pwsh scripts/12_collect_hw_a10.ps1 -Ip <IP>` (só leitura; ~1 min). Repetir só se mudar algo (ex.: depois de plugar USB para mapear portas).
- O usuário autorizou o Claude a agir enquanto dirige (coleta passiva e trabalho offline); as proibições abaixo continuam.
**Referência histórica de 2026-11-30:** Passo 3f (0.5.x-alpha). Na V4, aplique os portões acima antes de usar os passos históricos.
O Claude executa este roteiro **na ordem**, sem pedir instruções, e só para nos pontos marcados **[PERGUNTAR]**.
Base: ADR-010 (ROM alfa), ADR-011 (trilha Android 10), `NEXT_CONNECTION.md` §6b. Atualizado em 2026-11-30.

## Regras que não mudam
- Nunca: flash, erase, format, `dd of=`, remount rw, setprop, atualização de MCU, gravar partição. **Nada deste roteiro grava no eMMC.**
- Todo comando passa pelo guard `scripts/lib/Adb308.psm1`. Se o guard ou o classificador negar algo: **não contornar**; avisar o usuário.
- Resposta em pt-BR; não expor GPS, títulos de música nem e-mail; `STATUS.md` atualizado no fim.
- Se o ADB cair: tentar `01_connect` de novo 1×; se falhar, pedir ao usuário que reabra o ADB (Ajustes de fábrica da NWD → depuração/ADB Wi-Fi, como em 2026-11-29) e esperar "tente agora".

## Passo 0 — no PC, antes de tocar na central (≈3 min, sem perguntar)
1. `python .claude/skills/308os-session-recovery/state.py`; ler `SESSION_HANDOFF.md` (só se houver mudança desde este runbook).
2. Build do APK atual:
   `cd android && gradlew assembleLauncherDebug` (com `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`).
   Saída: `android/app/build/outputs/apk/launcher/debug/app-launcher-debug.apk`. Registrar o SHA-256.
3. **APK para a central = checkout limpo + pacote de marca local:** copiar `assets_local/marca/derivados` (fora do Git) para o worktree antes do build, senão o APK sai sem o logo da Peugeot e com a foto genérica (aconteceu na 0.4.0-alpha, 2026-12-04). Conferir `unzip -l <apk> | grep assets/marca`.
4. Conferir que o backup existe: `backups/session_20261127_175531/manifest.json` (e a cópia em `D:\308OS_BACKUP` se o pendrive estiver ligado).

## Passo 1 — conectar e fotografar o estado (≈2 min, sem perguntar)
1. `pwsh scripts/01_connect.ps1 -Ip <IP>`. Se a porta 5555 estiver fechada, ver "Se o ADB cair".
2. Pré-voo: `getprop ro.product.device` deve ser `t3-k2001-nwd`; registrar `ro.build.display.id`.
3. `pwsh scripts/10_observe_nwd.ps1 -Snapshot inicio` (fonte atual, BT, rádio, `mcu_*`).
4. Conferir se o 308 OS é o HOME (`dumpsys activity activities | grep mResumedActivity` depois de HOME).

## Passo 2 — **[PERGUNTAR] uma única vez**, com AskUserQuestion (multiSelect), o que vale hoje
- (a) Instalar o APK novo (atualização em `/data`, reversível) — *recomendado*.
- (g) **Passo 3e — 0.4.0 Alpha (Field Test)** — *opção padrão (pré-selecionada)*; substitui (a) e o 3d. Ver o Passo 3e.
- (b) **Ler as regiões de boot do eMMC** (só leitura; `scripts/11_read_boot_regions.ps1`) — *recomendado; 1º bloqueio da trilha Android 10*.
- (c) Testes com o carro **parado** e o usuário no banco (portas, capô, ré, música/rádio/BT, Localização desligada).
- (d) **Dirigir** 5–10 min com o log do computador de bordo.
- (e) **Ensaio de recovery** (reinicia a central; precisa do usuário vendo a tela e, se possível, cabo USB/notebook no carro).
- (f) `canapp_debug` + reboot para quadros crus da caixa CAN (opcional).
Executar só o que for marcado, **nesta ordem**: a → b → c → d → f → e (o ensaio de recovery fica por último porque reinicia a central).

## Passo 3 — (a) instalar o APK (≈2 min)
- **Antes de instalar (desde o APK `899B1D07…`):** liberar o socket OBD para não prender a vaga SPP da GOC (`all clients are connected`, 2026-12-01 18:25): `adb -s <IP>:5555 shell am broadcast -n br.os308.shell/.ObdReleaseReceiver -a br.os308.shell.action.OBD_RELEASE` e conferir `308os.obd … liberado` no logcat. Checar o primeiro plano e só depois instalar, em comandos separados (lição de 17:50). Se o APK instalado for anterior, o broadcast não acha o receiver: sem efeito.
- `adb -s <IP>:5555 install -r android/app/build/outputs/apk/launcher/debug/app-launcher-debug.apk` (mesma chave debug; atualização sobre a instalação existente).
- Verificar `dumpsys package br.os308.shell | grep versionName` e abrir o HOME.
- Pedir ao usuário para conferir: Início, **Carro** (computador de bordo por métrica, origem em cada cartão), **Navegar** (sem mapa instalado mostra instruções).
- Mapa: se o usuário quiser o mapa na central, `adb push firmware/downloaded/maps/sul.map /sdcard/308os/maps/sul.map` (387 MB; medir tempo). Depois medir: 1º fix do GPS, fluidez, `dumpsys meminfo br.os308.shell`.
- Se o ADR-009 estiver ativado até lá (depende do ajuste do teste de varredura pelo usuário), incluir o teste rádio → BT → rádio.

## Passo 4 — (b) ler as regiões de boot (≈5–15 min pelo Wi-Fi)
- `pwsh scripts/11_read_boot_regions.ps1 -Ip <IP> -Authorize`
  - lê `mmcblk0boot0`, `mmcblk0boot1` (sha1 na origem), os primeiros 64 MiB do `mmcblk0` (duas leituras comparadas), `/sys/firmware/fdt` e `/sensors_cache/device.info` se existirem;
  - saída em `backups/boot_regions_<data>/manifest.json` (fora do Git). Status esperado: `ok` em boot0/boot1 e no head; `absent` aceitável nos dois arquivos.
- Se o head der `failed` (leituras diferentes): repetir 1× com `-HeadMiB 32`.
- **Copiar a pasta para `D:\308OS_BACKUP\`** se o pendrive estiver ligado (`python tools/copy_backup.py` não serve: usar cópia simples + conferir SHA-256 do manifest).
- Análise offline imediata (sem central): procurar `FDT`/`sunxi-package` nos offsets do resumo; extrair o DTB e decodificar com `dtc -I dtb -O dts` no WSL; atualizar `docs/firmware/K2001N_HARDWARE_MATRIX.md` (painel/timings, pinagem, DRAM) e `rom/a10/kernel/sun8i-t3-k2001n.dts`.

> **2026-12-04:** os itens de validação do veículo T71 (identificação, bordo, carroceria, Android Auto, desempenho) estão em `docs/testing/VALIDACAO_FISICA_T71.md` e entram nos passos 5–7. Itens [G] só com a guarda ampliada e aprovada.

## Passo 5 — (c) testes com o carro parado (≈10 min; usuário no carro)
1. **Capô:** abrir e fechar; ver o bit 2 do DoorCallBack no Diagnóstico.
2. **Portas traseiras e porta-malas, uma por vez:** confirmar no aviso (hoje só FL/FR estão confirmadas).
3. **Ré:** engatar e soltar; conferir câmera NWD por cima e retorno ao 308 OS.
4. **Lentidão/GPS:** `dumpsys cpuinfo | head -15` → pedir para **desligar a Localização** 2 min → medir de novo → religar. Se o `system_server` cair dos ~200%, o laço é do GPS da NWD (registrar em ROM_BUILD_PLAN "Achados").
5. **Android Auto:** com o celular no USB, conferir o texto "Celular conectado (USB)" no atalho e se o HUR abre.

## Passo 6 — (d) dirigir (5–10 min; usuário dirige, Claude só observa)
- Antes de sair: Diagnóstico → ligar o log do CarInfo (`308os.carinfo`).
- Durante: nada de comandos interativos; só coleta passiva em segundo plano (`logcat` filtrado), se o ADB Wi-Fi aguentar.
- Depois: `pwsh scripts/10_observe_nwd.ps1 -Snapshot dirigindo` + dump do CarInfo (botão no Diagnóstico).
  Comparar com o painel do carro: rpm, temperatura do motor, consumo, Trip A/B, autonomia, velocidade. Atualizar `vehicle-api/vehicle_api.json` (provável → confirmado onde bater).

## Passo 7 — (f) quadros crus da caixa CAN (opcional; autorizado para a próxima visita em 2026-12-02; não reconfirmar, ver 3d)
- **Objetivo 2026-12-02 (prioridade do usuário):** capturar os quadros `2E33`/`2E34`/`2E35` e comparar com o painel (`docs/research/NWD_TRIPINFO_RE.md`). Duas rodadas: (1) **sem** abrir a tela de viagem da NWD; (2) com ela aberta. Se só a 2 trouxer quadros, a caixa responde a pedido. Anotar painel e tela da NWD no mesmo minuto (unidade). Central **sem internet** (o log da NWD tem envio automático); medir o tamanho de `nwdLog`.
- `settings put system canapp_debug 1` → **reiniciar a central** → dirigir/observar → capturar `logcat` → **`settings delete system canapp_debug`** (obrigatório; com a chave ligada a NWD grava log no armazenamento).

## Passo 8 — (e) ensaio de recovery (portão 2 do ADR-010; SEM gravar nada)
1. Pré-condições SÓ-LEITURA (**cancelar** se qualquer uma falhar): `ls -la /cache/recovery/` e `cat /cache/recovery/command` → não pode existir `command` com `--update_package`/`--update_usb`/`--wipe_data`; `dd if=/dev/block/by-name/misc bs=2048 count=1` → tudo zero (sem BCB armado); `cat /proc/cmdline` → sem `boot_mode=`; `cat /sys/kernel/nwd_config/nwd_boot_mode` (registrar); **nenhum pendrive nem cartão** na central. O `/cache/update.zip` sozinho não é motivo para cancelar (ver nota no topo). Se houver `command` armado: **parar** — desarmar exige escrita no `/cache` e um ADR antes.
2. `adb reboot recovery` → usuário confirma se o recovery aparece na tela.
3. Se houver notebook + cabo USB no carro: achar a porta OTG; `adb devices` deve mostrar `recovery` (não `unauthorized`). Registrar VID:PID.
4. Pedir ao usuário para testar, ao ligar, qual botão do painel leva ao recovery ou ao fastboot (`env`: recovery 0x10–0x13, fastboot 0x2–0x8 no ADC).
5. Sair com `reboot` (ou desligar/ligar a ignição). Confirmar que o 308 OS volta como HOME.
6. Registrar tudo em `docs/recovery/RECOVERY_PLAN.md`. Se `adb` funcionar no recovery: **portão 2 cumprido**. A gravação da ROM alfa continua dependendo do portão 4 (decisão explícita do usuário, registrada) — não oferecer na mesma visita sem o usuário pedir.

## Passo 3b — app v2 (preparado em 2026-12-01; carro parado; ~10 min com o usuário)
APK launcher SHA-256 `91CA04AF…612E`: computador de bordo v2, perfis, rádio próprio, Bluetooth/telefone próprio, troca de fonte (ADR-009) e OBD com preflight não bloqueante. Instalar com `adb install -r` e conferir, com o usuário:
1. **Rádio:** Música → Rádio FM. A fonte muda sem abrir o app da NWD; aparece a frequência; ◀◀/▶▶ busca; +/− ajusta 0,1; tocar no dial sintoniza; segurar uma favorita grava; FM/AM. Ouvir o resultado.
2. **Bluetooth:** Música → Telefone e Bluetooth. Aparelho conectado e lista de pareados; conectar/desconectar o celular; discar um número de teste combinado com o usuário (não ligar para emergência); atender/desligar uma chamada recebida.
3. **Perfis:** tocar na saudação da Home → criar o perfil do usuário → "Vincular celular conectado" → desligar e religar a central (ou desconectar/reconectar o celular) e conferir se o perfil volta sozinho.
4. **Computador de bordo:** Carro → Computador de bordo. Mostrador com velocidade e rotação; consumo médio/instantâneo com a barra. **Motor (OBD-II):** com o OBDII pareado de novo (8b-bis), conferir os 18 cartões, a luz de injeção e os códigos (o app lê o OBD em paralelo mesmo com a fonte NWD CAN ativa).
5. **Carro na Home:** foto real sempre fechada; abrir portas/capô/porta-malas mostra só o aviso sobre a foto; farol, setas e ré acendem por cima da foto.
Falhas: registrar a mensagem que aparece na tela (o guarda explica a recusa) e o logcat (`308os.nwdmedia`, `nwdapp_*`).

## Passo 3g — 0.5.3-alpha (OBD com máquina de estados + AA com resync) — roteiro VIGENTE da próxima visita (≈75–90 min; carro parado salvo indicação)
**Artefatos:** launcher **0.5.3-alpha** (vc 16) `dad8ce6dfa85bd040340c653158197befb869d0f9815b1983bed0d4328e1da4b` = `backups/apk/16_launcher_dad8ce6dfa85.apk` · eval `788f17ad146e09d005c07ea128307bf2a77284ce9eb3b439393fc142af4eeb57`. Chave debug deste PC (atualiza a 0.5.1 por cima). Assinante `7b38b249…b681` = o da 0.5.1 instalada. Reversão (downgrade): `adb install -r -d backups/apk/14_launcher_b7139b4f0dd7.apk` (0.5.1, a instalada) ou `…11_launcher_e5998b4f9d8a.apk` (0.4.7).
**Autorizações:** as do 3f. Nada de flash, partições, MCU, setprop, remount; nunca escrever na Raise/CAN; `obd_ext_diag` desligado; ROM 7.1-0.2 e kernel 6.12 **não** entram nesta visita.
1. **Instalar** a 0.5.3 com o carro parado (`adb install -r`, conferir SHA). Ajustes → versão 0.5.3-alpha. A partir desta versão, antes de reinstalar: `adb shell am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.PREPARE_UPDATE` (resposta `usb=released|unconfirmed`; root). Cancelar: `…action.CANCEL_UPDATE`.
2. **OBD — estados novos (P0):** logcat `-v time -s 308os.obd:V`. Ligar ignição → esperar `WAITING_GOC` (20 s) → `CONNECTING` → `VERIFYING_ELM` → `CONNECTED`. Anotar tempos. Desligar o ELM 30 s e religar → espera `SETTLING` 15 s, depois reconecta sozinho, **sem** `all clients are connected`. Se aparecer `BLOCKED`: anotar quanto tempo fica (quarentena 30 s, dobra) e se sai sozinho. Métricas por PID (p50/p90, NO DATA) no Diagnóstico → exportar. Contar `reinit`/ATZ (esperado 0 parado).
3. **Chamada com OBD aberto** (o crash do `gocsdk_xr829` de 2026-12-05 14:41): **só se o usuário quiser**, uma ligação curta com o OBD conectado. Se a GOC cair: anotar hora, puxar tombstone (`/data/tombstones`) e conferir que o OBD volta sozinho após o ciclo de BT/ignição, sem prender a vaga. Mitigação HFP continua desligada (flag).
4. **Bordo + carroceria:** passos 2 e 3 do 3f.
5. **Raise 0x33/0x34/0x35 (OBRIGATÓRIO):** passo 4 do 3f, com a captura em `adb logcat -v time > diagnostics/session_<data>/raise_logcat.txt` (o `-v brief` do app não tem hora). Anotar o painel em ≥2 momentos com valores diferentes (CSV do modelo em `docs/research/RAISE_CAPTURE_ANALYSIS.md`). No PC: `python -m toolkit raise-correlate <logcat> --annotations <csv>`.
6. **Áudio e DSP:** passos 5 e 6 do 3f.
7. **AA:** reiniciar o Shell no meio da sessão → medir o handshake (antes ~55 s) e ler `308os.aa` `resync scanned=… ms=… found=…`. **Botões do Android sobre a projeção:** com eles visíveis > 5 s, `adb shell dumpsys window windows | grep -E "Window #|mOwnerUid|ty=|mHasSurface"`, `dumpsys window | grep -E "mCurrentFocus|mFocusedApp"`, `dumpsys SurfaceFlinger --list` → ty 2000/2019 do systemui = SystemUI; 2002/2003/2006/2010 de pacote NWD = sobreposição NWD. Demais pendentes do 3f item 7.
8. **Integração ≥ 30 min** (3f item 8) → `diagnostics/session_<data>_field053/`.

## Passo 3f — (base do 3g) 0.5.0-alpha (P0 bordo + Audio DSP) — roteiro principal da próxima visita (≈60–75 min; carro parado salvo indicação)
**Artefatos (2026-12-05 tarde):** launcher **0.5.2-alpha** (vc 15) `912ad2087b17…` = `backups/apk/15_launcher_912ad2087b17.apk` (OBD: reinit em UNABLE TO CONNECT + graça de 15 s após Broken pipe da GOC). Anterior: launcher **0.5.1-alpha** (vc 14) `b7139b4f0dd7…1180` = `backups/apk/14_launcher_b7139b4f0dd7.apk` (0.5.0 vc 13 `3e2fa71b5066…14c2` instalada em 2026-12-05 10:25; hashes completos no `CHANGELOG.md`). Chave debug deste PC (atualiza a 0.4.7 por cima). Reversão: `adb install -r -d backups/apk/11_launcher_e5998b4f9d8a.apk` (0.4.7, instalada hoje) ou a base `1_launcher_instalado_a78f6b3f76e5.apk`.
**Autorizações vigentes (diretriz 2026-12-05):** instalar, reiniciar normalmente, testar, corrigir e reinstalar, respeitando as guardas. Nada de flash, partições, MCU, setprop, remount; nunca escrever quadros na Raise/CAN. `obd_ext_diag` desligado.
1. **Instalar** a 0.5.0 (conferir SHA). Abrir o Shell, conferir versão em Ajustes.
2. **Bordo (P0), motor ligado, parado:** Carro/Motor/Home/Viagem devem mostrar CAN (velocidade, hodômetro, temp. externa) **e** OBD (rpm, MAP, IAT, temp. motor) juntos, com origem e idade. Anotar frequência de "vencido" no rpm (esperado < 10% do tempo) e o tempo até a temp. do motor aparecer (≈20–45 s). Logcat `308os.obd`: `reinitCount` (esperado 0 parado), lista de "PIDs não suportados" (esperado 0110/012F/0142/0146). Desligar o adaptador BT 30 s e religar → reconexão sozinha.
3. **Carroceria:** seguir 3e.4 (abrir/fechar cada porta, porta-malas, setas, faróis, ré). Antes de mexer, portas devem estar "?" (sem leitura inicial); depois do 1º evento, estado real. Engatar ré com o AA projetando → projeção some em < 1 s.
4. **Raise 0x33/0x34/0x35 (OBRIGATÓRIO, passo 7):** pedir ao usuário para desligar os **dados móveis** do celular-roteador (Wi-Fi do ADB fica). `settings put system canapp_debug 1` → reiniciar → rodadas sem/com a tela de viagem da NWD → logcat → **`settings delete system canapp_debug`** + reiniciar. Anotar painel no mesmo minuto (hodômetro, autonomia, Trip A/B). Referência histórica (não atual) de 2026-12-04 18:27: 127324 km · 125 km · A 125 km/5,2/17 · B 1444 km/6,0/21.
5. **Rotas de áudio:** com cada fonte tocando (player próprio, AA/Spotify, BT A2DP da NWD, rádio FM, navegação), `adb shell dumpsys media.audio_flinger > diagnostics/.../af_<fonte>.txt`. Fonte sem track no AudioFlinger = rota fora do mixer Android → o Audio Studio deve mostrar "DSP não disponível nesta fonte".
6. **Audio DSP — A/B:** volume da central fixo; player próprio e AA. Preset Plano (bypass) × Graves suaves × Rock, alternando o botão A/B. Ouvir estalos ao alternar, distorção em volume alto, clipping no indicador. Medir CPU (`top -n 1 | grep -E "shell|:aa"`), underruns (Audio Studio / logcat), PSS. Navegação/voz do AA devem soar iguais com DSP ligado e desligado.
7. **AA pendentes:** toque nas bordas, Google Maps, voz (diálogo de mic na autoconexão, 1×), dia/noite, replug do cabo, ligar o carro com o celular plugado (boot frio), reiniciar o Shell no meio da sessão (medir o tempo de handshake; antes ~50 s; log `stale USB bytes`).
8. **Integração ≥ 30 min:** AA + OBD + bordo + música + navegação + troca de telas + DSP liga/desliga. No fim: `dumpsys meminfo br.os308.shell`, temperatura, ANRs, logcat → `diagnostics/session_<data>_field050/`.

## Passo 3e — HISTÓRICO (superado pelo 3f) — 0.4.0 Alpha (Field Test) (≈45–60 min; carro parado, usuário no banco)
**Artefatos:** eval `br.os308.shell.eval` e launcher `br.os308.shell`, 0.4.0-alpha (versionCode 4), chave debug deste PC. Build em checkout limpo de `ffda921` (2026-12-04): eval `backups/apk/4_eval_641a1f4c5190.apk` SHA-256 `641A1F4C519075603AE79D221B0D6928264E6AB6AF67739E1EB84C1669AF94F4` (9,1 MB) · launcher `backups/apk/4_launcher_1fe41c1a937a.apk` SHA-256 `1FE41C1A937A3142A10FE9300ABE05508B1F83CEDD56C49105719A8870DBC344` (lista em `backups/apk/4_SHA256SUMS.txt`). Certificado = o do 0.2.0 (`7b38b249…b681`): atualiza por cima e reverte. Conferir o SHA antes de instalar. Fumaça no AVD API 25 (APK `-Pemu` sem .so): Shell abre, `:aa` sobe, kill do `:aa` → Home sem crash.
**Reversão:** instalado hoje = launcher 0.2.0 (3d). Voltar = `adb -s <IP>:5555 install -r -d backups/apk/2_launcher_10def7a411ae.apk` (`docs/RELEASE.md` §4: `-d` só funciona em APK debuggable; mesma chave). O eval é app comum: remover com `adb uninstall br.os308.shell.eval` (só o app próprio).
**Segurança:** testes interativos só com o carro parado; em movimento, só coleta passiva. Nada de flash, firmware, MCU, bootloader, partições, setprop, remount. `obd_ext_diag` (diagnóstico PSA/OBD ampliado) fica **DESLIGADO**. Sem sem-fio (Wi-Fi AA) neste teste.
**Ciclo:** testar → coletar logs em `diagnostics/session_<data>_field040/` (fora do Git) → diagnosticar → corrigir → compilar → reinstalar o eval → retestar.

### 3e.1 Instalar só o eval (≈3 min)
1. Passos 0 e 1 (build `assembleEvalDebug`, pré-voo). Conferir o SHA do eval.
2. `adb -s <IP>:5555 install -r backups/apk/4_eval_641a1f4c5190.apk` (coexiste com o launcher; **não** vira HOME). Conferir `dumpsys package br.os308.shell.eval | grep versionName`. Instala com OBD **desligado** (transporte TCP, desativado).
3. **[PERGUNTAR] portão do launcher:** só atualizar o launcher 0.4.0 com aprovação explícita do usuário, depois do teste. Antes: broadcast do passo 3.

### 3e.2 Preparar OBD e USB (≈3 min)
- **OBD (nunca os dois apps com OBD ativo):** no launcher: Ajustes → "Adaptador OBD-II (ELM327)" → botão de desativar o adaptador Bluetooth (volta ao transporte TCP, "Adaptador Bluetooth desativado") e não escolher a fonte OBD-II; e/ou `adb -s <IP>:5555 shell am broadcast -n br.os308.shell/.ObdReleaseReceiver -a br.os308.shell.action.OBD_RELEASE` e conferir `308os.obd … liberado` no logcat. Só então, no eval: Ajustes → Adaptador OBD-II → escolher o ELM327 já pareado (o Claude não pareia) → fonte OBD-II. Fechar o TouchScan. **Ao final:** `OBD_RESUME`/reativar no launcher e desligar no eval.
- **USB/AA:** o motor embutido só abre o USB quando **"Embutido"** é escolhido na tela Auto do 308 OS. Antes: `am force-stop gb.xxy.hr` (HUR = `gb.xxy.hr`, o mesmo pacote que o Shell procura; confirmar no passo 1 com `pm list packages | grep -i headunit`). Se o Android perguntar qual app abre o acessório USB, **não marcar "sempre"** para nenhum. Para usar o HUR, voltar à seleção dele. **Nunca HUR e embutido ao mesmo tempo.**
- Logs no PC, em segundo plano: `adb logcat -v time OPENHU:V 308os.obd:V 308os.carinfo:V AndroidRuntime:E *:S > diagnostics/session_<data>_field040/aa.txt` (tags do motor: `OPENHU` e `AaEngineService`; acrescentar `ActivityManager:I` para ver morte/reinício do `:aa`). Buffer de 1 MB: gravar desde o início.

### 3e.3 Teste 1 — Android Auto por cabo USB (≈20 min)
> **Como abrir:** na Home, tocar na **seta >** do cartão Android Auto (o toque no cartão ainda abre o HUR; ajuste de UI pendente) → **Motor embutido** → **Conectar (USB)**. Na primeira vez o app pede o **microfone**: tocar *Permitir* (negar não derruba a sessão; só fica sem mic).
Critério por item: **APROVADO** / **REPROVADO** (anotar tempo). Em falha coletar: logcat acima, `dumpsys usb`, `dumpsys activity activities | grep -i os308`, screenshot da tela, e `dumpsys meminfo` (abaixo).
| # | Item | Aprovado quando | Se falhar, coletar |
|---|---|---|---|
| 1 | Detecção do celular | tela Auto mostra "Celular conectado (USB)" em ≤10 s | `dumpsys usb`, logcat USB/AOA |
| 2 | Conexão | sessão AA sobe (handshake) sem reiniciar o app | trecho `OPENHU`, `AndroidRuntime` |
| 3 | Imagem no 308 OS | vídeo dentro da tela Auto, sem tela preta/distorção | log do decoder, `dumpsys SurfaceFlinger --list` |
| 4 | Maps e Waze | ambos abrem e renderizam, ≥1 min sem travar | logcat + processo `:aa` |
| 5 | Toque | toque acerta o ponto (cantos e centro) | coordenadas esperadas × obtidas |
| 6 | Áudio | mídia e voz audíveis, sem estalos; foco volta ao sair | `dumpsys audio` (foco) |
| 7 | Instruções de navegação | voz da rota toca por cima da música | `dumpsys audio` |
| 8 | Microfone | "Ok Google" reconhece (o app pede `RECORD_AUDIO` ao tocar Conectar; se negada, conceder em Configurações > Apps > 308 OS eval; `pm grant` é escrita e a guarda recusa) | permissão, logcat |
| 9 | Voltar à Home | sai da tela Auto sem encerrar a sessão ou deixa o USB limpo | logcat |
| 10 | Reconexão | puxar e recolocar o cabo: reconecta sozinho em ≤15 s | logcat, `dumpsys usb` |
| 11 | Ré | engatar a ré com AA aberto: projeção se **esconde**, câmera NWD aparece; ao soltar, volta | logcat, estado da Surface |
| 12 | Memória/CPU | PSS estável (sem crescer >50 MB em 10 min), CPU sem laço | abaixo |
Medidas (início, +5 min, +10 min): `dumpsys meminfo br.os308.shell.eval`; `dumpsys meminfo br.os308.shell.eval:aa`; `top -n 1 -b | head -15`; `dumpsys gfxinfo br.os308.shell.eval`.

### 3e.4 Teste 2 — computador de bordo, CAN + OBD (≈15 min)
Motor ligado, carro parado (depois, se o usuário quiser, rodando só com coleta passiva). Preencher, comparando com o painel original (`ok?` = sim/não/n/a):
| Item | 308 OS | Painel | Origem mostrada | ok? |
|---|---|---|---|---|
| RPM | | | | |
| Velocidade | | | | |
| Temp. do motor | | | | |
| Temp. externa | | | | |
| Odômetro | | | | |
| Consumo instantâneo | | | | |
| Consumo médio | | | | |
| Autonomia | | | | |
| Histórico de viagens (reiniciar o app: distância continua) | | | | |
| Gráficos (sem travar, escala coerente) | | | | |
| Carroceria: portas FL/FR/traseiras/porta-malas/capô e luzes | | | | |
Dado velho aparece marcado como "stale"; origem (CAN/OBD/estimado) deve estar visível em cada cartão. Falhas: anotar a mensagem da tela e o `308os.obd`/`308os.carinfo`.
**Captura de carroceria (item aberto em 2026-12-05; P0-B2; carro parado, usuário no banco, motor ligado e depois só ACC):** as portas só chegam NA MUDANÇA e não há leitura inicial por chamada (NWD_REVERSE_ENGINEERING §12.3: sem getter, sem snapshot ao registrar), então ao ligar o 308 OS cada porta nasce "?" (desconhecida, nunca "fechada"). Roteiro: abrir a tela **Dados brutos da caixa CAN** (cartão "Carroceria"); (1) conferir que tudo está "?" antes do 1º evento (capô: "não monitorado"); (2) abrir e fechar, **uma por vez**, motorista, passageiro, traseira esquerda, traseira direita, porta-malas e capô, anotando para cada ação o que o cartão mostrou (aberta/fechada), a idade e a origem, e o que o painel original mostrou; (3) acionar seta esquerda, direita, pisca-alerta, lanternas/farol baixo/farol alto, e engatar a ré (parado, freio de mão); (4) com uma porta aberta, se o serviço cair (só observar uma queda espontânea ou o reinício do serviço; **não** matar processo da NWD) e conferir que, ao reconectar, a porta volta a "?" até novo evento; (5) em paralelo, no PC: `pwsh scripts/10_observe_nwd.ps1 -Snapshot porta_<qual>_abre` e `..._fecha` logo após cada ação (só `logcat -d`, filtro `nwd|mcu|can|backcar|reverse`). Registrar: BL/BR/porta-malas (inversão/blindagem das traseiras: `getCarFrontDoorReverse`/`getCarBackDoorReverse`/`getShieldedRearDoor`, ainda não coletados) e se o capô chega algum dia (hoje a caixa HiWorld provável não o fornece). Só leitura: nenhuma chamada nova ao serviço.
**Captura dos quadros Raise 0x33/0x34/0x35 (autorizada em 2026-12-02; reaproveita o Passo 7, sem reconfirmar):** duas rodadas (sem e com a tela de viagem da NWD aberta), central sem internet, painel anotado no mesmo minuto; `settings put system canapp_debug 1` → reiniciar a central → capturar logcat → **`settings delete system canapp_debug`** (obrigatório, no fim; conferir `null`). Não escrever na caixa CAN.

### 3e.5 Fechar (≈5 min)
Restaurar o OBD do launcher; HUR liberado (sem "sempre" marcado); `canapp_debug` = null; `obd_ext_diag` desligado; Passo 9. Se houver correção: ciclo da cabeça da seção; reinstalar **só o eval**. Launcher 0.4.0 só com aprovação do usuário ([PERGUNTAR]).

## Passo 3d — SUPERADO pelo 3e — APK 0.2.0 / versionCode 2 de 2026-12-04 (SHA-256 `10def7a411ae…02ba`; mesmo código do `5A8626E8…F053` de 2026-12-02, que foi sobrescrito; cópia em `backups/apk/2_launcher_10def7a411ae.apk`)
0. Conferir o SHA-256 do APK antes de instalar. Guardar o anterior para reversão (`docs/RELEASE.md` §4).
1. Liberar o OBD (3c, broadcast) e instalar. Ajustes: tema **Noite** (a central pode estar em Auto) ; motor já é 1.6; perguntar o combustível no tanque.
2. **Fluidez:** `dumpsys gfxinfo br.os308.shell` depois de trocar telas e rodar com a pista andando; repetir com "Animações: modo leve". Comparar CPU.
3. **Som (de ouvido):** Bass Boost, graves, médios, agudos, loudness, cenas; posição do som (se sair trocada, Avançado > Inverter). Terminar em "Restaurar como estava" se não agradar.
4. **Viagem:** andar, reiniciar o app e ver se a distância continua.
5. **Viagem da NWD** (junto do passo 7; mostrar ao usuário antes): `pm grant br.os308.shell android.permission.READ_LOGS` e ligar em Ajustes. Conceder a permissão é escrita e a guarda recusa `pm grant`. **Autorizado pelo usuário em 2026-12-02 para a próxima visita** ("autorizo na proxima vez ligar o log e fazer oque for nescessario"): ligar `canapp_debug`, reiniciar, conceder READ_LOGS e o necessário à captura; desfazer tudo no fim. Interpretação: não cobre flash/partições/MCU, escrita na caixa CAN nem desativar pacotes (lotes: aprovar a lista). Se a guarda ou o classificador negar, não contornar: pedir ao usuário. Ao fim: desligar em Ajustes e `pm revoke`.
6. **HUR:** ver no próprio app a opção de início automático; `pwsh scripts/13_lotes_enxutos.ps1 -DryRun` mostra o plano dos lotes.

## Passo 3c — APK de 2026-12-01 noite (offline; SHA-256 `899B1D077A96…63FD`; motor ligado, ~5 min)
Mudanças: (1) PIDs básicos do OBD que nunca respondem saem da consulta após 10 ciclos com a ECU viva (reteste a cada 30 ciclos; 05/0C/0D nunca saem); os não declarados em 0100/0120/0140 também. (1b) Um TIMEOUT isolado não aborta mais o ciclo (antes, o 0104 lento derrubava a leitura de todos os outros); dois seguidos, sim. (2) Freio de mão do CAN não é mais publicado (0 com o freio puxado em campo). (3) Receiver `ObdReleaseReceiver` (passo 3).
1. Antes de instalar: broadcast `OBD_RELEASE` (passo 3) **somente se** o APK instalado já tiver o receiver; senão, instalar com o OBD como está e, se aparecer `all clients are connected`, pedir ao usuário para desligar/ligar o Bluetooth no menu da NWD.
2. Com o motor ligado e o OBD em paralelo: no logcat, `308os.obd PIDs básicos fora da consulta … [16, 47, 66, 70]` (decimal de 0x10/0x2F/0x42/0x46; os não declarados nem aparecem) em ~10 ciclos. Conferir também que, com o 0104 em TIMEOUT, os outros PIDs do ciclo continuam lidos (`status=partial`, não `no_response`). Medir o tempo do ciclo pelo `308os.obdraw` antes/depois (esperado: menor, sem as esperas desses PIDs).
3. Conferir que rotação, temperatura do motor e velocidade continuam atualizando (nenhum PID que já respondeu pode sumir).
4. Carro → Dados brutos da caixa CAN: freio de mão mostra "bit N (não confiável)"; Diagnóstico: freio de mão "—".
5. Testar a liberação: broadcast `OBD_RELEASE` → `liberado` no log e o OBD para; `OBD_RESUME` → volta. Anotar se, depois do `release`, o TouchScan ou o 308 OS conseguem uma vaga SPP nova (confirma ou derruba a hipótese de que o fechamento limpo devolve a vaga).

## Passo 8b-bis — OBD-II, 2ª tentativa (preparado em 2026-12-01; carro parado, ~5 min)
Contexto: em 2026-12-01 o TouchScan conectou o SPP pela pilha GOC (o RFCOMM do Android é encaminhado ao `gocsdk_xr829`), mas caiu com `HCI_ERROR_AUTH_FAIL`. O 308 OS falhou antes do socket. Ver `docs/research/NWD_BT_SPP_OBD.md`.
1. Instalar o APK com preflight não bloqueante + log `308os.obd` (SHA-256 `DFC5A291…5DFB`, 2026-12-01). Gravar logcat no PC: `adb logcat -v time 308os.obd:V nwdbt:V *:S > diagnostics/<sessão>/obd.txt` (em segundo plano).
2. **Usuário** apaga o OBDII no menu Bluetooth da NWD e pareia de novo (PIN 1234 ou 0000). O Claude não pareia.
3. TouchScan: abrir (`monkey -p OCTech.Mobile.Applications.TouchScan`), deixar conectar sozinho e confirmar a rotação (~800). No log: `spp Connected` sem `AUTH_FAIL`.
4. Fechar o TouchScan (HOME + aguardar `on_spp_disconnected`). 308 OS → Ajustes → fonte OBD-II. Ler a linha `308os.obd ... status=` no log. `ok`/`partial` = sucesso. Se for `transport_error`, o `detail` diz o motivo (avisos do preflight entre colchetes).
5. Fonte de volta para NWD CAN no fim, se o usuário preferir. O etanol só afeta o consumo estimado (MAF); rotação, temperatura e velocidade não são afetadas.
6. Durante tudo: se o HUR estiver com navegação, não trocar a tela sem o usuário pedir; cada leitura de tela (`uiautomator dump`) leva ~3–5 s.

## Passo 8b — teste do adaptador OBD-II do usuário (ELM327; preparado em 2026-11-30 para 2026-12-01) — FEITO em 2026-12-01, ver 8b-bis
Objetivo: trazer rotação, temperatura do motor, carga/MAF e consumo instantâneo (OBD-II, só leitura) para o 308 OS — dados que a caixa CAN Raise não entrega a apps externos (`docs/research/NWD_TRIPINFO_RE.md`).
1. Instalar o APK com o transporte Bluetooth (`adb install -r`, autorizado). Perguntar ao usuário o tipo do adaptador (Bluetooth ou Wi-Fi) e se ele já está **pareado** com a central (o app TouchScan está instalado: provavelmente sim).
2. **Fechar o TouchScan** antes (o ELM327 aceita uma conexão RFCOMM por vez). Não parear, não ligar/desligar o Bluetooth do sistema pelo ADB.
3. Motor ligado, carro parado: 308 OS → Ajustes → OBD-II → escolher o adaptador pareado → fonte OBD-II. Conferir no Diagnóstico: rotação (marcha lenta ~800), temperatura do motor (ponteiro ~90 °C), velocidade 0, protocolo detectado (`ATDP`; esperado ISO 15765-4 CAN).
4. Rodando (usuário dirige; Claude só observa): comparar velocidade OBD × CAN (NWD) × GPS; rotação × conta-giros; consumo instantâneo estimado (MAF) × painel acima de 30 km/h.
5. **Combustível:** o 308 é flex no Brasil. A estimativa por MAF assume gasolina pura (AFR 14,7); com gasolina E27 ou etanol o número erra. Perguntar o combustível no tanque e registrar o erro observado antes de mudar a premissa.
6. Desconectar no fim (fonte de volta para NWD CAN, se o usuário preferir) e registrar tudo em `vehicle-api/vehicle_api.json` (provável → confirmado onde bater).

## Passo 9 — fechar (sempre)
- `pwsh scripts/10_observe_nwd.ps1 -Snapshot fim`; conferir que nenhuma chave de teste ficou ligada (`canapp_debug` = null).
- Atualizar `STATUS.md` (diário com classificação **[K2001N] / [teste] / [candidato] / [bloqueado]**), `SESSION_HANDOFF.md`, `NEXT_CONNECTION.md` (riscar o que foi feito) e este runbook se algo mudou. Commit local.
- Resumo ao usuário: o que foi validado, o que falhou, o que ficou para a próxima e o próximo passo offline.

## Depois desta visita (offline, sem a central)
- Com o DTB: completar o DTS da K2001N e recompilar o kernel 6.12 (`rom/a10/kernel/build_kernel.sh`).
- Aplicar a série TCON-LCD R40 v2 (Ryan Walklin, jul/2025) sobre o 6.12; avaliar `xradio` (Tina `r40-v1.y`) e `Sakura-Pi/Xradio-XR829`.
- Primeiro boot de bancada por **cartão SD** (ADR-011): exige microSD dedicado, acesso físico e autorização própria.
