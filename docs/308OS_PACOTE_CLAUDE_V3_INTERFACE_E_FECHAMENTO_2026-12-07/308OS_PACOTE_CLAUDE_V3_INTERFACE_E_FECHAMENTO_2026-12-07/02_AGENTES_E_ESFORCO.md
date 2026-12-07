# Agentes, esforço e propriedade dos arquivos — V3

Esta é a configuração de execução para o **Claude Code no 308OS**, aproveitando os tipos já existentes em `.claude/agents/`. Os papéis abaixo são contratos de tarefa, não uma solicitação para criar 14 processos permanentes. **No máximo três subagentes ativos.**

## 1. Matriz de delegação

| Papel | Tipo existente | Modelo | Esforço | Tarefas | Resultado esperado |
|---|---|---|---|---|---|
| Principal | sessão principal | `opus` | `medium` | contratos, integração, V3-16/17 | decisões, commits, release e fechamento |
| H0 | `research-assistant` / `log-analyzer` | `haiku` | `low` se suportado | V3-00 | inventário interpretado, delta e pendências |
| C1 | `android-developer` | `sonnet` | `medium` | V3-02 | ensaio/contrato de backup legado e nativo; roteiro concreto |
| C2a | `android-developer` | `sonnet` | `low` | V3-01 | relógio de teste determinístico |
| C2b | `android-developer` | `sonnet` | `medium` | V3-03 | evidência CAN e regressões dos consumidores |
| C3a | `android-developer` | `sonnet` | `medium` | V3-04 | prova/correção de suspensão entre sessões AA |
| C3b | `android-developer` | `sonnet` | `medium` | V3-05 | referência EQ suficiente e recuperação |
| U0 | `android-developer` | `sonnet` | `low` | V3-06 | UI comum, rotas, preferências e gates |
| U1 | `android-developer` | `sonnet` | `low` | V3-07/08 | Home, viagem atual, histórico, Trip A/B original |
| U2 | `android-developer` | `sonnet` | `medium` | V3-09 | conexão/mode AA, coluna e comandos |
| U3 | `android-developer` | `sonnet` | `low` | V3-10/11 | Ajustes organizados e som compreensível |
| Q1 | `toolkit-developer` | `sonnet` | `low` | V3-12 | scripts de captura/metadados e piloto u2 opcional |
| Q2 | `android-developer` | `sonnet` | `medium` | V3-13 | fixture/runner Android de UI, isolados, e análise dos cenários |
| R | `code-reviewer` | `sonnet` | `medium` | V3-14 | revisão independente do código congelado e imagens |
| H1 | `test-runner` | `haiku` | `low` se suportado | execução V3-13/15 | comandos, contagens, falhas e manifestos sem alterar implementação |

C2a→C2b e C3a→C3b são sequenciais. U1 e U3 começam em baixo porque recebem decisões e contratos fechados e não alteram algoritmos. C1/C2b/C3/Q2/U2 usam médio por envolverem persistência, tempo, processo ou ciclo de vida. O principal não deve transformar toda a implementação em Opus.

Se C1 precisar de script Python/PowerShell, delimite uma subtarefa **sequencial** ao `toolkit-developer`, Sonnet/low, depois do contrato de snapshot; ela ocupa o mesmo slot lógico C1. `android-developer` mantém seu escopo de `android/app/src/`; não ampliar permissões silenciosamente. Patches indispensáveis em `:aaengine`, `build.gradle` e arquivos comuns são integrados pelo principal ou cedidos a um tipo que já tenha escopo adequado, após leitura da definição real. O nome de papel não altera a permissão de ferramenta.

H0 não tem Bash no tipo research-assistant: o principal ou H1 gera o inventário. H1 executor usa `test-runner`; `log-analyzer` só pode ler e interpretar saídas já produzidas, pois sua definição não permite executar comandos. H1 não corrige fontes nem escreve testes. R revisa e relata; autores corrigem. Subagentes não fazem commit/push nem criam outros subagentes nesta rodada.

## 2. Configurar modelo e esforço de verdade

