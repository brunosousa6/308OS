# T04_WHEEL_AA_BRIDGE — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `medium` (se disponivel na conta). **Owner exclusivo:** android/aaengine/ e AIDL correspondente; projection/ (via lock Claude). **Dependencias:** T03 compilado + contrato datado do evento. **Tarefas do master:** WH-09..15, QA-02.

## Objetivo de CODIGO (nao plano)
Estender AIDL APPEND-ONLY e adapter de AA; reusar `KeyDebouncePolicy.kt`, `MediaKeyRoutingPolicy.kt` e engine AA existente. Evitar segundo controle remoto, manter client legado e comportamento NWD original. Nunca trocar volume OEM pelo AA sem prova do owner. Entregar adapter com testes de compatibilidade e logs.

## Aceite observavel
Build `:aaengine:testDebugUnitTest` + testes de compatibilidade AIDL e replay de 2 toques distintos.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
