# V4-06 - Ensaio de backup legado SQLite+WAL

**Responsavel:** agente A4. **Esforco solicitado:** HIGH. **Depende de:** V4-00.

## Objetivo

Reproduzir primeira atualizacao vc27 sem trip_*; estudar copia com escritor vivo e provas negativas, avaliar snapshot coerente de verdade.

## Escopo e arquivos

**Escopo:** Emulador Eval vc27 reconstruido e arquivos SQLite no PC.

**Arquivos/limites de edicao:** tools/prepare_check.py; tests/test_prepare_gate.py; android/app/src/androidTest/vehicle/; docs/plans/v4/ (evitar tocar UI).

## Verificacao obrigatoria

API25: WAL-only, writer ativo, pause, hash muda no meio, pull incompleto, copia divergente, integrity_check, contagens, rollback laboratorio.

## Criterio de aceite

Metodo com evidencias robustas ou BLOQUEADO com motivo e necessidade de autorizacao. NAO afirmar que arquivo sequencial = snapshot atomico por si so.

## Evidencia a entregar

docs/plans/v4/V4-06_BACKUP_ENSAIO.md e logs AVD.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
