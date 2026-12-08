# V5 — Diagnóstico técnico do backup/snapshot para a troca de HOME

**NÃO AUTORIZADO NO CARRO.** Resultado AVD **definitivo** (reexecução com `max_freeze_s` ≤ 3), todos os números abaixo vêm de `V5_avd_snapshot_resultado.json`. Nada aqui foi executado contra a central. Evidência = PC (WSL Ubuntu/dash) e AVD `os308_t3_71` (Android 7.1.1 API 25, x86_64, emulator-5554, escritor sintético `br.os308.lab.snapwriter`; nenhum dado real; o AVD foi desligado e o escritor desinstalado). Resultado bruto: `V5_avd_snapshot_resultado.json`. Tabela achado → correção → teste: `V4-13_SNAPSHOT_LEGADO.md`, seção V5.

## Estado (classificação)
- **Confirmado (PC/AVD):** `tools/legacy_snapshot.sh` (manifesto schema=2; sha256 no JSON) + `legacy_snapshot_check.py`: no AVD, 20/20 snapshots aprovados com `max_freeze_s=2` e 20/20 com `max_freeze_s=3` (escritor com 3 threads de gravação em WAL, Activity em primeiro plano, toques contínuos), verificador no PC aprovou todos (inclui cruzamento com `mxFrame` do `-shm`); `tests.test_legacy_snapshot` e `tests.test_avd_adb` passam no Windows e no WSL. 25/25 threads em T durante a pausa (A6-08). SIGHUP por queda real do `adb shell` do host: o script sai 129, grava `result=aborted` e o escritor retoma em 0,09 s (pty `-t -t`) e 0,06 s (sem pty); com SIGKILL no script + queda do adb, o vigia (`setsid`) retoma 2,39 s após o kill, com `max_freeze_s=3` (A6-01).
- **Confirmado no AVD (não na NWD):** `/proc/PID/fd` mostra `/data/data/<pkg>/...` (`/data/user/0` é symlink para `/data/data`) — o script canonicaliza o dir do db (A6-22). `sh` = mksh R52, toybox 0.7.0; `read` em `/proc/PID/stat` (campo 22), `ls -l /proc/*/fd`, `setsid ... &`, `grep -l -F`, `pwd -P`, `command -v` funcionam. **O AVD x86_64 não prova o toybox/sh da NWD** (ARMv7, build diferente).
- **Confirmado no inventário da NWD (listagem de `/system/bin`, 2026-11-27):** `sh` (arquivo de 186 276 B; ser mksh **não verificado**), `grep` próprio, e links toybox: `setsid sleep kill pidof sha1sum sed sort tr wc ls cut basename date mv mkdir` (+ `nohup timeout usleep`, não usados). Versão do toybox da NWD: **não verificado**.
- **Achados do AVD já corrigidos:** (1) `grep -F basename /proc/*/maps` casava o `mytrips.db` do outro app (`br.os308.shell`) instalado no mesmo AVD e abortaria o snapshot → agora casa o caminho canônico completo (teste `N19`); (2) hash pós/cópia podia levar centenas de ms sob carga → orçamento verificado também após o hash pós; (3) A6-22.
- **ANR (A6-11), medido no AVD:** pausas observadas de ~0,1 s, ~2,0 s e ~3,0 s (com toques assíncronos durante a pausa): nenhum `am_anr` (as de 2,0 s e 3,0 s foram abortadas por orçamento, fail-closed). Controle fora do script (SIGSTOP manual de 8 s no app sintético): `am_anr` "Input dispatching timed out", head age 5772 ms. O limite do script/verificador é `max_freeze_s` ∈ 1..3 (padrão 2). `freeze_ms` no AVD: `max_freeze_s=2` min 130 / mediana 245 / máx 620; `max_freeze_s=3` min 110 / mediana 150 / máx 330 (emulação x86; sem valor preditivo para a T3).

## Riscos restantes
1. Tempo de pausa na T3/NWD real (I/O f2fs/ext4, CPU ARMv7) desconhecido; pode ultrapassar o orçamento (60% de `max_freeze_s`) e abortar (fail-closed, mas a UI já ficou parada). **Só o campo prova.**
2. Comportamento do HOME real durante a pausa: serviços NWD/MCU/heartbeat/Binder síncronos, motor AA, rádio/áudio. **Não verificado** (o AVD não tem MCU/NWD).
3. SELinux da NWD (`/proc/*/fd` de apps legível pelo domínio do shell/root?) e o `-shm` real: **não verificado**; se `ls /proc/PID/fd` for ilegível o script aborta (fail-closed), sem cópia.
4. Sem `dev:inode` (`stat -c` não confirmado) — caminho canônico exato é o critério.
5. Dois processos `br.os308.shell` vivos simultaneamente foram vistos em campo (A5): o script aborta e não pausa nenhum.
6. SQLite do Android 7.1 no AVD: o cruzamento com `mxFrame` do `-shm` aprovou todos os 40 snapshots positivos; na NWD **não verificado**.
7. O verificador não prova equivalência lógica com o app (só esquema, invariantes e integridade); migração: `compare_migration` com PK real.

## O que só o campo prova
Duração real da pausa na NWD; ausência de ANR/watchdog/reboot do HOME real; toybox/mksh/SELinux da NWD; `-wal`/`-shm` reais de `/data/data/br.os308.shell/databases/mytrips.db`; sucesso de `adb pull` por Wi-Fi intermitente; presença de múltiplos PIDs do HOME em campo.

## Guarda `scripts/lib/Adb308.psm1` (não remover)
A guarda **nega** `sh`, `kill`, `chmod`, `pidof` ("fora da lista de permissões") e padrões destrutivos; esse bloqueio é o correto de campo e **não foi alterado**. Executar `legacy_snapshot.sh` na central exige autorização específica e explícita do usuário, e um caminho próprio de execução (não pela guarda), definido pelo arquiteto.

## Gatilhos de autorização futura (todos necessários)
1. Re-revisão do A6 sem críticos abertos sobre `legacy_snapshot.sh`/verificador.
2. Autorização explícita do usuário no momento (a de "autonomia total" não cobre pausar/matar processo no carro).
3. Carro parado, freio de mão, bateria/ignição estáveis, ADB Wi-Fi estável, HOME real em um único PID, `max_freeze_s=2`.
4. Primeiro ensaio em modo observacional (só `pidof`/`ls /proc/PID/fd`, sem STOP) para medir leitura de fd/maps e SELinux.
5. Plano de reversão: o vigia e o trap retomam; se o HOME ficar em T, `kill -CONT`/reboot manual da central.
6. Verificação no PC (`legacy_snapshot_check.py`) aprovada **antes** de qualquer `adb install -r` da troca de HOME.

## Reprodução (offline, AVD)
`android/labwriter/` (fonte do escritor; build manual javac+d8+aapt2+apksigner), `tools/avd_adb.py` (toda chamada com `-s emulator-5554`, aborta se `adb devices` listar serial não-emulador, sem `adb connect`), `tools/avd_snapshot_lab.py <fase>`.
