> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Inicializacao, resistencia a falhas, versao e NWD fallback

### Inicio
BootService 308OS aguarda o MCU, GOC, AudioNWD e CAN conforme disponibilidade real. A Home pode subir enquanto BT falha, com diagnostico de degradacao; sem tela preta por aguardas indefinidas. `NativeAudioBootCoordinator` aguarda reset de NWD (race conhecida) antes de restaurar perfil, com assinatura de boot e leitura de volta. Nao restaurar no meio de chamada/re.

### Backend NWD
Ocultar UI de som OEM do fluxo principal; manter `com.nwd.audioset` e servicos NWD para radio, BT HFP, CAN, power, re. `docs/firmware/NWD_DEPENDENCY_GRAPH.md` + `docs/rom09/NWD_RUNTIME_DEPENDENCIES.md` definem dependencias. Remocao de APK so depois de comprovar no carro, fora do primeiro 1.0.0.

### Autoreparacao limitada
Gravar ultimo boot completo, crash, ultima restauracao audio e estado GOC em BlackBox. Se 308OS crashar tres vezes ao iniciar, ativar modo simplificado/fallback manual de launcher; nao entrar em loop matando daemon. Mostrar tela 'Diagnostico de inicializacao' com botoes Exportar e Abrir menu NWD quando Shell estiver acessivel.

### Energia
ACC OFF sela grava dados de viagem, evita loops e detem capture; ACC ON reinicia coletor com rodizio. Re/camera de origem NWD continuam prioritarias. Nao mudar inicializadores do sistema e privilegiados sem necessidade.
