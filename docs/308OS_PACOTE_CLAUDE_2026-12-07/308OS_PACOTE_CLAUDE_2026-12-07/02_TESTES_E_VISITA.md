# Matriz de regressão e validação física

Use a instrução mestra como referência de implementação. Esta matriz define **o que comprovar**, sem fingir que os testes já existem ou passaram. As metas aqui são critérios propostos para o 308 OS, não especificações garantidas pelo fabricante.

## 1. Casos offline obrigatórios por defeito

| ID | Preparação e estímulo | Resultado esperado |
|---|---|---|
| D-01 | Receber velocidade CAN em t0; gerar novo snapshot sem nova amostra | A idade continua referida à observação original |
| D-02 | CAN ultrapassa sua validade; chega velocidade OBD válida | Seleção usa OBD, com origem correta; nenhuma distância vem do CAN vencido |
| D-03 | Callback atualiza porta, conservando estrutura com velocidade antiga | Campo não observado não ganha instante de medição novo |
| D-04 | Mesma velocidade chega em novos quadros válidos | Continua válida; igualdade numérica não significa estagnação da origem |
| D-05 | Porta permanece no mesmo estado; velocidade deixa de chegar | Políticas por evento e por medição funcionam separadamente |
| D-06 | Hora civil muda; depois há reboot/retomada | Idade não fica negativa nem compara relógios monotônicos incompatíveis |
| T-01 | 10 km/1 L cobertos; 600 atualizações consecutivas de 1 s parado com CAN=0, ACC ativo, combustível desconhecido | Lacuna temporal explícita; média/custo não aparecem como completos; não substituir por salto único de relógio |
| T-02 | Parada com estado suficiente para demonstrar motor desligado e ausência de consumo | Não confundir zero justificado com combustível simplesmente ausente |
| T-03 | Dados estimados válidos cobrem parada; outra parada fica sem combustível | Cobertura e método distintos, sem promover estimativa a medição |
| T-04 | Janela Raise válida cobre lacuna previamente registrada | Reconciliação com incerteza e sem dupla soma de combustível |
| T-05 | Distância coberta e combustível coberto têm intervalos diferentes | Média só usa intervalos compatíveis ou fica indisponível/parcial |
| T-06 | Processo morre, volta, atualiza app e retoma viagem | Mesmo ID quando a política manda retomar; nenhuma duplicata ou perda |
| T-07 | Banco da versão anterior migra sem dados de cobertura temporal | Linhas preservadas; qualidade legada explícita, sem inventar cobertura |
| T-08 | Zero distância, zero litros ou viagem muito curta | Sem NaN/infinito; exibição e persistência coerentes |
| T-09 | Toda a viagem está coberta, mas o método é estimativa MAP/RPM/IAT com fator padrão | Cobertura completa não promove consumo estimado a medição direta; método/parâmetros permanecem identificados |
| U-01 | Raise vence enquanto Minha viagem continua acumulando | A/B mantêm identidade; não recebem valores do trajeto do app |
| U-02 | Mesma viagem aparece em Home, histórico e AA dividido | Mesmo ID/intervalo, métricas, unidade e condição de qualidade |
| M-01 | AA toca; BT está conectado e inativo; usuário pede próxima | Uma ação no AA, nenhuma na fonte inativa |
| M-02 | Evento físico duplicado chega por dois caminhos; depois há dois toques legítimos | Um comando por evento real; dois toques legítimos são preservados |
| M-03 | Pressão longa, repetição, soltura e troca de fonte | Sem comando preso, contagem duplicada ou semântica inventada |
| M-04 | Chamada/ré interrompe e depois termina | Prioridade e retorno seguem política definida; OBD retoma de forma controlada |
| M-05 | FM ativo; Play no cartão AA; depois AA desconecta com comando pendente | Destino explícito AA preservado; não redirecionar comando pendente ao FM/BT |
| M-06 | AA com OBD desligado ou preferência de pausa OBD desligada; começa chamada | Estado de chamada chega ao AA independentemente dessas opções |
| M-07 | Chamada já ativa antes de conectar AA; processo AA morre e religa | Bind/rebind reaplicam estado atual com qualidade |
| M-08 | Ré e chamada se sobrepõem; terminam nas duas ordens; estado fica desconhecido | Nenhuma retomada prematura nem suspensão permanentemente presa |
| A-01 | Preset altera NWD; app atualiza a tela | Estado publicado aparece sem fader obsoleto, distinguindo solicitado/refletido/não confirmado; readback não prova efeito acústico |
| A-02 | Referência nativa é salva; processo reinicia; usuário restaura | Referência original preservada e aplicada apenas pelo caminho autorizado |
| A-03 | DSP tem estágios criados, porém nenhum PCM recente | “Preparado” não aparece como “processando áudio agora” |
| O-01 | Resposta vem fragmentada, atrasada ou com prompt sobrando | Nunca é atribuída ao PID errado; parser termina no limite correto |
| O-02 | RFCOMM segue aberto, mas a ECU para de responder | Estado de dados expira; UI mostra condição real |
| O-03 | Chamada cancela leitura durante espera e depois termina | Sem deadlock/reinit em loop; retorno respeita a política existente |
| O-04 | Protocolo conhecido falha ou confirmação é insuficiente | Não fixa protocolo indevido; fallback e contagem mantêm semântica correta |
| AA-01 | Mudar modo atual e preferência da próxima conexão | Ações distintas e persistência correta |
| AA-02 | Ré/suspensão bloqueia mudar modo; depois libera | Motivo visível e retomada correta |
| AA-03 | OBD fica indisponível enquanto AA está ativo | AA continua; CAN válido permanece visível |
| N-01 | Menu original existe, está ausente ou falha ao abrir | Intent correto, fallback claro e retorno ao Shell |
| C-01 | Proposta de consulta tenta payload/transação fora da lista | Recusa; nenhuma abertura genérica de UART/TX |

