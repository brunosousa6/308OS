# 308 OS — instrução mestra de estabilização para Claude Code

**Data:** 07/12/2026, America/Sao_Paulo. **Edição:** 1.0.  
**Destino:** Claude Code no PC que já contém o projeto, os diagnósticos e os APKs NWD.  
**Repositório de trabalho:** <https://github.com/brunosousa6/308OS>.  
**Base examinada:** `1f1526e54c1cdad97fee5f6414c7f965f618d9eb` — handoff de 07/12, 08:20.  
**Estado registrado nessa base:** 0.6.6-alpha, versionCode 27, instalada. Esse é um registro do projeto; confirme a versão atual antes de agir.

## 1. Missão e resultado esperado

Estabilize o **aplicativo** do 308 OS. Entregue dados com origem e validade claras, histórico de cada viagem honesto sobre sua cobertura, áudio previsível, comandos de volante coerentes, acesso às configurações originais do carro e Android Auto que funcione minimizado, aberto e dividido.

O usuário relatou OBD instável, informações lentas e pouco confiáveis, som possivelmente disputado pelo ajuste nativo e pelo app, comandos de volante inconsistentes e perda de acesso fácil ao ajuste de hora e à tela superior. A divisão de tela do AA ainda não foi validada fisicamente.

**A próxima visita deve focar o app. ROM, kernel, bootloader e MCU ficam fora desta entrega.** A existência de uma trilha antiga de ROM não muda essa prioridade. Só reabra essa discussão com uma limitação concreta, reproduzida e documentada que o app e a integração nativa não consigam resolver.

Execute até concluir todo o trabalho possível offline. Uma pendência de teste no carro deve bloquear apenas a conclusão física correspondente. Continue nas outras frentes. Não encerre a sessão depois de escrever um plano, gerar uma tela ou passar testes unitários.

### Resultado mínimo da entrega

1. APK candidato identificado por commit, versão e SHA-256, com caminho de retorno à versão anterior verificado.
2. Correções dos erros de validade, cobertura e identidade dos dados com testes de regressão.
3. Integração de mídia e volante com um único responsável por cada comando.
4. Caminho explícito para as configurações originais NWD do carro.
5. Instrumentação suficiente para localizar as perdas do OBD e a lentidão CAN.
6. Roteiro físico executável, com critérios de aprovação e bloqueios específicos.
7. `STATUS.md`, `SESSION_HANDOFF.md`, `TASKS.md` e `docs/STATE_MATRIX.md` coerentes com as evidências.

## 2. Como iniciar sem perder trabalho já feito

### Passo 0 — recuperar e reconciliar o estado

No checkout **existente**, execute individualmente:

```bash
git status --short
git branch --show-current
git rev-parse HEAD
python .claude/skills/308os-session-recovery/state.py
```

Leia `CLAUDE.md`, o topo mais recente de `SESSION_HANDOFF.md`, `docs/DIRETRIZES_ESTEIRA.md`, `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md`, `TASKS.md`, `docs/STATE_MATRIX.md`, as ADRs pertinentes e o fluxo de release. Consulte `308OS_INSTRUCOES_CLAUDE_CODE.md` e `docs/Insst_inicial.md` conforme a orientação local, sem reinstalar automaticamente instruções históricas já superadas.

Compare o HEAD atual com a base acima. Não volte o repositório ao commit da revisão. Classifique cada item deste pacote como **ainda presente**, **corrigido com evidência**, **alterado e precisa de nova reprodução** ou **não aplicável com justificativa**. Se o Claude já estiver trabalhando, integre este pacote à fila em andamento; não crie uma segunda implementação concorrente.

Preserve alterações locais e de outros agentes. Não use `reset --hard`, limpeza destrutiva, stash automático ou substituição de `CLAUDE.md`. Se for necessário separar trabalho, use branch/worktree próprio a partir do commit de integração correto; confirme o ponto de partida. O checkout temporário de um agente não pode partir silenciosamente de uma branch antiga.

Localize os diagnósticos e APKs **no PC**. Um caminho registrado no handoff não prova que o arquivo existe. Não peça upload de dumps completos se eles já estiverem disponíveis localmente. Se faltar material, conclua tudo que independe dele e registre o arquivo exato que falta.

### Passo 1 — registrar a referência de comparação

Crie ou atualize um único documento de acompanhamento, preferencialmente `docs/plans/ESTABILIZACAO_APP_2026-12-07.md`, sem duplicar um equivalente já existente. Registre:

- HEAD, branch, versão do app e estado da árvore de trabalho.
- Versão instalada segundo a última evidência, separada da versão compilada.
- APK anterior e seu SHA-256 completo; não trate um prefixo no nome como hash verificado.
- Flags/configuração relevantes: protocolo OBD, perfil de PIDs, DSP, fonte de mídia e modo AA.
- Evidências reais, simuladas, inferências e pendências físicas em campos separados.
- Modelos e skills efetivamente disponíveis nesta sessão.

Não reexecute toda a suíte antes de cada leitura. Faça uma verificação inicial dirigida ao que mudou e use os gates completos no marco de integração.

## 3. Agentes, modelos e esforço

Use as definições **já existentes** em `.claude/agents/`. Os nomes abaixo são agentes reais do projeto. Os papéis especializados são atribuições de uma invocação, não plugins novos para instalar.

| Responsabilidade | Agente existente | Modelo | Esforço inicial | Escalar quando |
|---|---|---|---|---|
| Arquitetura, prioridades, contratos e integração | Sessão principal | `opus` | `medium` | Decisão difícil de protocolo, concorrência ou integridade: `high`, com motivo registrado |
| Validade dos sinais e cálculo de viagem | `android-developer` | `sonnet` | `medium` | Duas tentativas sem resolver uma regressão: revisão do principal e, se necessário, `high` |
| Áudio, fonte ativa e volante | `android-developer`, em outra tarefa | `sonnet` | `medium` | Conflito de arquitetura ou comportamento nativo ambíguo |
| APKs NWD, Binder, Raise e intents | `reverse-engineer` | `sonnet` | `medium` | Interface crítica sem evidência suficiente: principal decide o próximo experimento |
| UI localizada, rótulos, atalhos e ajustes simples | `android-developer` | `sonnet` | `low` | Mudança cruza contratos de dados, sessão AA ou mídia: `medium` |
| Instrumentação e analisadores locais | `toolkit-developer` | `sonnet` | `low` | Correlação complexa de relógios, parser ou concorrência: `medium` |
| Busca dirigida de documentos e símbolos | `research-assistant` | `haiku` | `low`, se suportado | Resultado inconclusivo após busca delimitada: Sonnet |
| Triagem de logs já selecionados | `log-analyzer` | `haiku` | `low`, se suportado | Exige hipótese causal ou mudança de código: Sonnet |
| Executar testes e relatar falhas | `test-runner` | `haiku` | `low`, se suportado | Não corrige implementação; devolve falha ao responsável |
| Revisão independente de regressões | `code-reviewer` | `sonnet` | `medium` | Integridade de histórico, migração ou guarda de TX exige análise adicional: `high` pontual |

