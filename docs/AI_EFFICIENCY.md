# AI_EFFICIENCY — ferramentas, modelos e medições

Data: 2026-11-27 · Claude Code 2.1.332 · Windows 11 · sessão principal: Opus 5.5 (arquiteto)

## Inventário
| Ferramenta | Versão | Origem/licença | Estado | Escopo |
|---|---|---|---|---|
| Superpowers | commit `22f0b463` | marketplace oficial `claude-plugins-official` → github.com/obra/superpowers | **habilitado para avaliação** (ainda sem medição) | projeto |
| Graphify (`graphifyy`) | 0.9.108 | pip, Apache-2.0 | em uso, só local | projeto |
| RTK | 1.2.0 | winget `rtk-ai.rtk` | **hook global** (PreToolUse/Bash, `--hook-only`) + exclusões em `config.toml` | global (autorizado 2026-11-27) |
| Context Mode | 2.1.10 | npm, Elastic-2.0 | **plugin instalado** só para Claude Code; `doctor` PASS | global (autorizado 2026-11-27) |
| Find Skills (`skills` npm) | 1.9.1 | vercel-labs, MIT | instalado (commit `e7fd0e9`) | projeto |
| Headroom | 0.44.0 | pip, Apache-2.0 | presente, **não habilitado** (proxy) | — |
| Skill Creator | — | skill do sistema | disponível | — |

## Medições (bytes de saída; mesma entrada)
| Tarefa | Bruto | Com ferramenta | Redução | Perda de informação? |
|---|---|---|---|---|
| Suíte Python verbose (24 testes) | 1 935 | `rtk test`: 126 | **−93 %** | não (mantém contagem/falhas) |
| `git status` | 187 | `rtk git status`: 21 | −89 % | **sim** acima de 15 arquivos / 10 não rastreados → excluído do hook |
| `ls -laR toolkit` | 4 101 | `rtk ls -R`: 758 | −82 % | perde permissões/datas (aceitável) |
| JSON de fixtures | 4 904 | `rtk json`: 261 | −95 % | **sim** (valores omitidos) → não usar para dados |
| `git log --stat -5` | 10 332 | `rtk git log --stat`: 10 410 | 0 % | não; o hook reescreve, mas não há ganho nem perda |
| "quem usa alerts" | grep: 2 499 | `graphify query --budget 600`: 2 315 | −7 % | truncado; útil para impacto (`affected`) |

Grafo do projeto: 961 nós, 2 335 arestas e 62 comunidades, construído em cerca de 3 s, localmente e sem LLM.
Ganho esperado maior quando houver fontes descompiladas dos APKs NWD (índice separado e limitado, §6).

## Hooks globais: compatibilidade (2026-11-27)
Validado **por simulação via stdin** (`python tools/hook_compat.py`): o mesmo evento PreToolUse foi enviado aos dois hooks para 22 comandos Bash. Depois, também 7 comandos pela ferramenta **PowerShell** (`run_diagnostics.ps1 -Simulate/-DryRun`, `adb devices`, `adb shell getprop`, `Get-Content`, `Invoke-WebRequest`): o Context Mode deixa todos passarem; o RTK não atua no PowerShell (matcher só `Bash`).

**PostToolUse do Context Mode:** uma saída de 53 KB (Bash ou PowerShell) foi **substituída** pela primeira linha mais um ponteiro `ctx_search`. O limite é 4 096 B (`CTX_REPLACE_TRIGGER_BYTES`). Na próxima conexão, os scripts continuam gravando tudo em `diagnostics/`, mas a saída grande no terminal só chega ao modelo por busca.
**Verificação ao vivo:** os hooks já atuam nesta sessão (saídas `rtk ls`/`rtk find` compactadas, com aviso `rtk recall`). O plugin Context Mode (MCP e SessionStart) só carrega em sessão nova.

