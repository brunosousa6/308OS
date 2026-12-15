> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Raio-X da viagem (função de produto)

### Usar o que existe
`MyTripService`, `MyTripRecorder`, `TripStats`, `TripNowSource`, `TripRaiseDelta`, `DailyEconomy`, `EcoWeekly`, DTC/VehicleAlerts. Criar derivador offline sobre amostras, nunca alterar gravacao principal ou custo antigo.

### Visao
Timeline por distancia e tempo; segmentos [partida/urbano/estrada/marcha lenta/sinal perdido] com regras explicitas; consumo estimado vs OEM, ganho/perda ECO relativo ao proprio historico, velocidade media, pausas e trechos mais caros. Mostre cobertura `% OEM` e `% estimada` por km e litros, nao um unico numero confiante sem lastro.

### Dados
`trip_id`, `sample_at_mono`, `km_delta`, `liters_est`, `liters_oem_delta`, `speed_source`, `speed_quality`, `rpm`, `coolant_temp`, `idle`, `acc`, `confidence`, `source_age`. Reduzir armazenamento: amostrar 1Hz enquanto em movimento e compactar intervalos iguais; preservar trip fechada com historico versionado. Caso dados ausentes, grafico gaps (nao reta interpolada falsa).

### Features
'Deus do trajeto' NAO: implementar `Resumo automatico`, 'Onde gastei mais?', 'Tempo parado', 'Alerta motor aquecido' quando leitura. `Comparar com a semana` com `DailyEconomy` ajustado a km/padrao, nao confundir clima/rota. Exportar CSV/JSON sem geolocalizacao por padrao. Calibracao usa Trip A, mas nunca duplica consumo em janelas.

### UI
Botao na tela Viagens -> Raio-X, 3 areas em 1024x600: KPI/timeline/grafico filtros. Toque na barra mostra evidencias de fonte/idade e efeito na economia. Evitar graficos pesados e redraw em cada callback; 10Hz no max so animacao, graficos dados 1Hz ou ao abrir.

### Gates
Viagem <2km, reboot no meio, perda OBD 5min, Trip A reset inesperado, sem consumo/sem temperatura, tanque nao conhecido, fuso, dias cruzados, apagar viagem e preservar agregados. Fonte e qualidades consistentes entre Home e Raio-X.
