# 308OS — REVISAO DA ESTEIRA | 10/12/2026

**Este arquivo e os documentos `12_*` a `16_*` prevalecem sobre restricoes de ESCOPO (nao sobre evidencias tecnicas, rollback ou protecoes de seguranca) presentes nos documentos 00 a 11.** O arquivo de origem permanece preservado para rastreabilidade. Esta revisao NAO afirma que comandos CAN desconhecidos estejam comprovados ou liberados para uso no carro.

## Decisao do proprietario
A plataforma deve evoluir de leitura exclusiva para **pesquisa, projeto, implementacao e validacao de comandos de conforto e configuracao automotiva compativeis**, incluindo travas, iluminacao, funcoes nao criticas de atuacao e controles da Raise. A restricao generica anterior fica revogada como objetivo de produto. O uso real de cada comando, porem, tem gate por operacao e evidencia especifica; jamais inferir bytes a partir de um modelo diferente. Rotinas relacionadas a conducao, direcao, frenagem, aceleracao, imobilizador, airbag e seguranca ativa ficam fora da transmissao experimental.

## Prioridades inegociaveis
1. **P0 — cockpit de viagem**: consumo medio desde cada partida, km/L e L/100 km, percurso, litros, custo em R$, custo/km; tela historico com graficos, agregacoes e origem/confiança.
2. **P0 — investigacao real de ECU/BSI/Raise**: procurar referencias tecnicas em fontes publicas e validar contra capturas do proprio carro; catalogo por modulo, protocolo, variante e nivel de evidencia.
3. **P1 — motor de comandos graduados**: desde simulado ate testes de bancada/veiculo parado, integracao explicita, verificacoes e rollback.
4. **P1 — Cockpit V2 integral**: manter especificacao original e evoluir composicao 1024x600 sem perder radio, re, AA, volante e memoria.
5. **P1 — integrar ROM futura**: nao sobrescrever ROM 0.5; novo candidato e testes; flash exige autorizacao propria e recuperacao fisica.

## Inicio no Claude
Ler primeiro `12_PROMPT_MESTRE_REVISAO.md`, depois `13_CAN_E_PESQUISA_PROFUNDA.md`, `14_VIAGENS_CONSUMO_CUSTO.md`, `15_CONTROLES_E_GATES.md`, `16_ENTREGAS_E_TESTES.md`, `TAREFAS_REVISAO.csv`; usar os docs 00-11 como especificacao tecnica legada, e o original do Cockpit V2 em FONTES_ORIGINAIS. Verificar `main` atual antes de alterar codigo. Prosseguir offline com testes sempre que o carro nao estiver acessivel.
