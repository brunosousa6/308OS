# A4 — toolkit-developer | Sonnet MEDIUM

**Objetivo:** fechar tecnicamente V4-13 SIGSTOP **somente em laboratório** a partir da revisão A6.

**Propriedade:** `tools/legacy_snapshot.sh`, `tools/legacy_snapshot_check.py`, `tools/legacy_snapshot_lab.py`, `tests/test_legacy_snapshot.py`, `docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md` e arquivos NOVOS de teste sob seu controle. Não editar UI.

**Sequência:** receber lista A6 -> corrigir críticos/importantes -> negativos -> laboratório Linux/WSL com writer -> AVD API25 com app sintético e estudo de ANR/watchdog -> revisão estática da guarda -> relatório de lacunas e gate. No Windows, skips Linux não são PASS; registrá-los.

**Proibido:** executar `tools/legacy_snapshot.sh` no veículo, enviar STOP/CONT a launcher real, root ADB, bypass da guarda, declarar instalação liberada. `SIGSTOP` em PC só para processos descartáveis criados pelo laboratório.

**Aceite:** evidência de recuperação, invariantes e restaurabilidade no AVD ou BLOQUEIO explícito com motivo. Entrega de método testável, não simples retorno `ok` do verificador.
