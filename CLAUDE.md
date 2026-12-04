# CLAUDE.md — 308 OS

Instruções completas: `308OS_INSTRUCOES_CLAUDE_CODE.md` (metodologia multiagente) e `docs/Insst_inicial.md` (requisitos técnicos).
**Ao iniciar:** `python .claude/skills/308os-session-recovery/state.py` e depois `SESSION_HANDOFF.md`. Diretriz vigente: `docs/DIRETRIZES_ESTEIRA.md` (frentes A–G). Estado único: `docs/STATE_MATRIX.md`. Backlog: `TASKS.md`. Decisões: `docs/decisions/`. Release/reversão: `docs/RELEASE.md`.
**Quando o usuário disser "central ligada" (com ou sem IP):** seguir `docs/RUNBOOK_CENTRAL.md` do início ao fim, sem pedir instruções.
**Ao concluir cada etapa relevante:** atualizar `STATUS.md` (visão geral, indicadores e nova entrada no topo do Diário) antes do commit.

## Contexto
Central Peugeot 308 2015: Allwinner T3 (`sun8iw11p1` = R40), ARMv7 32 bits, 2 GB, 1024×600@160, Android 7.1.1/API 25,
firmware NWD `K2001N_LTDZ_S212101.20230220.092923`, root ADB por Wi-Fi intermitente. Fonte: `docs/diagnostico_inicial.md`.

## Regras invioláveis
1. **Fase OFFLINE:** não conectar à central. Scripts só com `-Simulate`/`-DryRun`.
2. Nunca: flash, erase, format, `dd of=`, remount rw, setprop, atualização de MCU, desbloqueio de bootloader, `setenforce 0`.
3. Simulado nunca é real (`simulated: true` + faixa SIMULADO). Classificar fatos: confirmado / provável / não verificado.
4. Não inventar protocolos NWD/MCU/CAN nem formatos. Vehicle API somente leitura (ADR-004).
5. Fora do Git: backups, firmwares, APKs, chaves, dados pessoais, `graphify-out/`. Push só para o remoto privado `origin` (autorizado pelo usuário em 2026-12-04). **Ao fim de cada etapa ou APK novo: commit + push, sem perguntar.** A conta ativa do `gh` neste PC não é a dona do repositório, então o push vai pelo Bash com `git -c credential.helper= -c 'credential.helper=!f(){ echo username=brunosousa6; echo "password=$(gh auth token --user brunosousa6)"; }; f' push origin main` (o token não é gravado nem exibido).
6. Sem mudanças globais de configuração, proxies, credenciais ou serviços pagos sem autorização.

## Roteamento (skill `308os-agent-orchestration`)
Scripts (nível 0) → Haiku (`research-assistant`, `log-analyzer`, `test-runner`) → Sonnet (`firmware-engineer`, `android-developer`,
`reverse-engineer`, `toolkit-developer`, `code-reviewer`) → Opus (sessão principal: arquitetura, firmware, segurança). Máx. 3 subagentes simultâneos.
Economia: skill `308os-token-efficiency` (`rtk test`, `graphify query/affected`; nunca `graphify label`).

## Execução econômica (obrigatória; texto integral em `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md`)
- Sessão principal = arquiteto/gestor: divide, delega, valida e integra; não faz o que um modelo mais barato faz.
- Modelo/esforço: muito baixa/baixa → Haiku baixo; média → Sonnet baixo; alta → Sonnet médio (alto só com motivo); crítica → Opus. Escalonar só com justificativa.
- Skills em uso efetivo: RTK, Graphify, Superpowers, Caveman (se exposto; senão concisão própria). Limitação → registrar e usar alternativa.
- Agente recebe só: objetivo, contexto mínimo, arquivos, restrições, aceite, resultado esperado. Máx. 3 em paralelo, sem duplicar investigação.
- Agentes não fazem `git add`/commit e só compilam o próprio módulo; a sessão principal roda build/testes/lint completos nos marcos e faz commit com arquivos nomeados.
- Leitura parcial, buscas/grafo, diffs pontuais, sem logs longos; testes direcionados no desenvolvimento, completos nos marcos.
- Ao fim de cada etapa: resumo compacto (feito · agentes · modelos/esforço · skills · testes · problemas · próximos · justificativa de modelo caro). Tokens só com métrica real.
- Sem aprovação para rotina; economia nunca justifica entrega incompleta, teste suprimido ou risco à segurança.

## Comandos
- Testes: `rtk test python -m unittest discover -s tests` · `pwsh tests/test_scripts.ps1` · `cd android && gradlew testEvalDebugUnitTest`
- Toolkit: `python -m toolkit --simulate` → http://127.0.0.1:8308 · `python -m toolkit nwd-re <apks> --jadx`
- APK: `cd android && gradlew assembleEvalDebug` (eval = sem HOME; `assembleLauncherDebug` = HOME) com `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot` (o `java` do PATH é 1.8)
- Grafo: `graphify update . --no-cluster` (binário em `%APPDATA%\Python\Python314\Scripts`)
- Disco C: ~77 GB livres (84%, medido 2026-11-27 11:02).
- Hooks globais ativos: RTK (`rtk hook claude`, exclui git diff/show/status e gradle) e Context Mode (nega WebFetch → `ctx_index`/`ctx_search`). Reversão: ADR-005.
