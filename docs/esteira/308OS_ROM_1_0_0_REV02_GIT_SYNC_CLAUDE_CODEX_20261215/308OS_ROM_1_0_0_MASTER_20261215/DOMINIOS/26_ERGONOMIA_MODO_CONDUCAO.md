> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Ergonomia e regras de uso dirigindo

`DriveMode.java` ja existe: acima de 8km/h ativa, abaixo de 3km/h por 4s sai; velocidade velha nao e parado. Usar em TODAS as novas telas.

- Dirigindo: nao exibir wizard de volante, teclado de som detalhado, pareamento BT, scroll de logs/BlackBox, envio CAN nem configuracoes de rede. Mostrar dados grandes, status simples, um unico botao de alerta.
- Parado: pode configurar Wheel/Audio/Conexoes, exportar incidentes, habilitar pilotos e ler logs. Para CAN TX/clock/reset TripA, velocidade LIVE, re confirmada inativa e acao explicita. Nao depender so de `ignition=false` inferida do app.
- Botoes >=48dp, texto legivel 1024x600, liso em font scale 1.15, sem toques minusculos. A camera re sempre sobrepoe e nao pode perder prioridade. Restringir animacao continua.
- A home e modo escuro de dia/noite coexistem. Quando velocidade de fonte conflitante, exibir `dados divergentes`, nao 'parado'.
- Feedback vibratorio somente se hardware comprovado e opt-in; som de alerta nao aumenta autonomamente volume durante chamada.

Gates: 10min navegacao ativa e toques de volante, re 10x, chamada durante menu, desconectar OBD, modo Drive automatico e tela 1024x600 sem scroll acidental.
