# V4-13 - Roteiro de visita segura

**Responsavel:** agente A7. **Esforco solicitado:** MEDIUM. **Depende de:** V4-07,V4-12.

## Objetivo

Definir ordem parado: estado vc27, backup, assinatura, AA audio, OBD 3x180s, CAN/Trip A, volante, viagem passiva; plano de parada.

## Escopo e arquivos

**Escopo:** Preparacao de campo sem execucao.

**Arquivos/limites de edicao:** docs/testing/VISITA_0.8.X_V4.md; docs/PHYSICAL_VALIDATION_QUEUE.md; docs/RUNBOOK_CENTRAL.md (proposta revisada).

## Verificacao obrigatoria

revisao estatica de comandos permitidos, teste contra guardas, ensaio no emulador quando aplicavel.

## Criterio de aceite

Nenhum comando de escrita na central executado; gates distintos por etapa; criterios de medir/proveniencia e cancelamento objetivos.

## Evidencia a entregar

docs/plans/v4/V4-13_VISITA.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
