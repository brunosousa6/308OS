# V5 A5 — Logs e diagnóstico (offline, somente leitura)

Data: 2026-12-08 · Sessão V5 OFFLINE (sem acesso à central) · Autor: A5 (log-analyzer, Sonnet baixo), gravado e conferido pela sessão principal.
Base: `diagnostics/session_20261207_175852/` (fora do Git). Abreviações: **CAMPO** = `campo/20261207_175933_apos_inventario.txt`; **GOALS** = `obd_goals_vc27.json`; **OV** = `obd_view.txt`. Dados pessoais omitidos (MAC, serial, SSID, localização).
Conferência da sessão principal: CAMPO:12478-12481, 12531, 13194-13196, 34422-34423 relidas e conferem.

## Q1 — `run-as` "corrupt installation" e crash de relaunch

Confirmado (log):
- CAMPO:12478-12481 (12-07 08:14:37): `PackageManager` troca codePath `br.os308.shell-1 → -2` ("Retaining data").
- CAMPO:12531 (08:14:37.362): `am_proc_start` pid 21877, uid 10060, `br.os308.shell/.MainActivity`.
- CAMPO:13194-13196 (08:18:12): nova reinstalação in-place, codePath `-2 → -1`. Não há `am_proc_start` novo para o pacote depois disso: o pid 21877 seguiu vivo.
- CAMPO:34420 `handleRelaunchActivity`; CAMPO:34422-34423 (18:00:08.309, pid 21877): `Asset path /data/app/br.os308.shell-2/base.apk is neither a directory nor file` / `ResourcesManager: failed to add asset path`.
- CAMPO:34439-34441 NPE `Resources.getDisplayAdjustments()` em `ContextImpl.<init>(2077)` ← `createActivityContext(1991)`; CAMPO:34446 `am_crash` pid 21877.
- Alternância `-1/-2` por reinstalações in-place: CAMPO:9468, 11629, 12478, 13194.

Não verificado: o texto literal "corrupt installation" não aparece em nenhum arquivo de `diagnostics/` (grep = 0); só no relato `docs/plans/v4/RELATORIO_FINAL.md:29`.

Hipóteses:
1. **Provável (alta):** a reinstalação de 08:18 não encerrou o processo iniciado às 08:14. O processo manteve em memória o caminho `-2`, que deixou de existir. O relaunch das 18:00:08 tentou anexar o APK antigo e quebrou. O gatilho do relaunch (mudança de configuração? modo noite?) não está registrado.
2. **Provável (média):** o `run-as` falha pelo mesmo desalinhamento de metadados (codePath / `packages.list`) após a troca de pasta. Não há linha de log de `run-as`: não verificado.
3. **Baixa:** uid/dataDir divergente. O uid 10060 é constante (CAMPO:9519, 12531), o que não sustenta essa hipótese.

**Refinamento da sessão principal (confirmado, eventos `am_*` do CAMPO):**
- Às 08:14:37 nasceram **dois** processos do pacote: pid 21877 (CAMPO:12531, thread 3760 do PackageManager) e pid 21895 (CAMPO:12542, thread 3590 do ActivityManager).
- O update das 08:18:11 matou só o 21895 (`am_kill`, CAMPO:13183) e o `:aa` 22078 (CAMPO:13178). Não há `am_kill` para o 21877, que continuou vivo e fora do controle do ActivityManager, com o caminho `-2` em memória.
- O 21877 só morre às 18:00:08 (`am_crash` em CAMPO:34446, `am_proc_died` em CAMPO:34453), no relaunch.
- O app não tem receiver de `MY_PACKAGE_REPLACED`, `killProcess` nem `System.exit` em `android/app/src` (grep).
- Conclusão: o processo órfão duplicado veio de uma corrida do framework na reinstalação do pacote HOME (**provável, alta**), e não de um relançamento feito pelo app.

Consequências:
1. `pidof br.os308.shell` pode devolver dois PIDs, o que é evidência real para o achado A6-05 do snapshot.
2. No roteiro de campo, depois de qualquer reinstalação, conferir por leitura que existe **um único** processo `br.os308.shell` iniciado depois de `lastUpdateTime`.

Implicação de processo (para o roteiro de campo, sem executar): depois de reinstalar, confirmar por leitura que o processo do pacote reiniciou (hora de início posterior a `lastUpdateTime`). Se não reiniciou, um `am force-stop` controlado só pode ser feito em visita autorizada.

## Q2 — OBD vc27 (23,2 s até o 1º DATA, maior gap de RPM 79,2 s, 5 reinits)

Confirmado (GOALS:84-131, 134, 153):
- `start_to_data` 23,2 s: REPROVADO.
- `max_gap_010C` 79,2 s, `gap_0105` 95,1 s, reinit 5, janela de 432,3 s.
- Taxas: 010C 0,2/s, 010D 0,181/s, 010B 0,178/s.

Também confirmado:
- NO DATA frequente em PIDs alternados, de cerca de 390 a 550 ms cada (OV:1, 10-19, 39, 54, 66-71, 103-132).
- Perda de prompt em OV:14: `no_response ... adaptador sem prompt '>' (nao sincronizado); nada foi enviado`.

Provável: o ELM responde NO DATA ou perde sincronismo, o app faz reinit e cada ciclo custa dezenas de segundos. A taxa baixa por PID soma-se aos timeouts de NO DATA.

Não verificado: a causa raiz (ECU, adaptador ou Bluetooth).

Código a revisar, sem editar nesta onda (`android/app/src/main/java/br/os308/shell/vehicle/`): `ElmSession`, `ObdScheduler`, `ObdGuard`, `ObdProtocol`, `Obd2VehicleProvider`, `ObdLinkState`, `ObdCause`, `ObdRequestLog`. Pontos a olhar: política de reinit, timeouts e agendamento de PIDs com NO DATA recorrente.

## Q3 — Trip 92,1 km local × 68 km Trip A; AA

Sustentado: na janela de 17:59 a 18:08, o AudioMixer manteve `xruns=4` estável, com `producerUnderruns=0` e `loopGapMax` de 64 a 67 ms (`passive/logcat_20261207_180007_070.txt:220, 387, 475`). O `underrunEventsTotal` ficou em 0 (idem:40). Os 4 xruns não crescem, logo não houve degradação ativa na janela.

Não verificado:
- O vídeo zerado: o contador não foi localizado (só há o relato em RELATORIO_FINAL.md:35).

Trip:
- `trip_sample_observational/result.json:17-40` registra `partial / sem-verificacao-independente`, com o db e o WAL copiados em sequência. Não é snapshot consistente.
- Nenhum arquivo da sessão contém "92,1".

Indeterminado:
- A origem da divergência: não há série comparável entre painel e app, nem cadência ou idade da fonte CAN (V4-08_CAN_VIAGEM.md:13).
- A relação AA ↔ trip: sem evidência.

## Checagens de leitura para a próxima visita (NÃO EXECUTAR agora)
- `dumpsys package br.os308.shell` (codePath, versionCode, lastUpdateTime); `pm path br.os308.shell`.
- `ls -ld /data/app/br.os308.shell-*`; `ls -ld /data/data/br.os308.shell`.
- `grep br.os308 /data/system/packages.list`.
- `ps -A | grep os308`: hora de início do processo × lastUpdateTime.
- `logcat -d -b crash` e `-b events | grep -E "am_crash|am_proc_start|am_relaunch"`: hora e gatilho do relaunch.
- Ler o hodômetro e a Trip A do painel e o registro do app no mesmo instante, anotando a fonte CAN.
