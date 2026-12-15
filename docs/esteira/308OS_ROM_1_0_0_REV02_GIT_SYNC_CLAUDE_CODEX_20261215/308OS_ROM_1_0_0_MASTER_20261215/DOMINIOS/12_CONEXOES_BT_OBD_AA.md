> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# 308OS Conexoes — console de vinculos

### Ponto de partida
Existem `screens/BluetoothScreen.java`, `connections/ConnectionsViewModel`, `ConnectionDashboardFeed`, `ConnectionDashboardPresenter`, `SafeActionGate`, `media/BtPresence`, `BtDevicePrefs` e `ObdLink`/GOC. Nao iniciar outro gerenciador sem integrar os estados existentes.

### Contrato de estado
Roles `PHONE_HFP`, `PHONE_A2DP`, `AA_USB`, `OBD_SPP`, `BT_OTHER`. Cada linha tem `paired`, `transportConnected`, `serviceAlive`, `lastUsefulDataAgeMs`, `lastError`, `sessionId`, `quality`, `availableActions`. Exemplo: OBD link Bluetooth=CONNECTED, socket=STUCK, ECU=NO_PID; nao pintar verde integral.

### Comandos permitidos
UI permite abrir pareamento (se a chamada ao backend NWD confirmada), conectar/desconectar ROLE selecionada, tentar diagnostico, obter logs. `disconnect(role)` por identificador validado, nunca desconectar SPP generico ou derrubar `gocsdk` durante chamada. Para AA USB, seguir `EmbeddedAaProjection`/`AaModeController`, nao tocar BT se AA foi aberto via cabo.

### UX
Painel topo: Celular, OBD, AA com chips verdadeiros. Lado esquerdo: lista pareados e perfis ativos. Centro: diagrama de transporte. Lado direito: log das ultimas conexoes + botao Exportar incidente. `PAIRING_NWD` com link OEM de contingencia ate Bluetooth nativo comprovado. Confirmar operacoes que interrompem musica/chamada, nao fechar tudo.

### Indicadores
Acerto em 5s apos reconexao; mensagem com causa especifica quando atrasado. Sem ping agressivo, sem loops rapidos de reconexao, backoff crescente. Substituir rótulo generico 'conectado' por status descritivo. Testes de permissoes API25 e listas vazias / dispositivos renomeados.
