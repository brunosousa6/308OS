# V4-13 · Snapshot consistente do banco legado vc27 — PARCIAL (não revisado)

**Estado:** laboratório no PC concluído parcialmente. O A4 travou antes do ensaio no AVD API25 e antes deste documento. Os arquivos ainda **não foram revisados** (A6). Não usar no carro antes da revisão e do ensaio no AVD.

## Motivo
A central não tem `sqlite3`, o que descarta `.backup` e `VACUUM INTO` sem enviar um binário. `run-as br.os308.shell` falha com "corrupt installation", mesmo com a vc27 DEBUGGABLE. O `allowBackup=false` exclui o `adb backup`. A cópia sequencial anterior foi rejeitada porque o WAL mudou durante a cópia.

## Mecanismo candidato
Congelar o único escritor (`kill -STOP <pid da vc27>`) → hash de db/wal/shm → cópia root para `/data/local/tmp/snap` → hash dos originais e das cópias (exigir pré = cópia = pós) → `kill -CONT` (sempre, inclusive em erro) → pull guardado → no PC, recuperação do WAL em diretório isolado + verificação lógica.

## Resultado parcial (PC, escritor ativo real, `V4-13_lab_resultado.json`)
- Positivo: 20/20 aprovados; congelamento de 50 a 90 ms; nenhum buraco na sequência confirmada; escritor retomado nas 20 rodadas.
- N1, cópia sequencial sem STOP: 20/20 rejeitadas pelo verificador (em 6, os arquivos mudaram durante a cópia).
- N2, WAL truncado no meio de um quadro: rejeitado com o motivo esperado.
- Restauração: 119 linhas no snapshot e 119 após abrir o restaurado; nova inserção OK.

## Arquivos (não revisados)
`tools/legacy_snapshot.sh` (sequência no aparelho), `tools/legacy_snapshot_check.py` (verificador no PC), `tools/legacy_snapshot_lab.py` (laboratório), `tests/test_legacy_snapshot.py`: 15 testes OK, 1 ignorado (2026-12-08).

## Falta antes do carro
1. Ensaio no AVD API25 com um app real escrevendo, mais o risco de ANR e do watchdog com HOME congelado em primeiro plano.
2. Conferir na guarda `scripts/lib/Adb308.psm1` se `kill -STOP/-CONT` e a cópia root são negados. Se forem, pedir **autorização específica** ao usuário, sem contornar.
3. Revisão independente (A6) dos 4 arquivos.
4. Procedimento completo: snapshot → verificação → `adb install -r` vc31 launcher → conferir a migração → retorno para `27_launcher_50171e1f71b2.apk` com `-r -d` e restauração.

## V5 — correções pós-A6 (2026-12-08, offline; sem veredito LAB-*, re-revisão é do A6)

Escopo A4: A6-01..A6-12, A6-14, A6-17, A6-18. Manifesto passa a `schema=2` (verificador recusa `schema=1`). Evidência de testes: Windows `python -m unittest tests.test_legacy_snapshot` = 60 testes (test_legacy_snapshot; +9 em test_avd_adb = 69), 2 pulados (LabTests, exigem Linux), 0 falhas; WSL Ubuntu (dash, Python 3.14.4) = 60 testes (69 com test_avd_adb), 0 pulados, 0 falhas; lab no WSL com `wal_autocheckpoint=1000` executado pontualmente (sem JSON versionado; sem números citados aqui).

Binários do script **confirmados** em `diagnostics/session_20261127_175531/vendor/ls_system_bin.txt` (central, 2026-11-27): `/system/bin/sh` (arquivo de 186 276 B; ser mksh é **não verificado**), `grep` (arquivo próprio, 31 088 B) e links para `toybox`: `cat sleep kill setsid pidof sha1sum sed sort tr wc ls basename date mv mkdir cut`. `trap/read/test` são builtins do sh. **Existem também** (não usados): `nohup`, `timeout`, `usleep`. **Não confirmados** e evitados: `sleep` fracionário, `stat -c`, `readlink -f`, versão do toybox. AVD/Ubuntu não provam o toybox da NWD.

