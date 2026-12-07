# Delegação pronta para o Claude principal

Use junto da instrução mestra. Estes são **briefings de tarefas**, não novas skills nem arquivos para substituir automaticamente `.claude/agents/`.

## Preparação do principal

Leia a definição do agente existente antes de chamá-lo. Confirme que ferramentas e diretórios permitidos cobrem a tarefa. O `android-developer` atual tem escopo descrito como `android/app/src/`; se uma tarefa exigir `:aaengine` ou `:audiodsp`, delimite e registre essa ampliação de escopo de implementação sob a autonomia vigente, sem ampliar permissões de hardware. Não peça ao agente para ignorar sua definição.

Utilize o parâmetro de esforço realmente suportado pela instalação. Se necessário, uma alteração pontual no frontmatter **do projeto** pode expressar `model: sonnet` e `effort: medium`, preservando o restante. Confirme a compatibilidade e a configuração efetiva; não crie vários arquivos permanentes só para distinguir invocações. Não altere configuração global, modelos permitidos ou ferramentas para contornar restrições.

Máximo de três subagentes simultâneos. Um arquivo compartilhado tem um único dono por vez. Registre no plano o dono de `BoardModel`, `MainActivity`, `MediaHub`, `Prefs`, contratos de veículo, schema SQLite e documentação de estado. O principal integra contratos antes de liberar consumidores.

## A. Triagem inicial

**Agente:** `research-assistant` ou `log-analyzer`, conforme ferramentas necessárias. **Modelo:** Haiku. **Esforço:** baixo se suportado. **Somente leitura.** O `log-analyzer` não executa comandos; use scripts pelo principal ou `toolkit-developer` quando necessário.

> Objetivo: concluir a parte factual de STAB-00. Leia o topo do handoff, versão e trechos de logs apontados pelo principal. Relacione versão instalada, commit, condições da coleta, protocolo observado e falhas. Separe fato, hipótese e ausência de evidência. Não leia diretórios inteiros nem logs completos no contexto. Não corrija código, não toque na central e não repita pesquisa já concluída. Entregue uma tabela curta com evidência e timestamp, sem dados pessoais. Aponte contradições documentais, especialmente A6 antigo versus A5 observado. Retorne o menor conjunto de arquivos adicionais necessário se faltar prova.

## B. Validade de telemetria e histórico

**Agente:** `android-developer`. **Modelo:** Sonnet. **Esforço:** médio. **Skills:** Android legado, eficiência; o principal já aplica orquestração.

> Objetivo: DATA-01 e, depois da integração do contrato, TRIP-01. Trabalhe nos provedores/merger/modelos de veículo e nas classes de viagem atribuídas pelo principal. Primeiro reproduza o rejuvenescimento indevido de velocidade e o cenário de 10 km/1 L seguido de 600 atualizações de 1 s parado sem combustível, não um único salto de relógio. Defina origem, idade e qualidade por sinal, sem invalidar um valor constante realmente recebido. Propague lacuna de combustível até gravação e apresentação; distância coberta não substitui cobertura temporal. Preserve os métodos e fontes existentes, indicando estimativa e incerteza. Faça migração não destrutiva se necessária e teste retomada, sem duplicar viagem. Não implemente nova UI nem altere roteamento de mídia. Não mude TX/OBD allowlists nem promova campos Raise UNVERIFIED. Proponha ao principal mudanças de contrato antes de editar arquivos compartilhados.

**Entrega:** correção e regressões com classes reais; descrição da semântica; migração e impacto no histórico anterior; testes executados; arquivos que UI e OBD precisarão consumir. O estágio TRIP começa somente quando o contrato DATA estiver claro.

## C. Integração nativa e CAN

**Agente:** `reverse-engineer`. **Modelo:** Sonnet. **Esforço:** médio. **Skills:** RE NWD, eficiência; diagnóstico quando aplicável. **Inicialmente somente leitura.**

> Objetivo: evidência de NATIVE-01, CAN-01 e proposta CAN-02. Localize nos APKs extraídos os menus originais de hora/tela superior, componentes exportados, caminho real de TripInfo e consultas feitas pelo painel nativo. Registre arquivo/símbolo/assinatura, tipos de extras e resposta observada. Diferencie sinal disponível na rede PSA de sinal exposto pela Raise/NWD. Não abra a UART, não execute ADB real offline e não invente um Binder genérico. Entregue a matriz de sinais e a proposta de consulta ativa estritamente limitada para decisão do principal, mantendo NwdTxGuard intacto. Não automatize o painel nativo como mecanismo de polling.

**Entrega:** atividade e fallback de lançamento confirmados estaticamente; matriz de interfaces; pontos de instrumentação; evidência suficiente para a ADR ou lacuna exata. Nenhuma alegação de teste físico se houve apenas análise de APK.

## D. Áudio e fonte ativa

**Agente:** `android-developer`. **Modelo:** Sonnet. **Esforço:** médio. **Skills:** Android legado e eficiência. **Arquivos:** mídia/áudio atribuídos; módulos extras somente após escopo explícito.

