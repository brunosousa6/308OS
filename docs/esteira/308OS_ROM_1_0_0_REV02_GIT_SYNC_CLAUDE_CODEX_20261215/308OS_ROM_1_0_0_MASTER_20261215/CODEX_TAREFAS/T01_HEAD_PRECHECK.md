# T01_HEAD_PRECHECK — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6-luna`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** PRECHECK / docs/releases/1.0.0/BASELINE.md somente. **Dependencias:** Sem dependencia. **Tarefas do master:** BASE-01, BASE-02, BASE-03, QA-11.

## Objetivo de CODIGO (nao plano)
Comparar main remota, SHA atual, worktree, logs, `CI`, e os 148 estados em 06_BACKLOG_MASTER.csv. Reportar itens REAPROVEITAR que evoluiram. Nao alterar codigo, contratos, ROM nem baselines ate Claude confirmar. Nao assumir que status antigo seja HEAD. Saida: 12-30 linhas com diffs e SHA.

## Aceite observavel
`git status`, `git rev-parse`, `git log`, `rg` + provas de diff, sem commits.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