**Máximo de três subagentes simultâneos**, além do principal, respeitando a capacidade disponível. Scripts determinísticos vêm antes de um agente. Não rode vários Opus para repetir a mesma análise. `firmware-engineer` existe, mas não entra nesta frente.

Os aliases precisam resolver para modelos realmente disponíveis. Confira `claude --version` e os controles de modelo/esforço da instalação; não fixe uma versão de modelo por memória. Quando suportado, o esforço pode ser definido na invocação do subagente ou no campo `effort` de sua definição. Preserve as ferramentas e permissões existentes. Se um modelo/cliente não aceitar esforço, registre essa limitação e use o comportamento padrão; escrever “low” no prompt não comprova uma configuração aplicada.

Para uma sessão nova, `claude --model opus --effort medium` é a intenção de configuração; use somente se as opções constarem na ajuda local. Não altere configurações globais para forçar todos os subagentes ao mesmo modelo. Confira o modelo real pelos registros; `python tools/agent_models.py --session <id_real>` já existe para essa finalidade. O resultado de um agente sobre seu próprio nome não é prova do modelo executado.

### Contrato obrigatório de delegação

Cada tarefa precisa de objetivo verificável, ID do backlog, modelo/esforço, arquivos permitidos, arquivos compartilhados reservados, evidência inicial, restrições e testes de aceite. Agentes não fazem commit, push, staging coletivo nem operação na central. O principal integra e é dono de `MainActivity`, `BoardModel`, `Prefs`, contratos compartilhados e documentos de estado até delegar explicitamente um arquivo. A definição atual de `android-developer` delimita `android/app/src/`; tarefas em `android/aaengine/` ou `android/audiodsp/` precisam dessa extensão explícita no contrato, preservando as restrições de hardware e sem alteração global de permissões.

Retorno de 150–300 palavras: conclusão; arquivos alterados; evidência `arquivo:linha`; testes e resultado real; risco residual; bloqueio; próxima ação. Detalhes extensos ficam em arquivo. Não duplicar investigação já concluída por outro agente.

### Ondas de trabalho

| Onda | Vaga 1 | Vaga 2 | Vaga 3 | Principal |
|---|---|---|---|---|
| A — confirmar o estado | Haiku: logs e versão | Sonnet RE: CAN/NWD e painel | Sonnet: mapa de áudio/volante, inicialmente leitura | Reconcilia mudanças e define contratos |
| B — corrigir fundamentos | Sonnet: validade e viagem, em sequência | Sonnet: baseline de áudio e roteador, arquivos exclusivos | Sonnet RE/toolkit: evidência CAN e OBD, sem alterar contratos concorrentes | Resolve interfaces e integra incrementos |
| C — completar integração | Sonnet: OBD e parser, após liberar telemetria | Sonnet: volante e chamadas | Sonnet: UI de viagem/AA/painel, após contratos estáveis | Revisa dependências e conflitos |
| D — fechar candidato | Sonnet: revisão independente | Haiku: gates de teste | Livre durante o congelamento; correções só depois dos resultados | Release, handoff e roteiro de campo |

Reduza o paralelismo quando duas tarefas precisarem do mesmo arquivo. Não crie locks improvisados que possam perder alterações; a atribuição do dono de cada arquivo deve ser explícita no plano. Durante revisão e gates, congele o snapshot candidato ou use checkout isolado imutável. Nenhum agente edita os arquivos que estão sendo testados. Uma correção posterior cria novo estado identificado e exige os gates pertinentes novamente.

## 4. Skills e ferramentas a usar

| Skill local confirmada | Quando aplicar |
|---|---|
| `308os-session-recovery` | Início, retomada e encerramento de cada marco |
| `308os-agent-orchestration` | Delegação, escolha de modelo e integração |
| `308os-token-efficiency` | Consultas, logs, contexto e saída de comandos |
| `308os-android-legacy` | Toda alteração em `android/` |
| `308os-nwd-reverse-engineering` | Análise dos APKs NWD e interfaces proprietárias |
| `308os-adb-diagnostics` | Instrumentação e preparação/execução autorizada de campo |
| `308os-backup-validation` | Verificar os arquivos necessários ao retorno e à preservação de dados |
| `find-skills` | Só se surgir uma capacidade ausente que impeça uma tarefa concreta |

Leia o `SKILL.md` pertinente antes de aplicá-lo. `308os-firmware-analysis` existe, mas não é necessária para estabilizar o app. Não invoque nomes apenas propostos em documentos antigos, como `308os-audio-system`, `308os-android-auto`, `308os-vehicle-api` ou `308os-ui-design`: eles não estavam instalados na árvore examinada.

Use **RTK, Graphify, Superpowers e Caveman se estiverem disponíveis na sessão**. Registros antigos de instalação não comprovam exposição atual. Não bloqueie as correções para instalar ferramentas, alterar hooks globais ou configurar contas.

- **RTK:** útil para saída dos testes Python. Use `git status`, `git diff`, `git show` e Gradle diretamente: `docs/AI_EFFICIENCY.md` registra perda de informação com wrappers nesses casos. Preserve o erro integral e o log bruto local. Evite transformações que removam valores de JSON de diagnóstico.
- **Graphify:** para consumidores, dependências e impacto. Comandos documentados no projeto: `graphify query "quem consome a velocidade CAN e calcula a distância da viagem?" --budget 800`, `graphify affected "NwdCarMerger"` e, quando necessário, `graphify update . --no-cluster`. Confira a sintaxe na versão instalada e confirme o resultado no código. **Não executar `graphify label`.** Sem a ferramenta, use `rg`.
- **Superpowers:** aplique as skills realmente expostas para planejamento, depuração, implementação, revisão e verificação. Não invente slash commands. Use testes de regressão nos defeitos relevantes; não crie uma bateria de testes que apenas repita uma alteração cosmética.
- **Caveman:** concisão nas atualizações e handoffs, preservando unidades, hipóteses, falhas e evidências. Se não estiver exposto, faça isso diretamente. Não esconder um bloqueio para encurtar a resposta.

