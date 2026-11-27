# AI_EFFICIENCY — ferramentas, modelos e medições

Data: 2026-11-27 · Claude Code 2.1.332 · Windows 11 · sessão principal: Opus 5.5 (arquiteto)

## Inventário
| Ferramenta | Versão | Origem/licença | Estado | Escopo |
|---|---|---|---|---|
| Superpowers | commit `22f0b463` | marketplace oficial `claude-plugins-official` → github.com/obra/superpowers | **habilitado para avaliação** (ainda sem medição) | projeto |
| Graphify (`graphifyy`) | 0.9.108 | pip, Apache-2.0 | em uso, só local | projeto |
| RTK | 1.2.0 | winget `rtk-ai.rtk` | em uso explícito | — |
| Context Mode | 2.1.10 | npm, Elastic-2.0 | CLI presente; não configurado | pendente de autorização (hooks globais) |
| Find Skills (`skills` npm) | 1.9.1 | vercel-labs, MIT | bloqueado (permissão) | — |
| Headroom | 0.44.0 | pip, Apache-2.0 | presente, **não habilitado** (proxy) | — |
| Skill Creator | — | skill do sistema | disponível | — |

## Medições (bytes de saída; mesma entrada)
| Tarefa | Bruto | Com ferramenta | Redução | Perda de informação? |
|---|---|---|---|---|
| Suíte Python verbose (24 testes) | 1 935 | `rtk test`: 126 | **−93 %** | não (mantém contagem/falhas) |
| `git status` | 187 | `rtk git status`: 21 | −89 % | não |
| `ls -laR toolkit` | 4 101 | `rtk ls -R`: 758 | −82 % | perde permissões/datas (aceitável) |
| JSON de fixtures | 4 904 | `rtk json`: 261 | −95 % | **sim** (valores omitidos) → não usar para dados |
| `git log --stat -5` | 10 332 | `rtk git log --stat`: 10 410 | 0 % | — → não usar |
| "quem usa alerts" | grep: 2 499 | `graphify query --budget 600`: 2 315 | −7 % | truncado; útil para impacto (`affected`) |

Grafo do projeto: 961 nós, 2 335 arestas e 62 comunidades, construído em cerca de 3 s, localmente e sem LLM.
Ganho esperado maior quando houver fontes descompiladas dos APKs NWD (índice separado e limitado, §6).

## Modelos e distribuição
| Nível | Executor | Uso nesta sessão |
|---|---|---|
| 0 | scripts | testes, inventário de ambiente, simulação, inspeção de APK, grafo |
| 1 | (modelo não verificado) | agente `web-fetch` (pesquisa de páginas) — 1 chamada |
| 2 | Sonnet | — (agentes do projeto criados; disponíveis a partir da próxima sessão) |
| 3 | Opus | sessão principal (arquitetura, código, revisão) |

Meta 55/35/10 (Haiku/Sonnet/Opus) **ainda não aplicável**: os agentes `.claude/agents/*` só carregam em uma sessão nova.
Validação pendente: na próxima sessão, executar `test-runner` (Haiku) com TASK-T01 e confirmar o modelo reportado.

## Limitações
- `/usage`, `/cost` e `/stats` não foram consultados (comandos interativos do CLI, não acessíveis pelo agente). Não há tokens por agente medidos.
- Bytes ≠ tokens ≠ custo. Os percentuais não são somáveis entre ferramentas.
