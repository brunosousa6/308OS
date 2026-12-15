> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# 308OS Black Box — observabilidade embarcada

### Objetivo
Poder apertar 'Registrar falha' depois de um problema com OBD, Bluetooth, som, CAN, volante ou AA e receber pacote com 5 min anteriores + 1 min posteriores. Util tambem para ROM 1.0 de testes de campo sem notebook. Nao gravar audio/microfone, conversas, mensagens, contatos, MAC sem mascara nem video da camera por padrao.

### Arquitetura
`EventSources` -> `[NOVO] diagnostics/BlackBoxRecorder` (fila nao bloqueante, writer background) -> ring em memoria `max 4MiB` por eventos e segmentos curtos em `filesDir/blackbox` -> `EventTrigger` gera snapshot e manifest. Limites: 10MiB em disco em operacao normal, 30MiB para incidentes retidos, 10 incidentes (o menor limite prevalece). Eventos de alta frequencia sao amostrados, nunca log bruto CAN a 200Hz persistido permanentemente. Um comando de pedal/portas so com fonte e qualidade.

### Eventos de interesse
`APP_BOOT`, `NWD_READY`, `AA_CONNECTED`, `AUDIO_PROFILE_RESTORE`, `WHEEL_RAW`, `WHEEL_DECISION`, `CAN_RX`, `CAN_TX_APPROVED`, `ODD_PID_FRESH`, `SPP_CONNECTED`, `SPP_LOST`, `SPP_STALE`, `GOC_RESTART`, `DTC_NEW`, `TRIP_START`, `TRIP_RESET`, `TRIP_CALIBRATION`, `CAMERA_REVERSE`, `CALL_ACTIVE`. Campos minima: schema, eventId, monotonicMs, wallMs, sessionId, source, dataQuality, deviceHash, message, payload tipado; eventos duplicados sao agregados por contagem.

### Acionamento
Manual por Home/Conexoes/Diagnosticos; automatico por travamento SPP, erro gocsdk, sequencia de reboot, travamento de audio restaurado ou crash app. Ao acionamento, congelar ring com snapshot consistente; coletar 60s posteriores se app continuar vivo. Se morrer, produzir arquivo parcial com status `INTERRUPTED` no proximo boot (nao apagar).

### Integracao
Nunca chamar filesystem na thread de audio, de CAN ou AIDL. `VehicleApi`, `NwdTripLog`, `MediaHub`, `KeyEventReceiver`, `EmbeddedAaProjection`, `ConnectionDashboardFeed` publicam eventos pequenos; em caso de queue saturada descartar baixa prioridade, contar e informar no pacote. Ligar read-only com interfaces ou callbacks, sem duplicar I/O do hardware.

### Export
Nome `308OS_blackbox_<UTC>_<incident>.zip`, `manifest.json` SHA, `events.jsonl`, `env.json`, `release.json`, logs curtos filtrados quando permitidos. O usuario inicia export local e escolhe compartilhar; nunca upload remoto automatico. Botao 'Ver causa provavel' sumariza eventos e mostra diferenca entre `correlacao` e `causa comprovada`.

### Gates
Teste por componente, concorrencia, saturacao, boot parcial, disk-full, background 30min, nenhum vazamento, payload total limitado, export valido lido por Python. Referencia em `CODIGO_REFERENCIA/java/BlackBoxRing308.java` e `BlackBoxRing308SelfTest.java`.
