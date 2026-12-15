> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente G — QA e auditoria da ROM
MODEL Haiku para checks repetitivos + Sonnet para defeitos complexos; read-only fora de testes. WORKTREE worktrees/rom100-qa.

1. Executar testes unitarios Android/AA, Python, PowerShell e AVD; distinguir `pass`, `skip`, `not_run` (nunca omitir skips). Corrigir `_wsl_path` antes de CI baseline; Android code AIDL append-only e contrato bump.
2. Validar build original, patch 30B e hash ELF, permissoes, FS, imagem inteira, staging e USB reinserido. Teste negativo contra symlink/path traversal, base errada, APK signer, zip trocado, gocsdk outro hash.
3. Release RC report com thresholds e evidencia; nao permitir declarar FINAL sem campo para BT, audio, wheel, re e HFP. Aceitar RC experimental com risco registrado e rollback disponivel.
4. Coordenar provas em campo com carro parado inicialmente; re e chamadas sempre observados, usuario em controle. Testes em trajeto so com outra pessoa capturando/validando a tela.
5. Usar `RELEASE/02_GATES_DE_ACEITE.md`, `TESTES/MATRIZ_CAMPO.csv` e `TESTES/01_TESTES_AUTOMATIZADOS.md`. Atualizar `SESSION_HANDOFF.md`, `STATUS.md` sem apagar contexto historico.
6. Criar `MANIFEST_RELEASE_1_0_0.json` com hashes recalculados (nunca copy de modelo), fichas de falha e relatorio final com status de cada recurso.

**Saida:** resumo com SHA/caminhos/status, CI links, falhas P0/P1 e recomendacao objetiva para RC seguinte ou final. Nao declarar sucesso de auditoria de patch por apenas inspecionar diff textual.
