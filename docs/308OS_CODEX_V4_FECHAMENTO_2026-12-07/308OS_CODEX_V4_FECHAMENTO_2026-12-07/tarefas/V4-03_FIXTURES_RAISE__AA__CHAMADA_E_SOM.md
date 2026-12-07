# V4-03 - Fixtures Raise, AA, chamada e som

**Responsavel:** agente A2. **Esforco solicitado:** MEDIUM. **Depende de:** V4-00.

## Objetivo

Produzir estado simulado controlado de coluna AA, Surface de placeholder rotulada SIMULADO, chamada/re, fonte FM/BT, Raise antigo/ausente, sem tocar AOA USB real.

## Escopo e arquivos

**Escopo:** Eval e androidTest AA/Raise/audio.

**Arquivos/limites de edicao:** android/app/src/androidTest/; android/app/src/test/; adapters de simulacao de teste; NAO AaEngineService de producao salvo bug demonstrado.

## Verificacao obrigatoria

teste de isolamento e reset singleton; navega AA minimized/full/split; fixtures fonte e estado.

## Criterio de aceite

UI-03/04/14/15/16/18/19 reproduziveis; nunca reportar video/touch real como aprovado; chamada e re isoladas; sem alterar `NwdTxGuard`.

## Evidencia a entregar

docs/plans/v4/V4-03_AA_RAISE_FIXTURES.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
