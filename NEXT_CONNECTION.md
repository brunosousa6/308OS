> **Roteiro executável da próxima visita: [`docs/RUNBOOK_CENTRAL.md`](docs/RUNBOOK_CENTRAL.md)** (gatilho: "central ligada em <IP>"). Este arquivo guarda o histórico e os detalhes de cada item.


> **ROM 0.9 / ADR-019 (2026-12-15), com autorização no momento e carro parado:** depois de instalar o APK com a 308 Audio,
> `pm disable com.nwd.audioset/.home_horizontalActivity` (só a tela; serviços ficam). Conferir som ao ligar, FM, BT, AA e a
> tecla TONE/EQ; qualquer perda → `pm enable com.nwd.audioset/.home_horizontalActivity`.

## Kit do carro: o que testar quando as peças chegarem (2026-12-24)

Nada abaixo foi provado no carro. Critério completo em `docs/308OS_KIT_DO_CARRO_20261223/308OS_KIT_DO_CARRO_20261223/TESTES/MATRIZ_CAMPO.csv`; a resposta do Bruno é que muda o resultado.

1. **Sem peça nenhuma:** G01 desempenho, G02 marcha estimada, G03 saúde do motor em dez viagens, G04 nada piorou em relação à versão anterior.
2. **Leitor na mesa (G05):** aparece em até 5 s; fora da tomada, "fora do ar" em até 5 s.
3. **Primeira escuta no carro (G06):** volta de 20 minutos com o kit ligado e nenhum sinal em uso. Anotar o erro de velocidade, rotação e portas. Só depois tocar em "Usar este sinal", parado.
4. **Motor pelo leitor (G07):** 30 minutos com o ELM desligado; conferir a volta ao Bluetooth.
5. **Freios (G08), pneus (G09) e sensor de ré (G10):** comparar com scanner da oficina, calibrador e caixa de papelão a 100, 60 e 30 cm. Confirmar que os sensores vão da esquerda para a direita.
6. **Radar de trás (G11):** 5 horas com passageiro contando, sem som nas 2 primeiras. Conferir também o toque no Android Auto por baixo das faixas.
7. **Radar da frente (G12):** 10 horas de contagem; depois decidir D4.
8. **Ar (G13):** diferença de até 1 °C para um termômetro ao lado.

# NEXT_CONNECTION — roteiro da próxima conexão com a central

> **Shell-first (2026-11-27):** cada etapa física é um gate autorizado separadamente: **H1** ler (§1–2, §4, §4b) · **H2** backup (§3) ·
> **H3** otimização ([ANDROID_OPTIMIZATION_PLAN.md](docs/ANDROID_OPTIMIZATION_PLAN.md)) · **H4** APK eval (§5) · **H5** launcher como HOME.
> Este roteiro cobre H1 e H2. H3–H5 **não** acontecem nesta conexão.
>
> **Visita de 2026-11-28 (resumo):** H1, H2 (backup ÍNTEGRO) e H4 já foram feitos em 2026-11-27. Ordem desta visita:
> (1) §1 conectar → (2) `10_observe_nwd.ps1` (leitura) → (3) instalar o eval novo `br.os308.shell.eval` (§5; escreve na central: confirmar com o usuário) e fazer a validação do §7 →
> (4) **H5 (§6) só se o usuário autorizar na hora** → (5) desconectar e copiar o backup para 2 meios offline.

Objetivo: **levantar tudo em modo somente leitura**, sair com backups verificados e não alterar nada na central.
Tempo estimado: 45 a 90 minutos (o backup de partições ocupa a maior parte).

## 0. Antes de ir até o carro (no PC)
- [ ] `git pull` / conferir `TASKS.md`.
- [ ] `pwsh tools/setup_environment.ps1`: adb ok. Espaço necessário ≈ soma das partições selecionadas × 1,1
      (B2+B3 ≈ **3 GB**; o `07` confere sozinho antes de começar). Disco externo (`-OutDir E:\308os_backup`) só para
      cópia de discos inteiros ou da UDISK (25 GB). Em 2026-11-27 11:02, o C: tinha 77 GB livres.
- [ ] `pwsh tests/test_scripts.ps1` e `python -m unittest discover -s tests` passando.
- [ ] Cabo USB A–A ou OTG, se a central expuser ADB por USB (a Wi-Fi foi intermitente). Pendrive FAT32 vazio (só para leitura de logs, nunca para atualização).
- [ ] Motor ligado ou carregador de bateria: a sessão é longa e a central pode desligar com o ACC.
- [ ] Hooks globais (ADR-005). Os scripts `adb` e `pwsh` passam inalterados (verificado por simulação), mas:
  - O Context Mode troca saídas acima de 4 KB por resumo + `ctx_search`. A fonte de verdade são os arquivos em `diagnostics/`, não o terminal.
  - Para ver a saída inteira no terminal, rode a sessão com `claude plugin disable context-mode@context-mode` e reative depois.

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

