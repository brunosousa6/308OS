# ROM 1.0.0 — pacote REVISAO GIT + Claude coordenador / Codex executor

**Data da auditoria:** 15/12/2026. **Git HEAD visto:** `dc2b3e36f48e4afa0b97939746c1b5f7712897bc`. Este ZIP contem plano e codigo de referencia; nao contem `system.img`, APK de release ou firmware original. A central, pelo ultimo registro de campo, esta com ROM 0.8 e APK vc50; estado atual deve ser reconfirmado por evidencia real. O Git ja esta em **vc52 0.16.0-alpha**, e isso NAO implica instalacao no veiculo.

## Leia ANTES de delegar
1. `00_AUDITORIA_GITHUB_20261215.md` — itens comprovadamente no repo e limites da verificacao.
2. `01_PROMPT_MESTRE_CLAUDE.md` — ordem de operacoes e criterios de continuaçao.
3. `06_BACKLOG_EXECUTAVEL.csv` — **unica fila de execucao**; `06_BACKLOG_MASTER.csv` fica como historico de 148 requisitos com estados.
4. `07_ORQUESTRACAO_AGENTES.md` e `07_CLAUDE_CODEX_EXECUCAO.md` — Claude orquestra, Codex executa em worktrees delimitadas.
5. `CODEX_TAREFAS/README.md` — cartoes por lote, com dependencias, modelos e paths.
6. `RELEASE/` e `TESTES/` — gates tecnico e de campo; `DOMINIOS/` e `UX/` sao especificacoes historicas subordinadas a auditoria.

## Regras duras de economia e de nao-deduplicacao
- **Antes de editar:** `git fetch`, `git status`, `git log -12`, `rg`, diff local; localizar classe, teste e funcionalidade. No status REAPROVEITAR, teste e use; nao mande Codex criar modulo equivalente.
- Claude coordena/integrador/revisor; Codex CLI pode alterar codigo em worktrees nas tarefas do pacote. **Dois executores de escrita no maximo**, com arquivos sem overlap; testes de analise com modelo mais barato.
- Prefira `gpt-6-luna` baixa razao para tarefas pequenas e `gpt-6.2-sol` baixa/media para integracoes; subir para modelo forte somente se houver falha reproduzivel ou decisao de alto risco. Primeiro verificar disponibilidade da conta Codex no PC.
- Fonte da verdade para firmware atual: `rom/nativeexp_approval.py` e pipeline 0.9 existente, nao `CODIGO_REFERENCIA/scripts/apply_gocsdk_dualpass.py` do pacote anterior.
- Campo, Recovery, firmware proprietario e ADB: **nao sao simulados nem instalados pelo ZIP**. Experimental permitido, mas somente com device/bytes verificados, gravacao controlada e rollback preparado.

## Foco do delta
Wheel Control real com 2 eventos para 2 pressões; BlackBox; Smart Audio sem duplo owner; ligar TripCalibrationSampler ao trip de producao; UX Raio-X; build 1.0 reaproveitando 0.9; corrigir falhas de regresao, sem redesenhar Cockpit V3 ou 308 Audio.

**Definition of Done:** RC antes de campo e tag final apenas com evidencias reais. Ver `02_CONTRATO_DE_RELEASE.md`.
