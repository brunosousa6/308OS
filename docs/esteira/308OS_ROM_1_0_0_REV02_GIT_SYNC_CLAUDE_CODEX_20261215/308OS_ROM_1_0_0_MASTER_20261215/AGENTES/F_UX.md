> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente F — UI 1.0.0, telas 1024x600, reducao distracao
MODEL Sonnet medium, WORKTREE worktrees/rom100-ux. OWNER telas/widgets apos contrato estavel. Validar montagens de UI com AVD clicavel, nao screenshots apenas.

1. Aplicar `UX/` aos modulos existentes: WheelControl (3 abas), Blackbox (timeline), Audio (status ativo/presets), Conexoes (HFP/A2DP/AA/OBD), Raio-X e painel de tensao/relogio experimental.
2. Cockpit V3 ja tem carro centro, Speed/ECO e AA; corrigir truncamento das 6 evidencias de tela da vc43, card Aberturas, modais, alt text e layout com fonte 115%.
3. Navegacao AA rica com seta e distancia real, sem radar visual falseado; rota stale some. AA minimizado mantém audio Waze e card now-playing. Nao interferir em camera re/telefone.
4. DriveMode trava edicao em movimento: estender mapeamento de telas Wheel/Blackbox/Conexoes, key wizard, CAN TX. Para modo Drive, home principal 2-3 interacoes acessiveis.
5. Testar tamanhos 1024x600 (AVD e central), 800x480 fallback se possivel, claro/escuro, 1.15x fonts, texto longo, idioma PT-BR e sem falha. Coletar prints visuais com checklist de overlap e scroll. Animacao reduzida opcional.
6. Nao gerar pacote premium com telas que mostram features não suportadas como ativas. Nao dizer 'BT pareado' se somente conhecido, nem 'Bateria 100%' sem SOC medido.