### Gates de decisão (STATUS.md → "Decisões pendentes")
| Gate | Sem decisão | Com decisão |
|---|---|---|
| **D1** regra de hash | padrão atual: sem `sha256sum` na central, o resultado é PARCIAL | (a) `-HashPolicy sha1-origin+sha256` no 07 e `-AcceptHashPolicy` no 08 · (b) acrescentar `-DoubleRead` |
| **D2** lotes | não rodar o 07 | 1ª execução `-Batch small-critical` (10 partições, ~280 MB); 2ª execução `-Batch system` (2 GB) |
| **D3** conexão | Wi-Fi atual com retry | hotspot ou roteador perto do carro |
| **D4** eventos físicos | pular o §4 | `10_observe_nwd.ps1 -Snapshot` durante ré, volante, volume e porta |
| **D5** APK eval | não instalar | somente depois de um backup ÍNTEGRO |
| **D6** hooks | ADR-005 | — |

**Mapa real (sessão 121524):** 16 partições by-name, MapHash `43360f21a22b85cf` (histórico: reconfirmar no passo 2).
- Fora do by-name, só registradas pelo 07 (`regions_outside_by_name`, `included=false`): `mmcblk0boot0/1` (4 MiB cada) e `mmcblk0p3`.
- `alog` (80 MiB) não está em nenhum lote.
- `carconfig` está montada **rw** em `/nwdappconfig`. Uma divergência de hash nela pode vir de escrita durante a leitura.

**Sequência:** identificação + mapa (§2) → lote `small-critical` → verificação (08) → lote `system` → verificação → observação de eventos (§4) → projeção (§4b) → APK (§5, D5).

Somente depois de revisar o mapa de partições do REPORT, **na mesma sessão** do passo 2:
```powershell
pwsh scripts/run_diagnostics.ps1 -Ip <IP> -SessionDir diagnostics\session_<...> -SkipTo 7 -Backup -Authorize -MapHash <hash> [-Partitions boot,env,...]
```
O que o 07 faz antes do primeiro `dd`:
- **Conexão:** conecta com o `-Ip` (o passo 1 é pulado no `-SkipTo 7`).
- **Pré-voo:** aborta se a central não estiver online, se `ro.product.device` não for `t3-k2001-nwd`, ou se o hash atual de `/proc/partitions` divergir do mapa da sessão.
  - Mapa velho ou sem hash: rodar de novo `pwsh scripts/03_map_partitions.ps1 -SessionDir diagnostics\session_<...>` e revisar o MapHash novo.
- **Reconexão:** se a conexão cair durante uma partição, reconecta e relê, até `-MaxRetries` vezes (padrão 2, máximo 5). A leitura é idempotente.

Notas:
- [ ] A ordem segue o mapa; `-Batch`/`-Partitions` só escolhem **quais** partições (são exclusivos). Para garantir as pequenas primeiro, faça duas execuções: `-Batch small-critical` (`bootloader, env, boot, nwdprivate, carconfig, Reserve0, persistent, nwdconfig, misc, recovery`) e depois `-Batch system`.
- [ ] Ficam **de fora por padrão**, pelo ponto de montagem e pelo nome: `UDISK`, `userdata`, `data`, `cache`, `frp`, `private`, `metadata` (também com sufixo `_a`/`_b`).
  - O motivo da exclusão fica em `manifest.excluded`.
  - Incluir essas partições só com `07_backup_partitions.ps1 -IncludePersonalData`, chamado direto. O `run_diagnostics` **não** tem essa flag nem `-OutDir`.
- [ ] O passo 08 termina com:
  - **ÍNTEGRO** (exit 0): todas as partições não pessoais do mapa ok, com `sha256sum` conferido na central.
  - **PARCIAL** (exit 2): subconjunto via `-Partitions`, `md5sum`/`sha1sum` ou `ok-unverified`.
  - **PROBLEMAS** (exit 1): falha de leitura ou hash divergente.
  - Só ÍNTEGRO conta como backup completo.
