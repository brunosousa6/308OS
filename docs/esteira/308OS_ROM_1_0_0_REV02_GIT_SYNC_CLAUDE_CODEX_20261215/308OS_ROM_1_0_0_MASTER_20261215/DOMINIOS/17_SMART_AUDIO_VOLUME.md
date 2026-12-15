> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# 308 Smart Audio — volume por velocidade e por fonte

### Reaproveitar existente
`android/aaengine/.../location/SpeedVolumePolicy.kt` ja possui OFF/LOW/HIGH, histerese 5km/h, ganho em passos a cada 30 ou 20km/h. `SpeedVolume.kt` usa GPS e altera volume do telefone/stream. Integrar em um unico coordenador de Audio no Shell, **nao habilitar duas malhas independentes ao mesmo tempo**.

### Politica
Fazer `SpeedCompensationController` com `source`, `speedValue`, `speedAge`, `userManualChange`, `reverse`, `call`, `AA`, `mcuVolume`, `mcuBtVolume`, `streamVolume`. Um unico alvo por fonte. Ao trocar fonte, subtrair offset aplicado na fonte anterior quando for seguro e reavaliar. Em chamada/re/velocidade vencida congelar/retirar offset conforme caso, sem elevar sozinho. Alteracao manual do usuario redefine baseline do volume, nao gera 'luta' com o compensador.

### Parametros sugeridos, nao comprovados no carro
OFF=0. LOW=um passo por 30km/h, max3. HIGH=um passo por 20km/h, max5; histerese 5km/h. Limitar rampa a 1 passo por evento e min 2s por passo para evitar bombeamento. Em Android Auto, consultar sessao e ativo com prioridade. Volume max NWD 40 conforme `NWD_AUDIO_KEYS_CONTRACT.md`; permitir faixa do usuario abaixo desse max.

### Tratamento por fonte
AA_PCM: usar stream correto ou volume telefone quando explicitamente configurado. LOCAL: AudioManager stream ou ganho DSP. FM/BT NWD: caminho de volume nativo so se comprovado, senao manter nivel atual e mostrar recurso indisponivel. HFP: nunca tocar ganho de chamada com Smart Audio. Se nao houver velocidade CAN/OBD/GPS FRESH nao alterar volume.

### Testes
Simular acelera/para, variacao ±2km/h ao redor dos limiares, alternancia AA->FM->BT com offset zero, controle manual, chamada, marcha re, sinal stale, ACC OFF, reconexao, volume saturado. Sem clipping, sem loop de controle nem volume +5 repentino. Codigo de referencia em `CODIGO_REFERENCIA/java/SmartVolumePolicy308.java`.
