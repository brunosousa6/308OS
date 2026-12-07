# Agentes, esforço, skills e fronteiras

Este arquivo é a configuração de trabalho proposta para o **Claude Code no 308OS**. Os nomes A1…A6 identificam responsabilidades da etapa, não modelos. Reutilize os tipos de agente existentes em `.claude/agents/`; não crie uma equipe permanente maior que o necessário. As decisões abaixo seguem `CLAUDE.md` e `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md` da base `217f1d7`.

## 1. Tabela operacional

| Papel | Tipo existente | Modelo | Esforço configurado | Tarefas | Entrega concreta |
|---|---|---|---|---|---|
| Principal | Sessão principal | `opus` | `medium` | Contratos, dependências, arquivos compartilhados, integração e release | C1–C4, commits integrados, decisões e fechamento |
| H0 — estado | `research-assistant` / `log-analyzer` | `haiku` | `low`, se suportado | P2-00 | Leitura do inventário executado pelo principal/test-runner; estado por evidência |
| A1 — CAN e idade | `android-developer` | `sonnet` | `medium` | P2-01/02/03 | Replay não renova; log atrasado mantém idade; sonda e relatório úteis |
| A2a — transporte OBD | `android-developer` | `sonnet` | `medium` | P2-04 | Cancelamento limitado, recursos limitados e testes sem corrida |
| A2b — metas OBD | `toolkit-developer` | `sonnet` | `low` | P2-05 | Avaliador que rejeita os contraexemplos e declara insuficiência |
| A2c — exportação OBD | `android-developer` | `sonnet` | `low` | Primeira parte de P2-06 | Anel/camadas chegam a um formato consumido pelo analisador |
| A2d — carga mínima | `android-developer` | `sonnet` | `medium` | Segunda parte de P2-06 | Perfil experimental, desligado, com fallback CAN→OBD |
| A3 — viagens | `android-developer` | `sonnet` | `medium` | P2-07/08/09 | Qualidade, custo, retenção e janelas coerentes em UI/CSV/resumos |
| A4 — persistência | `android-developer` | `sonnet` | `medium` | P2-10 | Ensaio SQLite real, backup consistente e retorno documentado |
| A5 — AA e áudio | `android-developer` | `sonnet` | `medium` | P2-11/12/13 | Suspensão sustentada, gerações corretas, EQ recuperável |
| A6a — pesquisa NWD | `reverse-engineer` | `sonnet` | `medium` | Pesquisa de P2-14/15 | Destinos/evidências verificados; identificação física pendente quando necessária; ADR |
| A6b — integração NWD | `android-developer` | `sonnet` | `medium` | Implementação de P2-14/15 | Captura utilizável, rótulos corretos e PoC somente de lógica |
| R — revisão | `code-reviewer` | `sonnet` | `medium` | P2-16 | Revisão independente do commit congelado com achados classificados |
| H1 — execução | `test-runner` / `log-analyzer` | `haiku` | `low`, se suportado | Gates/P2-17 | Resultado dos comandos e síntese; principal grava documentos/manifesto |

**A2a–A2d são etapas sequenciais do escopo A2.** Não ocupar quatro slots nem deixar dois agentes editando o provedor ao mesmo tempo. A2b pode ser uma delegação curta ao tipo toolkit quando A2a terminar, ou ocupar um slot que tenha sido liberado; limite total de três.

**A6a/A6b também são sequenciais.** O tipo reverse-engineer não é o implementador Android. H0 não executa Bash; o principal ou `test-runner` produz o inventário e H0 o interpreta. `log-analyzer` só lê; `test-runner` executa os comandos nomeados e devolve o resultado, sem corrigir código. O principal registra os documentos finais. Não ampliar ferramentas/permissions dos tipos para eliminar essas fronteiras.

Não há estimativa fictícia de horas, tokens ou economia. As tarefas de engenharia foram colocadas em médio por envolverem concorrência, tempo ou integridade de dados. A pesquisa e a execução mecânicas não precisam de Opus.

## 2. Escalonamento