Use Java 8/Views e APIs compatíveis com Android 7.1.1/API 25; JDK 17 no build conforme o projeto. Preserve ARMv7, 2 GB e 1024×600. Não introduza Compose, uma nova pilha Bluetooth, serviços pagos ou dependências nativas pesadas nesta correção.

## 5. Ordem de execução e critérios de aceite

As tarefas abaixo formam o backlog. **P0** impede considerar confiáveis os dados apresentados; **P1** impede considerar a função estabilizada. As dependências referem-se aos contratos e entregas offline; aceite físico permanece pendência de campo e não paralisa tarefas independentes. O estado físico só muda após evidência vinculada ao APK testado.

Nos pontos de entrada Java, os prefixos `vehicle/`, `media/`, `screens/`, `widget/`, `core/` e `projection/` são relativos a `android/app/src/main/java/br/os308/shell/`. Classes sem extensão referem-se aos símbolos existentes nesse conjunto, salvo indicação de outro módulo. Documentos e caminhos iniciados por `android/` ou `docs/` são relativos à raiz do repositório.

### STAB-00 — base, evidências e documentos contraditórios · P0

**Responsável:** principal + Haiku. **Depende de:** nada.

1. Conclua os passos 0 e 1 deste documento.
2. Localize os diagnósticos de 07/12 e correlacione com o APK instalado; não atribua a uma versão dados coletados em outra.
3. Marque como superada a hipótese de `docs/research/ELM_STABILITY_ANALYSIS.md` que espera `A6` e sugere `ATSP6`/`ATSPA6`. O handoff posterior registra **A5 em uma conexão**, ainda 1/3 da confirmação planejada. Preserve a história, acrescentando a correção datada.
4. Registre o que já foi corrigido. Exemplo: a troca de Trip A vencida por distância local já recebeu uma correção; não recrie esse bug ao acrescentar fallback.

**Aceite:** uma referência inequívoca de código, APK, configuração e evidência; nenhum estado “aprovado” baseado apenas em texto antigo.

### DATA-01 — validade por sinal e seleção de fonte · P0

**Responsável:** Sonnet telemetria. **Depende de:** STAB-00.

**Pontos de entrada:** `vehicle/NwdCarMerger.java`, `NwdCanProvider.java`, `BoardModel.java`, `NwdTripStore.java`, `RaiseTrip.java`, `RaiseConfidence.java`; respectivos testes.

Na base revisada, há validade CAN de até 30 s; um snapshot novo pode fazer um valor antigo parecer recém-medido. O merger renova campos não nulos de callbacks e o modelo usa a idade do snapshot quando não há informação individual. Isso pode dar preferência à velocidade CAN antiga diante de OBD recente e afetar a integração de distância. É um risco demonstrável no código; **não está provado que seja a causa específica da diferença 92,1 km × 68 km vista em campo**.

Faça:

1. Defina um contrato por sinal com valor/unidade, origem, instante de recebimento, instante de medição quando conhecido e qualidade/confiança. Não invente um timestamp de medição que o provedor não oferece.
2. Separe **dado atual**, **último valor retido**, **estimativa** e **indisponível**. A UI pode reter um valor identificado; o integrador não pode reutilizá-lo indefinidamente como uma nova medição.
3. Preserve o instante individual ao gerar snapshots. Um callback sobre portas não deve rejuvenescer a velocidade sem evidência de uma nova observação dela.
4. Diferencie sinais periódicos e estados por evento. Velocidade constante com novas amostras pode ser válida; porta que não muda pode continuar no mesmo estado. Não invalide simplesmente porque o número se repetiu.
5. Use tempo monotônico para idades dentro de uma inicialização e horário civil para o histórico. Trate reboot, mudança da hora do carro e retomada sem comparar relógios monotônicos de boots diferentes.
6. Defina limites por métrica e uso com base na cadência medida. Não reaproveite 30 s/60 s como validade genérica. Enquanto não houver cadência confiável, adote uma política conservadora explícita e registre a pendência de calibração.
7. Se CAN não atender ao limite de idade da velocidade, selecione OBD válido; se ambos faltarem, registre lacuna. Não use um valor vencido para fabricar continuidade.
8. Preserve `UNVERIFIED` dos campos Raise que ainda não foram confirmados. A existência de parser ou de fixture não é validação física.

**Aceite offline:** o teste mantém a idade do sinal através de snapshots, seleciona OBD recente contra CAN vencido e não incrementa distância com velocidade vencida. Há casos de callback de outro campo, valores constantes realmente recebidos, perda/retorno, reboot e relógio civil alterado. Estados por evento mantêm sua semântica. Todas as telas mostram a mesma qualidade para o mesmo sinal.

### TRIP-01 — uma viagem persistente e cobertura de combustível correta · P0

**Responsável:** mesmo Sonnet da telemetria, após DATA-01. **Depende de:** DATA-01.

**Pontos de entrada:** `TripEstimator`, `BoardFeed`, `MyTripService`, `MyTripRecorder`, `MyTrip`, `TripSegment`, `TripRaiseDelta`, `SqliteTripRepository`, `HistoryScreen` e testes de viagem.

O histórico por viagem **já existe**. Corrija e complete esse caminho; não crie um segundo gravador paralelo. A base revisada permite uma viagem aparentar 100% de cobertura de combustível quando a velocidade CAN fica em zero e a leitura de combustível desaparece durante uma parada.

**Regressão obrigatória:** 10 km cobertos, 1 L contabilizado; depois 600 atualizações consecutivas de 1 s parado, mantendo velocidade CAN válida em zero, ACC ativo, combustível desconhecido e ausência de janela Raise que cubra o intervalo. Não represente essa parada por uma única chamada após um salto de 600 s: isso testa outra lacuna. Na lógica anterior, cobertura por distância pode ficar em 100%, `incomplete=false`, `gapMs=0`, 10 km/L e custo de 1 L como se a viagem estivesse completa. **ACC ativo não prova motor funcionando nem desligado; ausência de combustível não prova consumo zero.**

Faça:

