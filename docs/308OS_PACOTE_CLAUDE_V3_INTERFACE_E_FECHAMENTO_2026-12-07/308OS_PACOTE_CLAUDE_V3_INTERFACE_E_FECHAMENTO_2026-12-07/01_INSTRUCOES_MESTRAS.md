# Instruções mestras — 308 OS V3

## 1. Missão e autorização de trabalho

Execute a rodada até entregar correções, interface implementada, validação proporcional, revisão independente, candidato identificado e roteiro operacional. O usuário já pediu esta direção; não encerrar apenas com novo plano, instalação de skills ou mock visual. Resolva autonomamente decisões reversíveis de implementação dentro do escopo e continue frentes independentes quando uma depender do carro.

Trabalhe no repositório `brunosousa6/308OS`. Leia `CLAUDE.md`, o resumo atual de `SESSION_HANDOFF.md`, `STATUS.md`, `TASKS.md`, as diretrizes vigentes e este pacote. A base da análise é `c3c0155ec207bb8475184ba84f7733df869a63a0`; não fazer reset/revert para essa base. Se houver mudanças locais ou remotas posteriores, inventarie autoria e delta, preserve-as e marque os itens já resolvidos com prova.

O foco autorizado é **app offline**. A execução desta rodada usa PC e emulador comprovado; não procurar a central na rede nem iniciar sessão física automaticamente. Permissões anteriores de visita continuam válidas para a visita aplicável e devem ser conferidas antes de pedir confirmação repetida. Não alterar guardas, instruções ou hooks para fazer uma operação negada passar. Uma pendência de autorização só deve ser apresentada depois de todo o trabalho offline necessário para tornar a operação concreta, revisável e limitada.

## 2. Estado inicial confirmado e seus limites

| Item | Estado conhecido |
|---|---|
| Código publicado | `main` em `c3c0155ec207bb8475184ba84f7733df869a63a0` na consulta desta revisão |
| Candidato existente | 0.7.1-alpha vc29, código de release `8df4afde2146a6eccdc698cade3b628c9d500fac` |
| Instalação | vc29 não instalada segundo handoff e relato; última instalada esperada é vc27, a confirmar fisicamente |
| CI | `47883051690` concluído com sucesso no HEAD; Python, PowerShell, JVM, lint e APKs passaram |
| Falha intermitente | `47882437277` falhou em `RaiseFdTest.storePersistsRealOnly`; fonte ainda usa relógio real na igualdade exata |
| Dados | V2 acrescentou honestidade, idade e persistência; isso não valida a leitura CAN/OBD na central |
| Interface | Há recursos implementados, mas screenshots antigas e mock HTML não comprovam o layout atual |
| Ferramentas novas | Pesquisa concluída; piloto de uiautomator2 e eventual Pixelmatch ainda não executados |

Não atribuir os 92,1 km contra 68 km a uma causa única sem evidência daquela viagem. Não dizer que OBD ficou estável pelo CI. Não dizer que um APK de CI tem o mesmo assinante/branding do candidato local sem inspecioná-lo.

## 3. Contratos que orientam toda a rodada

### C1 — Evidência de velocidade e tempo

Recepção recente não é aquisição nova. Cada amostra conserva origem, geração, relógio e qualidade. Cache repetido não renova `VALID` usado em distância/consumo. Velocidade constante é válida quando uma aquisição nova é comprovada; mudança numérica não é uma exigência universal. Sem prova na API da NWD, expirar/reter conservadoramente e usar fallback válido; ausência não vira zero nem prova de veículo parado. O limite de 3 s continua sujeito a campo. `LOW_LOAD` OBD permanece desligado.

### C2 — Uma viagem, uma base de apresentação

Home, viagem atual, histórico, resumos e coluna AA usam os mesmos dados e presenter. Não recalcular consumo em cada tela. Distinguir **origem do consumo** (medido/estimado/misto/ausente) de **cobertura** (completa/parcial/desconhecida), e de atualidade do dado vivo. Retenção fica separada e explicitada; custos não aparecem como completos quando a base é parcial. Viagens antigas conservam qualificação de legado. A idade natural de um histórico encerrado não o torna um sensor vencido.

