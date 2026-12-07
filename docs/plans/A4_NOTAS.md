# A4 — P2-10 persistência, retorno e backup (notas)

Base 6f8e4f2. Dados 100% SINTÉTICOS (nenhum dado do carro). Sem central, sem commit.

## O que rodou DE FATO (emulador, não central)
AVD `os308_t3_71`, serial `emulator-5554`, `ro.kernel.qemu=1`, `ro.build.version.sdk=25`, x86_64, Android 7.1.1, SQLite **3.9.2** (sem `VACUUM INTO`, sem UPSERT).
Harness: `android/app/src/androidTest/java/br/os308/shell/vehicle/A4Instrumentation.java` (subclasse de `android.app.Instrumentation`, sem AndroidX Test;
`am instrument -w -e phase <fase> br.os308.shell.eval.test/br.os308.shell.vehicle.A4Instrumentation`). Única mudança no build.gradle:
`testInstrumentationRunner` em `defaultConfig` (só o APK de teste usa). Fixture do esquema: `androidTest/assets/vc27_schema.sql` (DDL literal de `1f1526e`;
teste JVM `TripBackupTest.ddlV1CorrespondeAoBancoDaVc27` prova que `DDL_TRIPS_V1` == vc27).
Execução completa 122 PASS / 0 FAIL, um processo novo por fase.

| Fase | Resultado (confirmado no API 25) |
|---|---|
| seed (esquema v1 vc27, WAL, user_version=1) | 5 viagens (3 fechadas reais, 1 simulada, 1 aberta; 1 legada `origin=migrado`), 5 trechos, preços 5.89/NULL/5.5, integrity ok |
| upgrade (código novo, vc 28) | mesmos IDs (sha dos IDs igual), 5 viagens, 5 trechos, soma km igual; `user_version` continua 1; colunas 26 -> 40; defaults `calc_ver=0, quality='legado', fuel_gap_ms=-1, fuel_gap_km=-1, retained_ms=0`; NULL de preço preservado; aberta intacta (`last_speed=52`) |
| escrita nova | viagem `calc_ver=3/quality=v2/retained_ms=7000` + 2 trechos; checkpoint e fechamento da aberta; checkpoint ANTIGO depois do fechamento: descartado (`supersededCount=1`), fechamento preservado |
| reinício de processo | contagens/IDs/trechos idênticos, integrity ok |
| interrupção no meio da transação (processo morto com viagem+trecho sem commit) | nada parcial; integrity ok |
| somente leitura (arquivo `chmod -w`) | `probe()` lança; `listClosed` ainda devolve 1 viagem; `commit` = false; `healthy=false`; `writeError` visível |
| escrita falha (trigger `RAISE(ABORT)`) | `commit` false, trechos não ficam (atômico), histórico anterior legível, `writeError` visível |
| arquivo corrompido | ACHADO: ver abaixo |
| backup | `trip_backup=ok`, fila drenada (commitAsync enfileirado antes está na cópia), `wal_checkpoint(TRUNCATE)` busy=0, WAL=0 após, cópia integrity ok, contagens/IDs da cópia = banco vivo, sha256 = manifesto; `adb pull` + python/SQLite do PC: sha igual, integrity ok |
| restauração | backup copiado para OUTRO nome de banco (`a4_restored.db`), aberto pela mesma classe do app: 7/7 viagens, IDs, trechos, aceita escrita |
| cancelar/abortar | fila presa + timeout 1 s: `trip_backup=timeout;trip_queue=pending` em ~1,0 s (não é liberação); escrita posterior conclui; tarefa abandonada NÃO gera backup tardio; sem duplicação |
| política de boot | mesmo boot após reinício de processo = planejado; época diferente / sem época / elapsed regredindo = não planejado. `boot_id` existe no emulador; na ROM da central NÃO VERIFICADO |
| retorno vc27 | ver abaixo |

