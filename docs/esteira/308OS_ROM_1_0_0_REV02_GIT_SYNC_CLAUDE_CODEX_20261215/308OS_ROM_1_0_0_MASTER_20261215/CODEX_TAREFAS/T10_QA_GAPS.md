# T10_QA_GAPS — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6-luna`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** somente testes e fixtures; sem codigo de producao. **Dependencias:** T02 a T09 integrados para suites alvo. **Tarefas do master:** QA-01..10.

## Objetivo de CODIGO (nao plano)
Mapear o que ja testam `tests/test_rom09_*`, `AudioUndoTest`, `TripCalibrationSamplerTest`, `TripAResetCoordinatorTest`, `KeyDebouncePolicyTest`. Criar SOMENTE testes que faltam: integracao 1.0, duplicidades 40 press, rollback audio, PII blackbox, schema/campos sem inventar CAN. Nao duplicar testes ROM09 com nomes novos.

## Aceite observavel
Resultado legivel por dominio e `git diff --check`; nenhum suite altera carro ou dados proprietarios.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
