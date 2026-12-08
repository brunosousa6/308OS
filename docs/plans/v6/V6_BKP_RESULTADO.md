# V6 — Backup e instalação (A1): resultado offline

Data 2026-12-08. Nada foi executado contra a central, AVD ou ADB. Classificação: confirmado = reproduzido nesta máquina; provável = inferido de código/log; não verificado = depende de campo.

## B1 — Restauração com a DDL vc27

Estado: **PASSOU_AVD** (ensaio anterior V5, API 25, escritor sintético) e **PASSOU_OFFLINE** (este teste, SQLite do host). **Campo: BLOQUEADO** (nenhum snapshot real aprovado da central existe).

- Teste novo: `tests/test_restore_vc27_vc32.py` (16 casos). Fluxo: snapshot aprovado por `check_snapshot` (manifesto schema=2) -> cópia descartável (db + wal) -> abre com a DDL vc27 -> aplica a migração aditiva vc32 (as 14 colunas `EXTRA_COLS` lidas de `TripDbSchema.java`, `user_version` permanece 1) -> compara IDs, timestamps e segmentos tipados (`typeof`) antes/depois -> insere viagem e segmento novos -> `integrity_check=ok`. Linhas antigas ficam `quality='legado'`, `fuel_gap_ms=-1`, `calc_ver=0`. A origem não é alterada (hash conferido). Um SELECT com as colunas v1 (leitor vc27 no retorno) continua válido.
- Negativos: IDs trocados com mesma contagem; ID renomeado; timestamp +1 ms; segmento removido + outro acrescentado (mesma contagem); segmento sem viagem; `user_version` 2; duas viagens abertas; viagem aberta perdida; snapshot reprovado nunca é restaurado.
- Preservação já coberta antes por `tests/test_legacy_snapshot.py` (`MigrationTests`, `compare_migration`), que compara dois snapshots; o teste novo acrescenta restauração + migração + inserção, que não existia.
- **Proveniência da DDL vc27:** literal copiado de `TripDbSchema.java` no commit `1f1526e` (0.6.6-alpha, vc 27, 2026-12-07 08:20; APK instalado 08:18). O teste confere o literal contra `git show 1f1526e:...` quando o clone o tem. **Ressalva:** é a DDL do código-fonte, não um `.schema` lido do aparelho; o commit é 2 min posterior à instalação, mas o arquivo só voltou a mudar em `265b864`/`fec7088`. Não verificado: `.schema` real do banco da central.

## B2 — `run-as` / leitura do banco no campo

Regra explícita: **erro de `run-as` não autoriza apagar dados** (nem `pm clear`, `uninstall`, `rm`, `chown`, `chmod`, `restorecon`). Sem snapshot aprovado, a instalação segue bloqueada.

Hipóteses (nenhuma confirmada):
- **A (provável, média) — dono/modo/symlink.** O `run-as` do AOSP (`check_data_path` em `system/core/run-as`) rejeita o pacote com "corrupt installation" se o diretório de dados não for diretório real, não pertencer ao uid do pacote (em `packages.list`) ou tiver modo/symlink inesperado. Reinstalação in-place com troca de `codePath` (`-2 -> -1`, CAMPO:13194-13196 em `V5_A5_LOGS_DIAGNOSTICO.md`) pode ter desalinhado metadados. Texto do código AOSP citado de memória: não verificado nesta máquina.
- **B (provável, alta para o processo; média para o efeito) — processo órfão.** Dois processos do pacote nasceram às 08:14:37 (pid 21877 e 21895), o 21877 sobreviveu à reinstalação e depois falhou com `Asset path /data/app/br.os308.shell-2/base.apk is neither a directory nor file` e NPE (`V5_A5_LOGS_DIAGNOSTICO.md` Q1, CAMPO:12531, 12542, 34420-34446). Não há linha de log do `run-as`.
- **C (não verificado) — OEM.** A NWD pode ter um `run-as` alterado/ausente ou política SELinux própria; só `ls -l` do binário e o `dmesg/logcat` do momento do erro distinguem.

Roteiro de leitura (somente leitura, para a visita; nada foi executado):
1. `ls -ldn /data/data/br.os308.shell /data/user/0/br.os308.shell /data/data/br.os308.shell/databases` (uid/gid/modo; `ls -l /data/data | grep br.os308` para ver symlink).
2. `grep br.os308.shell /data/system/packages.list` (uid declarado) e `ls -ld /data/app/br.os308.shell*` (qual `-N` existe).
3. `pidof br.os308.shell` e, por pid, `cat /proc/<pid>/cmdline` e `ls -l /proc/<pid>/exe` (A6-05: dois PIDs = recusar snapshot).
4. `ls -l $(command -v run-as)` e `run-as br.os308.shell id`, só para registrar a mensagem exata (leitura; falha não leva a nenhuma ação sobre dados).
5. Backup pelo caminho aprovado: `tools/legacy_snapshot.sh` como root (sem `run-as`) + `tools/legacy_snapshot_check.py`. Aprovado = condição única para instalar.

## B3 — Candidato vc32

Ferramenta nova: `tools/apk_candidate_check.py` (+ `tests/test_apk_candidate_check.py`, 13 casos com subprocess mockado: signer de CI recusado, 2 assinantes, versionCode igual/menor, ABI x86/ausente/extra, minSdk, sem marca, pacote desconhecido). Manifesto real: `docs/plans/v6/V6_CANDIDATO_vc32_check.json`.

| APK | versionCode | flavor | assinante SHA-256 | ABI | minSdk | marca | instalado | resultado |
|---|---|---|---|---|---|---|---|---|
| `32_eval_18979c93ed69.apk` | 32 (0.8.2-alpha) | eval | `7b38b249…eb681` (confere) | armeabi-v7a | 25 | 6 arquivos | vc31 | APROVADO (rc 0) |
| `32_launcher_fa445011388a.apk` | 32 (0.8.2-alpha) | launcher | `7b38b249…eb681` (confere) | armeabi-v7a | 25 | 6 arquivos | vc27 | APROVADO (rc 0) |

`git_sha`: `null` (não verificado; `BuildConfig.GIT_SHA` não é extraído do dex; só entra via `--git-sha`). Aprovação do verificador é condição necessária, não suficiente: instalar continua dependendo de B1/B2 em campo.

## Plano de rollback

1. Antes de instalar: snapshot aprovado (B2.5), APKs vc27/vc31 guardados em `backups/apk/` (fora do Git) com SHA-256 anotado (`docs/RELEASE.md` §4).
2. Retorno: `adb install -r -d <apk anterior>` assinado com a mesma chave (debug atual aceita `-d`). A vc32 não sobe `user_version` (migração só aditiva), então a vc27 abre o banco e ignora as colunas extras; linhas reescritas pela vc27 voltam aos defaults legados.
3. Se o histórico sumir após o retorno: não apagar nada; restaurar a cópia do snapshot aprovado em pasta descartável, conferir com `compare_migration` e só então decidir.
4. Launcher não abre: `eval` coexiste como reserva; HOME da NWD volta pela opção "launcher padrão".
5. Proibido no rollback: `pm clear`, `uninstall`, remount, `setprop`, `setenforce 0`.
