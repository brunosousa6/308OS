# Execução Claude — modelos, esforço, skills e economia

**Neste ambiente, o Claude é arquiteto E executor. Não delegar a Codex.** O objetivo não é maximizar tokens gastos, e sim resultado verificável com continuidade.

## Subagentes por tarefa

| Fase | Responsável | Modelo recomendado | Esforço | Saída |
|---|---|---|---|---|
| T00–T02 | Claude principal | Sonnet | Médio | inventário, ADR, branch e decisões |
| T03–T05 (frames/tests) | subagente A | Sonnet | Médio/alto | `TripQuery`, guard, Binder testes |
| T06–T07 (BSI/ECU) | subagente B | Haiku triagem → Sonnet investigação | Baixo→Médio | pesquisa, matriz de fontes, sem comando não validado |
| T08–T10 (Cockpit V2) | subagente B após desocupar | Sonnet | Médio/alto | UI Android nativa + screenshots |
| T11–T12 (integração/tests) | Claude principal | Sonnet | Médio | revisão cruzada e regressões |
| T13–T15 (ROM/OTA) | Claude principal, um agente de QA | Sonnet + Haiku | Médio/baixo | nova ROM, hashes, gate e documentação |
| Revisão pontual protocolo ou kernel | Claude principal | Opus | Alto | decisão curta baseada em evidência, sem reescrever tudo |

**Paralelismo máximo: dois subagentes Claude simultâneos**, tarefas com pastas/arquivos separados. Evitar dois agentes alterando `MainActivity`, `BoardModel`, `version.properties`, receitas ROM, `STATUS.md` ao mesmo tempo. Claude principal integra e também escreve o código de maior risco. Se a máquina ficar com pouco RAM, executar builds e AVD sequencialmente; não rodar duas compilações grandes paralelas.

## Skills do repositório — consultar as que já existem

- `.claude/skills/308os-session-recovery/SKILL.md`: retomada segura e checkpoint.
- `.claude/skills/308os-agent-orchestration/SKILL.md`: divisão de trabalho sem conflitos.
- `.claude/skills/308os-token-efficiency/SKILL.md`: custo e saídas curtas.
- `.claude/skills/308os-android-legacy/SKILL.md`: Java API25 / armv7.
- `.claude/skills/308os-nwd-reverse-engineering/SKILL.md`: protocolo decompilado / evidência.
- `.claude/skills/308os-adb-diagnostics/SKILL.md`: ensaios e logs de campo.
- `.claude/skills/308os-firmware-analysis/SKILL.md`: build/partições/OTA.
- `.claude/skills/308os-backup-validation/SKILL.md`: cópias/sha256.
- `.claude/skills/find-skills/SKILL.md`: descobrir outras skills, sem reinstalar à toa.

**RTK (Rust Token Killer), Graphify, Superpowers e Caveman**: verificar se instalados e utilizar para cortar output, mapa de dependência, testes e memória contextual. Se indisponíveis, registrar e continuar usando ferramentas locais; **não bloquear a entrega instalando dependência duplicada**.

**Cockpit V2:** UI UX Pro Max e Frontend Design (se disponíveis) **somente para design system, hierarquia, legibilidade e revisão**, NÃO gerar React/Compose/WebView como implementação. Read original `FONTES_ORIGINAIS/308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md`. Em ferramentas de ícones reusar `widget/Icon.java`; Lucide ISC se estritamente necessário.

## Sequência e economia

1. Uma leitura de `git status`/HEAD; usar `rg -n`, `git diff`, `sed` e RTK com limites de linhas, hashes, não enviar logs gigantes ao modelo.
2. Buscar primeiro provas já contidas em `docs/research`, `diagnostics/` e fixtures; só pesquisar web quando faltar evidência. Validar projetos externos contra plataforma T7 (não confundir 308 II).
3. Um teste unitário por componente tocado antes de suíte completa; rodar JVM Android/Python/PowerShell apenas após integração relevante. Não repetir 1.619 testes a cada linha alterada.
4. Analisar bugs com patches mínimos; manter `STATUS.md`, `NEXT_TASK.md` e gate em atualização concisa sem duplicar relatórios.
5. Não requerer conversa do usuário para cada fase; ao encontrar dependência do carro, marcar `PENDENTE_CAMPO`, seguir outra tarefa offline. Não deixar recurso incerto travar todo o Cockpit.
6. Commit/push tarefas concluídas verificáveis. Nenhuma manipulação destrutiva de backup, assinatura, ROM antiga, logs privados.

## Checkpoint em troca de conta ou exaustão de créditos

Salvar em `docs/esteira/CONTINUIDADE_ROM06_CAN_COCKPIT.md`: HEAD, branch/status, funções implementadas, testes, arquivos alterados e hashes, riscos, próximo comando (não destrutivo), próximos três itens. Não alegar que subagentes continuarão trabalhando quando a sessão for interrompida.
