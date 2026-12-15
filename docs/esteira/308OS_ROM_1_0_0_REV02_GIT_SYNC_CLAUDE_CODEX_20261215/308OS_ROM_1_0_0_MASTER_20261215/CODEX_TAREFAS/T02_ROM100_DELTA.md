# T02_ROM100_DELTA — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `medium` (se disponivel na conta). **Owner exclusivo:** somente rom/ wrappers 1.0, overlay100/, tests/test_rom100* (NOVOS). **Dependencias:** T01 + verificacao local da base e approval existentes. **Tarefas do master:** FW-05..06, FW-13..18, FW-20..21.

## Objetivo de CODIGO (nao plano)
Criar camada 1.0 REUSANDO `rom/nativeexp_approval.py`, `rom/make_recipe_09.py`, `rom/recipe_guard_09.py`, `rom/build_09.sh`, `rom/ota/stage_09.py`. Nao alterar os 30 bytes da janela nem hardcode hash em segunda fonte; original SHA comprovado por script ja existente; build e staging isolados para 1.0; negativos 0.9 continuam. Nao reimplementar inject.sh. Preparar `make_recipe_100.py`, `build_100.sh`, `ota/stage_100.py` SOMENTE se nao puder parametrizar 0.9 com segurança. Sem firmware local: implementar guardas/testes mock e marcar falta de imagem.

## Aceite observavel
Testes recipe/negative 0.9 e delta 1.0; sem binarios originais -> nao declarar build real.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