> Objetivo: AUDIO-01 e MEDIA-01. Trace AA, local, BT nativo, FM e chamada até volume/EQ/saída. Confirme quem controla cada ajuste e quando. Não assuma que o DSP está ativo porque há streams alocados. Corrija leitura de estado e persistência da referência nativa, distinguindo valor solicitado/refletido de efeito acústico confirmado, sem restauração automática concorrente. Defina com o principal um único roteador de comandos, evitando que BT conectado vire fonte ativa sem reprodução e preservando o destino explícito dos controles identificados de cada fonte. Integre chamada/ré com foco e retorno: o monitor de chamada deve servir ao AA mesmo com OBD/pausa OBD desligados e reaplicar estado em bind/rebind. Teste chamada já ativa, rebind e sobreposição com ré nas duas ordens de término. Use AOSP API25 e o mesmo SHA do OHU já embarcado. Preserve o DSP e o motor atual, com bypass para comparação. Não importe AapService inteiro, outra pilha Bluetooth ou handlers de outros fabricantes.

**Entrega:** mapa de áudio por fonte; diffs e testes de roteamento/foco/estado/restauração; medições que faltam para a comparação sonora. Nenhuma afirmação de “som resolvido” baseada só em teste JVM.

## E. Volante — tarefa após definição do roteador

**Agente:** `android-developer`, auxiliado pelo material do `reverse-engineer`. **Modelo:** Sonnet. **Esforço:** médio.

> Objetivo: completar MEDIA-01 com entrada física observada. Compare CarKeyBroadcastReceiver, CarKeysManager e setupMediaSession do OHU no commit 388a2a2f293ba55c98af425cad65dbc198062c99. Use os eventos da NWD real para mapear tipos, códigos, down/up, repetição e pressão longa. O upstream ignora extra_key_type; não adote esse comportamento como especificação do 308. Reproduza eventos offline e encaminhe uma única intenção ao roteador. Não capture volume/telefone sem evidência de necessidade, nem emita broadcasts para produzir efeitos na central. Se faltar captura, entregue adaptador e testes baseados no que foi observado, mantendo o mapeamento desconhecido desabilitado e a pendência objetiva.

## F. OBD — tarefa após liberação dos arquivos de telemetria

**Agente:** `android-developer`. **Modelo:** Sonnet. **Esforço:** médio. **Skills:** Android legado e eficiência.

> Objetivo: OBD-01. Reproduza descompasso de resposta, perda de validade e recuperação com fixtures. Separe transporte, ELM, ECU, PID e idade. Não trate RFCOMM aberto como dado válido. Revise scheduler e perfil mínimo usando apenas PIDs suportados e necessários. A evidência atual é A5, ainda sem três conexões confirmadas; não adicione ATSP6 nem fixe protocolo por hipótese. Preserve chamadas, cancelamento e guards. Instrumente o necessário para comparar uma variável por vez; não amplie logs indefinidamente. Devolva causa demonstrada ou alternativas ainda abertas e os ensaios físicos que as distinguem.

## G. UI, painel nativo e modos AA

**Agente:** `android-developer`. **Modelo:** Sonnet. **Esforço:** baixo para rótulos/atalho; médio para superfície/estado. **Depende de:** contratos DATA/TRIP e evidência RE.

> Objetivo: UI-01, parte de NATIVE-01 e AA-01. Preserve a UI aprovada e a marca. Faça a mesma viagem manter escopo, valores e qualidade em Home, bordo, histórico e coluna AA. Trip A/B nunca viram Minha viagem no fallback. Diferencie preferência da próxima conexão de ação imediata. Mostre o motivo de bloqueio por ré/suspensão. Resolva o painel original confirmado pela RE, com retorno ao Shell. Não condicione abertura/divisão do AA ao OBD. Coordene com o principal alterações em MainActivity e BoardModel. Teste geometria e estados; deixe decoder, USB, áudio e toque físicos como pendências verificáveis.

## H. Revisão e testes

**Revisor:** `code-reviewer`, Sonnet médio, somente leitura. **Executor:** `test-runner`, Haiku baixo se suportado, sem corrigir implementação. São tarefas independentes apenas depois de congelar o diff candidato.

> Revisão: procure cenários concretos de dado velho considerado novo, combustível desconhecido marcado como zero, média/custo completos com lacunas, migração que perde histórico, duplicata de tecla, fonte errada ativa, retomada presa após chamada, AA condicionado ao OBD, API acima de 25 e guarda enfraquecida. Use o diff e contratos do marco. Não limite a revisão aos novos testes. Retorne severidade, arquivo:linha, reprodução e correção sugerida.

> Testes: rode os alvos definidos pelo principal e depois os gates do CI atual no ambiente adequado. Preserve comando, commit, horário, contagem e falha integral. Não declare executado um teste indisponível e não conserte código. Diferencie layout em emulador de comportamento físico. Entregue caminhos dos relatórios e bloqueios de ambiente.

## Formato único de retorno

```yaml
task: DATA-01
status: corrigido_e_testado_offline
conclusao: frase objetiva
arquivos_alterados: []
evidencias: []
testes_executados: []
testes_nao_executados: []
risco_residual: []
bloqueio_especifico: null
decisao_para_principal: null
proxima_acao: frase objetiva
```

Esse exemplo é um formato de relatório, não um resultado previamente obtido. O principal verifica o diff e a evidência antes de aceitar a tarefa.
