# V4-00 - Inventario e base protegida

**Responsavel:** agente A0. **Esforco solicitado:** LOW. **Depende de:** -.

## Objetivo

Confirmar main 6817078 e CI success; identificar estado local sem reset e listar diferencas.

## Escopo e arquivos

**Escopo:** git/status/CI/versao/ficheiros locais.

**Arquivos/limites de edicao:** docs/plans; STATUS.md; SESSION_HANDOFF.md; android/version.properties (leitura).

## Verificacao obrigatoria

git status --short; git log -5 --oneline; git remote -v; consultar CI do SHA; comparar git diff.

## Criterio de aceite

Inventario escrito com commit local/remoto, arquivos untracked, riscos e trabalhos previamente resolvidos; nenhum arquivo descartado.

## Evidencia a entregar

docs/plans/v4/V4-00_INVENTARIO.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
