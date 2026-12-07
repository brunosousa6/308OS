# V4-08 - Regressoes CAN e combustivel/MyTrip

**Responsavel:** agente A5. **Esforco solicitado:** MEDIUM. **Depende de:** V4-00.

## Objetivo

Provar velocidade constante, replay de cache, fallback valido/ausente, cauda E11, legado e estimativa, distancia de 92.1 vs 68 como hipotese nao como causa.

## Escopo e arquivos

**Escopo:** Lógica NwdCarMerger, TripPresenter, MyTrip, testes.

**Arquivos/limites de edicao:** android/app/src/test/.../NwdSpeedEvidenceTest.java; NwdSignalAgeTest; TripPresenterTest; MyTrip tests; tools/canlat_report.py (leitura).

## Verificacao obrigatoria

testEvalDebugUnitTest filtrado; fixture em tempos controlados; dados repetidos e timestamps atrasados.

## Criterio de aceite

Sem renovacao falsa do CAN; nao zero em ausente; sem somar combustivel apos fim; dois eixos de qualidade corretos.

## Evidencia a entregar

docs/plans/v4/V4-08_CAN_VIAGEM.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
