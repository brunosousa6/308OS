# V4-01 - Reconciliar documentacao viva

**Responsavel:** agente A0. **Esforco solicitado:** LOW. **Depende de:** V4-00.

## Objetivo

Atualizar cabecalhos de estado: vc30 codigo e candidato local; CI verde; push ja feito; vc27 instalada por ultimo registro; 0/20 capturas; backup bloqueado.

## Escopo e arquivos

**Escopo:** STATUS/HANDOFF/STATE_MATRIX/CHANGELOG.

**Arquivos/limites de edicao:** STATUS.md; SESSION_HANDOFF.md; docs/STATE_MATRIX.md; CHANGELOG.md; docs/plans/INTERFACE_E_FECHAMENTO_V3_2026-12-07.md.

## Verificacao obrigatoria

validacao cruzada de SHA/versao/CI; git diff --check.

## Criterio de aceite

Nao apagar fatos historicos, apenas corrigir o estado vigente; nada descrito como instalado sem confirmacao.

## Evidencia a entregar

docs/plans/v4/V4-01_DOCS.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