## Retorno à vc27 (limite declarado)
O APK original `backups/apk/27_eval_8fb5a8c0ad64.apk` NÃO instala no AVD x86_64: `INSTALL_FAILED_NO_MATCHING_ABIS ... res=-113` (só `lib/armeabi-v7a`).
Usado: o MESMO APK sem `lib/` e sem `META-INF/`, `zipalign`, reassinado com a debug key (cert SHA-256 `7b38b249…eb681`, o mesmo do original e do candidato).
Dex/recursos idênticos => código da vc27 real em SQLite real API 25; o APK repackaged NÃO é o artefato original (não instalar na central). `adb install -r` sem `-d`
é recusado como downgrade; com `-r -d` instala. Sequência feita: vc27 -> candidato (vc 28) -> vc27 (`-r -d`) -> candidato (`-r`).
Fase `vc27` usa reflexão sobre as classes DO APK instalado (`TripBackup` ausente confirmado):
- vc27 abre o banco já com 40 colunas, `user_version` continua 1 (sem onDowngrade), lê 9 fechadas reais + 1 simulada oculta e os trechos.
- **Perda limitada comprovada**: `commit` da vc27 (INSERT OR REPLACE, o caminho de checkpoint/fechamento/migração) numa linha da vc 28 zera as colunas novas dessa linha:
  `calc_ver 3->0, quality v2->legado, retained_ms 7000->0, retained_km 0.12->0, fuel_gap_ms 0->-1`; campos antigos (`price_per_l=6.1`) preservados; contagem/IDs/trechos
  intactos; linhas não regravadas conservam os campos novos; integrity ok. Ao voltar ao candidato a linha fica `legado` (honesto, mas SEM a retenção/qualidade).
- NÃO se promete retorno sem perda de metadados novos. `VERSION` continua 1 de propósito (subir faria a vc27 lançar onDowngrade e esconder o histórico).
- Não testado: a vc27 em UI/serviço rodando de fato (o ensaio exercita o repositório da vc27, não o BoardFeed).

## Achados e correções (arquivos meus)
1. **Corrupção apagava o histórico em silêncio (preexistente, vc27 inclusive)**: o tratador padrão do SQLiteOpenHelper apaga o arquivo e recria vazio. Agora
   `Quarantine` (DatabaseErrorHandler) renomeia para `<nome>.corrompido-<ms>` (+ -wal/-shm), o app volta a gravar num banco novo e `readError()` informa, durante o processo, que o
   histórico anterior está guardado/ilegível. Comprovado no AVD. Recuperar o arquivo guardado é decisão manual.
2. **Erro de leitura virava lista vazia**: `query()` só pegava `SQLiteException`. Novo `TripRepository.readError()`/`writeError()` (Sqlite + Memory); lista vazia com `readError()!=null` != "sem viagens".
   A UI ainda precisa consumir isso (não toquei UI) — patch/decisão do principal.
3. **Ordem de escrita**: guarda transacional em `commitTask`: checkpoint (`closed=0`) nunca sobrescreve linha `closed=1` (nenhum caminho legítimo reabre fechada: `resume` só age em órfãs
   abertas). Devolve true (nada perdido), conta `supersededCount`. Espelhado no `MemoryTripRepository`. Escritas síncronas, da fila e o backup compartilham um `lock`.
   O repositório NÃO compara `checkpoint_ms` (relógio civil pode retroceder legitimamente).
4. `healthy()` continua sticky após uma falha de escrita (comportamento anterior); `writeError` guarda o último motivo (inclui falha de migração aditiva).

## Backup consistente (sem sqlite3/VACUUM INTO)
`SqliteTripRepository.exportBackup(dir, timeoutMs)` roda na MESMA fila de escrita (FIFO => tudo enfileirado antes termina antes = fila drenada; escritas novas esperam este passo curto, sem portão
persistente => cancelar/timeout não congela nada). Passos: `PRAGMA wal_checkpoint(TRUNCATE)` (exige busy=0) -> transação EXCLUSIVE (lock de escritor no WAL) -> contagens vivas ->
cópia com fsync (`.part` + rename) do arquivo principal -> `-wal` conferido (`trip_wal_after`) -> hash -> cópia aberta somente leitura: `integrity_check`, contagens, hash dos IDs, `coherent` = igual ao vivo ->
manifesto `chave=valor` (fsync) -> poda (mantém 3). Destino `getExternalFilesDir(null)/backup` (sem permissão, API 19+). Falha/RO => `trip_backup=failed;trip_err=...`, nunca ok.
Limite honesto: um escritor em OUTRO processo não é bloqueado pelo lock Java (só pelo lock EXCLUSIVE do SQLite durante a cópia); o banco só é aberto pelo processo principal.
Parse por campos e tabela de campos obrigatórios: `TripBackup` (+ testes JVM). Patch do receiver/serviço/runbook: `A4_PATCH_PRINCIPAL.md`.

## Pendente / não verificado
- Execução na central real: caminho físico de `getExternalFilesDir` e do `adb pull` pela guarda: NÃO VERIFICADO (campo `trip_dir` devolve o caminho exato).
- Restauração no banco real e `force-stop`: sem caminho conforme na guarda; só ensaio descartável.
- Desempenho do backup com banco grande (aqui 32 KB): não medido.
- vc27 em execução completa (UI) com banco de vc 28: não testado.
