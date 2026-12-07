# Instruções mestras — confiabilidade do 308 OS, etapa 2

**Para:** sessão principal do Claude Code. **Data:** 07/12/2026. **Repositório:** [brunosousa6/308OS](https://github.com/brunosousa6/308OS). **Base revisada:** `217f1d7076547bdbd39627090b6eeed24275be79`.

Este é um pacote de execução incremental. Leia primeiro o estado atual; depois implemente, teste, integre e feche as tarefas offline. Não encerre a sessão apenas com um plano nem com a frase “todo o resto depende do carro” enquanto houver tarefas independentes abaixo.

## 1. Resultado que queremos

Chegar à próxima visita com dados cuja idade e qualidade sejam verdadeiras, viagens persistentes com consumo corretamente qualificado, áudio e AA com suspensão consistente e diagnósticos capazes de distinguir falha do app, atraso da NWD e ausência de dados do carro. O usuário quer usar o sistema e entender seus números; não precisa ver internamente todas as camadas técnicas.

O foco continua no **app**. Não iniciar ROM, kernel, flash, atualização de MCU, troca de APK de sistema, proxy serial ou reescrita da pilha Bluetooth. Uma limitação externa demonstrada poderá justificar uma decisão posterior, mas não elimina as correções do app encontradas nesta revisão.

### Referência de partida, sem confundir código com aparelho

| Item | Estado verificado/documentado |
|---|---|
| `main` consultada | `217f1d7076547bdbd39627090b6eeed24275be79` |
| Código do candidato anterior | `6ba7db513a16870f932c594c5437075a282457a2`, 0.7.0-alpha, versionCode 28 |
| CI de `217f1d7` | [47837712446](https://github.com/brunosousa6/308OS/actions/runs/47837712446), concluído com sucesso; jobs Python, Android e PowerShell verdes |
| Instalada | Último registro: 0.6.6 vc 27; confirmar na visita |
| 0.7.0 vc 28 | Pronta no PC de desenvolvimento, não instalada segundo o fechamento da sessão |
| APK launcher documentado | `backups/apk/28_launcher_c95aa9420799.apk` |
| SHA-256 documentado | `c95aa94207999d9b6f3ae987bbf5280edcab31cc70ee5b6ffa33c08bda970371` |
| Consulta ativa CAN | ADR-018 continua proposta, sem autorização de habilitação |
| Volante | Captura passiva; mapa de ações do app vazio |

Os hashes de APK acima vêm dos documentos do projeto; nesta revisão não houve acesso aos APKs privados do PC. Recalcule-os no início da execução. CI verde comprova a passagem dos testes existentes, não a inexistência dos casos novos descritos em [03_ACHADOS_E_REPRODUCOES.md](03_ACHADOS_E_REPRODUCOES.md).

## 2. Limites e decisões já definidos

1. Desenvolvimento offline, sem acesso à central. ADB, quando necessário para teste Android, somente em emulador identificado explicitamente. Verifique o serial e `ro.kernel.qemu=1`; não use um dispositivo implícito nem IP antigo.
2. Preserve API 25, ARMv7, Java 8/Views, 2 GB e 1024×600. Use JDK 17 para o build existente. APIs posteriores exigem alternativa ou proteção; sem Compose, AndroidX ou uma migração de framework nesta etapa.
3. Não mexer em `NwdTxGuard` para habilitar consulta. A proibição de `0x8F` é específica em ADR-004/006 e no Complemento 1, reiterada pelo ADR-018. Este pacote autoriza preparar lógica e documentação offline, não transmite uma aprovação do usuário.
4. `NwdMediaGuard`, `ObdGuard` e demais controles continuam valendo. Não ampliar listas de comandos para facilitar teste ou contornar uma recusa. Nenhum segundo leitor de `/dev/ttyS4`.
5. Preserve a 0.7.0 e seus hashes como referência. Uma correção nova gera outro candidato com versão e versionCode próprios; não substitua silenciosamente os APKs `28_*`.
6. Não tratar estimativa, retenção ou simulação como medição do carro. Não recuperar precisão histórica por adivinhação. Viagens antigas mantêm sua qualidade desconhecida quando faltarem dados de origem.
7. Não habilitar ações de volante por códigos encontrados em outro veículo. Volume e telefone conservam a autoridade nativa prevista até a matriz de eventos real.
8. Uma tarefa dependente de hardware ou APK local ausente fica com bloqueio específico. As demais seguem. Não invente resultado nem acrescente uma aprovação geral que o usuário não deu.

## 3. P2-00 — pré-voo e preparação da sessão

**Executor:** H0, Haiku/baixo para leitura e organização das evidências; principal Opus/médio decide conflitos. O principal ou o tipo `test-runner` executa os comandos de inventário, pois `research-assistant` e `log-analyzer` não têm Bash. H0 não precisa ganhar ferramentas extras.

Leia `CLAUDE.md`, execute `python .claude/skills/308os-session-recovery/state.py` e leia os trechos atuais de `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md`, `TASKS.md`, `STATUS.md`, `docs/DIRETRIZES_EXECUCAO_ECONOMIA.md`, `docs/RELEASE.md` e o acompanhamento do pacote anterior. Aplique as skills reais indicadas no arquivo de agentes.

Confira árvore de trabalho, branch, worktrees, remoto e HEAD. Busque o remoto pelo fluxo autorizado do projeto. Se já houver implementação posterior, compare os arquivos afetados; não faça reset, checkout destrutivo ou reaplicação cega deste pacote. Uma mudança já corrigida e com teste pode ser marcada resolvida com evidência.

Registre em `docs/plans/CONFIABILIDADE_APP_ETAPA2_2026-12-07.md`:

- HEAD e diferenças em relação a `217f1d7`; estado real de cada P2;
- candidato anterior, assinatura e APK de retorno existentes; nenhum arquivo binário no Git;
- Java/SDK/AVDs disponíveis e a versão API real de cada emulador;
- versão do Claude Code, aliases/modelos resolvidos e configuração de esforço disponível;
- quais skills/ferramentas estão expostas e quais usam alternativa;
- donos dos arquivos e contratos de integração.

O registro anterior informa Claude Code 2.1.337 e Opus 5.5; trate isso como histórico e confira a instalação atual. Defina **modelo e esforço na configuração suportada**, não só no texto do prompt. O parâmetro de esforço por invocação está documentado a partir de 2.1.292. Confira overrides locais, inclusive `CLAUDE_CODE_EFFORT_LEVEL`, que pode prevalecer sobre o pedido. Não altere configuração global, conta, cobrança ou controle de acesso para obter o modelo desejado.

Use a tabela de [02_AGENTES_E_ESFORCO.md](02_AGENTES_E_ESFORCO.md). O script `tools/agent_models.py` verifica modelos registrados, não comprova esforço. Para agentes novos, ausência de mapeamento não significa conformidade. Registre solicitado, configurado, observado e desconhecido separadamente. Não enviar transcripts privados a serviço externo nem copiar raciocínio interno para o relatório.

## 4. Contratos que o principal fixa antes das edições

### C1 — idade e identidade do dado

Uma amostra distingue valor, origem, sessão/geração, horário de publicação observável, recepção e qualidade temporal. Callback recente prova recepção; não prova nova aquisição de todos os campos copiados. Log recente prova publicação na NWD; não mede sozinho o instante do barramento.

Para idade que atravessa suspensão do Android, padronize os produtores e consumidores no mesmo relógio adequado, ou invalide a sessão explicitamente ao acordar. Não subtraia carimbos de `nanoTime`, `elapsedRealtime` e horário civil como se pertencessem à mesma base. Conversões exigem um par de referência validado e tratamento de salto civil. Ajustes do relógio do carro não podem criar quilômetros nem combustível.

O contrato de velocidade entregue ao scheduler OBD deve ser pequeno e imutável: valor, origem real/simulada, idade, estado válido/retido/ausente e geração. Não acoplar o scheduler às classes internas da NWD.

### C2 — viagem e qualidade

- Trip A/B são acumuladores do carro. Minha viagem é um registro do app com ID, começo, fim, fontes e qualidade próprios. Nenhuma tela substitui uma pela outra sem rótulo.
- “Completa” exige cobertura conhecida do intervalo. O limite de 90% pode decidir se uma média parcial é útil; não transforma os 10% desconhecidos em informação conhecida.
- Combustível estimado continua estimado mesmo com cobertura de 100%. Litros derivados de acumuladores arredondados do Raise devem ser descritos como derivados do computador do carro, com suas limitações; não equivalem a um sensor direto de vazão.
- Preserve a distância principal atual `distKm`, rotulada como distância registrada com amostras válidas. Distância por velocidade retida é adicional e estimada, sempre visível quando existir, inclusive sem combustível. Não pode aparecer como distância validada.
- Velocidade média principal usa a mesma base da distância principal e a duração declarada. Caso seja útil mostrar `totalKm()` incluindo retenção, trate-o como outro número, explicitamente estimado, com sua própria velocidade média correspondente. Evite a situação atual de 10 km/1 h ao lado de 12 km/h sem explicação.
- Custo total da viagem fica indisponível em cobertura desconhecida ou parcial; qualquer subtotal futuro deve dizer “parcial”. Não extrapolar os litros faltantes.
- Resumos diário/semanal/mensal propagam qualidade e usam soma de quilômetros cobertos dividida pela soma dos litros correspondentes, nunca média aritmética das médias.

### C3 — suspensão de AA e autoridade de áudio

Modo minimizado mantém áudio e não mostra projeção nem captura toque destinado à Home. A existência de recurso de vídeo interno só se justifica por necessidade técnica documentada; não imponha destruição/recriação de Surface que provoque nova sessão USB.

Ré e chamada são razões independentes de suspensão de apresentação. O estado desejado precisa chegar a cada sessão/vínculo do motor; o fim de uma razão não libera outra ainda ativa. Nesses casos, o app continua processando USB/TLS enquanto impede apresentação indevida. Chamada já conhecida bloqueia localmente mesmo antes de um ACK Binder.

`PREPARE_UPDATE` tem outro ciclo de vida: conclui as gravações pendentes da viagem e impede novas escritas, encerra/libera AA e OBD e bloqueia novas conexões durante a retenção de atualização. A regra de preservar transporte em ré/chamada não se aplica à atualização. Retomada/cancelamento seguem a política existente, preservando razões de chamada/ré que continuem ativas.

Equalização nativa e DSP de PCM têm responsabilidades explícitas. Não criar um segundo controle que reescreva continuamente o ajuste nativo. Estado solicitado, enviado, refletido em Settings e efeito sonoro observado são provas diferentes.

### C4 — prova utilizável

Cada captura informa APK/commit, perfil/configuração, sessão, início/fim e proveniência `campo`, `sintético`, `replay` ou `desconhecida`. Relatórios usam aprovado/reprovado/inconclusivo e informam a cobertura. Sem dado suficiente, não aprovam. Reinit do ELM, reconexão RFCOMM, reconexão USB AA e reinício do processo são eventos diferentes.

Antes de avaliar, fixar por métrica janela, denominador, pausas elegíveis e suficiência, incluídos no JSON. Para estabilidade OBD, a visita planeja 300 s por conexão; protocolo exige três conexões independentes. Tempo ao primeiro DATA pode ser avaliado individualmente com início válido; percentis exigem contagem explícita e limitação em amostra pequena. Não confundir ausência de captura com ausência de resposta: janela completa com PID obrigatório sem DATA é falha, não uma forma de escapar da reprovação como “amostra insuficiente”. Critérios diferentes do perfil experimental são definidos antes da captura, sem relaxar retrospectivamente o baseline.

O principal reserva `VehicleApi.java`, `BoardFeed.java`, `BoardModel.java`, `MainActivity.java`, `Prefs`, AIDL e integrações de `DiagScreen`/`PrepareUpdateReceiver`. Agentes propõem contratos e patches; um dono por arquivo em cada momento. Mudanças nesses arquivos são integradas sequencialmente ou cedidas explicitamente a um agente.

## 5. Ondas e dependências

| Onda | Slot 1 | Slot 2 | Slot 3 | Entrega para avançar |
|---|---|---|---|---|
| 0 | H0: P2-00 | Livre | Livre | Estado, contratos C1–C4 e responsáveis definidos |
| 1 | A1: P2-01/02/03 | A2: P2-04/05 | A3: P2-07/08/09 | Regressões fundamentais, formatos de dados e evidência definidos |
| 2 | A4: P2-10 | A5: P2-11/12/13 | A6: P2-14/15 | Persistência/backup, AA/áudio e pesquisa NWD concluídos no limite offline |
| 3 | A2: P2-06 | A3: acabamento de apresentação, se necessário | Livre ou A6: conclusão da PoC | Integração de CAN válido, diagnóstico e perfil experimental |
| 4 | R: revisão independente | H1: gates em checkout congelado | Livre | P2-16; corrigir achados e verificar o diff final |
| 5 | H1: consolidar P2-17 | Livre | Livre | Candidato identificado, roteiro e relatório simples ao usuário |

São papéis em ondas, não nove agentes trabalhando simultaneamente. Não executar dois Gradles completos em paralelo nem revisar um diff que continue mudando. Worktrees devem começar no commit integrado correto: confira o HEAD dentro de cada uma. O isolamento automático pode partir da branch padrão; não assuma que trouxe as alterações recém-integradas.

## 6. A1 — CAN, idade e medição: P2-01, P2-02, P2-03

**Modelo/esforço:** Sonnet/médio. Dono de `NwdCarMerger`, `NwdCanProvider`, `NwdTripLog`, `NwdTripStore`, `CanLatencyProbe`, seus testes e `tools/canlat_report.py`. Alteração do carimbo no Binder somente dentro do contrato C1; nenhum transporte de escrita.

### P2-01 — impedir rejuvenescimento por repetição

Reproduzir primeiro: snapshot com velocidade 80 em t=1 s e t=2 s; mesmo snapshot em t=20 s e t=21 s. Hoje o evento de 20 s é recusado, mas atualiza `lastAt`; o de 21 s volta a renovar a velocidade. Também cobrir callback por porta/temperatura, alternância de origem, ordem invertida e rebind. Não resolver aumentando 3 s para 30 s.

Implemente a separação entre recepção e evidência de observação. Repetição sem prova de aquisição pode ser retenção com limite explícito, mas não dado novo. Velocidade numericamente constante com evidência nova do grupo continua válida: não exigir mudança do número. Se o firmware não permitir distinguir velocidade constante de cache, exponha essa incerteza e use fallback OBD válido, sem inventar frequência de aquisição. Sem OBD válido, manter retenção identificada e viagem parcial; não desligar o leitor nem invalidar todo o snapshot por um campo incerto. Teste sono com uptime quase parado e elapsed avançando 20 minutos; o cache anterior não pode voltar vivo.

**Aceite:** teste do segundo replay passa sem rejuvenescimento; alterações não relacionadas não renovam; nova evidência com velocidade constante continua aceita; retenção permanece separada da integração validada; relógios coerentes em toda a cadeia.

### P2-02 — conservar idade de TripInfo atrasado

Rever o teste `RaiseLifecycleTest.depoisDoAquecimentoOFluxoEAoVivoSemComparacaoCivil`: ele fixa a premissa incorreta de que toda linha lida depois do aquecimento é nova. Criar casos de uma linha produzida às 10:40:05 e lida às 10:40:35, e backlog anterior à sessão entregue depois de 3 s. O `store.put` não deve receber idade zero por simples recepção tardia.

Use carimbo da publicação validado e referência civil/monotônica da sessão. Trate ausência de hora, futuro impossível, ordem invertida, ano/fuso e salto civil como qualidade temporal própria; não “corrija” uma hora desconhecida para agora. Depois de converter, envelheça em monotônico e mantenha o vínculo à geração do leitor. Nenhuma mudança transforma a hora do log em hora comprovada do barramento.

**Aceite:** backlog não vira ao vivo; leitor antigo não publica em sessão nova; trecho Raise não é reintegrado duas vezes; restauração e simulação preservam seus rótulos.

### P2-03 — tornar a sonda suficiente para decidir

Hoje a sonda não mede a cadeia de TripInfo e o relatório pode dizer que não há trecho lento com apenas intervalos de callbacks ou com canal lento de 900 ms. Corrigir esses contraexemplos antes do campo.

Instrumentar, de forma optativa e limitada: produção observável do log → leitura → parse/store → entrada/fim do modelo → apresentação. Distinguir entrega de texto/layout de pixel efetivamente exibido. Separar 0x33, 0x34 e 0x35, velocidade e campos lentos. Use IDs de sequência para não combinar tempos de amostras diferentes; registre descarte/overrun.

Relatório por caminho: número de amostras, trechos presentes, p50/p95 ou distribuição equivalente, origem dos relógios e lacunas. Só nomear gargalo quando os intervalos adjacentes o sustentarem. Ausência de medida final produz inconclusivo. Não calibrar frescor usando apenas `speed_renew_gap`, que é uma saída do algoritmo sob investigação.

**Aceite:** as duas falsas conclusões desaparecem; campo lento não some do veredito; captura sem TripInfo declara sua ausência; sonda desligada não faz E/S por evento nem acrescenta trabalho de UI/áudio.

## 7. A2 — OBD: P2-04, P2-05 e P2-06

**Modelo/esforço:** Sonnet/médio para concorrência e scheduler; Sonnet/baixo para o avaliador e exportador após contratos fechados, subindo a médio apenas se a mudança exigir reestruturação comprovada. O mesmo papel pode ser retomado por etapa com esforço explícito.

### P2-04 — cancelamento limitado e teste determinístico

O harness mostrou: `armAbort` retorna, mas o coletor entra em `quietClose` e fica preso quando `close()` bloqueia. Auditar a cadeia completa `TimedConnect` → `SppConnector` → `BluetoothTransport` → `Obd2VehicleProvider`, incluindo timeout e chamadas duplicadas de close.

Defina uma separação real entre cancelar a operação lógica e confirmar a liberação do recurso. O cancelamento precisa devolver ao coletor/observer/UI com prazo limitado; um close ainda pendente deve continuar visível e impedir novo connect indevido. Preserve single-flight, teto de threads e geração. Não abrir outra conexão para escapar da pendência, não marcar “liberado” apenas porque pediu close e não aumentar timeout para esconder travamento.

Corrigir a corrida dos testes: `flight.isBlocked()` significa registrado, não “worker entrou em connect”. Use latch dentro do connect falso para o cenário já iniciado; mantenha outro caso antes do início, cujo connect esperado é zero. Se o stacktrace da falha antiga estiver disponível, confira-o antes de atribuir a causa definitiva do flake.

**Aceite:** preflight, registrado/não iniciado, connect, write, close que bloqueia, retorno tardio e recriação do provedor testados por interleavings controlados; UI/observer não bloqueiam; uma pendência não vira cascata de threads; chamada encerra e retoma conforme política existente, sem ressuscitar geração velha.

### P2-05 — corrigir as metas antes de usá-las como gate

Corrigir três falsos positivos de `tools/obd_goals.py`:

1. A5 em uma conexão, outras duas sem ATDPN: resultado global não pode aprovar três confirmações.
2. 010D com DATA apenas em t=1 e t=2, perda até t=59 numa sessão de 60 s: a taxa não pode usar só o intervalo entre os dois DATA.
3. Primeiro 0105 no final da sessão em t=60: lacuna não pode ser zero.

Defina a janela elegível a partir dos marcadores de coleta, com duração e pausas declaradas. Conte caudas sem dados. Separe ACC→DATA, app→DATA e tentativa→DATA; ATZ concluído não é início do app. Separe reinit de reabertura RFCOMM e use IDs reais quando existirem. Logs legados com identificação insuficiente ficam inconclusivos para independência de conexões. A5 deve ser protocol ID válido, não substring arbitrária.

Proveniência de fixture nunca pode ser `simulated=false` por default. Se origem não foi declarada, use desconhecida. Mantenha JSON e exit codes claros, distinguindo falha técnica, reprovação e insuficiência de dados. Não relaxe metas depois de observar o resultado.

Associar metas ao perfil e às janelas em que cada PID é exigido. Quando o perfil experimental reduzir 010D por CAN válido, avaliar disponibilidade/idade da velocidade resultante e prazo de fallback separadamente; não aplicar 0,5 DATA/s de OBD incondicionalmente nem relaxar essa meta no baseline. Exportar perfil, elegibilidade e denominador usados.

**Aceite:** casos acima, log truncado, sessão curta, todas sem PID, pausa de chamada, horário alterado, arquivos sobrepostos, reconexão versus reinit e replay sintético cobertos; três conexões realmente elegíveis exigidas para o critério A5.

### P2-06 — terminar diagnóstico e preparar perfil mínimo isolado

`requestLog()` e `layers()` precisam de consumidor real no diagnóstico/exportação. Integre o anel existente a um snapshot limitado, com IDs, tempos, perfil, descartes e idades. Não trate um anel de 64 comandos como histórico completo de meia hora. Use a infraestrutura de captura existente para a janela maior e declare perdas. A exportação deve ser consumida pelo analisador corrigido e mascarar ou omitir identificadores no ponto de saída.

Audite o reteste curto 010C: leitura válida precisa seguir caminho consistente com banco de sinais e métricas, sem renovar outros PIDs. Não aumentar o polling para produzir números mais bonitos.

Depois de C1 estável, implemente um **perfil experimental de carga mínima**, desligado por padrão, preservando o perfil 0.7.0 para comparação. Reduzir 010D só quando CAN real e válido cobre velocidade; retido, vencido, simulado, ausente ou desconectado reativa fallback na próxima oportunidade legal, sem cortar transação em curso. PIDs necessários ao método de consumo e temperatura têm prazo por idade, não só “a cada N passadas”. Testar respostas lentas e starvation.

Não fixar `ATSP5` nem `ATSP6` nesta etapa. A5 observado é distinto de dizer que a interface OBD do motor é CAN. A fixação permanece condicionada à evidência prevista e decisão correspondente. O experimento de scheduler não bloqueia a entrega das correções comprovadas se depender de dados físicos; deve estar isolado e declarado.

## 8. A3 — viagens e apresentação: P2-07, P2-08 e P2-09

**Modelo/esforço:** Sonnet/médio. Dono de `MyTrip`, `MyTripRecorder`, `TripEstimator`, `TripRaiseDelta`, `TripCsv`, `TripSummaries`, `TripPresenter` e testes. Tela de histórico cedida exclusivamente neste escopo; integração Home/AA com o principal/A5 após o contrato estar pronto. `TripDbSchema`/`SqliteTripRepository` ficam com A4.

### P2-07 — cobertura, média e custo sem afirmação falsa

Transformar os casos do harness `TripAudit` em regressões do projeto: viagem com 95% de tempo coberto ainda parcial; viagem legada com 100% da distância mas tempo desconhecido sem custo total confirmado; grupo mensal que contém uma dessas viagens preserva a qualidade.

Separe suficiência para exibir média de completude. Propague tempo/distância cobertos, lacunas efetivas após reconciliação Raise, método e parâmetros. Não transformar zero desconhecido em motor desligado. Caso de parada de 600 s continua usando 600 ticks de 1 s, não um único salto que testa outra regra.

Preserve fórmula km cobertos/litros correspondentes. Quando uma janela Raise substitui OBD, não duplique litros, quilômetros ou cobertura. Examine quantização, reset da Trip A/B e troca da melhor janela A/B; mantenha as limitações de `TRIP_AB_DELTA.md`. Não calibrar VE de 0,80 por suposição nem recalcular o passado sem base original.

**Aceite:** média parcial continua útil com rótulo; legado nunca sustenta custo completo; grupos propagam a incerteza; líquido de reconciliação não fica negativo nem cobre tempo fora da janela.

### P2-08 — retenção aparece em todas as saídas

`TripPresenter.coverage()` hoje retorna cedo sem combustível e esconde retenção. `retainedStoppedMs` também não aparece. CSV omite retenção, embora a média de velocidade use `totalKm()`.

Aplicar C2 em Home, histórico, detalhes, tela dividida e coluna do AA. Fonte, unidade, idade, parcialidade e retenção devem ser consistentes; uma tela compacta pode resumir texto, mas não omitir a marca que muda o significado do número.

Preserve o significado das colunas CSV antigas e acrescente ao final, com esquema documentado: distância por retenção, total estimado quando aplicável, tempo em movimento retido, parado retido, cobertura temporal, lacunas de combustível em tempo/distância, qualidade/versão do cálculo, método/parâmetros e base de distância usada na média. Vazio significa desconhecido; zero só com evidência. Testar delimitadores, vírgula decimal, fuso e ordem estável das colunas. Não colocar toda essa terminologia na Home.

**Aceite:** caso 10 km registrados + 2 km retidos/1 h não mostra média principal incompatível; nota de retenção aparece sem combustível; retenção com velocidade zero também é identificada; total diário/mensal e CSV usam a mesma política.

### P2-09 — fechamento, reinício e janela temporal

Rever `checkEnd`, `closeAt`, `resume`, checkpoint e contabilidade do combustível. Há um caso a reproduzir: `IDLE_TIMEOUT` remove a cauda parada de `stoppedMs`, mas os contadores de combustível podem continuar incluindo esse período. Testar e corrigir se confirmado; não apresentar como falha física já observada.

Teste com relógio falso: parada normal; perda de velocidade; ACC falso com movimento; retomada planejada; reboot real; mudança da hora civil; queda entre checkpoints; falha de escrita; fechamento assíncrono pendente. Para cada viagem, tempos e litros se referem ao mesmo intervalo escolhido. Hora civil alterada não força duração negativa; retenção não desaparece ao retomar; reinício não duplica o ID.

A marca de atualização precisa distinguir reinício de processo de boot diferente: `elapsedRealtime` sozinho, sem uma identidade de boot ou invalidação equivalente, não é prova universal do mesmo boot. Escolha a solução pequena compatível com API25. Os testes Android efetivos dessa política entram em P2-10.

## 9. A4 — banco e retorno: P2-10

**Modelo/esforço:** Sonnet/médio. Este é um teste de armazenamento real, não só de mapas/DDL em JVM. Não remover testes anteriores nem assumir `returnDefaultValues` como SQLite real.

1. Localize AVD API25 disponível, confirme serial/emulação. Se só houver API36, use-o para layout e declare que não fecha a compatibilidade SQLite/API25. Prepare/execute o teste API25 quando o runtime compatível estiver disponível; não afirme execução ausente.
2. Crie banco sintético na versão da vc27, com viagens fechadas, aberta, legado, segmentos e preços. Nada de usar como laboratório o único banco real do usuário.
3. Execute upgrade para a nova versão, releitura, nova escrita, reinício do processo, retorno à vc27 e volta à nova versão. Mesmo certificado quando testar APKs; `-d` e assinatura iguais são premissas, não prova suficiente.
4. Verifique contagens/IDs, campos antigos, defaults novos, qualidade legada, segmentos, viagem aberta e `PRAGMA integrity_check` em cópia. Reescrita pela vc27 pode apagar os campos adicionais daquela linha por `REPLACE`; documente e comprove essa perda limitada. Não prometa retorno sem perda de metadados novos.
5. Teste migração falha/banco somente leitura e escrita falha: histórico anterior legível, estado de persistência honesto e erro visível; não informar histórico vazio ou “salvo” como sucesso silencioso.

### Backup consistente antes de instalar

O runbook anterior mistura preparação de atualização e parada do processo. `PREPARE_UPDATE` libera AA/OBD e marca reinício; hoje não comprova que gravador e fila SQLite foram drenados. Corrigir o procedimento e, se necessário, a API pequena de preparação da viagem.

O contrato deve confirmar checkpoint, esvaziamento da fila, ausência de novas escritas durante a cópia e estado de AA/OBD. Interprete a resposta por campos, não por uma substring que exige ordem específica. Timeout ou recurso pendente não é liberação confirmada.

Para arquivo SQLite/WAL, use uma estratégia efetivamente disponível no API25: snapshot suportado ou quiescência comprovada, seguida de cópia consistente e validação no PC. Não pressupor `VACUUM INTO`, ferramenta SQLite recente ou executável `sqlite3` na central. `-wal` contém estado quando presente; `-shm` pode ser reconstruído; a ausência de sidecars após fechamento/checkpoint é normal. Não basta copiar três arquivos um depois do outro enquanto o app escreve.

Mantenha a guarda de ADB de leitura. O roteiro deve distinguir leitura aceita pela camada existente de operações de atualização já autorizadas pelo runbook; não acrescentar `cp`, `touch`, shell genérico ou opção de bypass à allowlist para fazê-lo passar. Prefira exportação pelo próprio app para área de dados e pull permitido, quando isso resolver o caso. Se faltar um caminho conforme para uma operação física, nomeie essa limitação; termine os ensaios offline e não improvise uma exceção.

**Aceite:** restauração em ambiente descartável comprovada; backup contém uma transação coerente; abortar preparação não congela o app para sempre; retomada não duplica viagem; limites de perda entre checkpoints e downgrade descritos.

## 10. A5 — Android Auto e áudio: P2-11, P2-12 e P2-13

**Modelo/esforço:** Sonnet/médio. `CallStateHub` pertence a A5; `CallGuard`, `CallMonitor` e OBD a A2. Coordene a interface antes de editar. Escopo ampliado explicitamente para `:aaengine` e, apenas se necessário, `:audiodsp`, além de `app/projection` e os arquivos de EQ listados no contrato do agente.

### P2-11 — suspensão sustentada de apresentação

O caminho `setSuspend` → `pauseForSleep` → `pauseAllAudio` → `pauseForIdle` faz pausa pontual e continua aceitando pacotes. Crie primeiro uma regressão com sink PCM falso recebendo novos blocos durante suspensão. Inclua suspensão definida antes de `TransportStarted`, pois reafirmar a mesma máscara pode retornar sem aplicar pausa ao transporte recém-ativo.

Faça a política persistir no ponto correto de saída e descarte/controle a cauda já enfileirada. Continue leitura/ACK do protocolo para não induzir timeout USB; retorno não deve despejar som acumulado. Minimizado continua com áudio, diferente de chamada/ré. Não reescrever o stack OHU inteiro nem copiar uma versão nova para resolver um trecho.

**Aceite:** nenhum PCM novo alcança o sink de saída enquanto o motivo correspondente exige suspensão; retomada tem estado válido e sem cauda antiga; ré/chamada em ambas as ordens; minimizado mantém som; nenhuma nova reconexão causada só pela política de apresentação.

### P2-12 — máscara, renovação de chamada e geração de vínculo

Transforme em testes os dois casos reproduzidos: ré ativa, `onEnded` zera máscara, reconexão no mesmo Binder; e ACTIVE velho reentregue, ACTIVE novo com mesmo enum, UNKNOWN posterior que indevidamente escolhe 5 s.

Reafirme todas as razões em nova sessão/vínculo, sem RPC contínuo a cada tick. Renovações de evidência relevantes devem chegar ao consumidor mesmo quando o enum não muda. Preserve a diferença entre chamada confirmada e dado velho, sem simplesmente aumentar todos os prazos para 600 s.

Adicione interleaving de callback antigo enfileirado: vínculo A morre, B nasce, callback de A é entregue. Geração A não altera B. Bloqueio local considera intenção de chamada/ré antes da confirmação remota. Modos atual/próxima conexão continuam separados; trocar minimizado/dividido/cheio não deve fazer disconnect/connect.

**Aceite:** Shell e motor convergem; nenhum motivo some por reconexão ou pela liberação de outro; callbacks velhos são recusados; UI/toque respeitam bloqueio; abertura voluntária do AA não vira nova preferência sem intenção explícita.

### P2-13 — EQ recuperável e áudio comparável

Reproduções existentes: falha de `store.save` deixa referência só em memória e não tenta de novo; restauração apaga referência antes de verificar Settings. Corrigir mantendo a imagem original, repetindo sua gravação sem recapturar EQ já alterado e sem enviar o primeiro ajuste se a garantia prometida de recuperação não estiver estabelecida.

Restauração deve conservar a referência até a verificação adequada, ou mantê-la como referência histórica. Envio aceito não é efeito confirmado. Readback ausente/divergente mantém informação necessária para repetir e não deve exibir sucesso acústico.

Mapeie controles efetivos por fonte: EQ nativo, DSP PCM, efeitos de hardware eventualmente anexados, ganho e volume. Ajuste não pode ser reescrito por dois observadores. Bypass deve ser efetivo e identificado. Não decidir qual timbre “melhorou” em teste de PC; preparar A/B com mesma fonte/trecho/volume, um parâmetro por vez.

**Aceite:** referência sobrevive a falha de armazenamento/processo e restauração parcial; nenhum sucesso por mera contagem de envios; mudanças de fonte não duplicam comandos; estado do DSP informa passagem recente de PCM sem equivaler isso a qualidade sonora.

## 11. A6 — volante, painel e CAN de laboratório: P2-14 e P2-15

**Modelo/esforço:** Sonnet/médio. A6a usa `reverse-engineer` para APKs/evidência/ADR; A6b usa `android-developer`, depois, para captura, rótulos e PoC de teste. São duas invocações sequenciais do mesmo escopo, não dois slots simultâneos. Não repetir toda a pesquisa NWD anterior: investigar os pontos ainda não demonstrados.

### P2-14 — completar captura e identificação do painel

Deixe a captura do volante exportável e reproduzível: ação recebida, código/tipo dos extras, fonte ativa, timestamp monotônico, sequência, descartes e efeito nativo observado. Efeito observado manualmente deve ser marcado como tal. Replay de fixture é simulado. Preserve mapa de produção vazio até captura real por tecla/fonte; teste entradas malformadas e duplicação sem apagar dois toques legítimos.

O atalho de hora confirmado abre `Settings$DateTimeSettingsActivity`, isto é, **hora da central Android**. Rotule assim até confirmar relação com o relógio do carro. Confirme destino/fallback dos três atalhos; fallback Android não se apresenta como painel NWD.

No PC, procure a função lembrada pelo usuário na árvore Peugeot, recursos e seleção por modelo, e na variante `CanAllInOne.apk` alternativa somente se disponível. Ausência de uma string não prova inexistência do menu. Encontrar uma Activity em APK alternativo não prova que está instalada. Saída: destino/arquivo/hash/evidência/limite e roteiro para identificar a tela superior no carro. Não abrir menu de fábrica para adivinhar.

### P2-15 — resolver lacunas da proposta CAN sem habilitar TX

Conferir nos APKs locais o percurso tx5, formato do buffer, checksum, mutação/cópia do array, fila/lock de UART e convivência com ACK. Os quadros finais observados `FD048F33C6`, `FD048F34C7`, `FD048F35C8` não comprovam o formato de entrada do método que recalcula checksum. Se o APK faltar, registre a evidência anterior como documentada, não reinspecionada.

Corrigir ADR-018: conjunto permitido de callbacks é `{11,12,17,18,27,28}`; “28+ proibidos” está errado. Sem request ID, 0x34 espontâneo dentro da janela é ambíguo, não resposta causalmente provada. Defina uma operação única de trio e orçamento global de no máximo três quadros por 10 s para a proposta inicial manual; impeça três chamadas que cada uma liberem outro trio. Não adicionar periodicidade automática.

Implementar PoC **somente de lógica**, com enum fechado, codificador de bytes observados, estado e transporte falso em laboratório/teste. Testar limite global, timeout, backoff, três falhas, chamada/ré/ACC desconhecido, leitor ausente, ordem e checksum. `NwdTxGuard.isAllowed(5)` permanece falso; não implementar transporte Binder real nem `transact(5)` em qualquer variante antes da aprovação. Nesta etapa, só transporte falso; simulação não usa `ACTION_DEBUG_CMD` na central.

Tabela de alternativas ao logcat: API no firmware em uso, arquivo ALog, debug volátil, provider próprio sobre o mesmo log, eventual hook/patch. Para cada, diga se cria fonte nova, se depende de log, privilégio, escrita e evidência disponível. Se não houver API melhor demonstrada, encerre essa pesquisa com resultado negativo útil. PSA-RE não comprova protocolo serial Raise nem Binder NWD.

**Aceite:** proposta tecnicamente coerente, dúvidas de transporte resolvidas ou identificadas por caminho, PoC testada sem acesso ao veículo. A falta de autorização CAN não interrompe P2-01 a P2-14.

## 12. P2-16 — integração, revisão e candidato

O principal integra cada bloco com arquivos nomeados, atualiza estado e faz commit/push conforme autorização já registrada em `CLAUDE.md`. Agentes não fazem `git add`, commit, push nem merge. Não copiar para o pacote tokens, chaves ou comandos que imprimam credenciais.

Congelar o commit de código antes dos gates. R faz revisão independente Sonnet/médio; H1 executa comandos Haiku/baixo. Usar os alvos reais do CI: testes app eval/launcher, aaengine, audiodsp e quatro flavors nwdsim; Python e PowerShell quando afetados e nos marcos exigidos; lint correspondente e build eval/launcher. Exemplos vigentes, sujeitos à sintaxe local:

```text
python -m unittest discover -s tests
pwsh tests/test_scripts.ps1
cd android
gradlew testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:testCanDebugUnitTest :nwdsim:testBtDebugUnitTest :nwdsim:testSettingDebugUnitTest :nwdsim:testRadioDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest
gradlew lintEvalDebug lintLauncherDebug :nwdsim:lintCanDebug :nwdsim:lintBtDebug :nwdsim:lintSettingDebug :nwdsim:lintRadioDebug :aaengine:lintDebug :audiodsp:lintDebug
gradlew assembleEvalDebug assembleLauncherDebug
```

Use `./gradlew` no shell que exigir; RTK quando disponível, preservando erros. Durante desenvolvimento, rode só os testes que decidem o risco alterado. Não multiplicar repetições de suíte para “ganhar confiança” em race não controlada. Se a revisão achar erro importante, corrija, recongele e valide o impacto mais os gates necessários. Nada de mover falha para baseline ou excluir teste para obter verde.

Condições do candidato:

- Casos de falso frescor, falsa completude, cancelamento bloqueante, suspensão AA e referência EQ resolvidos ou explicitamente bloqueando a promoção; sem pendência importante escondida em backlog genérico.
- Prova Android API25 de persistência/upgrade/retorno, ou status exato de não execução e candidato ainda não promovido como pronto para instalar por essa lacuna.
- APK assinado pela chave correta no PC; hash recalculado; identidade entre código testado e compilado; seis assets da marca conferidos sem trocar arte aprovada.
- Novo versionCode maior que todos os usados, escolhido após pré-voo; `0.7.1-alpha`/vc29 é apenas possibilidade se continuar sendo o próximo livre.
- APKs arquivados fora do Git, rollback anterior preservado, CI do commit final verificado; APK do CI não substitui automaticamente a assinatura usada na central.
- Guardas e parâmetros experimentais preservados; perfil OBD novo desligado e consulta CAN sem transporte real habilitado.

## 13. P2-17 — fechamento e próxima visita

Atualizar os documentos existentes (`STATUS.md`, `SESSION_HANDOFF.md`, `TASKS.md`, `docs/STATE_MATRIX.md`, release e roteiro) com links para a etapa 2. Não criar vários documentos concorrentes de “estado único”. Manter a base antiga e explicar qual candidato substitui qual.

Entregar ao usuário, em linguagem simples: o que foi corrigido; o que foi apenas instrumentado; o que permanece hipótese; APK/versionCode/commit/hash/assinatura; quais testes foram realmente executados; quais dependem do carro; limites de retorno; agentes/modelos/esforço/skills com evidência e limitações.

Estados permitidos por tarefa: não iniciada, em execução, corrigida e testada offline, pendente de campo, validada em campo, inconclusiva, bloqueada por motivo específico. Não use porcentagem subjetiva como avanço. Testes de variantes são execuções, não necessariamente casos únicos.

O roteiro detalhado está em [04_VISITA_E_CRITERIOS.md](04_VISITA_E_CRITERIOS.md). Na visita: candidato congelado, instalação parado, primeiro CAN e AA com OBD desligado para isolar fontes, depois OBD e combinação, volante passivo e trajeto comparável. Qualquer decisão de ROM exige evidência fora do app e uma proposta própria de intervenção/retorno. Esta rodada deve terminar no app.
