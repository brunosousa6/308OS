> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente E — 308OS BlackBox e diagnosabilidade
MODEL Sonnet medium/high, WORKTREE worktrees/rom100-blackbox. OWNER `[NOVO] diagnostics/` e testes proprios. Fase 1 nao tocar outros dominos; fase 2 integrar via interfaces tipadas.

1. Definir `BlackBoxEvent` data class Java com schema, monoMs, wallMs, source, type, quality, sanitizedMap. `BlackBoxRecorder` recebe eventos no executor/queue sem bloquear CAN/audio/AA. Em caso de overload conta dropped, nao memorizacao sem limites.
2. Ring pre-evento 5min, pos 1min, 4MiB memoria, 10MiB disco normal /30MiB incidentes, 10 incidentes max; rotacao de segmentos, overflow e cleanup. Export ZIP JSONL com manifesto/hash, env/capabilities e provas de SHA sem conter dados pessoais.
3. Trip e CAN: push somente frames filtrados, hora e qualidade. Wheel: bruto, normalizado e roteado; GOC: SPP, HFP, A2DP, PID ultimo. Audio: aplicacao/rollback/boot. AA: sessao e navegação sem endereco/dados da pessoa. Eventos persistentes adiantados em 30s quando SPP atola.
4. Gatilhos automáticos: `SPP_STALE`, `GOC_PROCESS_CRASH`, `AUDIO_BOOT_MISMATCH`, APP_UNCAUGHT_CRASH, repeticao de reboot; gatilho manual na tela Conexoes/Diagnostico.
5. Testes: circularidade, 100k eventos sinteticos, concorrencia, crash em escrita, volta, limite bytes, ZIP, redacao de MAC/titulo/faixa, retencao, 1h com app vivo, app sobe sem logger quando storage full.
6. UX integracao depois do merge: timeline e 'Registrar falha', diag cliente. Bibliotecas simples: `CODIGO_REFERENCIA/java/BlackBoxRing308.java` e teste.

**DONT:** log bruto de chamada/microfone/video/contatos/rotas GPS pessoais; escrever no logcat sem limite; bloquear main com ZIP; auto-upload de dados.
