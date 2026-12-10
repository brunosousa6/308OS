# ORDEM DE EXECUCAO E DEFINICAO DE PRONTO

**Sprint 0**: atualizar estado da main, hash, confirmar testes e baseline AVD. Produzir matriz de sinais existente e identificar gaps. Criar branch de trabalho se necessario, sem reescrever historico.

**Sprint 1 — prioridade maxima**: engine de viagem, detecao de partida, persistencia, preco/abastecimento, calculos, testes deterministas; Home com consumo medio desde a partida e custo estimado, detalhes de proveniencia; graficos de viagens e custos, filtros, export. APK eval funcional 1024x600 sem depender de carro.

**Sprint 2 — descoberta**: clonar PSA-RE conforme licenca, casar T7/EC5 e firmware, analisar CAN buses, BSI, DIDs/LIDs, reanalisar dump NWD e frames Raise nao catalogados, importar DBC/YAML, construir catalogo com links e hashes, validar em fixture. Marcar cada descoberta `NAO_VERIFICADA` ate evidencia local.

**Sprint 3 — comandos de conforto**: especificar catalogo, UI funcional em simulador, testes negativos, politica e auditoria. Implementar pilotos individuais somente se G0-G5 completos e dono autorizar comando/ensaio concreto. Nunca depender de piloto para entregar UI.

**Sprint 4 — integracao/release**: completar Cockpit V2 original, testes de radio/AA/BT/re/camera/microfone, bateria/ram, export, migracoes; APK novo em pasta versao; ROM 0.6 ou superior apenas como candidato testado, backup/recovery e autorizacao antes do flash. ROM 0.5 continua preservada.

## Gates verificaveis
- Unitarios: viagem partida/off/restart, consumo integracao, freio parado, dados stale, custo/preco e migracao.
- Integração: origem OBD vs Raise vs estimativa; logs RAISE 0x33/34/35; observacao rx nao igual a sucesso de TX; memoria e render.
- UI: screenshot AVD no tema dia/noite, 1024x600 e legibilidade; graficos com escala e zero dados; reversibilidade de tema.
- CAN: nenhuma escrita ao vivo decorrente de testes automatizados; injecoes so no simulador; audit de cada frame e mock negativo.
- Produto: sem quedas de radio, AA, BT, volante, re/overlays; app pode restaurar estado e nao altera configuracao do carro ao iniciar.

## Relatorio final exigido
HEAD/SHA, features entregues, tabelas OBD/RAISE/PSA com evidencia e incerteza, amostra de viagem com precos explicitamente SINTETICA se simulada, screenshots reais AVD, testes executados, mem/CPU, cada comando com nivel e autorizacao, artefatos de APK e ROM com hashes, pendencias de campo, NEXT_TASK executavel. Nunca afirmar que foi testado no carro sem log daquela sessao.