### C3 — Ações e posse de recursos

Conectar manualmente e autoconectar respeitam `Ao conectar`. `Abrir`, `Dividir` e `Minimizar` mudam a apresentação da sessão atual. Minimizar mantém sessão e som; desconectar encerra. Ré/chamada são razões independentes e não podem perder efeito por troca de sessão/vínculo. PREPARE_UPDATE é um ciclo separado de encerramento e backup. EQ nativo pelo app exige referência persistida suficiente para desfazer os efeitos do comando; DSP de AA/player e reprodução seguem independentes dessa trava.

### C4 — Compatibilidade de UI

Preservar Java Views/API25, IDs de rotas, preferências, perfis, personalização salva, assets de marca e funcionalidades existentes. O novo padrão de abas só vale sem tema explicitamente salvo. A reorganização de Ajustes herda os gates de condução. Não migrar framework, não acrescentar uma segunda implementação de histórico e não alterar fórmulas para caber em um cartão.

### C5 — Evidência de entrega

Separar revisão estática, teste JVM, ensaio Android API25, captura de fixture e observação física. Toda evidência declara SHA, APK/variante, fonte e limitação. SIMULADO continua visível. Candidato compilado, candidato revisado offline e instalação apta são estados distintos. Logs privados, APKs, backups e marca original continuam fora do Git conforme a política do projeto.

## 4. Tarefas definitivas

O detalhamento técnico está nos documentos 03–07 e nos contratos em `agentes/`. Esta tabela fixa o escopo e a ordem lógica.

| ID | Dono | Trabalho concreto | Condição de encerramento |
|---|---|---|---|
| V3-00 | H0 + principal | Recuperar estado, diff, CI, artefatos, modelos, skills, AVDs e bloqueios | Registro de base real; tarefas já resolvidas identificadas |
| V3-01 | C2a | Tornar `RaiseFdTest` determinístico com relógio controlado | Igualdade exata significativa, sem relógio real/sleep/retry |
| V3-02 | C1 | Primeira atualização legada, backup e timeout do PREPARE | Engenharia offline concluída: fluxos ensaiados e procedimento concreto; prontidão da instalação registrada separadamente |
| V3-03 | C2b | Cache contínuo CAN, grupo de velocidade e consumidores | Cache não renova validade sem prova; constantes legítimas e fallback cobertos |
| V3-04 | C3a | Provar suspensão AA na fronteira entre sessões | Teste com callback atrasado; corrigir invariância se falhar; ACK e retomada preservados |
| V3-05 | C3b | Referência EQ vazia/incompleta e restauração | Nenhum envio nativo não recuperável; estado e motivo claros |
| V3-06 | U0 | Base visual, vocabulário, rotas, tema e gates | Nomes coerentes, tema salvo preservado, rotas novas protegidas, contraste padrão corrigido |
| V3-07 | U1 | Home | Viagem/qualidade/mídia prioritárias e identidade mantida |
| V3-08 | U1 | Minhas viagens e Computador original | Histórico direto; origem/cobertura claras; Trip A/B independentes; reset legado nomeado corretamente |
| V3-09 | U2 | Android Auto | Conectar previsível, coluna de três métricas, ações legíveis e sem reconexão por layout |
| V3-10 | U3 | Ajustes por assunto e painel nativo | Preferências preservadas; categorias e regras de acesso coerentes |
| V3-11 | U3 | Som compreensível | Fonte, processamento comprovado e controle efetivo; Audio Studio preservado |
| V3-12 | Q1 | Captura/revisão visual e piloto de ferramentas | Caminho ADB obrigatório; piloto u2 documentado; PNG lossless e metadados |
| V3-13 | Q2 + H1 | Fixtures/runner visual API25 e 20 cenários | Versão fixada antes do ensaio; imagens atuais revisáveis; runner de banco não acionado por engano |
| V3-14 | R | Revisão independente de código e evidências | Achados importantes tratados ou bloqueio exato; nenhum autor aprova sozinho sua mudança |
| V3-15 | H1 + principal | Gates finais | Suítes/lint/build aplicáveis e CI do código final; falhas identificadas, sem esconder instabilidade |
| V3-16 | Principal | Arquivar candidato e manifesto | Arquivos já construídos para a versão/SHA validados; assinatura/ABI/branding/hash e origem comprovados |
| V3-17 | Principal | Roteiro da visita e fechamento | Estado por frente, procedimento de atualização, retorno, imagens e limites prontos |

