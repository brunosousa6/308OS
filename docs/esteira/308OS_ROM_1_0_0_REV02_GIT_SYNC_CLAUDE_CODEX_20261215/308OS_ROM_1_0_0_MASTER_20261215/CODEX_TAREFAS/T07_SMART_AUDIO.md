# T07_SMART_AUDIO — Executor Codex, supervisionado pelo Claude

**Modelo sugerido:** `gpt-6.2-sol`; **esforco:** `low` (se disponivel na conta). **Owner exclusivo:** somente android/app/src/main/java/br/os308/shell/audio/; media/ somente apos lock Claude. **Dependencias:** T01; reusar Audio Undo e TX7 existentes. **Tarefas do master:** AU-03..05, AU-08, AU-11..14, AU-16.

## Objetivo de CODIGO (nao plano)
Implementar coordenador Smart Audio de volume compensado por velocidade com owner unico; respeito global EQ NWD x DSP apenas AA/player; ramp/histerese e ajuste manual redefinindo baseline, suspende em ré/telefonema; evitar segundo aplicador de EQ/boot. Nao recriar `AudioProfileStore`, `SaveProfileCoordinator`, `NativeAudioActiveRead`, `NativeAudioBootCoordinator` ou 308 Audio UI. Se testes provarem gap transacional, propor patch minimo separado.

## Aceite observavel
Testar 0/5/20/80 km/h, chamada, ré, troca de fonte, ajuste manual, DSP unsupported; testes existentes continuam verdes.

## Retorno ao Claude
- Status `JA_EXISTE` com caminho/commit/funcao se nao for necessaria a implementacao.
- Ou status `IMPLEMENTADO` + lista de arquivos e provas de teste (comandos/exit status); `BLOQUEADO` se faltar dado real, sem inventar.
- Indicar risco de regressao/caminho congelado, conservar QA base e retornar diff breve.

## Restricoes obrigatorias
- Este cartao NAO autoriza recriar uma funcionalidade existente; antes de qualquer write, provar necessidade com caminho, grep e teste falhando.
- Nao editar arquivos fora do ownership; sem commits, push, reset, ADB, flash, scripts que escrevam particoes, segredos ou dados locais de veiculo.
- Claude recebe diff, resultados e pendencias; se detectar implementacao nova no Git, cancelar tarefa sem gastar tokens.
