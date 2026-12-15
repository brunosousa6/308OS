# T06_BLACKBOX_HOOKS — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** somente connections/ e adaptadores read-only previamente alocados por Claude. **Dependencias:** T05 integrado; Claude reserva slot exclusivo para cada produtor. **Tarefas do master:** BOX-07..10, BOX-16, BT-06.

## Objetivo de CODIGO (nao plano)
Ligar recorder de incidente a SPP_STALE, reboot/audio fail, wheel event, CAN/OBD age e intents guardados; event bus limitado e assíncrono. Nao tocar `gocsdk` nem enviar CAN nem mudar politica de audio. Se hooks exigirem `media/` ou `vehicle/` fora do escopo, propor diff separado para Claude integrar fora da simultaneidade.

## Aceite observavel
Teste integracao causality/timestamps; nenhum bloqueio thread CAN/AA; logs com MAC mascarado.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
