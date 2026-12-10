# MOTOR DE VIAGENS E CUSTOS — ESPECIFICACAO DE IMPLEMENTACAO

## Experiencia Home 1024x600
Mantendo Peugeot hero e dock do Cockpit V2 original, exibir na primeira tela bloco **DESDE A PARTIDA**: `Media 11,2 km/L` (ou `8,9 L/100km` configuravel), `Distancia 18,4 km`, `Gasto ~R$ 11,65`, `Tempo 00:32`, com etiqueta `Estimado/OBD/OEM`, frescor, preco selecionado. A media da viagem atual tem prioridade e nao se confunde com Trip A/B OEM, que pode ser acumulado por dias. Carregar dados sem mostrar zeros falsos.

## Inicio/fim da viagem
- Start por transicao comprovada RPM 0->>limiar (com debounce), ou sinal de motor ligado OEM quando validado; ACC sozinho cria sessao acessoria, nao consumo; permitir retomada se app reiniciar durante motor ativo. Definir corte por RPM desligado, ACC, timeout configuravel e persistir checkpoints atomicos. Incluir viagens curtas e paradas em semaforo; nao encerrar em stop-start ou perda breve do OBD.
- Relogio monotônico para intervalos, UTC e timezone para historico; tratar reboot, alteracao de horario e dados atrasados.
- Odometro de viagem por integral de velocidade valida (OBD/OEM com priorizacao e filtros) ou odometro OEM delta verificado; distancia de GPS opcional com permissao e origem. Distancia nunca integrada de valores repetidos stale.

## Combustivel consumido (hierarquia)
1. Medido OEM/ECU: vazao ou combustivel acumulado validado e calibrado, se encontrado; usar integracao temporal e detectar wrap/reset.
2. Fuel Rate SAE `015E` SOMENTE se realmente passar a ser suportado por outra ECU/interface; atualmente NAO anunciado.
3. Speed-density existente com MAP, RPM, IAT, cilindrada, VE e AFR por combustivel; calibrar contra abastecimentos e, quando possivel, Trip A/B; manter rotulo ESTIMADO e faixa de incerteza. Alternativas via tempo de injecao so se dados de bico e compensacoes forem confirmados.
4. Sem amostras confiaveis: litros e gasto `—`, nunca zero inventado; registrar cobertura.

**Formula**: `litros = sum(fuelRate_L_h * delta_t_s / 3600)` usando apenas amostras validas e teto de intervalo; `kmL = distancia_km/litros` quando litros > limiar; `L100 = 100*litros/distancia_km` quando distancia > limiar; `custo_BR = litros*preco_R_por_L`; `R_por_km = custo_BR / distancia_km`. Motor parado, consumindo, aumenta litros e custo sem aumentar quilometragem; instantaneo em km/L fica indisponivel no zero de velocidade, L/h permanece disponivel. Definir e testar arredondamento decimal apenas na UI.

## Precos e abastecimentos
- Config manual preco/litro gasolina e etanol, padrao `sem preco`; marcar origem `manual`, data e moeda BRL. Opcao perfil E27/E30/gasolina/etanol/mistura estimada com parametros configuraveis; nao usar como sensor.
- Registrar abastecimentos (data, litros, R$, odometro e tanque cheio ou parcial), opcao atualizar calibracao em janelas completas, corrigir estimativas FUTURAS e versionar coeficiente; nao alterar retroativamente sem indicar recalculo.
- Para mistura em tanque, modelo volumetrico por abastecimentos + tanque estimado, com margem de erro crescente, sem chamar valor `etanol medido`.

## Tela `Viagens e Custos`
Graficos: (1) km/L por viagem e media movel de 7/30 dias; (2) custo R$/viagem e agregado semanal/mensal; (3) distancia km/dia; (4) litros por periodo; (5) custo/km por viagem. Navegacao simples `Hoje | 7 dias | 30 dias | Tudo`, cartoes totais, lista ordenavel, detalhe por viagem com inicio/fim/duracao, mapa opcional apenas com GPS consentido, confianca, lacunas de sinal, parametros aplicados e comparacao OEM. Exportar CSV e opcional JSON; excluir viagem com confirmacao; filtros real/simulado separados.

## Persistencia e confiabilidade
SQLite Android (Room nao obrigatorio; evitar frameworks pesados API25 2GB), schema `trips`, `trip_samples` decimados, `fuel_prices`, `fillups`, `calibration`, `signal_provenance`, `trip_events`, indices por inicio; migracao sem apagar dados. Agregar em intervalos adaptativos para proteger armazenamento, nunca guardar todo OBD a 1Hz para sempre. Escrita assíncrona/serializada, sem travar UI. Sem upload/cloud obrigatorio; backup/export local.

## Testes criticos
Viagem sem motor, sem sinal, reset/reinicio, motor em marcha lenta 20 min, movimento com blackout de OBD, saltos de tempo, valores 0/negativos, custo com preco ausente, mudanca de combustivel/preco no meio da viagem, regioes/decimal pt-BR, agregados, migracao, replay real vs simulado, consumo vs Trip A/B, persistencia apos crash, cenario de tanque nao medido. Proibir `100% confianca` baseado somente em cobertura. Screenshots AVD com graficos legiveis na resolucao real.