1. Conferir `claude --version`, aliases disponíveis e campos expostos pela delegação. A sessão V2 registrou 2.1.337; confirmar, não presumir.
2. Usar `model` explícito e `effort` por invocação quando suportado. Exemplo de **contrato**, não assinatura universal de ferramenta:

```yaml
papel: U1
subagent_type: android-developer
model: sonnet
effort: low
base_sha: <SHA integrado no início>
brief: agentes/U1_HOME_E_VIAGENS.md
arquivos_exclusivos: [HomeScreen.java, HistoryScreen.java, TripPresenter.java]
```

3. A documentação atual admite `effort` no frontmatter de subagente e por invocação em versões compatíveis; o parâmetro por invocação exige 2.1.292+. `/tasks` mostra o modelo e o esforço configurado em versões compatíveis 2.1.242+. Confira o mecanismo local antes de usá-lo.
4. `CLAUDE_CODE_EFFORT_LEVEL` prevalece sobre a definição/invocação. Detecte overrides de modelo/esforço e registre o efeito. Não modificar políticas gerenciadas, autenticação, proxies ou configuração global para contornar uma restrição. Uma adaptação de configuração local autorizada deve ser explícita e limitada.
5. `tools/agent_models.py` pode provar modelo observado, mas não prova esforço. Use também metadados do runtime quando disponíveis. Ausência de observação deve ser escrita como **configurado/solicitado, não observado**. Modelo/cliente sem suporte: registrar **não suportado**, não fingir aplicação de `low`.

