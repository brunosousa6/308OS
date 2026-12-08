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