## 5. Ondas de execução e limite de concorrência

**Teto: três subagentes simultâneos.** Uma linha abaixo representa uma onda, não autorização para somar os agentes de todas as ondas. Libere o slot assim que terminar; não manter equipes permanentes.

### Onda 0 — Estado e contratos

O principal/test-runner executa comandos de inventário; H0 interpreta a saída e os trechos necessários. Congele nomes/rotas, propriedades de qualidade e limites de edição. Escolha a versão final disponível só após verificar o repositório. Registre o dono dos arquivos compartilhados.

### Onda 1 — Fechamento da V2

Em paralelo: C1 (backup), C2a→C2b (teste de relógio, depois CAN) e C3a→C3b (AA, depois EQ). As setas são invocações sequenciais com modelo/esforço registrados separadamente. Testes de persistência no AVD têm exclusividade do emulador. Quando houver slot livre, Q1 pode preparar o caminho de captura e seu piloto; não disputar o mesmo dispositivo ou build.

Cada correção exige uma reprodução ou prova dirigida do risco antes de concluir. Se V3-04 não reproduzir falha, entregue a garantia de ordenação demonstrada; não faça reescrita especulativa. Se V3-02 ficar bloqueada apenas por autorização/operação física, conclua a engenharia offline e avance as demais frentes. Para o grafo de tarefas, **V3-02 com engenharia offline concluída e instalação bloqueada satisfaz a dependência de V3-14**, desde que haja procedimento concreto, resultado do ensaio e condição restante identificada. Isso não libera a instalação.

### Onda 2 — Base e preparação visual

U0 implementa V3-06 com exclusividade dos arquivos comuns. Q1 conclui V3-12. Q2 prepara fixtures/runner somente de teste e captura uma referência da base atual quando possível. Não usar essa imagem de referência para aprovar a nova UI antes de ela existir.

### Onda 3 — Telas

Em paralelo: U1 (Home/viagens), U2 (AA) e U3 (Ajustes/som), após liberação dos respectivos contratos. U1 publica primeiro a API mínima do presenter compartilhado; U2 não inventa um presenter próprio enquanto espera. `MainActivity`, `Prefs`, `Ui`, `ThemeSpec` e gates têm um dono único; patches de integração são entregues ao principal/U0, sem dois escritores.

### Onda 4 — Evidência e revisão

Antes de iniciar V3-13/14/15, o principal grava a versão escolhida em `android/version.properties` e congela a identidade do candidato junto com o código das telas. Q2/H1 executam as 20 capturas e casos funcionais; R revisa o diff e as evidências, sem editar produção. Corrija os achados e repita apenas os cenários afetados. Uma mudança em componente comum exige repetir os cenários em que ele aparece, não todo produto cartesiano por rotina.

### Onda 5 — Gates e candidato

H1 executa os comandos finais; o principal integra, resolve falhas concretas, atualiza documentos, faz commit e push conforme a autorização já existente do projeto. Confira CI para o SHA do código entregue. V3-16 verifica e arquiva os APKs construídos para essa versão e esse código, sem alterar versão depois dos gates e sem sobrescrever vc27/28/29. Um commit posterior só de documentação pode ter SHA diferente, declarado à parte no manifesto. Mudança posterior de versão ou código exige novo build e gates/evidências afetados. Termine com o pacote de visita e um relato simples.

## 6. Decisões de produto já tomadas para esta rodada

