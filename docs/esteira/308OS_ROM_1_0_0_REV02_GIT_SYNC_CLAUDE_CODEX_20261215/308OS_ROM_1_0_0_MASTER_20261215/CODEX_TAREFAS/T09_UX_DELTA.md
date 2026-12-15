# T09_UX_DELTA — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** novas telas WheelControlScreen, BlackBoxScreen, TripXrayScreen e ElectricHealthScreen; navegacao UI por lock. **Dependencias:** T03, T05, T08 integrados; aguardar schemas. **Tarefas do master:** UX-01, UX-02, UX-06..12, CAN-18/20.

## Objetivo de CODIGO (nao plano)
Criar telas que FALTAM; nao recriar Home, Cockpit V3, 308 Audio e Conexoes. Reutilizar Componentes UI/View existentes e `DriveMode`; telas rolaveis 1024x600 e fallback 800x480. Wheel com 3 abas e Learn assistido; BlackBox com timeline/export; Trip Xray com fontes/qualidade; bateria so mostrar LIVE/STALE/UNSUPPORTED quando tensao validada. Nao ativar menus de TX CAN pendentes.

## Aceite observavel
AVD rotas/clicks de 1024x600 e 800x480, prints de no cut, sem travar ré.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