- Tarefa low que exige mudança de arquitetura do parser/contrato: registrar motivo e retomar em Sonnet/medium.
- Duas tentativas dirigidas de isolar um defeito sem resultado: trazer evidência ao principal; ele decide se falta informação, se deve mudar a abordagem ou se um trecho precisa de Sonnet/high.
- Opus/high só para decisão transversal crítica delimitada, por exemplo estado de cancelamento/liberação compartilhado por OBD e AA. Registrar início, motivo e fim; voltar a medium depois.
- Não usar `xhigh`/`max` como padrão, não criar outro Opus para repetir a arquitetura, não escalar porque uma compilação demora.
- Teste que depende da NWD real não fica mais verdadeiro com modelo caro. Preparar a observação física exata e concluir o restante.

## 3. Como aplicar e provar modelo/esforço

Confira a versão instalada e os campos aceitos pelo instrumento de delegação. A documentação oficial descreve `model` e `effort` por invocação e por definição de agente; a instalação registrada no projeto já aceitava ambos na chamada. Use o mecanismo exposto nessa sessão.

Exemplo de **contrato de invocação**, não comando de shell nem assinatura universal de ferramenta:

```yaml
responsabilidade: A1
subagent_type: android-developer
model: sonnet
effort: medium
objetivo: executar P2-01, P2-02 e P2-03
base_sha: <commit integrado atual>
brief: agentes/A1_CAN_E_TEMPO.md
```

Se precisar de definição local porque a invocação não expõe esforço, use somente campos documentados e confirme o carregamento; não substituir o contrato por uma frase “pense em médio”. Não configure `bypassPermissions` nem altere hooks/contas. A ausência de suporte a esforço em um modelo/cliente deve aparecer como **não suportado**, com comportamento padrão registrado; não dizer que `low` foi aplicado.

Registro mínimo por execução:

```text
ID da tarefa | ID do agente/sessão | tipo | modelo solicitado | modelo observado
esforço solicitado | mecanismo de configuração | evidência/limitação
commit inicial | arquivos permitidos | commit/diff entregue | testes e resultado
```

Modelo observado: `tools/agent_models.py --session <id_real>` e metadados do runtime. Esforço: configuração/controle de tarefa ou metadado exposto, se disponível. Não deduzir esforço de duração, volume de texto ou autodeclaração do agente. Um relatório sem sessão ou sem mensagens não deve ganhar “OK”. Caso se use um tipo novo, atualizar de forma explícita a expectativa do auditor; tipo desconhecido não é aprovação automática.

