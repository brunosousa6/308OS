> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Radio/FM, midia, chamadas e atalhos unificados

### Fonte existente
`RadioScreen.java` e frontend NWD; backend `NwdMediaControl`/`NwdRadioCommands`, `MediaHub`, `MediaCommandRouter`, `EmbeddedAaProjection`; preservar sintonia FM, presets, busca, banda e audio NWD. Nao criar um player segundo para o FM.

### Proposta
Uma barra de fonte `AA / Bluetooth / Radio FM / Arquivos` com estado real; ao sair de AA e entrar FM, nao enviar comando de play ao telefone. Ao voltar, manter ultima faixa e sessão apenas se real. `MEDIA_BUTTON` do kernel pode interferir: Wheel owner monitora e decide duplicacao. Volume por fonte depende de Smart Audio, nao enviar mais de um comando para controles nativos.

### Nice-to-have
Favoritos FM com nome customizado ja existentes; adicionar indicador de RDS somente se backend publica nome real, sem consultar internet para inferir estacao. Ao desligar ACC, gravar fonte desejada do 308OS sem competir com SourceMgr da NWD. Retomar fonte com prioridade chamada/re.

### Casos negativos
FM sem frequencia, sem antena, radio service morto (mostrar Reiniciar servico, nao matar pacote), transferencia BT->AA, AA sem capa, chamada interrompe mudanca, dois comandos volante consecutivos.
