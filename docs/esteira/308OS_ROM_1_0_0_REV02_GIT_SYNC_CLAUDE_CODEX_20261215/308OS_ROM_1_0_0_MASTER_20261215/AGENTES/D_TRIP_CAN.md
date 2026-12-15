> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente D — Trip A calibracao, CAN experimentos, carro
MODEL Sonnet high, WORKTREE worktrees/rom100-trip. OWNER `vehicle/`, `vehicle/command/`, `screens/Trips/` quando livre e specs de clock/voltage. Coordena com E por event interface.

1. Reusar `NwdTripFrame`, `TripRaiseDelta`, `NwdTripQueryTransport`, `CalibrationLedger`, `FuelMeter`, `TripRepository`. A Trip A 0x34 campo confirmado; 0x33 instantaneo NAO; os 0x8F pedidos nao sao reset. Definir parser e quality actual/est stale, evitar assumir API de mistura/tanque.
2. Construir `OemConsumptionCalibrator` por delta de KM*L100/100 com base SpeedDensity do mesmo intervalo, MIN_KM >=5, erro arredondamento e limiar cobertura. Fator por livro versionado, UI de comparacao e seletor de fonte. Testar reset e perdas de dados.
3. Habilitar `NwdTripQueryTransport` opt-in com guarda tipado e orcamento de frame no BUS, quando caminho real disponivel; nao desabilitar `RealModeGate` global. Verificar `tx5` e interface NWD real, re e chamadas.
4. Investigar Trip A Reset capturando botao fisico na haste, RX/TX e status Trip B. Se encontro, montar `TripAResetCommand` de uma so execucao ao iniciar viagem parado com ack; senao fallback 'Zere pelo comando original'. Registre que nao existe TX valido para reset no momento.
5. Investigar clock superior via `0xA6` VARIANTE `no_keep`; perfil ativo `keep`, nunca trocar cartype; piloto com prova se apropriado.
6. Bateria: `0142 NO DATA` no baseline, investigar outras origens e multimetro; so exibir dado real depois da validacao. `RaioXTrip` derivar segmentos com qualidade; nao alterar valores historicos existentes.
7. Testar leitura de viagem/OBD com telefonia, ACC, camera, reset, sucessivos boots e backlog de dados. Relatorio com unidades, formulas, fontes, antes/depois e limites.

**DONT:** mandar `FD 04 8F 34 C7` como se zerasse Trip A; enviar frames empiricos em movimento; forcar mistura de combustivel inferida; subtrair litros OEM e modelo incorretamente.
