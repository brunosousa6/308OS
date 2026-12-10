# V5-S01 — Auditoria independente e fechamento do snapshot legado

## Fonte atual / fato não negociável

`e5b49ae` acrescentou `tools/legacy_snapshot.sh`, `tools/legacy_snapshot_check.py`, `tools/legacy_snapshot_lab.py`, `tests/test_legacy_snapshot.py`, o documento V4-13 e JSON. O resultado PC/Linux: 20/20 snapshots positivos; negativos rejeitados; writer retomado; 119 linhas restauradas. **A4 travou; não houve revisão independente nem execução no AVD**. Este trabalho permanece WIP.

## Auditoria A6 (read-only) — perguntas concretas

1. O shell script detecta leitores/escritores de `mytrips.db`, `-wal`, `-shm` pelo **caminho exato**, inode ou somente por basename? Há falso positivo/negativo com outros arquivos do mesmo nome, FDs mapeados e múltiplos processos? `openers()` e `maps` exigem revisão particular.
2. Qual é a identidade do PID? `pidof` pode retornar múltiplos PIDs, reaproveitamento do PID, processo zumbi/filho? O watchdog independente pode enviar CONT a PID diferente? Checar contrato e falhas, não supor.
3. A pausa envolve processo **HOME em foreground**; riscos de ANR, watchdog da NWD, timers, Binder, motor AA e serviços anexos? Qual comportamento se a pausa durar acima do orçamento no Android real?
4. O watchdog realmente sobrevive a sinal, shell abortado, sessão ADB caída, encerramento do processo lançador e reinício? Que efeitos têm `trap EXIT HUP INT TERM`, jobs em background, uso de `kill`, falha em `mkdir/cat/sha1sum` e ausência de ferramentas Android?
5. `T0/T1` e `freeze_ms` são fidedignos no Android (`/proc/uptime`, centissegundos)? O script pode ultrapassar prazo real com hashes/cópia de db/wal/shm? Como cancelar sem deixar HOME suspenso?
6. `chmod 755` e `chmod 644` no diretório de snapshot criam exposição de dados pessoais? É indispensável criar algo com root? Verificar permissões, path traversal, diretórios preexistentes e não sobrescrever.
7. O manifesto é autêntico para uma **captura específica**? Há TOCTOU, escrita concorrente após SNAP, comparação SHA1 origem/cópia/PC, sidecars e manifesto misturado entre sessões? Verificar erros de `copy_failed`, campos obrigatórios e anomalias de parser.
8. O verificador `legacy_snapshot_check.py` reabre uma **cópia isolada** sem tocar arquivos originais? Trata WAL com frames truncados, frames finais inteiros perdidos, estado checkpointed, ausência de SHM, corrupção e `integrity_check` com falhas lógicas?
9. `compare_migration()` usa chaves corretas de `trips` e `trip_segments`, preserva conteúdo e classificação de linhas fechadas/abertas? Uma igualdade de contagem pode esconder perda de registros.
10. `tools/legacy_snapshot_lab.py` usa SQLite PC/Linux e esquema sintético, não o do app real; que lacunas impedem extrapolar para Android 7.1?
11. O shell real contém `eval` e parsing de variáveis; revisar aspas, nomes com espaços, injeção de shell, execução e caminhos. NUNCA testar com caminho real do veículo.
12. A guarda `scripts/lib/Adb308.psm1` aceita ou nega os comandos? **Não mexer nela para permitir a operação.** Apenas análise estática com parecer; campo exigirá autorização.

## Trabalho A4 depois da revisão

- Corrigir todo crítico/importante reproduzido com testes negativos específicos (sem relaxar gates).
- Reexecutar `python -m unittest discover -s tests -p 'test_legacy_snapshot.py' -v`. No Windows podem existir skips Linux; registrá-los explicitamente.
- Reexecutar o laboratório com writer ativo e autockpt variado no Linux/WSL disponível; salvar resultados JSON sem dados reais.
- Construir **ensaio AVD API25 com app sintético/escritor próprio**, nunca launcher real, e investigar efeitos de pausa/reinício/ANR/watchdog. Se inviável, registrar bloqueio: NÃO APROVADO PARA CAMPO.
- Testar falhas e casos negativos: múltiplos escritores e leitores, falta de `/proc` ou comando, PID muda, timeout watchdog, SIGKILL do script, interrupção de transferência, WAL/cabeçalho inválidos, hash divergente, remanescente de snapshot antigo, restauração após migração.
- Registrar se o mecanismo é **fail-closed**: em falha, rejeita snapshot e não autoriza instalação.
- Entregar avaliação final **LAB-APROVADO / LAB-REPROVADO / LAB-IMPOSSÍVEL DE PROVAR**, separada do gate físico. Nenhuma aprovação automática de intervenção.

## Artefatos de aceite

`docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md` atualizado; testes reprodutíveis, relatório A6 em `docs/reviews/`, logs locais sem dados pessoais, matriz de riscos e gatilhos de autorização futura.

### Critério de NÃO aprovação

Não aprovar porque "20/20 no PC"; porque `sha1` confere; porque a integridade SQLite diz ok; porque `kill -CONT` está no script; ou porque o CI está verde. Cada um é evidência limitada de aspecto diferente.
