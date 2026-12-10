# 09 — Testes, gates e provas obrigatórias

## Testes por área

### Matemática (`AGENTE_A`)

- 7 dias com dias vazios, meia-noite, DST/fuso, registros sem litro/sem km, `simulated`, viagem aberta, ordem cronológica arbitrária.
- Agregação ponderada; 2 viagens de 2 km/L e 20 km/L com distâncias diferentes NÃO dão média simples 11 km/L.
- Litros em marcha lenta com km 0; dia só marcha lenta = sem valor L/100, mas litros/custo podem existir.
- Rótulo origem, calibração, cobertura, legado/v4, dados NaN/Infinity, custo ausente/parcial, mudança de preço, fonte mista.
- Sem baseline suficiente (1 dia ou <30km ou <3 viagens) = `SEM_REFERENCIA`.
- Testes limites -5,0%, +5,0% em L/100, umidade de amostra/stale, kmL inverso, método diferente, 400 rpm/2s/90s como premissas pré-existentes sem retestar fisicamente.
- Referência D-7 a D-1, sem incluir D e viagem aberta; dia cruzando meia-noite atribuído a data da partida (documentado).

### CSV/preço (`AGENTE_B`)

- Schema antigo continua prefixo idêntico, novos campos ao final; `TripCsv.build()` antigo continua funcionando.
- Row CSV com `;`, aspas, quebras, vírgulas em números; field counts homogêneos; valores nulos vazios; PT-BR.
- Legado 29 viagens e 0 viagens; valores v3/v4; não migrar banco para mudar CSV.
- Settings sem preço não apresenta R$6; com entrada usuário/abastecimento mostra origem; botão +/− não parte de 6 quando não há preço.

### Interface, gráficos e simulação (`C`, `D`, `E`, `H`)

- Screenshot V2 escuro e claro, Clássico e V2 na mesma fixture, Home preenchida/sem dados, L/h marcha lenta e ECO 4 estados, 7 barras e referência, dia sem viagem, tooltip por dia, custo parcial, linhas de origem.
- Capturar APK REAL no AVD **API25 1024x600@160**; capturas de wireframe, HTML ou imagem mockada não passam.
- Alvos >=48dp, legibilidade sem clip, cores >=4,5:1 para texto normal, VoiceOver/TalkBack via descrição simples nos indicadores quando disponível.
- UI atualiza com sinais válidos sem 1Hz recompor todo componente; gráficos `onDraw` sem alocar, 7 barras com overlay média, rolagem correta.
- Tela Carro/Motor/Mídia/Ajustes com estilo coerente; o AA e a câmera de ré mantêm ordem de prioridade/retorno.
- UI não grava fixture SIMULADO na base real e não muda serviço OBD/AA/MCU/BT.

### CMD02 / fatos (`F`)

- Catálogo existe sem transmissão real; nenhum clique chama `requestTrio` / `NwdTripQueryTransport` / `transact(5)`.
- Estado UNKNOWN fresco/vencido e falsa sensação de estacionário são barrados; testes de Binder morto/chamada/ré/ACC ausente.

### Integração (`Opus`)

- Testes Android de ambos os flavors: `cd android && gradlew testEvalDebugUnitTest testLauncherDebugUnitTest` (com JAVA_HOME JDK17 compatível).
- Python: `rtk test python -m unittest discover -s tests`; scripts PowerShell: `pwsh tests/test_scripts.ps1`; testes do caminho congelado e negativas da ROM 0.5/0.6.
- Tests instrumentados do emulador API25 (usando harness existente, sem supor nomes/tarefas que não existam; inventariar primeiro).
- CI GitHub Actions do SHA final deve estar `success`; se `failure`, corrigir e rodar novamente, sem declarar concluído.
- Não atualizar `gates.json` da ROM antiga como se houvesse flash. Criar relatório separado R2 e reconciliar o `docs/STATE_MATRIX.md`.

## Gates R2 (preencher em `modelos/GATES_R2_TEMPLATE.json`)

| Gate | Evidência exigida |
|---|---|
| R00 | SHA base, SHA execução, workspace, CI baseline, arquivos preservados |
| R01 | Unit tests: cálculo ponderado, baseline, pontos diários e exceções |
| R02 | Unit tests: ECO e histerese / insuficiência, fontes |
| R03 | Gráfico diário 7 barras + referência, seleção e inversão km/L |
| R04 | UI V2 diferente do Clássico, screenshot lado a lado e decisão visual Opus |
| R05 | `DESDE A PARTIDA` preenchido **do APK** em screenshot, com banner SIMULADO |
| R06 | Tela Viagens e Custos completa, custos parciais, dados vazios e barras |
| R07 | CSV schema 3 compatível, preço corrigido, históricos preservados |
| R08 | CMD02 simulador e VehicleFacts observacional fail-closed |
| R09 | Android/API25, toque, contraste, performance AVD e AA/ré/regressão |
| R10 | Testes Android, Python, PowerShell e CI final verdes |
| R11 | Nenhum flash/TX real, ROM 0.4/0.5/0.6 intactas, configs críticas guardadas |
| R12 | `STATUS.md`, `SESSION_HANDOFF.md`, changelog, commit/push, próximo campo |

Estados permitidos no relatório da rodada: `PENDENTE`, `PASSOU_OFFLINE`, `PASSOU_AVD`, `FALHOU`, `NAO_TESTADO_CARRO`, `NAO_APLICAVEL`. `PASSOU_CAMPO` somente com evidência do carro. Nada de preencher `PASSOU` no template sem rodar.

## Evidências esperadas

Criar sob `diagnostics/avd_eco_r2_YYYYMMDD/` (fora Git) e referenciar no relatório:

```
01_classico_com_dados.png
02_v2_noite_com_dados.png
03_v2_dia_com_dados.png
04_v2_sem_dados.png
05_eco_plus.png
06_eco_normal.png
07_eco_alto_consumo.png
08_eco_sem_referencia.png
09_barras_7d_com_linha.png
10_barras_kml.png
11_viagens_custos_detalhe.png
12_carro_motor.png
13_midia_ajustes.png
14_v2_classico_lado_a_lado.png
```

Capturar logs sucintos e hash APK eval gerado. Prints são do APP REAL no AVD, com rótulo `SIMULADO`, data/versão/branch. Nunca postar dados privados ou VIN.

## Performance

`dumpsys meminfo`/`gfxinfo` antes/depois, AVD padronizado, sem comparação enganosa com GPU real. Se houver regressão substancial e reprodutível, Opus registra e simplifica (menos camadas/cartões/overdraw) antes de aprovação. Não inventar FPS ou PSS sem medição. O hardware real fica como validação posterior.