| Achado | Correção | Teste negativo |
|---|---|---|
| A6-01 vigia | Vigia `setsid sh -c` (sessão própria, ignora HUP/INT), armado imediatamente antes do STOP, CONT repetido 6x (1 s, inteiro) após `max_freeze_s`, só se pid+starttime coincidem; sem `setsid` o script não congela | `N11_vigia_sobrevive_a_kill9_e_hup_do_grupo` (script real em sessão própria: SIGKILL no script + SIGHUP/SIGKILL no grupo); `test_script_binaries_exist_in_nwd_inventory` |
| A6-02 migração | Chave = PK real (`trips: id`; `trip_segments: (trip_id, idx)`) via `PRAGMA table_info`; `typeof()` comparado; chave duplicada/NULL/ausente reprova; viagem aberta só precisa existir; segmentos só de viagens fechadas; ambos snapshots passam em `check_snapshot` | `test_a6_02_*` (perda no meio + acréscimo no fim, viagem fechada/aberta removida, tabela sem PK/duplicata, int vs real, snapshot reprovado) |
| A6-03 | `trap 'exit 129/130/143'` + `trap fin EXIT` (retoma, mata vigia, grava `result=aborted` se não houver manifesto); o trap executa ao fim do comando em primeiro plano (≤ janela) | `N17_sigterm_na_janela`, `N17b_sighup_na_janela` (rc 143/129, sem `done`, verificador rejeita) |
| A6-04 | Script calcula as mesmas rejeições (STF/STF2≠T, threads, copy_failed, abertores/maps depois, starttime/cmdline, hashes/tamanhos, estado após CONT, freeze) → `result=rejected`, rc 6 | `N15_copy_failed` (falha real de `cat`), `N16_escritor_retomado_na_janela`; verificador: `test_a6_04_*`, `test_a6_03_frozen_end_not_t_rejected` |
| A6-05 | `pidof` 1x; exatamente 1 pid (senão aborta, ninguém é pausado); cmdline (1º token = pacote) e starttime (`/proc/PID/stat` campo 22) gravados e reconferidos após STOP e após CONT; vigia só envia CONT se starttime coincide | `N13_pidof_com_2_pids` (prova de campo: 2 processos vivos), `N14_cmdline_diferente_do_pacote`, `N14b_pidof_vazio`; `test_a6_05_*` |
| A6-06 | Abertores por **alvo exato** do link (`case`, sem regex/basename); `maps` com `grep -F`; exige que o próprio pid seja o único em fd e maps | `N10_segundo_processo_real`; dir/arquivos com `.`: não são regex. **Residual:** sem `dev:inode` (`stat -c` não confirmado) e sem varredura dentro da janela (conflita com A6-11) |
| A6-07 | `maps_openers_before/after` obrigatórios e `== pid` (ausente/vazio/outro reprova) | `test_a6_07_*` |
| A6-08 | Todas as threads de `/proc/PID/task/*/status` em T antes do hash e no fim; `tasks_total/stopped` no manifesto | `test_a6_08_*` (verificador). **Residual:** escritor multithread real só no AVD |
| A6-09 WAL perdido | Cadeia de salt+checksum por quadro (já existia) agora decide: com `-shm` válido (2 cabeçalhos iguais, isInit=1) exige `frames_valid >= mxFrame` e último commit válido `>= mxFrame`; quadros inválidos DEPOIS (resto pré-checkpoint) são legítimos; sem shm, qualquer quadro inválido após o último válido reprova (indistinguível de corrupção). `--allow-wal-loss` aceita e registra em `info.wal_loss_accepted` | `WalLossTests.test_a6_09_*` (último quadro corrompido/removido com manifesto coerente, sem shm, resto legítimo aceito, flag registra, cabeçalhos shm divergentes = sem evidência) |
| A6-16 WAL 0 B | 0 bytes: reprova por padrão (mensagem clara); aceito só com `--allow-no-wal` e sem `mxFrame>0` no shm; 1..31 B sempre reprova | `test_a6_16_*` (após `wal_checkpoint(TRUNCATE)` real, shm com commits, cabeçalho curto) |
| A6-10/A6-28 | `MAXF` ∈ {1,2,3} (rc 2 para 0, 4, 5, 3600, abc...; verificador também rejeita `max_freeze_s` fora de 1..3); vigia com prazo desde o STOP (armado logo antes, script aborta se > 60%); CONT em laço | `MAXF_abc/0/3600/-1/2;x` (rc 2, escritor vivo) |
| A6-11 | `ls /proc`/`maps` fora da janela (antes do STOP e após o CONT); dentro só builtins, hash e cat; orçamento = 60% de `max_freeze_s` verificado após STOP/hash/cópia (aborta e retoma) | Orçamento coberto pelo fluxo positivo (sem medição versionada de freeze). **Residual:** ANR/input timeout de HOME real não verificado (AVD) |
| A6-12 | `umask 077`; `OUT` inexistente (`mkdir` sem `-p`) ou vazio, nunca symlink, sem `..`; caracteres restritos a `[A-Za-z0-9._/-]`; manifesto só em dir validado | `N12_out_nao_vazio_preserva_manifesto`, `N12b_out_symlink`, `N12c_out_com_ponto_ponto` |
| A6-14 | Parser estrito (chave duplicada, linha fora de `k=v`, chave inválida reprovam); `capture_id`/`boot_id`/`captured_at` obrigatórios, `--expect-capture-id`; arquivo local não declarado reprova | `test_a6_14_*` |
| A6-17 | Exige `trips` e `trip_segments`, `trips ≥ min_trips` (1), ≤ 1 `closed=0`, 0 segmentos órfãos, `user_version` esperado (1) | `test_a6_17_*` |
| A6-18 | Lab com esquema real (DDL conferido contra `TripDbSchema.java` por teste), escritor com argv[0]=pacote, script real nos negativos (SIGTERM/SIGHUP/SIGKILL, pidof 0/1/2, cópia falha), WSL roda de fato, autocheckpoint 1000 | `test_lab_ddl_equals_java_ddl`; `LabTests` no WSL. **Residual:** toybox/mksh/SELinux/binder/multithread da NWD só com AVD API 25 ou campo |

