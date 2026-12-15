> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Referencia OEM: Trip A, consumo instantaneo e Speed Density

### Base real
Quadros Raise `0x34` Trip A e `0x35` Trip B contem consumo medio L/100km (u16/10), velocidade media e distancia inteira; verificacao de campo `docs/research/RAISE_CAPTURE_ANALYSIS.md`, `CAMPO_20261210_ROM08_CAN.md`. Quadros `0x33` instantaneo/autonomia estao no protocolo, mas **sem amostra fisica valida suficiente**. Consulta FD 04 8F 34 C7 apenas pede Trip A, NAO zera.

### Implementacao
Estender `vehicle/TripRaiseDelta.java` e `CalibrationLedger.java` com `[NOVO] vehicle/OemConsumptionCalibrator.java`, `TripReferenceSession.java`, `OemFuelQuality.java`; usar delta de litros de 2 snapshots: `Ltrip=kmTrip*L100/100`, `litrosOEMdelta=LtripFim-LtripInicio`, `litrosBASEdelta=modeloAcumuladoFim-modeloAcumuladoInicio`. Fator=litrosOEMdelta/litrosBASEdelta; tratar como estimador por janela, nao calibracao absoluta por abastecimento. Preservar MIN_KM>=5 e limite de arredondamento `TripRaiseDelta.errorL` e a confiabilidade do intervalo. Usar varias janelas validas, mediana ou weighted mean robusta, descartar outliers e nao gravar se cobertura pequena.

### Qualidade e contabilidade
Armazenar `{source=OEM_TRIP_A_DELTA, first/last,time,tripKM,ownKM,litersOEM,litersBase,errorLimit,factor,confidence,version}` e mostrar `provisorio/validado`; nunca usar RPM isolado para dizer litros reais. Nao calibrar durante marcha lenta so pelo consumo medio cumulativo de uma viagem de 0km; preservar horas de motor/corte. Nao contar os litros OEM mais SpeedDensity nos mesmos km duas vezes. Dados vazios = nenhuma calibracao.

### UX
Tela `Raio-X` e `Consumo`: selo 'OEM do painel' x 'Modelo calibrado', botao 'Comparar com Trip A', grafico linha km, tabela de janelas, 'Ajustar estimativa' somente quando qualificado. Historico antigo mantem fator original versionado; conversao/recalculo exige pedido expresso.

### Tests
Reset no meio da janela, km acumulado grande com delta curto, parada longa, timestamps distintos, lacuna bluetooth, km vs painel divergente, TripB diferente, 0x33 sem dado, modelo 0 litro, div0 e Inf. Referencia com codigo puro `CODIGO_REFERENCIA/java/OemFuelWindow308.java`.
