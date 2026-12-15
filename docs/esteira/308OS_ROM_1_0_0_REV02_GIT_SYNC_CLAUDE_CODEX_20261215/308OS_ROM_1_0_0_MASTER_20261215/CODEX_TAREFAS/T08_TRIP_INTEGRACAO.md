# T08_TRIP_INTEGRACAO — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `medium` (se disponivel na conta). **Owner exclusivo:** somente vehicle/ (fora de command TX), CalibrationPanel e testes da area. **Dependencias:** T01; sem T06 concorrente em vehicle/. **Tarefas do master:** CAN-05, CAN-08..10, CAN-19.

## Objetivo de CODIGO (nao plano)
Conectar `TripCalibrationSampler` e `TripCalibrationMath` existentes a trip REAL e `FuelMeter`, atualizar ledger e UI quando houver janela valida, nao exibir candidato ficticio. Manter TripB e MyTrip historicos, idle liters sem km, lacunas/qualidade. `TripAResetCoordinator` ja existe com Transport nulo; reset CAN permanece off. No modelo futuro Raio-X expor dados tipados para UI.

## Aceite observavel
Tests TripCalibrationMath/Sampler/TripRaiseDelta; preservacao de historico e comportamento sem 0x34.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