Não transforme cada linha em teste redundante. Una cenários quando isso produzir uma regressão forte e legível. Use clock/transporte injetável e os contratos reais. UI cosmética pode ser verificada diretamente; persistência, concorrência, frescor e guardas exigem comprovação automatizada pertinente.

## 2. Preparação antes de sair para o carro

O candidato deve ter P0 corrigidos, revisão independente, gates do CI executados ou bloqueios explicitados e APK/hash arquivado. Confira `docs/RUNBOOK_CENTRAL.md` e a autorização da sessão. Prepare coleta com limites de volume e sem dados pessoais na saída compartilhada.

Registre uma ficha por versão:

```text
Data/hora e fuso:
Commit / branch:
Versão / versionCode:
APK / SHA-256 completo:
Assinatura e variante conferidas:
Versão de retorno / arquivo / hash:
Banco de viagens preservado por método consistente:
Configuração OBD / PIDs / protocolo:
Configuração DSP / estado nativo de referência:
Modo AA / telefone / ligação USB:
Estado do carro e condições relevantes:
Diretório local de evidências:
```

Não atualize o app durante um ensaio de comparação. Um novo APK inicia nova ficha. Não use um banco ativo copiado de forma incompleta como garantia de retorno. Teste compatibilidade do schema/configuração com o caminho de retorno ou documente a restauração do backup consistente. Não desinstale para forçar downgrade.

Na instalação autorizada e parada, use `PREPARE_UPDATE` da versão instalada e registre confirmação de liberação de AA/USB/áudio/OBD e reinício planejado da viagem. `unconfirmed`/timeout não comprovam liberação. Se a instalação for cancelada, execute `CANCEL_UPDATE` pelo runbook vigente.

## 3. Visita com o carro parado

### V-01 — funções originais e áudio de referência

Abra o menu original confirmado para este carro, identifique hora/tela superior e volte ao 308 OS. Não altere hora ou opções sem uma ação do usuário. Confirme que os aplicativos nativos continuam disponíveis.

Compare AA/local em bypass e a fonte nativa pertinente com o mesmo material e volume quando comparáveis. Registre timbre, distorção, ruído, interrupção ou mudança de volume como fenômenos diferentes. Compare um parâmetro por vez. Não conclua que há disputa de equalizadores só porque o som parece diferente entre fontes distintas.

**Passa quando:** menu correto alcançável, retorno previsível, configuração exibida corresponde à observada e nenhuma mudança de ajuste ocorre sem causa identificada. Qualidade sonora permanece uma avaliação física do conjunto, não um resultado de teste de coeficiente.

### V-02 — dados CAN e lentidão

