# Skills e ferramentas - adocao orientada a resultado

## Verificar antes de usar

- Skills locais sob `.claude/skills/` e equivalentes do Codex que forem expostas: `308os-session-recovery`, `308os-agent-orchestration`, `308os-token-efficiency`, `308os-android-legacy`, e outras pertinentes. **Nao supor que a interface do Codex carrega automaticamente skills do Claude.** Ler os arquivos encontrados e executar o workflow efetivamente suportado.
- RTK (Rust Token Killer): prefere consultas filtradas/compactas em logs grandes; nao perder logs brutos ou ocultar falhas. Se nao houver, `rg`, `git diff`, `--tests`, `--quiet` e arquivos de log.
- Graphify: pode indicar dependencias e raio de impacto antes de mudar `MainActivity`, `VehicleApi`, `TripPresenter`. Se nao houver no PATH, buscar classes diretamente, sem instalacao desnecessaria.
- Superpowers: usar planejamento TDD/revisao quando estiver **instalado e compativel**; no contrario, aplicar tests first e checklists sem anunciar skill como executada.
- Caveman: reduzir verbosidade sem perder evidencias; nao instalar por instalacao, nao deixar agente gastar tokens recitando plano.
- `Visual25Instrumentation` e `scripts/avd_rom_sim.ps1 -Capture` sao os meios priorizados; **nao e necessario adicionar novo framework** para iniciar V4.
- OpenATX/uiautomator2 ou Pixelmatch: pilotos OPCIONAIS so em emulador, mediante avaliacao de dependencias/seguranca. Nao instalar pacotes adicionais no carro. Pixelmatch apenas diferencial, nao aprovador visual.

## Disciplina de contexto

1. Recuperar `SESSION_HANDOFF`, V3-15, V3-13 e V3-02, sem reler 100 mil linhas de STATUS para cada agente.
2. Solicitar a cada agente ate 1 pagina de resumo e links para testes/logs.
3. Verificar mudancas com `git diff -- path` e buscar por `rg` antes de abrir arquivos inteiros.
4. Testar subset no loop de desenvolvimento; suite completa so em marco de integracao ou release.
5. Reaproveitar fixture existente em vez de refazer simulador; nao construir nova arquitetura de AA, NWD ou banco para 20 screenshots.
6. Manter total de subagentes simultaneos <=3. Modelo/esforco LOW para busca/relatorio, MEDIUM para implementacao, HIGH so em backup SQLite/revisao profunda.
7. Skills, modelos, horas e tokens declarados apenas se verificaveis; se faltarem, registrar como ausentes, nao inventar.