1. Propague a validade de combustível até o gravador, inclusive com velocidade zero. Não deduza cobertura só da distância que recebeu estimativa.
2. Diferencie combustível observado/derivado válido, zero comprovado por estado suficiente, estimativa válida e desconhecido. Um número zero sozinho não resolve a origem.
3. Registre lacunas de combustível por **tempo e distância**, separadas de lacunas de velocidade. Cobertura de distância igual a 100% não elimina minutos sem informação sobre combustível.
4. Permita reconciliar uma lacuna apenas quando uma janela Raise realmente a cubra com critérios verificáveis. Não some duas vezes os mesmos litros. Preserve a limitação de arredondamento de distância/média do computador de bordo: combustível derivado de deltas é uma estimativa calculada desses acumulados.
5. Calcule média como distância coberta dividida pelos litros do mesmo intervalo; não faça média aritmética de km/L nem divida a distância total por litros de uma amostra parcial. Sem cobertura suficiente, mostre “parcial” ou “indisponível”; custo também deve refletir essa limitação.
6. Mantenha ID da viagem, início/fim, duração, movimento/parada, distância, combustível, método, cobertura, qualidade, versão do cálculo e eventos de perda/retorno. Aproveite o esquema existente antes de acrescentar colunas.
7. Desconexão OBD ou AA não inicia nem encerra outra viagem automaticamente. Teste ACC/reinício/atualização e a política existente de encerramento; preserve dados numa atualização e evite viagem duplicada.
8. Planeje migração SQLite não destrutiva e teste com um banco anterior. Histórico antigo sem evidência temporal suficiente deve ser marcado como qualidade legada/desconhecida; não o reclassifique retroativamente como completo e não fabrique amostras ausentes.
9. Separe cobertura de precisão do método. A estimativa por MAP/RPM/IAT usa eficiência volumétrica padrão de 0,80 na base, sem calibração comprovada para este motor. Uma viagem integralmente coberta por essa estimativa continua sendo estimada. Registre método/parâmetros por viagem e prepare comparação com referências no mesmo intervalo, considerando arredondamentos; não ajuste um fator automaticamente a partir de uma única viagem nem chame a estimativa de leitura direta de combustível.

**Aceite offline:** o cenário de 600 s fica parcial/desconhecido para combustível; desligamento comprovado é tratado separadamente; uma janela Raise válida pode reconciliar sem duplicar; interrupção do processo não duplica a viagem; migração preserva linhas e identidade; zero distância/zero litros não gera divisão inválida. A UI distingue claramente média parcial e média da viagem completa, preservando a classificação estimada quando esse for o método.

### UI-01 — Trip A, Trip B e Minha viagem com significado constante · P0

**Responsável:** Sonnet UI. **Depende de:** contratos DATA-01/TRIP-01.

**Pontos de entrada:** `BoardModel`, `widget/AaTripColumn`, `HistoryScreen`, Home e telas de bordo.

Trip A e Trip B pertencem ao computador de bordo. **Minha viagem** pertence ao registro por trajeto do app. Não substitua um pelo outro quando houver perda de sinal. Na coluna do AA, a base mistura métricas de Trip A com duração local e não rotula adequadamente `STALE`.

Use um escopo explícito para cada conjunto de métricas. Na visão “Minha viagem”, distância, média e duração precisam se referir ao mesmo ID e intervalo. Preserve acesso a A/B e rotule os campos. Corrija as marcas de vencido, estimado, parcial e indisponível em Home, bordo, histórico e AA dividido. Preserve o visual aprovado, a marca e a navegação essencial; não redesenhe a interface para resolver um contrato de dados.

**Aceite:** perder Raise não transforma Trip A em Minha viagem; o AA dividido nunca omite a condição vencida; a mesma viagem tem os mesmos números e qualidade em todas as telas. Teste o conjunto de apresentação, não apenas textos isolados.

### NATIVE-01 — recuperar o painel original do carro · P1

**Responsável:** Sonnet RE + Sonnet UI, em sequência. **Depende de:** STAB-00; pode avançar em paralelo à telemetria.

**Pontos de entrada:** `core/Apps.java`, `screens/SettingsScreen.java`, `AppsScreen.java`, APKs NWD já extraídos.

O atalho atual aponta para `com.android.car.setting`; `com.nwd.can.setting` também aparece no catálogo. Isso não prova qual activity corresponde ao ajuste de hora e à tela superior deste Peugeot.

1. Identifique package/activity, exportação, intent e pré-condições pelos APKs reais e pelos relatórios locais.
2. Crie um acesso claro a **Configurações originais do carro**, reutilizando o recurso nativo e retornando corretamente ao Shell.
3. Trate ausência da activity e erro de lançamento com mensagem compreensível; não abra uma tela errada silenciosamente.
4. Não remova, substitua nem desabilite os aplicativos NWD que preservam essas funções.

**Aceite offline:** resolução e fallback testados; caminho documentado com evidência do APK. **Aceite físico:** o usuário alcança o menu correto de hora e tela superior e volta ao 308 OS. Abrir o menu não é autorização para alterar configurações automaticamente.

### AUDIO-01 — estabelecer uma referência sonora e um dono de cada ajuste · P1

**Responsável:** Sonnet mídia. **Depende de:** STAB-00.

**Pontos de entrada:** `screens/EqScreen`, `media/NwdMediaControl`, `screens/audio/SourceStatus`, `projection/AndroidAaEngine` e `:audiodsp`.

Não está demonstrado que dois equalizadores estejam sendo reescritos continuamente. O DSP próprio afeta os caminhos que passam por ele; FM e Bluetooth nativo podem ter cadeia diferente. A configuração intocada do AA já tem bypass. Determine a cadeia realmente ativa antes de atribuir causa.

1. Faça uma matriz por fonte: AA, reprodução local, Bluetooth nativo, FM e chamada. Anote quem controla volume, tom/EQ, ganho, foco e saída.
2. Estabeleça uma comparação A/B com o mesmo arquivo, fonte e volume, começando por DSP próprio em bypass e parâmetros nativos conhecidos. Não mude vários ganhos de uma vez.
3. Corrija leitura de parâmetros e UI para mostrar o estado atualmente publicado pela NWD depois de presets/alterações nativas. Distinga solicitado, refletido pela NWD, indisponível e não confirmado, preservando a semântica de `NwdMediaOutcome`. Readback de Settings confirma configuração publicada; não mede sua aplicação acústica no hardware.
4. Se houver função de restauração, persista a referência nativa antes da primeira alteração, com identificação e versão suficientes. A base em memória se perde com o processo; não a substitua a cada novo ajuste. Persistência não autoriza reaplicar automaticamente no boot, na troca de tela ou de perfil: restauração é explícita, respeita guardas e informa falha/aplicação parcial.
5. Separe “processador preparado” de “áudio recentemente processado”. Número de estágios/streams alocados não comprova PCM fluindo.
6. Use apenas os controles de mídia NWD já permitidos e verificados. Preserve a independência da guarda de comandos veiculares.