Colete com a tela nativa fechada e, em outro trecho identificado, aberta. Compare chegada original, adaptação, modelo e tela. Se algum instante não for observável, deixe vazio; não fabrique precisão. Não inicie consulta ativa ainda bloqueada pela ADR/guarda.

**Passa quando:** os sinais validados têm unidade, origem, condição e idade coerentes; perdas ficam visíveis. A causa da lentidão é medida ou sua incerteza é delimitada. Um valor antigo nunca continua a alimentar distância como nova medição.

### V-03 — OBD por conexão e por PID

Obtenha três conexões independentes nas oportunidades de teste autorizadas. Reinit interno da mesma sessão não vira automaticamente uma nova confirmação de protocolo. Não force três ciclos de ignição desnecessários para preencher uma planilha.

Registre instante de início relevante, abertura do transporte, ELM pronto, primeiro DATA e `ATDPN` após DATA. Separe partida do app de ACC: “17 s depois de abrir o app” não é “17 s depois de ligar o carro”. Meça consultas válidas/tentadas, latência e lacunas por PID. Classifique pausas intencionais de chamada separadamente.

**Passa quando:** três conexões independentes chegam a DATA válido; tempo até primeiro DATA, maior lacuna e taxa válida por PID atendem a metas registradas a partir da baseline antes de avaliar o candidato; respostas mantêm associação correta e não há regressão no AA/telefonia. Sem isso, marque “medido, ainda experimental”, mesmo se uma conexão funcionar ou a causa parecer explicada.

### V-04 — volante por fonte

Faça uma tabela de cada tecla: evento bruto, código/tipo, fonte ativa, gesto, ação esperada e ação observada. Teste toque, dois toques, segurar/soltar quando suportado e troca de fonte. Não gere eventos por injeção para declarar funcionamento físico.

**Passa quando:** há uma ação correta por gesto e nenhuma duplicação entre NWD e app. Volume/telefone nativos continuam corretos. Código não observado permanece sem mapeamento presumido.

### V-05 — AA na mesma sessão USB

Execute minimizado → aberto → dividido → lado invertido → cheio → minimizado. Confira reprodução, quatro cantos e bordas do toque, coluna da viagem e retorno ao Shell. Desative apenas o provedor OBD pelo caminho do app, quando disponível e autorizado, para confirmar independência; não mexa em chicotes.

Faça os ensaios de chamada/ré somente nas condições estacionárias adequadas do runbook, com o operador controlando o veículo e a chamada. O agente não inicia comunicação com terceiros por conta própria.

**Passa quando:** a mesma sessão preserva áudio e toque, mostra dados coerentes e se recupera das interrupções. Uma captura de tela do layout não comprova esses itens.

## 4. Trajeto normal com registro passivo

Depois da preparação parada, um trajeto pode observar cobertura e estabilidade com coleta já configurada. Não solicitar operações ao motorista nem instalar/ajustar algo durante a condução.

No início e no final, já parado, registre horários e referências do computador de bordo. Compare intervalos equivalentes; a Trip A acumulada pode ter começado muito antes da Minha viagem. Não zerar Trip A/B sem instrução do usuário. Considere arredondamento do painel ao comparar deltas e médias; não prometa uma tolerância de consumo antes de conhecer a resolução e o método.

Após o trajeto, confira ID, início/fim, duração, parada, distância, combustível estimado/derivado, cobertura e lacunas. Faça a retomada planejada parado e confirme persistência. Falta de combustível em parada deve ser visível, inclusive quando toda a distância foi coberta.

## 5. Evidência e encerramento

Cada resultado deve conter:

```text
Caso:
APK/commit:
Condição inicial:
Estímulo efetivamente realizado:
Resultado esperado:
Resultado observado:
Arquivo/trecho de evidência:
Classificação: passou / falhou / não executado / inconclusivo
Limitação:
Próxima ação específica:
```

Registre contagens reais. Para amostra pequena, mostre as observações individuais; não produza percentis ou taxas com aparência de precisão indevida. Campo não executado fica pendente e não invalida correções offline já demonstradas.

Ao fechar: atualizar matriz, handoff e backlog; separar versão candidata e versão instalada; manter o APK e a configuração que produziram cada evidência. A ROM permanece fora desta fila.
