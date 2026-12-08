# V6 A6 - Revisão independente, Onda 1 (U1 + teste estático de segurança)

Escopo: diff de TripPresenter, AaTripColumn, SplitScreen, BoardProvenanceTest (novo) e tests/test_v6_static_security.py. Somente leitura; Android não compilado nem executado (nenhum teste JUnit rodado). Layout calculado por análise, não medido.

## Achados

| ID | Sev. | Arquivo:linha | Cenário | Correção |
|---|---|---|---|---|
| V6R-01 | Importante | AaTripColumn.java:67 (card) / TripPresenter.java:83 | Cálculo (provável, não verificado em AVD): coluna AA = 35% de ~1024 px = ~358 px, menos padding (10+28) e valor a 32 sp (~105-150 px) = ~170-215 px de texto, ~19-24 car./linha a 16 sp. Tag de até 52 car. ("restaurado há 59 min · Carro (original) — NÃO VERIF.") com quebra por palavra ocupa 3 linhas (~57 px) + nome 18 sp (~21 px) = ~78 px. Cada card tem peso igual (até 6 cards em ~(600-64-rodapé)) = ~64-79 px. Tag de 3 linhas estoura ou é cortada no pior caso. TAG_MAX_CHARS=56 é arbitrário, não derivado da largura. | Validar em AVD 1024x600 (UI04/UI05) com o pior texto; se estourar, encurtar ("PROV."/"N/VERIF.") ou reduzir cards, sem baixar a fonte abaixo de 16 sp. |
| V6R-02 | Importante | BoardProvenanceTest.java:78-85, :16-23 | O teste de tamanho usa só itens Raise ao vivo (rt() em t0+1s); o caminho "restaurado há X" (o mais longo) e o prefixo "retido · " nunca são exercitados. A cobertura de comprimento é falsa para o pior caso. | Montar RaiseTrip com item RESTORED/STALE e testar HeroProvenance.held(tag) no comprimento. |
| V6R-03 | Importante | AaTripColumn.java:157 | Mudança de "retido" sem teste: nenhum teste cobre o ramo (só AVD). Se lastLive[i].tag for vazio (leitura CAN/OBD real sem escopo, o caso comum, pois board() devolve sc vazio), o valor retido aparece SEM "retido" e sem fonte, contra a spec ("retido antes da origem"). | Extrair a decisão para método puro e testar; para tag vazio usar "retido" sem origem ou a fonte real. |
| V6R-04 | Importante | TripPresenter.java:119 | Leitura real não-Raise (CAN/OBD) ao vivo continua com tag vazia no AA, enquanto o Dividido mostra "CAN"/"OBD" via sourceTag. Spec UI05 ("sem valor sem fonte"): a coluna AA exibe valor sem fonte. Escopo da spec fala só de Raise, mas a inconsistência AA x Dividido contradiz "mesma lógica". | Decisão do arquiteto: AA mostra fonte também para CAN/OBD, ou documentar a exceção. |
| V6R-05 | Menor | TripPresenter.java:108 vs :89 | Simulado vencido: AA mostra "SIMULADO · vencido há X"; Dividido (sourceTag) mostra "vencido há X · SIMULADO CAN". Ordem diferente; o teste splitAndAa só compara Raise. Sem risco de passar como Raise (isSimulated = origin SIMULATED, verificado em BoardModel:136). | Unificar a ordem (estado primeiro) e estender o teste a SIMULATED/STALE. |
| V6R-06 | Menor | SplitScreen.java:143-145 | avgSource sem setEllipsize: com maxLines(2) o texto excedente é cortado sem reticências; "vencido" vem primeiro, então o estado sobrevive, mas o grau (fim da string) pode sumir silenciosamente na coluna lateral. Largura da coluna não verificada. | setEllipsize(END) e checar o pior caso em UI05. |
| V6R-07 | Menor | TripPresenter.java:117 | Raise estimado vencido (STALE + estimated) perde "estimado" (só o ramo ao vivo o anexa). | Anexar também no ramo STALE ou documentar. |
| V6R-08 | Menor | AaTripColumn.java:122 | tagOf() chama board(reading, null): Raise confirmado vira PROVÁVEL (lado conservador, correto). Sem chamadores no repositório (código morto). | Remover ou usar. |
| V6R-09 | Menor | BoardProvenanceTest.java:63-69 | splitAndAaShareTheSameSourceText compara sourceTag com board().tag: board() RAISE delega a sourceTag, logo é quase tautológico para LIVE (só difere pelo " · estimado", que rd() nunca ativa). Os demais testes (grau por variável, simulado, sem dados) são válidos. | Manter, mas não contar como prova de consistência visual. |

Checagens sem achado: (a) grau por variável: raiseTag mapeia INST/AVG/RANGE/TRIP aos itens próprios, sem herança; item ausente = PROVÁVEL (conservador); (b) estado vencido/restaurado vem primeiro (sourceTag) e o "retido" precede a origem; (c) SIMULADO é testado primeiro em board() e nunca é tratado como Raise; (d) Home/Launcher: board()/sourceTag só são usados em AaTripColumn e SplitScreen; HeroProvenance não foi alterado; (e) nenhuma API acima de 25 (só String/TextView.setMaxLines).

## Mutações de tests/test_v6_static_security.py

Método: cópia de android/*/src/main + tests em diretório temporário fora do repo (scratchpad); ROOT do teste é derivado de __file__, então isola sem editar nada. Baseline na cópia: 7 testes OK. Script: scratchpad\mut.py (não versionado).

| Mutação | Resultado | Teste que falhou |
|---|---|---|
| NwdTxGuard.ALLOWED com literal 5 | detectada | test_allowlist_nwd_somente_leitura |
| NwdTxGuard.isAllowed com `if (true) return true;` | detectada | test_allowlist_nwd_somente_leitura |
| novo `b.transact(5, ...)` | detectada | test_transact_sem_codigo_5 |
| `transact(K5` com K5 = 4 + 1 | detectada | test_transact_sem_codigo_5 |
| literal "/dev/ttyS4" | detectada | test_sem_uart_debug_ou_escrita_da_chave_can |
| KeyEventReceiver com SteeringKeyMap.defaults() em vez de disabled() | detectada | test_mapa_do_volante_desativado_na_producao |
| ObdGuard.INIT_SEQUENCE com "04" | detectada | test_obd_sem_clear_dtc_nem_protocolo_fixo_por_padrao |
| setWifiEnabled fora de SystemPort | detectada | test_quick_settings_escreve_somente_em_system_port |

8/8 detectadas, cada uma pelo teste esperado. Limites: análise por regex/texto (não AST); não testadas offsets via reflexão, strings montadas por concatenação ou constantes em arquivo não-.java/.kt. O teste cobre apenas src/main de cada módulo.