**Aceite offline:** atualização de UI após preset, persistência/restauração da referência e atividade real têm testes úteis. **Aceite físico:** som nativo e AA em bypass têm comparação registrada; nenhum ajuste muda sem uma ação identificável; não há saltos, duplicação de ganho ou interrupções reproduzíveis atribuíveis ao novo caminho. Se a queixa persistir, registre a cadeia e a condição exata em que ocorre.

### MEDIA-01 — unificar fonte ativa, volante e interrupções · P1

**Responsável:** Sonnet mídia + RE de eventos. **Depende de:** AUDIO-01 e contratos definidos pelo principal.

**Pontos de entrada:** `MediaHub`, `NwdMediaDecode`, `AaEngineService`, `EmbeddedAaProjection`, `CallMonitor`; componentes de mídia do upstream OHU no commit já incorporado.

A rota atual de comandos de mídia não possui destino AA equivalente aos destinos nativos. Metadados AA na Home não bastam para controlar a sessão. O OHU da mesma revisão já contém tratamento de `com.nwd.action.ACTION_KEY_VALUE`; o adaptador foi omitido na integração. Isso é uma referência útil, ainda dependente de validação do evento real.

1. Defina um único roteador para play/pause, próxima/anterior e comandos suportados, com fonte ativa explícita. Bluetooth conectado não significa que ele é a fonte tocando. O comando carrega origem e, quando houver, destino explícito: o cartão AA comanda AA; um controle identificado de rádio/BT comanda sua fonte; controles genéricos e volante seguem a política de fonte ativa. Selecionar uma fonte é uma ação própria.
2. Faça controles de tela e entradas de volante convergirem nesse contrato sem perder seu contexto. Play no cartão AA enquanto FM toca não pode ser convertido em comando ao FM. Desconectar AA não deve redirecionar um comando pendente a outra fonte. Preserve o controle nativo de volume e telefone até existir evidência para integrar algo diferente.
3. Capture os eventos reais: action, extras e tipos, código, press/release, repetição, duração e contexto da fonte. O upstream lê `extra_key_value`, mas não resolve `extra_key_type` da NWD; não copie a suposição de clique único.
4. Elimine duplicatas pela identidade e sequência observadas, sem debounce amplo que engula dois comandos legítimos. Teste toque, pressão longa, soltura e troca de fonte.
5. Se usar `MediaSession`, implemente o ciclo de vida e ative a sessão quando ela for a responsável. Evite sessão eternamente ativa capturando FM/BT nativo. Use APIs disponíveis na API 25.
6. Torne a observação de chamada compartilhada pelos consumidores que precisam dela. Hoje `CallMonitor` depende da seleção/configuração de pausa do OBD; o AA precisa do sinal mesmo com OBD ou essa preferência desligados. Preserve estado atual com qualidade e reenvie-o ao AA em bind/rebind, inclusive se a chamada começou antes da conexão. `EmbeddedAaProjection.onCall` não retém esse estado na base revisada. Separe a política de áudio/vídeo da janela de assentamento de 10 s usada para reabrir OBD; preserve ambas conforme sua finalidade.
7. Não injete broadcasts de volante nem comandos arbitrários no MCU para simular o resultado. Replay de eventos é um teste offline do adaptador.

Se faltar captura real do volante, conclua logger passivo, ciclo de vida, roteador e testes dos eventos conhecidos. Mantenha códigos não validados sem encaminhamento; não invente mapeamento e não pare as outras integrações.

**Aceite offline:** uma intenção gera uma ação no destino correto, preservando destino explícito; repetição/long press têm semântica testada; fonte conectada e inativa não rouba comando. Cubra AA com OBD desligado, preferência de pausa desligada, chamada antes da conexão, morte/rebind de `:aa` durante chamada, ré e chamada encerradas em ambas as ordens e retorno de estado desconhecido sem suspensão presa. **Aceite físico:** cada tecla testada tem evento observado, ação esperada e contagem; não há comando duplicado entre nativo e app.

### CAN-01 — medir o caminho real e a causa da lentidão · P1

**Responsável:** Sonnet RE + toolkit. **Depende de:** STAB-00; instrumentação integra após DATA-01.

O caminho existente é **rede do carro → caixa Raise → interface proprietária NWD → app**. A presença de um sinal no barramento PSA não garante que a Raise o exponha. O app já lê interfaces NWD e quadros registrados; “ler diretamente da caixa” exige identificar exatamente qual interface está disponível.

1. Crie uma matriz: sinal, origem candidata, interface observada, unidade/conversão, exemplo real, frequência, condição de emissão, confiança e consumidor no app.
2. Meça quatro instantes quando disponíveis: chegada do quadro/evento original, recebimento no adaptador, publicação no modelo e apresentação. Preserve o domínio de relógio e a precisão de cada registro.
3. Compare, com o carro parado, recepção com a tela nativa fechada e aberta. Não automatize abrir/fechar a tela original para obter dados: isso pode disputar foco com o AA.
4. Releia `NWD_TRIPINFO_RE.md` e `NWD_CANSETTING_RE_2.md`. Os registros descrevem consultas de Trip acionadas pelo painel nativo, com respostas rápidas, mas isso não prova atualização periódica fora dele.
5. Prefira um caminho estruturado já exposto se houver evidência de que entrega os campos. Não invente um Binder de leitura de TripInfo que o APK não exporta.
6. Mantenha um único dono da UART, o serviço NWD. Não abra `/dev/ttyS4` como segundo leitor nem a trate como SocketCAN bruto.

**Aceite:** a lentidão é atribuída a uma etapa medida ou permanece explicitamente indeterminada; cada sinal promovido a confiável tem exemplo real e validação de unidade. Sinais apenas documentados no PSA-RE continuam candidatos.

### CAN-02 — proposta concreta de consulta ativa restrita · P1, condicional