- Padrão sem tema salvo: **Início | Viagens | Mapa | Mídia | Carro**, engrenagem fixa. Tema personalizado mantém lista/ordem e pode optar pela nova aba Viagens.
- **Painel**, **Veículo**, **Minhas viagens** e **Computador original** têm papéis distintos. IDs internos existentes permanecem válidos.
- Home conserva Peugeot/leão/perfil; decoração cede espaço antes de número, qualidade e ação essencial.
- AA dividido conserva 65/35 e o contrato atual do vídeo/toque, reduzindo a coluna a três indicadores prioritários por conteúdo.
- Qualidade fica junto ao número; explicação técnica completa abre no detalhe. Nenhuma cor é o único sinal de parcial/ausência.
- Ajustes usa categorias; Som mostra fonte e controle efetivo. Ferramentas avançadas continuam acessíveis.
- Piso interno de toque: 64 dp, buscando 76 dp onde couber; fontes críticas legíveis, temas/escala exercitados. Os valores são critérios de projeto, não declaração de certificação automotiva.

Essas decisões são instruções para implementar, não sugestões que exigem uma nova rodada de aprovação visual antes de começar.

## 7. Ferramentas e economia

Use efetivamente as skills reais aplicáveis: session-recovery, orchestration, token-efficiency, android-legacy, backup-validation e adb-diagnostics; NWD RE apenas para dúvida concreta de evidência. RTK reduz saída; Graphify ajuda impacto; Superpowers orienta depuração/verificação; Caveman, quando exposto, mantém comunicação concisa. Registre indisponibilidade e continue com a alternativa específica.

O pacote pesquisou duas novidades: **uiautomator2 3.10.0 com skill oficial**, para piloto em emulador, e **Pixelmatch 8.0.0**, opcional no PC. A base de validação continua ADB/API25. Não gastar a rodada instalando uma coleção de plugins ou substituindo o ambiente. Instruções e versões fixadas: documento 06.

Não copiar este pacote inteiro no contexto de cada agente. Cada contrato informa o mínimo a ler. Retornos de aproximadamente 150–300 palavras, com logs/evidências em arquivos. Não inventar horas ou percentuais de economia. Se a ferramenta não comprovar esforço, escrever configurado/solicitado e a limitação.

## 8. Condições de entrega e versão

Se vc29 continuar sendo a base, o nome sugerido é **0.8.0-alpha, vc30**, pela mudança de interface. Isso é uma proposta de identidade, não uma versão já construída. Se outra versão tiver ocupado esse número, usar o próximo `versionCode` e a sequência vigente; nunca regredir ou sobrescrever um APK arquivado. Escrever essa identidade em `android/version.properties` **antes** do congelamento para V3-13/14/15. V3-16 não é o momento de incrementar a versão: ele arquiva e verifica o resultado já validado.

Entregar:

1. Commits/push e árvore em estado conhecido, com mudanças de terceiros preservadas.
2. Tarefas V3-00…17 classificadas com evidência; pendências físicas sem mascaramento.
3. Relatório da revisão independente e gates no código final.
4. Capturas Android atuais, matriz visual e relatório antes/depois; simulação identificada.
5. APK launcher e eval locais, manifestos/hash/assinatura e distinção absoluta dos APKs `-Pemu`.
6. Roteiro executável da atualização, com ramo legado e ramo de backup nativo, sem pseudocomandos críticos.
7. Roteiro de campo para OBD/CAN/AA/áudio/volante/painel, reaproveitando o V2.

Estados finais separados: **software corrigido offline**, **interface conferida no emulador**, **candidato gerado**, **instalação apta/bloqueada**, **campo pendente**. Sem solução conforme para o backup legado, a instalação fica bloqueada; isso não impede concluir o candidato e o restante da rodada.

## 9. Registro nos documentos do projeto

Manter `STATUS.md`, `SESSION_HANDOFF.md`, `TASKS.md`, `CHANGELOG.md`, `docs/STATE_MATRIX.md` e release/visita consistentes. Criar um único acompanhamento de rodada em `docs/plans/INTERFACE_E_FECHAMENTO_V3_2026-12-07.md` e revisão em `docs/reviews/REVIEW_V3_INTERFACE_E_FECHAMENTO.md`. Evitar repetir status antigo no topo como se fosse o atual. Nenhum resumo deve dizer que a central foi testada quando o trabalho ocorreu no PC.
