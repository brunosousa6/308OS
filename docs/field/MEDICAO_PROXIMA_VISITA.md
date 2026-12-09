# MEDICAO_PROXIMA_VISITA — plano de medição só-leitura (O-09, 2026-12-09)

> **Plano, nada foi executado.** Fase offline: todos os comandos abaixo só valem na próxima visita, com "central ligada" e autorização do proprietário.
> Alvo: central K2001N, Android 7.1.1 / API 25, `toolbox` (sem `toybox`, sem `top`/`procrank` liberados), kernel 3.10.65.
> Classes: **[C]** confirmado · **[P]** provável · **[N]** não verificado. Os resultados nunca devem ser tratados como dado de bancada nem comparados com simulação.

## 1. Regras de execução

- Todo comando passa por `scripts/lib/Adb308.psm1` (`Invoke-308Shell`, que chama `Test-308SafeCommand`). **Nunca** `adb shell` cru, nem como "atalho" para um comando bloqueado. Ampliar a guarda (psm1 + `tests/guard_vectors.json` + testes) é decisão do arquiteto, não desta visita.
- A coluna **Guarda** foi avaliada com `Test-308SafeCommand` em 2026-12-09 (offline, sem ADB): **OK** = passa; **BLOQ** = a guarda recusa e o comando foi substituído (§3). A guarda não pode usar `|`, `>`, `$`, aspas, `;`: filtros (grep, soma de colunas) são feitos no PC sobre o arquivo salvo.
- O PID de `system_server` (e dos demais) vem do texto de `ps` (sem argumentos; no 7.1 toolbox `ps -A` falha, ver `scripts/15_field_logger.ps1:56`). Nos comandos abaixo `<PID>` é esse número, só dígitos.
- `Invoke-308Shell` **redige** a saída por padrão (seriais, MAC etc.). Para `/proc/*` use `-Raw` (sem dado pessoal; evita linhas alteradas pela redação); `getprop` completo e logcat ficam redigidos.
- Saída: `diagnostics/session_medicao_AAAAMMDD/medicao/<ID>_<nome>_<HHmmss>.txt` (`Save-308Text`; `diagnostics/` é ignorado pelo Git). Áudio/fontes reutilizam `scripts/15_field_logger.ps1 -Snapshot <rotulo>` (grava em `…\audio\`). Não existe hoje um script único para M1-M4: executar por sessão PowerShell com `Initialize-308Session -Mode Live -Serial <ip:porta>` e `Invoke-308Shell`, ou pedir ao `toolkit-developer` um `scripts/16_field_measure.ps1` (decisão do arquiteto).
- Relógio de referência = relógio do PC (carimbar cada captura com `Get-Date -Format o`); `date` e `uptime` não passam na guarda.
- Não provocar eventos: nenhum `reboot`, `kill`, `setprop`, `am start`. ACC liga/desliga e troca de fonte são feitos pelo proprietário, fisicamente.
- Abortar se: o ADB cair e `Restore-308Connection` falhar 2 vezes (registrar e seguir só com cronômetro/vídeo); a central reiniciar sozinha durante M1-M3 (registrar como evento); qualquer pedido de gravação/`remount`.

## 2. Medições

### M1 — CPU por thread (`system_server` / thread de GPS, ~200%)
Contexto [C]: `gps.zkwAT6558R.so` cria "GPS NATIVE THREAD" e lê `/dev/ttyS2` (ROM_BUILD_PLAN:112); o laço por falta de dado na serial é [N]. O nome do thread no kernel é truncado a 15 caracteres (`GPS NATIVE THRE`) [P].

| Passo | Comando exato | Guarda |
|---|---|---|
| a. PIDs | `ps` | OK |
| b. Ref. de tempo (antes e depois de cada amostra) | `cat /proc/uptime` | OK |
| c. Total de CPU (T0 e T1, 10 s depois; repetir 3 janelas) | `cat /proc/stat` | OK |
| d. Todas as threads do processo (T0 e T1) | `cat /proc/<PID>/task/*/stat` | OK (expansão do `*` no shell da central: [N]) |
| e. Se `*` não expandir: tids | `ls /proc/<PID>/task` e depois `cat /proc/<PID>/task/<TID>/stat` por thread | OK |
| f. Contexto | `cat /proc/<PID>/status`, `cat /proc/loadavg`, `cat /sys/devices/system/cpu/online`, `cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq`, `cat /sys/devices/system/cpu/cpu0/cpufreq/stats/time_in_state`, `cat /sys/class/thermal/thermal_zone0/temp` (existência de cada caminho: [N]) | OK |
| g. Alternativa leve | `ps -t -x` (opções do toolbox 7.1 [N]) | OK |
| ~~top~~ | `top -H -n 1` · `top -m 10 -n 1 -t` | **BLOQ** (comando fora da lista) |
| ~~cpuinfo~~ | `dumpsys cpuinfo` | **BLOQ** (dumpsys só com 6 formas) |

**Atenção ao parser:** em `/proc/<PID>/task/<TID>/stat` o campo 2 (`comm`) vem entre parênteses e pode ter espaços (`(GPS NATIVE THRE)`). Dividir o texto **depois do último `)`**: `utime` e `stime` são então o 12º e o 13º tokens (campos 14 e 15 do manual); dividir a linha inteira por espaço desloca esses campos justamente na thread procurada.
Cálculo no PC: por thread, `%núcleo = (Δ(campo14+campo15 do stat)) / (Δ/proc/uptime em s × 100) × 100` (campos de `/proc/<PID>/task/<TID>/stat`; USER_HZ=100 em ARM [P]; `CONFIG_HZ=100` no `config.gz`). Δ de uptime vem de duas leituras separadas por chamada ADB (atraso de rede): usar janelas ≥ 10 s (erro ≤ ~10%). `CONFIG_SCHED_DEBUG` está desligado (`/proc/<PID>/sched` e `sched_debug` indisponíveis); `CONFIG_SCHEDSTATS=y` permite `cat /proc/<PID>/task/<TID>/schedstat` (tempo em CPU e espera, opcional).
Cenários (mesmos 3 × 10 s em cada): (1) HOME 308 OS parado, GPS com fix; (2) GPS sem fix (garagem); (3) navegação aberta; (4) Localização desligada nos Ajustes **só se o proprietário fizer** (hipótese (a) do ROM_BUILD_PLAN:113).
Critério: registrar as 5 threads de maior consumo e o total de `system_server`; **confirma** o achado se alguma thread de `system_server` ficar ≥ 100% de um núcleo de forma sustentada nas 3 janelas (limiar é proposta, a validar pelo arquiteto); a thread `GPS NATIVE THRE` é identificada pelo nome em `stat`.
Saída: `M1_cpu_<cenario>_T0.txt`, `…_T1.txt` (um arquivo por amostra, com `uptime` e `stat` no mesmo arquivo, carimbo do PC no topo).

### M2 — Memória (PSS/USS)

| Passo | Comando exato | Guarda |
|---|---|---|
| a. Sistema | `cat /proc/meminfo` · `cat /proc/vmstat` · `cat /proc/swaps` | OK |
| b. Por processo (PIDs de `ps`: `system_server`, `br.os308.shell`, `com.nwd.*`, `surfaceflinger`, `audioserver`/`mediaserver`) | `cat /proc/<PID>/status` · `cat /proc/<PID>/statm` | OK |
| c. PSS/USS | `cat /proc/<PID>/smaps` (saída grande, alguns MB por processo; `CONFIG_PROC_PAGE_MONITOR=y`, `Pss:` presente [P]) | OK |
| d. Existe procrank? | `ls /system/xbin/procrank` (só checar; executar é **BLOQ**) | OK |
| ~~meminfo~~ | `dumpsys meminfo` · `dumpsys meminfo system_server` · `dumpsys meminfo br.os308.shell` | **BLOQ** |
| ~~procrank~~ | `procrank` | **BLOQ** (comando fora da lista) |

Cálculo no PC sobre `smaps`: **PSS** = soma de `Pss:`; **USS** = soma de `Private_Clean:` + `Private_Dirty:`; **RSS** = soma de `Rss:` (kB). `zram` está compilado (`CONFIG_ZRAM=y`): conferir `/proc/swaps`; se houver swap, somar `Swap:` do smaps [P].
Quando: (1) 5 min após HOME estável; (2) após 30 min de uso (AA/navegação ligados); (3) após ciclo ACC. Critério: tabela PSS/USS por processo e `MemFree+Cached` do `meminfo`; sinalizar crescimento > 15% de PSS do mesmo processo entre (1) e (3) como suspeita de vazamento (limiar proposto). Referência anterior (AVD, não central): PSS 54,0 MB do app (STATUS.md, nota "Memória"); **não comparar** diretamente.
Saída: `M2_mem_<fase>_sistema.txt`, `M2_mem_<fase>_<proc>_smaps.txt`.

### M3 — Boot até HOME
O ADB por Wi-Fi só aparece depois do boot: a medição é **retroativa** (logs do anel) + cronômetro externo. Abrir a sessão assim que o ADB responder, antes de qualquer outra coisa (o anel de eventos é pequeno).

| Passo | Comando exato | Guarda |
|---|---|---|
| a. Externo | cronômetro/vídeo do celular: ACC ligado → logo → HOME 308 OS visível e tocável | (sem comando) |
| b. Eventos de boot | `logcat -d -b events -v time` (procurar `boot_progress_start`, `…_system_run`, `…_pms_ready`, `…_ams_ready`, `…_enable_screen`, `sf_stop_bootanim`; tags do 7.1 [P]) | OK |
| c. Atividade HOME | `logcat -d -b main -v threadtime -t 3000` (procurar `br.os308.shell`, `ActivityManager: Displayed`) | OK |
| d. Estado | `getprop sys.boot_completed` · `getprop dev.bootcomplete` · `getprop sys.nwd.boot.completed` (nome em `boot/rd/init.rc:710` [C]) · `getprop` (inteiro, filtrar `boottime` no PC; `ro.boottime.*` [N]) | OK |
| e. Kernel | `dmesg` (marcas `[ x.xxx]`; `CONFIG_PRINTK_TIME=y`; anel pode ter girado) | OK |
| f. Tempo vivo | `cat /proc/uptime` | OK |

Critério: tempo ACC→HOME visível (cronômetro) e `boot_progress_enable_screen` em ms desde o boot; separar kernel→`zygote` (dmesg/`boot_progress_start`), `system_server`→`ams_ready` e `ams_ready`→HOME. Repetir 3 boots frios (se o proprietário aceitar) e registrar mediana; se `system_server` `starttime` (campo 22 de `cat /proc/<PID>/stat`) mudar entre capturas, é outro boot. Sem meta no projeto: **proposta** de aceitação a decidir pelo arquiteto.
Saída: `M3_boot_events_<HHmmss>.txt`, `M3_boot_main_…`, `M3_boot_getprop_…`, `M3_boot_dmesg_…`, `M3_boot_cronometro.txt` (anotação manual).

### M4 — ACC sleep/wake
Hipótese a distinguir: ACC desligado = suspensão do Android (wake rápido) **ou** desligamento/boot frio comandado pela MCU [N]. Kernel tem `CONFIG_SUSPEND`, `PM_SLEEP`, `PM_WAKELOCKS`, `DEBUG_FS`, `PSTORE` [C].

| Passo | Comando exato | Guarda |
|---|---|---|
| Antes do ACC off | `cat /proc/uptime` · `cat /proc/<PID>/stat` (campo 22 = `starttime` de `system_server`) · `cat /proc/stat` (`btime`) · `cat /sys/power/state` · `cat /sys/power/wake_lock` · `cat /sys/power/wakeup_count` · `cat /sys/kernel/debug/wakeup_sources` (se debugfs montado: [N]) | OK |
| Depois do ACC on (primeira conexão) | os mesmos + `logcat -d -b events -v time` (procurar `power_sleep_requested`, `power_screen_state`, `screen_toggled`) · `logcat -d -b system -v time` · `dmesg` (procurar `PM: suspend entry/exit`, `Freezing user space`) · `cat /proc/last_kmsg` (se existir [N]) | OK |
| Nós NWD (só leitura) | `cat /sys/kernel/nwd_config/nwd_boot_mode` (origem desconhecida, CACHE_UPDATE_ZIP_RE §4.1) | OK |
| ~~power~~ | `dumpsys power` · `dumpsys batterystats` · `uptime` · `date` | **BLOQ** (usar `/proc/uptime`, eventos e relógio do PC) |

Classificação por ciclo: **wake** se `starttime` de `system_server` e `btime` iguais e o anel de logcat contém o ciclo; **boot frio** se mudaram. Em kernel 3.10 `/proc/uptime` não conta o tempo suspenso [P]: `tempo_parede_PC − Δuptime` estima o tempo suspenso. Ciclos: ACC off por 1 min, 10 min e 1 h (proprietário), cronometrando ACC on → HOME e ACC on → ADB disponível (relógio do PC). Critério: tabela ciclo × {wake/boot frio, t_HOME, t_ADB, suspensão efetiva sim/não, wakelocks ativos}. Se a central reiniciar e o anel for perdido, o resultado é só o cronômetro.
Saída: `M4_acc_<ciclo>_antes.txt`, `M4_acc_<ciclo>_depois.txt`, `M4_acc_<ciclo>_dmesg.txt`.

### M5 — Áudio: underrun (AudioFlinger)
Reaproveitar `pwsh scripts/15_field_logger.ps1 -Serial <ip:porta> -Snapshot <rotulo>` (já roda `dumpsys audio`, `dumpsys media.audio_flinger`, `dumpsys media.audio_policy`, `dumpsys media_session`, `logcat -d -v threadtime`, `ps`; todos **OK** na guarda).

| Passo | Comando exato | Guarda |
|---|---|---|
| Contadores | `dumpsys media.audio_flinger` em T0 (antes de tocar), T1 (10 min tocando a mesma fonte), T2 (após trocar de fonte) | OK |
| Política/rotas | `dumpsys media.audio_policy` · `dumpsys audio` | OK |
| ALSA | `cat /proc/asound/cards` · `cat /proc/asound/pcm` (existência: [N]) | OK |
| Log | `logcat -d -b main -v threadtime -t 3000` (procurar `underrun`, `AudioTrack`, `AudioFlinger`, `write blocked`) | OK |
| ~~argumentos extras~~ | `dumpsys media.audio_flinger <opção>` | **BLOQ** (sem argumentos extras) |

Cálculo: por thread de saída, **delta** entre T0 e T1 de qualquer contador com `underrun`, `Delayed writes` e `Blocked in write` (nomes e formato exatos no 7.1 desta central: [N], conferir no primeiro snapshot). Também registrar taxa de amostragem da track × saída HAL (visto em campo: 48 kHz numa saída de 44,1 kHz, AUDIO_BORDO §3). Critério: **0 underruns novos em 10 min** por fonte (AA, player local) e nenhum aumento de `Delayed writes` correlacionado a estalos ouvidos pelo proprietário; qualquer delta > 0 é registrado com carimbo e fonte. A telemetria do app (`underrunEventsTotal`) é independente e complementar.
Saída: `…\audio\<HHmmss>_<fonte>_T0_*.txt` (padrão do logger).

### M6 — Troca AA → FM → BT → FM → AA
Ciclo e itens pendentes vêm de `AUDIO_BORDO_2026-12-08.md` §4 (item 3). FM e BT são controlados pela NWD (ADR-008, `isArmDsp=false`); se o FM sequer passa pelo AudioFlinger é [N].

| Passo | Comando exato | Guarda |
|---|---|---|
| Em cada transição | `pwsh scripts/15_field_logger.ps1 -Serial <ip:porta> -Snapshot pre_aa_para_fm`, depois `-Snapshot pos0_aa_para_fm` (logo que o som mudar) e `-Snapshot pos30_aa_para_fm` (+30 s); idem `fm_para_bt`, `bt_para_fm`, `fm_para_aa` | OK (via logger) |
| Estado de BT | `settings get global bluetooth_on` | OK |
| Serviços NWD | `dumpsys activity services com.nwd` | OK |
| ~~Bluetooth~~ | `dumpsys bluetooth_manager` | **BLOQ** (usar `dumpsys media_session`, `dumpsys audio` e logcat) |

Critério por transição: (1) tempo até som audível (cronômetro/vídeo + ouvido do proprietário); (2) a fonte anterior não deixa track ativa nem foco pendurado em `dumpsys audio`/`media.audio_flinger` após 30 s; (3) delta de underrun = 0 (M5); (4) sem travar ou perder HOME/navegação (observação do proprietário). Navegação e ré durante o ciclo conforme o item 3 do AUDIO_BORDO §4, **só com o carro parado**.
Saída: `…\audio\<HHmmss>_<transicao>_*.txt`.

## 3. Comandos que a guarda bloqueia (substituições)

| Bloqueado (marcado **BLOQ**) | Motivo da guarda | Substituto que passa |
|---|---|---|
| `dumpsys meminfo [pkg]` | `dumpsys` só aceita `package <p>`, `activity services [p]`, `media_session`, `audio`, `media.audio_flinger`, `media.audio_policy` | `cat /proc/meminfo`, `cat /proc/<PID>/smaps` (PSS/USS no PC) |
| `procrank` | fora da lista de comandos | `cat /proc/<PID>/smaps` |
| `top -H -n 1`, `top -m 10 -n 1 -t` | `top` fora da lista | duas leituras de `cat /proc/<PID>/task/*/stat` + `cat /proc/uptime`, Δ no PC; ou `ps -t -x` |
| `dumpsys cpuinfo` | `dumpsys` restrito | idem `/proc/stat` e `/proc/<PID>/task/*/stat` |
| `dumpsys power`, `dumpsys batterystats` | `dumpsys` restrito | `cat /sys/power/*`, `logcat -d -b events -v time`, `dmesg` |
| `dumpsys bluetooth_manager` | `dumpsys` restrito | `settings get global bluetooth_on`, `dumpsys media_session`, logcat |
| `dumpsys window`, `dumpsys activity activities` | `dumpsys` restrito | `logcat -d -b main`, `dumpsys activity services <pkg>` |
| `uptime`, `date` | fora da lista | `cat /proc/uptime`, relógio do PC |

Verificação offline reproduzível: `Import-Module scripts/lib/Adb308.psm1; Test-308SafeCommand '<comando>'` (sem ADB, sem sessão).

## 4. Não verificado (tratar na primeira captura)

Expansão do `*` em `cat /proc/<PID>/task/*/stat` via `adb shell` no 7.1; opções de `ps -t -x`; `CLK_TCK=100`; existência de `ro.boottime.*`, `procrank`, `/sys/kernel/debug/wakeup_sources`, `/proc/last_kmsg`, `/proc/asound/*`, `thermal_zone0`, `cpufreq/stats`; formato exato dos contadores de underrun no `dumpsys media.audio_flinger` desta central; se o FM passa pelo AudioFlinger; se o ACC suspende o Android ou reinicia por comando da MCU; tamanho do anel de eventos frente à duração do boot.

## 5. Decisões para o arquiteto

1. Limiares de aceitação (M1 ≥ 100% sustentado, M2 +15% de PSS, M3 meta de boot, M5 0 underruns) são propostas minhas.
2. Criar `scripts/16_field_measure.ps1` (guardado, só os comandos desta tabela) **ou** ampliar a allowlist (`dumpsys meminfo <pkg>`, `top -n 1`, `procrank`): a alternativa por `/proc` já cobre o necessário sem mexer na guarda.
3. Autorização do proprietário para os ciclos de ACC e as trocas de fonte (M4, M6).