**Responsável:** principal + RE + revisor. **Depende de:** CAN-01.

Há uma restrição específica: ADR-004/ADR-006 e o Complemento 1 de `docs/DIRETRIZES_ESTEIRA.md` proíbem o app de enviar `0x8F`. Uma consulta de informação também produz escrita na UART. A autorização ampla de desenvolvimento não deve ser reinterpretada como revogação silenciosa dessa restrição.

Prepare **offline** uma ADR com o próximo número livre, contendo: evidência do APK e das consultas observadas; objetivo; mensagens permitidas; interface NWD que continua dona da UART; frequência máxima justificada; timeout/recuo; desligamento; correlação da resposta; checksum; testes negativos; ensaio físico e reversão. Desenhe uma API restrita a consultas nomeadas, nunca um canal genérico de bytes. Mantenha a Vehicle API de dados separada da eventual API de consulta.

Antes de habilitar TX, confira se a autorização vigente cobre explicitamente essa revisão. Se não cobrir, apresente **essa proposta concreta** ao usuário, explicando a proibição específica. Até lá, mantenha `NwdTxGuard` e seus testes de recusa intactos; avance em decoder puro, testes e desenho. Não relaxe a guarda para contornar a decisão. Não bloqueie DATA, TRIP, áudio, OBD ou AA por isso.

**Aceite offline:** proposta revisável e testes demonstrando rejeição das mensagens fora do conjunto planejado, sem habilitação de TX no app. **Aceite de habilitação:** autoridade e evidência suficientes registradas na ADR, opção inicialmente desligada, validação física delimitada e retorno imediato ao caminho anterior.

### OBD-01 — estabilidade por camada e perfil de leitura enxuto · P1

**Responsável:** Sonnet telemetria, após liberar DATA/TRIP. **Depende de:** STAB-00/DATA-01.

**Pontos de entrada:** `Obd2VehicleProvider`, `ObdScheduler`, `ElmSession`, `ElmTransport`, `ObdProtocolMemory`, `ObdPidMetrics`, `ObdGuard`, `CallMonitor` e testes de descompasso/reinit.

1. Separe estados: transporte Bluetooth/RFCOMM aberto, ELM respondendo, protocolo ECU confirmado, PID válido e sinal ainda atual. “Conectado” não equivale a “dados ao vivo”.
2. Registre por requisição: comando/PID, início/fim, resposta sanitizada, classe de resultado, protocolo e motivo de recuperação. Limite volume e retenção dos logs.
3. Trate resposta atrasada, fragmentada, prompt sobrando e resposta de outro PID. Nenhuma sobra pode virar dado do comando seguinte. Aproveite os testes existentes antes de criar um parser paralelo.
4. Confirme `ATDPN` depois de DATA válido em três conexões independentes. **A5 indica seleção automática do protocolo 5, KWP fast init; não é A6/CAN.** Uma observação ainda não justifica forçar permanentemente o protocolo. Preserve a política de memória/fallback já implementada e sua flag desligada por padrão quando aplicável.
5. Comece com poucos PIDs suportados e necessários. RPM e temperatura, quando suportados; MAP/IAT somente na cadência necessária ao método de combustível; velocidade OBD como fallback de CAN realmente válido. Diagnósticos lentos ficam fora do ciclo rápido. Não fixe taxas acima do que a ECU e a pilha GOC sustentarem.
6. Separe timeout do transporte, tempo do ELM e prazo da ECU. Avalie uma variável por experimento: conjunto de PIDs, cadência, timeout ou recuperação. Reduzir backoff pode reduzir um buraco sem resolver sua causa.
7. Preserve a cooperação com telefonia, ACC e cancelamento assíncrono. Não mate o Bluetooth nativo nem force reinit em loop para exibir conexão.
8. Se necessário, compare o mesmo adaptador com um cliente conhecido, um cliente por vez e carga semelhante. Não proponha troca para USB como requisito desta etapa.

**Aceite offline:** respostas mal associadas são rejeitadas; estado vivo expira corretamente; reconexão e chamadas não prendem threads nem corrompem a sessão; allowlist permanece fechada. **Aceite físico:** três conexões independentes chegam a DATA válido; tempo até primeiro DATA, maior lacuna e taxa válida por PID atendem às metas registradas antes de avaliar o candidato, com comparação reproduzível e sem regressão em chamada/AA. Defina essas metas a partir da baseline e da necessidade do app, sem inventar um limite universal para KWP. Se uma meta falhar, faltar evidência ou a causa externa continuar aberta, mantenha “medido, ainda experimental”. Uma conexão bem-sucedida não comprova estabilidade.

### AA-01 — minimizar, abrir e dividir com dados coerentes · P1

**Responsável:** Sonnet UI/AA. **Depende de:** UI-01; revisão integrada com MEDIA-01.

**Pontos de entrada:** `MainActivity`, `screens/AutoScreen`, `widget/AaTripColumn`, `EmbeddedAaProjection`, superfície/serviço do motor incorporado.

O app já implementa AA minimizado, dividido e cheio. É uma composição do próprio app com seu motor AA, não uma dependência do modo multiwindow do Android nem prova de necessidade de ROM.

1. Preserve “conectar minimizado” e continuidade de áudio. Separe claramente **preferência para a próxima conexão** de **mudar o modo agora**.
2. Ao bloquear uma mudança por ré/suspensão, dê um motivo visível e recupere o estado corretamente. Não retorne silenciosamente.
3. Faça o modo dividido usar métricas do mesmo escopo de viagem, com idade/qualidade visível.
4. Verifique resize, superfície, toque nas bordas/cantos e retorno de foco. Queda do OBD não pode impedir AA nem apagar dados CAN válidos.

**Aceite offline:** estados, geometria, bloqueios e apresentação testados. **Aceite físico:** mesma sessão USB percorre minimizado → aberto → dividido → lado invertido → cheio → minimizado; áudio e toque continuam corretos; chamada/ré e retorno funcionam. Emulador não valida decoder, USB, áudio ou toque físicos da T3.

## 6. Repositórios e fontes: função exata de cada um

Use os clones externos existentes, quando disponíveis, e fixe a revisão consultada. Se precisar clonar uma referência, mantenha-a fora do repositório do app, por exemplo no diretório externo já adotado no PC. Não faça atualização geral de dependências durante a estabilização.