Fontes oficiais: [subagentes](https://code.claude.com/docs/en/sub-agents), [modelos/esforço](https://code.claude.com/docs/en/model-config). Os aliases mudam por versão/provedor; por isso o pacote fixa família e intenção, e manda registrar o ID efetivo em vez de inventá-lo.

## 4. Skills reais e aplicação

| Skill/ferramenta | Quem usa | Uso concreto |
|---|---|---|
| `308os-session-recovery` | Principal/H0/H1 | Recuperar estado, evitar refazer trabalho e deixar handoff verificável |
| `308os-agent-orchestration` | Principal e agentes | Contrato de delegação, modelo econômico, teto de três agentes |
| `308os-token-efficiency` | Todos | `rg`, leitura por trechos, saída curta, evidência completa no arquivo |
| `308os-android-legacy` | A1–A5; A6 ao editar app | APIs/Views/recursos compatíveis com API25 e hardware alvo |
| `308os-nwd-reverse-engineering` | A6; A1 só quando necessário | APK correto/hash, caminho de chamada e bytes comprovados |
| `308os-adb-diagnostics` | A4/H1 e principal no campo | Separar emulador/central, sessões e evidências; offline não acessa central |
| `308os-backup-validation` | A4/H1 | Integridade, conjunto de arquivos e ensaio de retorno |
| Superpowers | Implementadores/revisor | Skills expostas de depuração sistemática, testes de regressão, execução e verificação |
| RTK | Todos que executam comandos | Resumir saída sem apagar erros; não usar transformação lossy nos dados da evidência |
| Graphify | Principal/A1/A2/A5 | `query`/`affected` para consumidores e impacto; confirmar no código |
| Caveman | Todos, se exposto | Comunicação concisa; não remover qualificadores de qualidade ou provas |
| Context Mode | Se o plugin estiver ativo | Pesquisas/leitura pelo mecanismo já configurado, respeitando os hooks existentes |

Leia a skill antes de aplicar. Não invente nomes `308os-audio-system`, `308os-vehicle-api` ou `308os-android-auto`: não constam na árvore examinada. Não instalar plugins para cumprir uma lista decorativa. Sem Graphify, use `rg`/dependências; sem RTK, limite saída e salve o relatório; sem Caveman, escreva concisamente. Nunca `graphify label` nesta etapa.

## 5. Donos e prevenção de conflitos

Os caminhos abaixo são relativos ao repositório. O prefixo comum de Java do app é `android/app/src/main/java/br/os308/shell/`.

| Dono | Edição permitida | Não editar em paralelo |
|---|---|---|
| A1 | `vehicle/NwdCarMerger.java`, `NwdCanProvider.java`, `NwdTripLog.java`, `NwdTripStore.java`, `CanLatencyProbe.java`; testes; `tools/canlat_report.py` | `MonoClock`, Binder, BoardModel/Feed/VehicleApi só com contrato/reserva do principal |
| A2 | `vehicle/TimedConnect.java`, `SppConnector.java`, `BluetoothTransport.java`, `Obd2VehicleProvider.java`, `ObdScheduler.java`, `ObdRequestLog.java`, cancelamento do `CallGuard`/`CallMonitor`; Python de metas | `CallStateHub` é A5; `VehicleApi` e `DiagScreen` reservados |
| A3 | `vehicle/MyTrip.java`, `MyTripRecorder.java`, `TripEstimator.java`, `TripRaiseDelta.java`, `TripCsv.java`, `TripSummaries.java`; `widget/TripPresenter.java`; `screens/HistoryScreen.java`; testes | Banco/schema/serviço são A4; Home/AA/BoardModel por integração sequencial |
| A4 | `vehicle/SqliteTripRepository.java`, `TripDbSchema.java`, `TripRepository.java`, `MyTripService.java`, testes Android de armazenamento e roteiro de backup | `PrepareUpdateReceiver` integra após liberação de A5; não editar transporte AA |
| A5 | `projection/` apenas arquivos afetados; `media/CallStateHub.java`, `NwdEqReference.java`, `NwdEqBaseline*`, `NwdMediaControl.java`, `NwdMediaOutcome.java`; trechos necessários de `:aaengine`, opcional `:audiodsp` | Não assumir propriedade de toda `media/` nem de OBD/volante; `Prefs`, `MainActivity`, AIDL sob reserva |
| A6 | `keys/KeyEvent*`, `SteeringKeyMap`; `core/NativeSettings.java`; relatórios NWD/ADR018; codificador/estado de laboratório e testes | Nenhum TX CAN real, nenhum código do A1, nenhuma reescrita do roteador A5 |
| Principal | Integração de arquivos compartilhados, estado, versão, release, commits | Não editar arquivo que esteja cedido a um agente |

A3 prepara patches para consumidores; o principal pode ceder explicitamente uma tela quando o outro dono a liberar. Ceder um arquivo não exige nova confirmação do usuário, é uma decisão de implementação. Registre o dono atual para não haver dois escritores.

## 6. Retorno exigido de cada agente

```yaml
id: P2-XX
status: concluido | parcial | bloqueado | falhou
base_sha: ...
modelo_configurado: ...
esforco_configurado: ...
evidencia_de_configuracao: ...
mudancas: []
arquivos: []
regressoes: []
testes_executados: []
testes_nao_executados: []
evidencias: []
dependencias_para_integracao: []
limite_fisico: ...
proxima_acao: ...
```

Síntese de 150–300 palavras no retorno; detalhe e logs em arquivos indicados. Não precisa reimprimir este pacote. Subagentes não fazem commits/push e não iniciam outros agentes por conta própria. Se o processo parar, preservar arquivos/diffs e deixar ID/tarefa/estado; retomar do que existe, não recomeçar a investigação inteira.

## 7. Revisão independente e execução

R recebe o SHA congelado, diff, contratos e contraexemplos. Deve revisar os caminhos realmente alterados e seus consumidores, não só contar testes. Não é o único autor de nenhum bloco que está aprovando. A5 não aprova sozinho as próprias correções de áudio; A2 não fecha sozinho concorrência; A3 não fecha sozinho integridade do histórico.

H1 executa comandos já definidos, captura falhas exatas e compara manifestos. Não remove teste, não muda timeout e não interpreta falta de resultado como aprovação. O principal decide o reparo; o autor corrige; R revisa o delta necessário. Concluídas as verificações que decidem os riscos, fechar o candidato e seguir para a visita, sem expandir a rodada com testes opcionais indefinidos.