- [ ] Partição `ok-unverified` (sem `sha256sum` na central): fazer uma segunda leitura **em outro diretório**, porque no mesmo `OutDir` o `.img` é sobrescrito. Depois comparar:
  ```powershell
  pwsh scripts/07_backup_partitions.ps1 -Ip <IP> -SessionDir diagnostics\session_<...> -Authorize -MapHash <hash> -Partitions <nome> -OutDir backups\releitura_<nome>
  python -m toolkit fw compare-images <backup>\<nome>.img backups\releitura_<nome>\<nome>.img
  ```
- [ ] Copiar o diretório de backup para **dois** meios offline. Nunca enviar a repositório.
- [ ] Não reutilizar um `SessionDir` em outro modo (Simulate/DryRun sobre uma sessão real): o script aborta de propósito.

## 4. Engenharia reversa NWD, só observação (10 min)
**Não usar `adb shell` à mão**: ele não passa pela guarda. Tudo pelo script 10, que só envia leituras da lista de permissões e faz os filtros no PC:
```powershell
pwsh scripts/10_observe_nwd.ps1 -SessionDir diagnostics\session_<...>
```
Coleta:
- serviços `com.nwd` (`dumpsys activity services`);
- `dumpsys media_session`;
- processos e os **nós `/dev/*` abertos por `com.nwd.*`** (`ls -l /proc/<pid>/fd`), que indicam a porta do MCU, não o protocolo;
- `logcat -d` completo e o filtrado (`nwd|mcu|can|backcar|reverse`);
- propriedades multiwindow/freeform, `iw list` e `/proc/net/wireless`;
- chaves `mcu_*` em `Settings.System` (`settings get`, só leitura): ré, freio de mão, estado do MCU, mudo.

**Coleta complementar da Fase 1B** (o 05 já inclui): `/nwdappconfig/**/*.{ini,xml,conf,cfg,json}` (`UartConfig.ini`, `OneClearConfig.xml`)
e o framework NWD compilado (`boot-framework.oat`/`services.odex`).
- [ ] Com alguém no carro, capturar `-Snapshot` de ré, freio de mão, luz, volante, portas e ACC.
  - Isso fecha o quadro `F0` (byte 4) e os sinais de velocidade/RPM/portas, hoje só estáticos (NWD_REVERSE_ENGINEERING §3.3, §4.3).

Resumo em `nwd_observe.json`. Durante cada ação no carro, grave um despejo do logcat com rótulo:
```powershell
pwsh scripts/10_observe_nwd.ps1 -SessionDir diagnostics\session_<...> -Snapshot re_engatada   # depois: volante, volume, porta
```
- [ ] Provocar os eventos **fisicamente**: engatar a ré, usar os botões do volante, girar o volume, abrir uma porta. **Nunca** usar `am broadcast` ou `input`, que a guarda recusa.

## 4b. Projeção: Mini Ultra e Headunit Reloaded, só observação (15 min, carro parado)
Base: [ANDROID_AUTO.md](docs/architecture/ANDROID_AUTO.md) §1. A coleta já mostrou `18d1:4ee1 "VehiConn"` → `18d1:2d00` (AOA) → HUR `Player`.
- [ ] Anotar o **SKU** do Mini Ultra (etiqueta/caixa) e a porta USB física usada.
- [ ] Com o dongle na porta: `-Snapshot dongle_on`. Depois remover (`-Snapshot dongle_off`) e reconectar (`-Snapshot dongle_again`). Verificar se o "VehiConn" some e volta.
- [ ] Se a projeção abrir, conferir: imagem, toque, áudio, microfone, retorno da ré, 10 min estável, reconexão e retorno após ACC off/on. Ver se o force-stop do HUR vem de `com.nwd.kernel.setting`.
- [ ] Repetir com o telefone por **cabo de dados**, na mesma porta, sem o dongle.
- Não instalar nem configurar apps, não mexer no Wi-Fi. O LED do dongle indica só alimentação.

## 5. Teste do APK 308 OS — ⚠️ AGUARDA DECISÃO DO USUÁRIO
`adb install` **escreve na central** (em `/data/app`). Isso contraria o objetivo desta conexão, que é só leitura, e não passa pela guarda.
Executar este passo só se o usuário tiver decidido incluí-lo, e **depois** de o passo 08 dar ÍNTEGRO.
- [ ] Usar **somente** o flavor `eval`, sem `category.HOME`, que não altera o launcher padrão:
      `cd android; gradlew assembleEvalDebug` → `adb install android/app/build/outputs/apk/eval/debug/app-eval-debug.apk`.
      **Nunca** instalar o flavor `launcher` nesta conexão: no 7.1 ele pode anular o HOME padrão e afetar o retorno da ré.
