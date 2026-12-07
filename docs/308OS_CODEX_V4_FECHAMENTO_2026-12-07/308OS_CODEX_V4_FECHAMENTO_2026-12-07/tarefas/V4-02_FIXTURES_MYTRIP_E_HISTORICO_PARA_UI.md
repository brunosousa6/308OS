# V4-02 - Fixtures MyTrip e historico para UI

**Responsavel:** agente A1. **Esforco solicitado:** MEDIUM. **Depende de:** V4-00.

## Objetivo

Criar fixtures isoladas de viagem completa estimada, parcial, legado, distancia retida, vazio e erro de leitura/grava; manter SQLite real somente em banco de laboratorio.

## Escopo e arquivos

**Escopo:** Eval + androidTest MyTrip/TripPresenter.

**Arquivos/limites de edicao:** android/app/src/androidTest/; android/app/src/test/; classes de fixture de MyTrip sem alterar repositorio de producao salvo necessidade demonstrada.

## Verificacao obrigatoria

instrumentacao API25 caso de semeadura; testEvalDebugUnitTest direcionado; teste negativo de erro e legado.

## Criterio de aceite

UI-01/02/05/06/09/10/11/12/17 obtiveram entrada de dados reproduzivel sem gravar dados reais, sem sobrescrever banco do usuario; cleanup testado.

## Evidencia a entregar

docs/plans/v4/V4-02_MYTRIP_FIXTURES.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