| Comandos | RTK | Context Mode |
|---|---|---|
| `git log`, `cat`/`head`, `grep`, `ls`, `find`, `wc`, `curl`, `wget`, `npx` | reescreve para `rtk …` (sem autoaprovar; a permissão continua com o Claude Code) | passa |
| `git status`/`diff`/`show`, `gradlew` | **excluídos** (filtros com perda, abaixo) | passa |
| `adb …`, `pwsh scripts/*.ps1 -Simulate`, `pwsh tests/…`, `python -m unittest`, `python -m toolkit`, `graphify` | passa inalterado | passa inalterado |
| ferramenta `WebFetch` | — | **nega** e redireciona para `ctx_index` + `ctx_search` (dadas ao `research-assistant`) |

Não há conflito: o Context Mode não nega comandos Bash do projeto, e nenhum dos dois reescreve os scripts da próxima conexão.

Perdas medidas nos filtros do RTK, que motivaram as exclusões:
- `rtk git diff`: corta o miolo de diffs longos.
- `rtk git log`: trunca os assuntos dos commits. Mantido, porque só serve para leitura rápida.
- `rtk gradlew`: **esconde a causa** da falha (só "BUILD FAILED").
- `rtk git status`: limita a 15 arquivos e 10 não rastreados, o que pode esconder arquivo proibido antes de um commit.
- `rtk find`: omite pastas ocultas, mas avisa com `+N hidden: rtk recall <id>`.
- `rtk read` é idêntico ao `cat` em 4 de 4 arquivos testados.

## Economia por comando com o hook (`python tools/token_savings.py`)
| Comando | Bruto (B) | Com hook (B) | Redução |
|---|---|---|---|
| `git log -10` | 3 215 | 1 758 | −45 % |
| `cat`/`head` (3 arquivos .md) | 17 158 | 17 158 | 0 % (sem perda) |
| `grep -rn def toolkit` | 9 417 | 8 901 | −6 % |
| `ls -la toolkit` | 1 266 | 333 | −74 % |
| `find . -name '*.java'` | 2 764 | 1 052 | −62 % |
| `wc -l toolkit/*.py` | 319 | 190 | −40 % |
| **Total (9 comandos)** | 34 263 | 29 516 | **−14 % (~1 200 tokens)**, só em chamadas pelo Bash |

Custos fixos:
- **Context Mode:** 9 ferramentas MCP (7,6 KB, ~1 900 tokens de schema, adiadas quando o Claude Code usa ToolSearch) e ~50 tokens no SessionStart por sessão.
- **RTK:** custo zero no contexto, porque o modo hook-only não injeta RTK.md.

Saldo: o RTK compensa logo na primeira sessão. O Context Mode só compensa quando saídas grandes passam por `ctx_execute`/`ctx_index`, como logs da central, dumps de getprop ou o código descompilado dos APKs NWD. Medir na próxima conexão.

## Modelos e distribuição
| Nível | Executor | Uso nesta sessão |
|---|---|---|
| 0 | scripts | testes, inventário de ambiente, simulação, inspeção de APK, grafo |
| 1 | Haiku (`claude-haiku-5-5`) | `test-runner` (3 suítes, 87 testes) · `web-fetch` (sessão anterior) |
| 2 | Sonnet (`claude-sonnet-5-5`) | `toolkit-developer` (OBD ELM327), `android-developer` (bootanimation, MusicCard), `code-reviewer` |
| 3 | Opus (`claude-opus-5-5`) | sessão principal: arquitetura, hooks globais, revisão dos entregáveis, commits |

**Verificação (2026-11-27):** `python tools/agent_models.py` lê o campo `model` de cada resposta nos transcripts locais (`~/.claude/projects/C--308OS/<sessão>/subagents/`), deduplicado por id de mensagem. Não depende do que o agente diz sobre si. Todos os agentes usaram o modelo do frontmatter (✔ em todas as linhas).

Tokens de saída na sessão 1de1ee37, com o `code-reviewer` incluído (Sonnet, confirmado): Haiku 1 912 · Sonnet 60 686 · Opus 58 060. A maior parte da implementação saiu do Opus para o Sonnet. A meta 55/35/10 ainda não se aplica, porque há poucas tarefas Haiku nesta fase (pesquisa e log ficam para a próxima conexão).

## Limitações
- `/usage`, `/cost` e `/stats` não foram consultados (comandos interativos do CLI, não acessíveis pelo agente). Não há tokens por agente medidos.
- Bytes ≠ tokens ≠ custo. Os percentuais não são somáveis entre ferramentas.
