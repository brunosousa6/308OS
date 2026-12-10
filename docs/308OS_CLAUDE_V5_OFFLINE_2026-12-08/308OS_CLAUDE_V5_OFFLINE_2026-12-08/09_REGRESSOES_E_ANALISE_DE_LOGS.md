# V5-D01/D02/D03 — investigação offline das pendências de campo

## Fonte de evidência

Somente relatórios públicos em `docs/plans/v4/RELATORIO_FINAL.md` e logs locais presentes em `diagnostics/` no PC. Não afirmar que estes logs estão no Git; verificar existência antes de ler e não publicar conteúdo pessoal. `log-analyzer` Haiku coleta trechos, `android-developer` Sonnet investiga a causa comprovada. Se logs faltam, criar testes sintéticos para hipóteses e registrar sem evidência física adicional.

## D01 — `run-as corrupt installation` e relaunch

No campo vc27, `run-as br.os308.shell` falhou com `corrupt installation`. Antes houve exceção `ContextImpl.createActivityContext` durante relaunch tentando anexar caminho `br.os308.shell-2` antigo versus `br.os308.shell-1` indicado pelo Package Manager. **Relação causal é hipótese, não fato.**

- Localizar chamadas de `MainActivity` e caminhos de package/context; examinar logs locais com timestamp e versão.
- Construir cenários offline para troca de pacote, reinstalação simulada e recreation, se reproduzíveis no AVD.
- Não editar banco real, alterar uid, `pm uninstall`, limpar dados, atualizar pacote nem manipular diretórios físicos.
- Entregar árvore de hipóteses, testes que as excluem e instruções de **leitura** para próxima visita, sem executar.

## D02 — OBD da vc27

Uma conexão de 432,3 s baseline falhou: primeiro DATA 23,2 s (meta <=20 s), maior lacuna de RPM 79,2 s (meta <=30 s), 5 reinits (meta <=1), `NO DATA`, `no_ecu` e prompt dessincronizado. Somente uma de três conexões elegíveis para repetibilidade. **Não confundir essa versão com vc31, que não foi medida.**

- Reexecutar `tools/obd_goals.py` em fixtures/replay ou logs locais *se disponíveis*; identificar estágio (GOC SPP, RFCOMM, handshake ELM, PID, ECU, scheduler).
- Testar cancelamento, backoff, reconexão e timeouts em simulação com clocks determinísticos.
- Não ativar perfis LOW_LOAD/fixed protocol sem prova; estão desligados por design. Não ligar TX CAN/ADR-018.
- Não produzir narrativa de "OBD resolvido no carro" sem novas medidas.

## D03 — Android Auto, áudio e CAN/viagens

- Eval vc31: AA, OBD, rádio, EQ, vídeo, microfone e touch de telefone real **não testados** devido à concorrência com launcher vc27 e recursos globais.
- No campo vc27: áudio AA teve 4 xruns na amostra e vídeo 0 no contador observado — isso sozinho **não** prova falha de vídeo.
- Verificar testes existentes de suspensão por chamada/ré, PCM, modo AA, split e motorização, sem retrabalho desnecessário.
- Divergência anterior 92,1 km viagem local vs 68 km Trip A tem causa **indeterminada**. Criar roteiro para coleta sincronizada futura e testes de envelhecimento CAN/OBD com replay. Não afirmar erro de cálculo no código sem reproduzir.

## Aceite

Relatórios `docs/plans/v5/` por hipótese com: origem (SIMULADA / LOG ANTIGO / NÃO VALIDADO), versão, arquivo/linha, teste dirigdo, resultado, impacto, necessidade de próxima visita. Correções de código apenas diante de falha reproduzida; revisão independente e testes dirigidos associados.
