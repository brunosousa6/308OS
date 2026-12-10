# Orquestração econômica — Claude é arquiteto e executor

**Regra do usuário para este computador:** NÃO utilizar Codex. Claude principal programa, coordena, faz integração e toma decisões. Subagentes do próprio Claude são opcionais, com máximo **2 simultâneos**. Não gerar mais agentes que trabalho independente. Quando tarefas disputam `BoardModel.java` ou `VehicleApi`, executá-las serialmente ou separar por branch/worktree com merge supervisionado.

| Atividade | Executor preferencial | Modelo/esforço | Critérios para escalonamento |
|---|---|---|---|
| Inventário, diff, CI status, templates, documentação | Claude principal ou agente Haiku | Haiku / Low | mudar para Sonnet só se houver ambiguidade técnica |
| Bug relógio, PID bitmask/scheduler, testes JVM | Claude principal | Sonnet / Medium | Opus / High apenas se revisão apontar risco extenso de persistência |
| Consumo/VIAGEM/SQLite e replay | Agente Claude de código isolado | Sonnet / Medium | Opus / High para migração real/destrutiva |
| Raise CAN, Binder OEM, arquitetura de áudio | Principal + um agente de RE | Sonnet / Medium | Opus / High para aprovação de superfície de comando físico; esta etapa continua read-only |
| UI/legibilidade no AVD | Haiku (auditoria) + Sonnet (correções) | Low → Medium | não usar Opus para cor/posição |
| Verificação de OTA, chaves e rollback | Principal; revisão independente quando necessário | Sonnet / Medium; Opus / High somente revisão de segurança | qualquer alteração de installer/recovery exige dupla revisão |
| Build release, hashes, manifesto, continuidade | Haiku | Low | Sonnet se testes falharem ou houver conflito de versões |

## Skills e ferramentas locais (detectar e usar quando disponível)

- **RTK (Rust Token Killer):** resumir saídas volumosas sem perder exit code, limites e erros. Não filtrar hashes ou causas de falha. Confirmar `rtk --version` antes de uso.
- **Graphify:** orientar leitura de dependências e call graphs de `BoardModel`/`TripEstimator`, `ObdScheduler` e `NwdCanProvider`; não gerar grafo inteiro a cada onda.
- **Superpowers:** debugging sistemático, planejamento por testes, revisão adversarial e verificação antes de declarar concluído; invocar skills instaladas correspondentes, não apenas mencioná-las.
- **Caveman:** usar para compactação de contexto e navegação se a ferramenta estiver realmente instalada no ambiente; caso ausente, registrar e seguir sem instalar infraestrutura pesada.
- **Skills próprias `.claude/skills/`:** `308os-agent-orchestration`, `308os-token-efficiency`, `308os-session-recovery`, `308os-firmware-analysis`, `308os-nwd-reverse-engineering` conforme disponibilidade local.
- **Agentes:** restrição de no máximo dois; um trabalha em testes/RE, outro em implementação sem mexer nas mesmas classes. Principal deve ser responsável pelo merge, testes finais e push.

## Política de créditos

1. Começar com `git diff` dirigido, `rg` e testes de classes tocadas. Não reler 1.700 arquivos para cada tarefa.
2. Registrar hash e resultado de teste já aprovado; repetir apenas quando dependência/código alterou ou no gate final.
3. Não alocar Opus por padrão; reservar às decisões que podem travar ROM, perder dados ou comandar hardware.
4. `NEXT_TASK.md` atualizado a cada marco: após troca de conta Claude, um prompt curto + checkpoint deve ser suficiente para continuar sem reprocessar toda a conversa.
5. Nenhum agente altera gateway OEM/ROM instalada por conta própria. Scripts de OTA ficam apenas em laboratório.