Também cobertos de passagem: A6-15 (`state_after ∈ {R,S,D}`), A6-19 (base do manifesto, snapshots aprovados), A6-20 (`freeze_ms` ≤ `max_freeze_s`), A6-21 (ganchos `SNAP_LAB_*` só com `SNAP_LAB=1`), parte de A6-13 (`umask 077`, sem `chmod 755/644`). Não tocados: nenhum dos escopados (A6-09 e A6-16 corrigidos em seguida).

`scripts/lib/Adb308.psm1` **não foi alterado**: a guarda nega `sh`/`kill`/`chmod`/`pidof` (bloqueio correto de campo). Executar este script na central exige autorização específica do usuário; nada foi executado contra a central.

### V5 fase 2 — resultados no AVD API 25 (DEFINITIVO; fonte única dos números: `V5_avd_snapshot_resultado.json`)

AVD `os308_t3_71` (emulator-5554, x86_64), escritor sintético `br.os308.lab.snapwriter` (3 threads de gravação, WAL, esquema TripDbSchema v1), script REAL com `script_sha256` = `790e002c9801feddac9f8294dd30c822e78c50ce9c373e78e99d07afbf67f3ee`, `max_freeze_s` ∈ 1..3. Não prova a NWD.

| Achado | Resultado (do JSON) | Ação/teste |
|---|---|---|
| Positivo (A6-18) | `max_freeze_s=2`: 20/20 aprovados pelo verificador no PC; `freeze_ms` min 130, máx 620, mediana 245. `max_freeze_s=3`: 20/20; min 110, máx 330, mediana 150. 0 rejeições por orçamento nos positivos; `tasks_stopped == tasks_total` em todos | `phase_positivo` |
| A6-22 caminho canônico | `/proc/PID/fd` = `/data/data/<pkg>/...`; `/data/user/0` -> `/data/data` (ensaio anterior, comportamento reproduzido pelo `N18`) | script canonicaliza (`pwd -P`), manifesto `db_canonical`; `N18_db_via_symlink_de_diretorio` |
| A6-06 (novo) | `grep -F basename maps` casava `br.os308.shell` (mesmo `mytrips.db`) | `maps_pids` usa o caminho completo; `N19` |
| A6-08 | 25/25 threads em T lidas de `/proc/PID/task/*/stat` durante a pausa; manifesto `tasks_stopped=tasks_total=25` | `phase_threads` |
| A6-11 | Pausas observadas ~0,1 s (`max_freeze_s=2`), ~2,0 s e ~3,0 s (`max_freeze_s=3`, hold 2 s e 7 s, abortadas por orçamento: 2 rejeições), com toques assíncronos: **nenhum `am_anr`**. Controle (SIGSTOP manual de 8 s fora do script): `am_anr` com head age 5772 ms | `phase_anr`; limite 1..3 (A6-28) |
| A6-01 pty real | kill do `adb shell` do host com `-t -t` e sem pty: script sai 129 (`result=aborted`) e o escritor retoma 0,09 s / 0,06 s depois do kill. Com SIGKILL no script + queda do adb (`max_freeze_s=3`): o vigia retoma o escritor 2,39 s após o kill (0,6 s após o início da pausa) | `phase_pty` |
| Toybox/mksh | mksh R52, toybox 0.7.0 no AVD: `read` de `/proc/PID/stat`, `ls -l /proc/*/fd`, `setsid &`, `grep -F`, `pwd -P`, `command -v` OK. AVD x86 não prova o toybox da NWD | `phase_toybox` |

A6-28 (`max_freeze_s` ≤ 3 no script e no verificador), A6-29 (`tools/avd_adb.py` valida com `ValueError`, recusa connect/disconnect/tcpip/-e/-d/pair em qualquer posição, exige `-s emulator-N`; `tests/test_avd_adb.py`), A6-30 (teste de que `android/settings.gradle*` não inclui `labwriter`) e A6-32 (verificador exige `db_canonical` válido) corrigidos com testes.