Fontes: [subagentes](https://code.claude.com/docs/en/sub-agents#choose-an-effort-level), [modelos/esforço](https://code.claude.com/docs/en/model-config). Registrar o ID real resolvido pelo alias; não fixar uma versão de modelo inventada.

## 3. Escalonamento limitado

- Low→medium se houver uma dificuldade concreta de contrato, ciclo de vida ou migração não prevista; anotar o caso e preservar o trabalho.
- Após duas tentativas dirigidas sem isolar um defeito, o principal reavalia evidência e abordagem. Não repetir a mesma tentativa em modelo mais caro sem hipótese nova.
- Sonnet/high ou Opus/high só para um problema crítico delimitado, como prova de snapshot consistente ou ordenação entre processos; voltar ao esforço normal depois.
- Demora de Gradle, AVD ou rede não justifica modelo caro. Falta de carro não é resolvida por esforço maior.
- Não gerar novos frameworks de agentes ou instalar ferramentas redundantes para cumprir uma lista.

## 4. Donos dos arquivos

Prefixo Java do app: `android/app/src/main/java/br/os308/shell/`.

| Dono | Pode editar, após verificar o delta atual | Arquivos compartilhados / exclusões |
|---|---|---|
| C1 | testes SQLite/backup em `src/androidTest`; mudanças mínimas comprovadas no contrato de persistência | `PrepareUpdateReceiver`, `MyTripService`, `tools/prepare_check.py`, scripts e runbooks por cessão/integração; guardas não são enfraquecidas |
| C2a | `src/test/.../RaiseFdTest.java` | produção não precisa mudar para consertar o relógio do teste |
| C2b | `vehicle/NwdCarMerger`, `NwdCanProvider`, testes de velocidade/idade | `BoardModel`, `BoardFeed`, `VehicleApi`, `MonoClock` cedidos explicitamente; nenhuma mudança de transporte CAN |
| C3 | `projection/EmbeddedAaProjection`, `media/NwdEq*`, `NwdMediaControl`, testes; patches necessários de `:aaengine` | AIDL/MainActivity/builds reservados; não escrever telas U2/U3 ou alterar OBD |
| U0 | `core/Ui`, `Palette`, `ThemeSpec`, `Shortcuts`, `DriveMode`, `ThemeStore` se necessário; `widget/SegmentBar`; editor de tema | cessão exclusiva temporária de `MainActivity`/`Prefs`; depois devolver ao principal |
| U1 | `screens/HomeScreen`, `HistoryScreen`, extração da apresentação original Trip A/B, `BordoScreen` rótulos; `widget/TripPresenter` | não mexer em `MyTrip`, recorders, banco ou fontes; API compartilhada do presenter publicada antes do consumidor U2 |
| U2 | `projection/AaModeController`; `screens/AutoScreen`; `widget/AaTripColumn`, `AaHomeCard`; testes de modo | não reabrir o gate PCM/EQ do C3 nem alterar protocolo, resolução negociada ou AIDL para aparência |
| U3 | `screens/SettingsScreen`, páginas de categorias, `EqScreen`; apresentação `screens/audio/SourcePane` e `SourceStatus` | não alterar a decisão de envio EQ do C3; novas rotas/gates por integração U0/principal |
| Q1 | `tools/` e `tests/` relativos a manifestos/seleção do emulador; proposta do transporte binário de laboratório | `scripts/avd_rom_sim.ps1` por revisão/integração do principal; escopo do agente e canal ADB preservados; sem runner/fixtures de app, dispositivo físico ou alterações globais |
| Q2 | testes visuais em `src/androidTest` e fixtures isoladas; proposta de configuração explícita do runner | não substituir A4Instrumentation; `build.gradle` só por integração do principal; produção não ganha porta de simulação oculta |
| R | leitura do diff, fontes e evidências | sem edição da implementação |
| Principal | docs de estado, versão/release, integração e arquivos reservados | não editar arquivo que esteja cedido a outro escritor |

Permissão para um diretório não significa propriedade de todos os arquivos dele. Registre início/fim da cessão. Worktrees podem isolar mudanças, mas precisam partir do SHA integrado correto: algumas configurações do Claude usam o branch padrão por padrão, não o HEAD da sessão. Sempre verificar a base do worktree antes de editar.

## 5. Skills por papel

| Skill/ferramenta | Aplicação |
|---|---|
| `308os-session-recovery` | principal/H0/H1, recuperar estado e fechar handoff |
| `308os-agent-orchestration` | todos, contratos, modelo econômico e limite de concorrência |
| `308os-token-efficiency` | todos, leituras por trecho, diffs, saídas curtas com evidência preservada |
| `308os-android-legacy` | C1/C2/C3/U0/U1/U2/U3/Q2; API25, Views, hardware, Ui/Palette |
| `308os-backup-validation` | C1/H1; adaptar ao SQLite conforme documento03, sem confundir hash de arquivo com snapshot consistente |
| `308os-adb-diagnostics` | C1/Q1/Q2/H1; distinguir emulador de central e declarar serial/proveniência |
| `308os-nwd-reverse-engineering` | C2/C3 somente quando precisar provar a semântica de um campo/comando existente |
| Superpowers | planejamento curto, depuração sistemática, regressão necessária, revisão e verificação antes de concluir |
| RTK | comandos de todos; reduzir saída, sem destruir logs/JSON de evidência |
| Graphify | impacto de C2/C3/U0 e integração; consultar, confirmar no código; sem `graphify label` |
| Caveman | comunicação concisa, quando exposto; preservar qualificadores e critérios |
| uiautomator2 | Q1/Q2/H1 somente após piloto no emulador; leitura da skill fixada e regras mais restritas do projeto |

Leia antes de aplicar; nome de skill não basta. A skill android-legacy ainda cita um AVD API36: nesta rodada a evidência principal de layout/SQLite é **API25**. AVD36 é complementar. O documento06 contém pesquisa e alternativas quando uma ferramenta não estiver exposta. A rota específica de laboratório de `scripts/avd_rom_sim.ps1` não amplia automaticamente o escopo de `toolkit-developer`: Q1 propõe, o principal verifica e integra, e principal/H1 executam a captura permitida. OpenATX só avança se respeitar o canal de execução aplicável; caso contrário, registrar piloto não adotado e manter a rota de captura do laboratório.

## 6. Registro e retorno

Cada execução usa o modelo em `modelos/REGISTRO_AGENTE.json`. Campos mínimos: tarefa, sessão real, tipo, modelo solicitado/observado, esforço solicitado/configurado/observado, mecanismo, base, arquivos, testes e limitações.

Retorno curto: feito; evidência; testes executados; testes não executados; riscos restantes; arquivos para integração. Log completo fica em arquivo. Não reportar tokens economizados sem medição. Ao pausar, deixar estado retomável; não repetir investigação já concluída.
