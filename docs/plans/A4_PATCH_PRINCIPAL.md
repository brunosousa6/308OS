# A4 — patch proposto ao principal (PrepareUpdateReceiver / MainActivity / runbook)

Estado: PROPOSTA. Nada aqui foi aplicado nos arquivos do principal. O lado do app já está pronto e testado em `SqliteTripRepository.exportBackup`
e `TripBackup` (este patch só liga o receiver). Tudo abaixo vale para o eval/launcher; classificações: o que rodou no AVD API 25 é **confirmado
(emulador)**; o caminho físico na central (`getExternalFilesDir`, `adb pull`) é **não verificado**.

## 1. PrepareUpdateReceiver.execute — acrescentar o backup do banco ao PREPARE (não ao CANCEL)

Depois de `final String aa = AaUpdatePrepare.run(...)` e do `join` do OBD, e ANTES de `AaUpdatePrepare.merge`:

```java
// P2-10: backup consistente do banco de viagens, feito pelo próprio app (sem cp/sqlite3/VACUUM INTO no API 25)
String trip = "";
if (prepare) {
    trip = MyTripService.backupForUpdate(app, TRIP_BACKUP_WAIT_MS);   // abaixo; devolve "trip_backup=...;trip_*=..."
}
return AaUpdatePrepare.merge(AaUpdatePrepare.merge(aa, obdLine), trip);   // ou concatenar com ';'
```

`static final long TRIP_BACKUP_WAIT_MS = 4000L;` (o broadcast total hoje fica < ~8 s: AA <= timeout, OBD <= 3,5 s; o backup roda
DEPOIS, então o teto do comando passa a ~12 s — o PC deve usar `timeout >= 15 s`; alternativa: rodá-lo em paralelo com `prepare-update-obd`).
No `CANCEL_UPDATE` nada a desfazer no repositório: não existe "portão" persistente (ver notas), então cancelar/abortar não congela gravação.

## 2. MyTripService — método novo (arquivo A3/principal; 8 linhas)

```java
/** P2-10: exporta o banco para getExternalFilesDir/backup e devolve campos "trip_*" (linha k=v;k=v). */
public static String backupForUpdate(Context c, long timeoutMs) {
    TripRepository r = get().repo();
    java.util.Map<String, String> f;
    if (r instanceof SqliteTripRepository) {
        f = ((SqliteTripRepository) r).exportBackup(SqliteTripRepository.defaultBackupDir(c), timeoutMs);
    } else {
        f = new java.util.LinkedHashMap<>();
        f.put("trip_backup", "failed"); f.put("trip_err", "repositorio_em_memoria");   // histórico não persistente: NÃO é backup
    }
    return TripBackup.line(f);
}
```

(`get().repo()` já é público.) Opcional, decisão A3: antes do backup forçar um checkpoint da viagem aberta (hoje o checkpoint é a cada 15 s /
0,2 km; sem isso a perda máxima entre o último checkpoint e o PREPARE é esse intervalo). O repositório drena tudo o que já foi enfileirado.

## 3. Contrato de resposta (por campos) e leitura no PC

Exemplo de linha completa (ordem livre; campos extras tolerados):
`aa=prepared;hold=on;session=ended;usb=released;audio=released;ms=410;obd=released;trip_queue=drained;trip_ro=false;trip_sqlite=3.9.2;trip_ckpt_busy=0;trip_wal_after=0;trip_dir=/storage/emulated/0/Android/data/<pkg>/files/backup;trip_file=mytrips-AAAAMMDD-HHMMSS.db;trip_bytes=N;trip_sha256=...;trip_integrity=ok;trip_n=..;trip_coherent=true;trip_backup=ok`

Liberado/seguro para instalar SOMENTE se TODOS forem iguais a: `aa=prepared`, `usb=released`, `audio=released`, `obd=released`,
`trip_backup=ok`, `trip_integrity=ok`, `trip_queue=drained`, `trip_coherent=true` (`TripBackup.REQUIRED`; `TripBackup.confirmed/missing`
implementam e estão testados: ordem inversa, invólucro `data="..."`, timeout/pending/ausente = NÃO confirmado). `trip_backup=timeout` ou `aa=timeout`
= preparação NÃO confirmada: repetir ou CANCEL_UPDATE, nunca seguir. No PC (python), portar com `dict(p.split('=',1) for p in linha.split(';') if '=' in p)` + a tabela acima — substituir a substring de `docs/testing/VISITA_ESTABILIZACAO_0.7.0.md` linha 20.

## 4. Roteiro (substitui a linha 15 do roteiro de visita: `su -c cp` do banco vivo)

1. `am broadcast ... PREPARE_UPDATE` (comando já autorizado no runbook) -> ler a linha POR CAMPOS (§3). Parar se algo não estiver confirmado.
2. `adb pull <trip_dir>/<trip_file>` e `<trip_file>.manifest` — caminho EXATO, sem glob (`toolkit.device.check_remote_path` aceita `/[A-Za-z0-9_./+@:,-]+`;
   `Device.pull` é a camada existente). Nenhuma exceção à allowlist: não usar `cp`, `touch`, shell genérico. Se o `adb pull` desse caminho
   não passar pela guarda no campo, a limitação é de CAMINHO FÍSICO (não verificado): registrar, não improvisar bypass.
3. No PC: `sha256` do arquivo = `trip_sha256` do manifesto = campo da resposta; `python -I -c "import sqlite3..."` abrindo `mode=ro`:
   `PRAGMA integrity_check` = ok, contagens = `trip_n/trip_closed/trip_open/trip_segs`. (Feito no emulador: sha igual, integrity ok, SQLite 3.50 do PC lendo arquivo gerado por 3.9.2.)
4. Só então `pm install -r` (retomada automática no processo novo: `MyTripService.isPlannedRestart`, época de boot; testado no emulador).
5. Restauração (se necessário): em ambiente descartável NUNCA no único banco real; ensaio feito no AVD copiando o backup para outro nome de banco e
   abrindo com a mesma classe do app (`A4Instrumentation.restore`). Restaurar no banco real = decisão do usuário (exige o app parado; `force-stop` NÃO está
   autorizado pela guarda — operação física pendente, sem caminho conforme definido aqui).

## 5. Pontos que dependem do principal/A3

- A UI deve consumir `TripRepository.readError()` / `writeError()` (novos): lista vazia COM `readError() != null` = "histórico ilegível", nunca "sem viagens";
  `healthy()==false` ou `writeError()!=null` = "não gravado". `MyTripService.persistent()` já usa `healthy()`.
- Política de boot: confirmada no AVD (mesmo boot = planejado; época diferente, marca sem época, elapsed regredindo = não planejado). `/proc/sys/kernel/random/boot_id`
  existe no emulador; na ROM da central é NÃO VERIFICADO (a política atual não depende dele).
