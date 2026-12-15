> **REV02 — leitura subordinada ao Git HEAD dc2b3e36:** Codigo 0.9 nativeexp (patch, inject, staging), 308 Audio (Undo/TX7), TripCalibrationMath/Sampler e tela Conexoes ja existem. NAO seguir instrucoes de reimplementacao dessas partes. Resolver so os deltas listados em `06_BACKLOG_EXECUTAVEL.csv`; o Claude pode usar Codex conforme `07_CLAUDE_CODEX_EXECUCAO.md`.

# Arquitetura 308OS 1.0.0

## Modelo por camadas
`UX Cockpit / Audio / Conexoes / Wheel / Trips / Diagnosticos` -> `orquestrador Shell` -> `interfaces tipadas` -> `308OS service bridges (AA, NWD, vehicle)` -> `NWD backend/MCU/CAIXA Raise/Bluetooth XR829`.

### Donos unicos
- WheelKey: `WheelEventNormalizer` recebe inputs NWD e AA e gera `PhysicalPress`; `WheelRouteCoordinator` atribui um unico destino por fonte/acao. NWD so mantem seus controles originais quando e a dona; um sink AA nao repete acoes que o AVRCP ja executou.
- Audio: `308AudioCoordinator` (novo) delega NWD `NwdMediaControl` via guarda, e DSP AA/player pelo pipeline original. Som global NWD nao tem perfis independentes por fonte; Smart Audio apenas escolhe transicao usando capacidade real da fonte.
- BT: `ConnectionDashboardFeed` e `ConnectionManager` falam com GOC/NWD controlada, sem dois stacks BT concorrentes. Daemon patchado gerencia SPP corretamente. Sem scanner Bluetooth 'Android puro' presumido.
- Trips: `TripRecorder` preserva evento bruto, `TripRaiseDelta` entrega janelas OEM e `CalibrationLedger` guarda fator derivado, com versao. Auto Trip A reset e recurso condicionado a comando confirmado.
- Blackbox: `EventRecorder` recebe eventos NORMALIZADOS. Nunca interceptar/alterar CAN, SPP ou Audio no caminho critico; queue com descarte controlado, nunca bloqueia leitura.
- ROM builder: so escreve copia de `system.img`; uso de `debugfs` com readback interno da imagem; staging entrega prova separada de backup e restauracao.

## Energia e tempo
Toda informacao tem `monoMs` para ordenacao + `wallMs` para exibir data. Dado de velocidade/hodometro/tenSao/consumo deve carregar idade, origem, `LIVE/STALE/UNAVAILABLE`. ACC OFF sela viagem e encerra captura. Reboot pode interromper fluxo: journal recupera estado, mas nao cria viagem falsa. Chamada/re suspendem AA e ajustes automaticos, sem interromper camera.

## Estados de operacao da ROM
`BOOTING` -> `NWD_READY` -> `SHELL_READY` -> `DRIVING`/`PARKED`; `SUSPENDED_REVERSE` e `SUSPENDED_CALL` tem prioridade. `DEGRADED_BT`, `DEGRADED_CAN`, `DEGRADED_AUDIO` nao derrubam Home. `RECOVERY_REQUIRED` exibe instrucoes de diagnostico na proxima inicializacao bem-sucedida.

## Independencia NWD incremental
Substituir INTERFACES da NWD (som/radio/BT/menu) pelo 308OS; preservar SERVICOS que implementam hardware e protocolos. Apps OEM nao essenciais podem ficar ocultos no launcher, nao removidos do system no primeiro 1.0.0. Manter botao 'Modo de recuperacao / Abrir NWD' em Configuracoes avancadas. Documentar package names e dependencias antes de mudar manifest.