- [ ] **Não** usar o botão Wi-Fi das configurações rápidas do 308 OS durante a sessão: desligar o Wi-Fi derruba o ADB.
- [ ] Abrir pelo ícone. Validar escala a 1024×600, fluidez e memória (tela Diagnóstico).
- [ ] Testar a ré com o 308 OS em primeiro plano: a câmera precisa continuar aparecendo.
- [ ] Remover depois, se preferir: `adb uninstall br.os308.shell` (APKs antigos, de antes de 2026-11-28) ou `adb uninstall br.os308.shell.eval` (atuais).

## 6. H5 — 308 OS como tela inicial (launcher) — ⚠️ EXIGE AUTORIZAÇÃO PRÓPRIA
Desde 2026-11-28 os flavors têm ids distintos: **launcher = `br.os308.shell`**, **eval = `br.os308.shell.eval`** ("308 OS eval").
O eval instalado em 2026-11-27 usa o id antigo `br.os308.shell`; instalar o launcher **substitui** esse eval (mesma chave debug).
- [ ] Pré-condições: backup ÍNTEGRO (ok, `backups/session_20261127_175531`), carro parado, ADB pelo Wi-Fi estável.
- [ ] Instalar primeiro o eval novo (`br.os308.shell.eval`) como reserva: ele continua no menu se o launcher falhar.
- [ ] `gradlew assembleLauncherDebug` → `adb install -r android/app/build/outputs/apk/launcher/debug/app-launcher-debug.apk`.
- [ ] Apertar HOME na central: escolher "308 OS" → "Sempre". Não usar `settings put`/`cmd package set-home-activity` (escrita fora da guarda).
- [ ] **Isso não basta nesta central** (confirmado em 2026-11-29): a NWD força o HOME por `persist.nwd.launcher.default`. O usuário escolhe "308 OS" no **launcher padrão das configurações do carro da NWD** (`com.android.car.setting`/DefaultSetting). Reversão: a mesma tela, "Tema do sistema".
- [ ] Testar, nesta ordem: ré engatada e desengatada (a câmera aparece e **volta**); desligar/ligar a ignição (a NWD tem um `ProcessManager` que encerra processos fora da lista `/nwdappconfig/app/OneClearConfig.xml`; não verificado se poupa o HOME); rádio, BT e Android Auto abrem e o HOME volta ao 308 OS.
- [ ] **Reversão:** (1) Configurações → Apps → Apps padrão → Tela inicial → launcher da NWD (`com.android.launcher`); ou (2) `adb uninstall br.os308.shell`, que devolve o HOME da NWD e mantém o eval.
- [ ] Registrar no STATUS: escolha do HOME aceita? persiste após reiniciar? ré volta? algum processo encerrado?

## 6b. Próxima visita (depois de 2026-11-29) — dirigir e fechar o computador de bordo

> **Visita 2026-11-30 (10.170.112.34):** feitos o item 1 (parcial: velocidade/odômetro/temp. externa/piscas confirmados; rpm/temp. do motor/consumo não vieram no CarInfo; a tela Carro não foi comparada), o 6 (APK instalado; Android Auto não testado) e o 8 (`backups/boot_regions_20261130_175057`; `/sys/firmware/fdt` e `device.info` não existem). O item 7 está **bloqueado**: existe `/cache/update.zip` (768 MB). Pendentes: 2, 3, 4, 5, comparação da tela Carro e análise do `update.zip`.

1. **Computador de bordo:** abrir Diagnóstico → ligar o log do CarInfo (`308os.carinfo`). Dirigir 5–10 min.
   - Comparar a tela "Bordo (CAN)" com o painel: rpm, temperatura do motor, consumo, Trip A/B e autonomia.
   - Depois, `10_observe_nwd.ps1 -Snapshot dirigindo` e o dump do CarInfo (botão no Diagnóstico).
2. **Quadros crus (opcional, autorizado em 2026-11-29):**
   - `settings put system canapp_debug 1`, **reiniciar a central** (a `CanLog` só lê no `init`), dirigir e capturar o logcat;
   - **depois `settings delete system canapp_debug`**, porque com a chave ligada a NWD grava log no armazenamento.
3. **Lentidão:** desligar a Localização do Android por 2 min e medir `dumpsys cpuinfo`. Se o `system_server` cair dos ~200%, o laço é do GPS. Religar.
4. **ADR-009** (se ativado): rádio → BT → rádio pela tela Música, ouvindo. Conferir se o BT volta sem ficar mudo.
5. **Capô:** abrir e ver o bit 2 do DoorCallBack (Diagnóstico).
6. **Instalar o APK atual** (atalho Android Auto + selo SIMULAÇÃO só em emulador). Depois, validar o texto do Android Auto com o celular no USB.
7. **Ensaio de recuperação, SEM gravar nada (ADR-010, portão 2):**
   - `ls -la /cache`: nenhum `update.zip`/`*wipe*`; nenhum pendrive ligado;
   - `adb reboot recovery` → ver o recovery na tela;
   - achar a porta USB OTG → `adb devices` deve mostrar `recovery` (não `unauthorized`);
   - testar qual botão do painel leva ao recovery ou ao fastboot ao ligar;
   - `reboot`.