| Fonte | Revisão de referência | Para quê | Limite |
|---|---|---|---|
| [308OS](https://github.com/brunosousa6/308OS) | Base `1f1526e54c1cdad97fee5f6414c7f965f618d9eb`; trabalhar no HEAD reconciliado | Implementação, testes, ADRs, evidências e release | Único repositório de produto desta entrega |
| [Open Headunit](https://github.com/andreknieriem/open-headunit/tree/388a2a2f293ba55c98af425cad65dbc198062c99) | `388a2a2f293ba55c98af425cad65dbc198062c99` | Comparar adaptadores de teclas e MediaSession omitidos | Já é a base de `aaengine`; AGPL-3.0, preservar notices; não importar serviço inteiro ou hacks de outra central |
| [PSA-RE](https://github.com/prototux/PSA-RE/tree/67f7581e7622410efdbb29c7eda3b86982b9b450) | `67f7581e7622410efdbb29c7eda3b86982b9b450` | Candidatos de sinais, unidades e arquitetura PSA | Apache-2.0; use o extrator existente; não prova exposição pela Raise |
| [AOSP frameworks/base](https://github.com/aosp-mirror/platform_frameworks_base/tree/android-7.1.1_r1) | Tag `android-7.1.1_r1` | Contratos MediaSession, KeyEvent e AudioManager da API 25 | Cabeçalhos Apache-2.0; referência, sem portar framework ou exigir API 26 |
| [ELM327DSK](https://www.elmelectronics.com/wp-content/uploads/2017/01/ELM327DS.pdf) | Datasheet oficial, revisão DSK | `ATDPN`, protocolos, timeouts e seleção | Documento do fabricante, não biblioteca; clone ELM pode divergir |
| [python-OBD](https://github.com/brendan-w/python-OBD/tree/a378bdd81d58c67d08050e4244173a9a7dbda73d) | `a378bdd81d58c67d08050e4244173a9a7dbda73d`, 0.7.3 | Referência independente de parser/inicialização se necessário | Não adicionar Python ao app; licença declarada GPL-2.0-only com cabeçalhos divergentes, conferir antes de adaptar código |
| [W3C Audio EQ Cookbook](https://www.w3.org/TR/2021/NOTE-audio-eq-cookbook-20210608/) | Nota de 08/06/2021 | Conferir matemática dos filtros existentes, se a falha exigir | Referência matemática; licença W3C Software and Document; não resolve roteamento de áudio |

Ferramentas de desenvolvimento: [RTK](https://github.com/rtk-ai/rtk), [Graphify](https://github.com/Graphify-Labs/graphify), [Superpowers](https://github.com/obra/superpowers), [Caveman](https://github.com/JuliusBrussee/caveman). Use a versão já instalada e registre-a; as revisões consultadas constam no anexo de fontes. Esses repositórios não são dependências do APK.

Não acrescentar OpenAuto/Linux, firmware de bridges PSA, AOSP completo ou outro motor AA como novo projeto obrigatório. Só busque mais fontes para responder a uma dúvida específica restante. Antes de copiar código, confira licença, avisos e compatibilidade com o módulo de destino; preserve a atribuição existente.

## 7. RELEASE-01 — testes e gates de integração

### Durante o desenvolvimento

Faça uma reprodução antes da correção, quando praticável, e um teste que expresse o comportamento esperado. Use relógio e transportes controláveis para timeout, frescor, reinit e interrupção. Não use sleeps longos ou stubs que eliminem justamente a lógica sob teste. Implemente regressões com as classes reais do projeto; o cenário descrito no TRIP-01 é uma especificação, não uma suíte já adicionada por este pacote.

Teste somente os módulos e riscos afetados enquanto itera. Em alterações puramente visuais e reversíveis, verificação dirigida no layout basta, salvo um risco concreto de regressão. Conserve fixtures sanitizadas e pequenas; logs brutos, VIN, MAC, endereços pessoais, APKs e bancos ficam fora do Git.

### Gate completo do candidato

Confira primeiro `.github/workflows/ci.yml` atual. Na base revisada, o gate é:

```bash
python -m unittest discover -s tests -v
```

RTK pode envolver esse comando se disponível. Os testes PowerShell usam um transporte falso `.cmd` e devem rodar no Windows:

```powershell
pwsh -NoProfile -File tests/test_scripts.ps1
```

No diretório `android`, com JDK 17, Linux/WSL:

```bash
./gradlew --no-daemon testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest
./gradlew --no-daemon lintEvalDebug lintLauncherDebug :nwdsim:lintCanDebug :nwdsim:lintBtDebug :nwdsim:lintSettingDebug :nwdsim:lintRadioDebug :aaengine:lintDebug :audiodsp:lintDebug
./gradlew --no-daemon assembleEvalDebug assembleLauncherDebug
```

No Windows use `gradlew.bat`. Descubra o JDK 17 instalado; não copie um caminho antigo sem confirmar. Não envolva Gradle em RTK. Preserve contagens reais e relatórios. Um gate que não rodou fica **não executado**, com motivo; não herda o “verde” de outro commit.

Faça revisão independente do diff, especialmente de idade de sinais, cobertura, migração SQLite, duplicatas de mídia e guardas. O revisor precisa apresentar cenários concretos e arquivos, não apenas dizer “LGTM”. Corrija os achados relevantes e repita somente os testes afetados, além dos gates exigidos.

## 8. Candidato e próxima visita

Prepare o APK e o roteiro antes de pedir qualquer decisão física. Use o processo de versão e assinatura existente. Não gere número de versão arbitrário neste documento. Arquive o candidato por versão e hash; mantenha uma cópia verificável do APK anterior e preserve o banco de viagens por um método consistente suportado. Copiar apenas o arquivo principal de um SQLite ativo em WAL não garante um backup completo.

O handoff da base cita `backups/apk/27_launcher_50171e1f71b2.apk` como instalado e `23_launcher_brand_17c90f94e729.apk` como retorno com marca. **Confirme existência, integridade, assinatura e compatibilidade de dados antes de depender desses arquivos.** Se houver migração de schema/formato, teste a leitura de uma cópia pelo caminho de retorno escolhido ou documente retorno com restauração do backup consistente. Hash e assinatura não comprovam compatibilidade do banco. Não desinstale o app para contornar uma instalação, pois isso pode apagar o histórico.

Antes de instalar ou retornar APK, use o procedimento `PREPARE_UPDATE` já implementado na versão instalada e registre o resultado. Confirme liberação de AA/USB/áudio/OBD e a marca de reinício planejado da viagem; `unconfirmed` ou timeout não são comprovação de liberação. Se cancelar a instalação, use `CANCEL_UPDATE` conforme o runbook. Não improvise comandos a partir de versões antigas.

Na visita, siga `docs/RUNBOOK_CENTRAL.md` e os scripts com `scripts/lib/Adb308.psm1`. A disponibilidade e a autorização do carro são as da sessão vigente; um IP antigo não prova que a central está acessível hoje. Offline, use somente simulação. Exemplo existente:

```powershell
pwsh scripts/run_diagnostics.ps1 -Simulate
```

Instalação, mudança de configuração, captura deliberada de teclas e ensaios de interface devem ocorrer com o carro parado. Se houver um trajeto normal para observar consumo e estabilidade, mantenha apenas registro passivo já preparado, sem solicitar interação do motorista. Não atualize o APK no meio da comparação.

### Sequência física mínima

1. Registrar APK/configuração e som nativo de referência; confirmar acesso às configurações originais do carro.
2. Conferir origem/idade dos sinais e comportamento quando o OBD é interrompido; não desconectar chicotes ou interferir no barramento para simular falha.
3. Confirmar protocolo e primeiro DATA nas conexões previstas; observar chamada/retorno sem reiniciar arbitrariamente a pilha nativa.
4. Validar volante por fonte, incluindo comandos repetidos e pressão longa quando houver suporte observado.
5. Percorrer os modos AA na mesma conexão USB; conferir toque, áudio, ré/chamada e retorno.
6. Em trajeto observado passivamente, comparar Minha viagem e referências do carro no mesmo intervalo; distinguir os acumulados A/B e não zerá-los sem instrução do usuário.
7. Conferir histórico e persistência depois da parada/reinício e registrar cada resultado com evidência e versão.

Os limites de cadência e metas de melhora são critérios de engenharia a definir com as medições, não garantias do fabricante. Sempre registrar quantidade de amostras, maior lacuna, motivos das interrupções e condições do teste. Pausa intencional durante chamada não conta como queda inesperada, mas seu retorno deve ser verificado.

## 9. Critério de conclusão e política de continuidade

Use somente estes estados no acompanhamento: **não iniciado**, **em execução**, **corrigido e testado offline**, **pendente de campo**, **validado em campo**, **bloqueado por decisão específica**. Teste simulado não vira evidência física.

Uma função não fica “estável” porque compila, porque existe uma tela ou porque passou uma vez. Para o candidato offline, exigem-se correções P0, testes relevantes, revisão e build/gates. Para estabilização física, cada função precisa do aceite registrado no APK correspondente. Se hardware ou autoridade impedir um item, mantenha o limite explícito e conclua o resto da fila.

O principal faz commits por marcos coerentes, somente com arquivos nomeados e diff inspecionado. O `CLAUDE.md` examinado já autoriza commit/push no remoto existente ao fechar etapas; confirme a política atual e cumpra-a sem pedir novamente autorização rotineira. Não force push, não altere credenciais, não publique binários/logs pessoais e não envie mensagens a terceiros.

Atualize os documentos de continuidade com: problema, causa demonstrada ou hipótese, mudança, testes, APK, evidência física, pendência exata e próxima ação. Evite percentuais subjetivos de progresso e contagem de testes como sinônimo de confiabilidade.

### Relatório final que o Claude deve entregar ao usuário

1. Em linguagem simples: o que ficou confiável, o que foi corrigido e o que ainda depende do carro.
2. Tabela por frente: dados/viagens, CAN, OBD, áudio, volante, painel original e AA.
3. Commit, versão e hash do candidato; versão de retorno e integridade verificada.
4. Testes realmente executados e falhas/limitações, com caminhos dos relatórios.
5. Roteiro curto para a próxima visita e a única decisão específica de CAN, se ainda necessária.

**Não termine perguntando genericamente se deve continuar. Termine todo o trabalho autorizado que puder ser concluído e deixe apenas bloqueios concretos, com o próximo passo preparado.**

## 10. Mapa de evidências da revisão

Os caminhos Java abreviados abaixo usam o prefixo `android/app/src/main/java/br/os308/shell/`; caminhos de documentos e módulos são relativos à raiz, na revisão fixada no cabeçalho. Use `rg` para localizar símbolos no HEAD atual. O anexo `03_FONTES_E_EVIDENCIAS.md` oferece links e revisões adicionais.

| Achado | Evidência inicial |
|---|---|
| Estado instalado e pendências reais | `SESSION_HANDOFF.md`, topo de 07/12 08:20; `STATUS.md`, registros de 07/12 |
| Validade CAN/idade de snapshot | `vehicle/NwdCanProvider.java`, `NwdCarMerger.java`, `BoardModel.java`; testes correspondentes |
| Cobertura temporal de combustível ausente | `vehicle/TripEstimator.java`, `MyTripRecorder.java`, `MyTrip.java`, `BoardFeed.java`, `MyTripService.java` |
| Coluna AA omite vencido e mistura escopos | `widget/AaTripColumn.java`, `BoardModel.java` |
| Consultas Trip pelo painel nativo | `docs/research/NWD_TRIPINFO_RE.md`, `NWD_CANSETTING_RE_2.md` |
| Restrição explícita a TX | ADR-004, ADR-006, `docs/DIRETRIZES_ESTEIRA.md`, `vehicle/NwdTxGuard.java` |
| Hipótese de protocolo obsoleta | `docs/research/ELM_STABILITY_ANALYSIS.md`, comparado ao handoff posterior A5 |
| Mídia/volante e estado de áudio | `media/MediaHub.java`, `NwdMediaControl.java`, `screens/EqScreen.java`, `screens/audio/SourceStatus.java`, serviço AA |
| Atalho de configurações originais | `core/Apps.java`, `screens/SettingsScreen.java`, relatórios de APKs locais |
| Motor AA e origem | `android/aaengine/NOTICE`, `docs/research/OPEN_HEADUNIT_DIFF.md` |

### Limite desta instrução

Este pacote resulta de revisão de código, testes/reproduções de lógica descritos na análise e pesquisa de fontes primárias. Ele não instala correções, não valida o carro e não substitui os logs originais disponíveis no PC. As tarefas são instruções para o Claude executar no estado atual, reconciliando mudanças posteriores à base examinada.