8. **Leitura SÓ-LEITURA para a trilha Android 10** (ADR-011; pede autorização na hora, mesmo método do backup 07, com sha1 na origem e SHA-256 local):
   - `mmcblk0boot0`, `mmcblk0boot1` e os primeiros 64 MiB do `mmcblk0`: área bruta antes da 1ª partição, onde ficam o boot_package e o DTB/sys_config da placa, que **não estão no backup** (`docs/firmware/K2001N_HARDWARE_MATRIX.md` §0);
   - `/sys/firmware/devicetree` (copiar a árvore) e `/sensors_cache/device.info`, se existirem.

   Sem isso, painel/timings, pinagem e DRAM ficam "não verificado" e o primeiro boot do kernel novo não tem descrição da placa.

## 7. Validação ADR-007 com o APK novo (carro parado; só leitura)
Fonte `nwd_can` selecionada em Ajustes. Conferir na tela Diagnóstico e no popup de aberturas; anotar o que aparece.
- [ ] O id novo (`br.os308.shell.eval`) começa **sem** acesso a notificações: conceder de novo pela tela de mídia do 308 OS, que abre a tela do Android (toque do usuário, sem `settings put`). Repetir no launcher após o H5.
- [ ] Na tela Diagnóstico, conferir se há "quadros recusados por uid": se houver, as portas ficam mudas; anotar o uid mostrado.
- [ ] **Coleta de leitura antes:** `10_observe_nwd.ps1` agora lê também `mcu_no_source_device_state`, `can_door_show_state`, `mcu_current_source`, `mcu_system_volume`, `key_bt_state`, `key_bt_a2dp_state` e `nwd_radio_state`.
- [ ] **Portas, uma de cada vez (abrir, esperar 5 s, fechar):** dianteira esquerda, dianteira direita, traseira esquerda, traseira direita, porta-malas e capô. Cada uma deve acender só a sua abertura. As traseiras podem vir invertidas (config da NWD não coletada).
- [ ] Com o Shell inscrito: câmera de ré, widget de velocidade e rádio da NWD continuam normais?
- [ ] **Ré e faróis:** engatar e desengatar a ré; lanterna, farol baixo e alto (qual deles acende "faróis"?).
- [ ] **BT:** música tocando pelo celular → título e artista no 308 OS; pausar (some o "tocando"?); ligação recebida → "Chamada entrando" (sem número).
- [ ] **Rádio:** fonte FM → "FM xx,x MHz" igual ao app da NWD; trocar de estação; sair do rádio.
- [ ] **Volante:** sem mudança nesta versão (o modo aprender ainda não foi feito).
- [ ] Ao final: `10_observe_nwd.ps1 -Snapshot validacao_adr007` para guardar o logcat.

## Proibido nesta conexão
- **Comandos:** flash, erase, format, `dd of=`, remount rw, `setprop`, `settings put`, `pm disable/uninstall` de apps NWD.
- **Operações:** atualização de MCU, desbloqueio de bootloader, `am broadcast`/`input` e `adb shell` à mão.
- **Como os scripts protegem:** só enviam comandos de uma **lista de permissões**, sem metacaracteres de shell (`tests/guard_vectors.json`). Uma lista de permissões reduz o risco, mas não é prova: não contorne a proteção e não rode comandos fora dos scripts.
- **Se o pré-voo do 07 abortar:** não force. Revise a causa (aparelho errado, mapa velho, offline) e rode de novo o 03.

## Depois da conexão
- **Purgar as cópias locais das saídas `adb`:** o RTK (recall SQLite) e o Context Mode (`~/.context-mode`) guardam saídas brutas, que podem ter serial ou MAC.
  - Use `ctx_purge` e `rtk config recall disabled`, ou apague os registros.
  - Os scripts já redigem esses identificadores nos arquivos; as cópias dos hooks, não.
`python -m toolkit nwd-re diagnostics/session_X/apks --jadx` → atualizar `docs/research/NWD_REVERSE_ENGINEERING.md`,
`FIRMWARE_CATALOG.md` (entrada F0 com checksums), `KERNEL_RESEARCH.md` e `TASKS.md`.
