# QA Haiku — Onda 3 R2 (Cockpit V2 / ECO)

Escopo: base 028eeab, HEAD e7853db. Agente G (triagem/QA econômico, Haiku, esforço baixo). Nenhum código de produção, STATUS.md ou config foi editado; nenhum git add/commit; emulador não usado.
Classificação: tudo aqui é evidência de build/teste local e de capturas AVD simuladas. Nada é PASSOU_CAMPO.

## 1. Commits e diff
- `git log 028eeab..HEAD` (7 commits): 1564eb8 docs(r2) contratos onda 0; 14b6ad7 CSV schema 3; b0755e0 DailyEconomy/EcoScore; 04e8cf1 CMD02 (simulado) + VehicleFacts read-only; e736315 gráfico 7 dias; 152fd85 página '7 dias' e export schema 3; e7853db Cockpit V2 (default de instalação).
- `git diff --stat 028eeab..HEAD`: 41 arquivos, +3909 / -148. Áreas: android/app/src/main (HomeScreen, TripCostScreen/Model, DailyConsumption*, DailyEconomy, EcoScore, EcoPolicy, TripCsv, CommandStatusFactory, VehicleFactsReadOnlyAdapter, widgets Eco*/SpeedArcView/SinceStart*), testes correspondentes e docs/r2.
- rom/ e firmware/: 0 arquivos alterados no diff.

## 2. Testes
- Python `python -m unittest discover -s tests`: Ran 851 tests, OK (skipped=4). Sem FAIL/ERROR. Saída traz linhas "DIVERGENTE: a.bin" de scripts rom/ota impressas durante teste; o unittest terminou OK, então não é falha, mas é ruído de saída.
- JVM `testEvalDebugUnitTest` com filtros vehicle/screens/widget/NwdTxGuardTest: exit 0. XML em android/app/build/test-results/testEvalDebugUnitTest: 77 arquivos, 772 testes, 0 falhas, 0 erros, 0 skipped. Por pacote: vehicle 651, screens 78, widget 33, raiz br.os308.shell 10 (inclui NwdTxGuardTest e CockpitV2ContrastTest/ThemeFirstInstallTest se presentes no filtro).
- Ressalva: a execução foi em paralelo com outro agente; não repeti com --rerun-tasks porque o build concluiu sem NoSuchFileException.

## 3. Checagem estática (diff 028eeab..HEAD, somente linhas adicionadas)
- Padrões `transact(`, `requestTrio(`, `NwdTripQueryTransport`, `sendBroadcast`, `setprop`, `/dev/`, `FileOutputStream`: nenhuma linha nova encontrada (grep exit 1).
- Ocorrências já existentes em android/app/src/main (não criadas nesta onda): NwdMediaBinderLink.java:153 (transact); NwdCanBinderLink.java:342 (transact); vehicle/command/NwdTripQueryTransport.java:106 (transact com TX_WRITE_CHECKSUM_DATA — nome sugere escrita; não avaliado por mim, fora do escopo de QA; pedir ao arquiteto revisar); vehicle/command/VehicleCommandExecutor.java:106 (requestTrio, já existente); media/NwdRadioCommands.java:33 e projection/AndroidOpenHeadunitControl.java:52 (sendBroadcast); screens/DiagScreen.java:159, screens/TripCostScreen.java:582, vehicle/MyTripService.java:369, core/SettingsBackup.java:188, core/ThemeStore.java:98, vehicle/TripBackup.java:129/142 (FileOutputStream); vehicle/CanLatencyProbe.java:18 (menção a setprop só em comentário).
- Status: confirmado por grep; a ausência de chamada nova a TX/flash é confirmada apenas para o diff por padrão textual, não por análise de fluxo.

## 4. Capturas AVD (diagnostics/avd_r2_home, simuladas)
Revisadas: d6_v2_dia_vazio.png, d7_v2_dia_final.png, d7_v2_noite_final.png, d5_eco_low.png, lado_a_lado_dia_classico_v2.png. Não revisadas: d1–d4, d5_alto/idle/normal/semref, d6_classico_dia_eco, d6_v2_dia_eco, d7_toque_viagens_e_custos, sheet_eco_states.png, antes_*.png.
- Provável (observado na imagem): saudação "Boa tarde, Motorista" encosta/sobrepõe o telhado da imagem do carro no V2 (d6_v2_dia_vazio, d7_v2_dia_final, d7_v2_noite_final). Arquivo de origem não localizado nesta triagem (HomeScreen.java).
- Observado: chip "Faróis apagados" fica legível dentro do card "Aberturas" nas capturas V2; sem sobreposição visível do chip nas capturas revisadas.
- Observado: textos de rodapé do ECO e da faixa "Desde a partida" ("SIMULADO · vs. sua média de 7 dias…", "Estimado (OBD) · R$ 6,10/L · precisão não validada") são muito pequenos em 1024×600; legibilidade ruim a distância de uso.
- Observado: barra de navegação do V2 (Início, Carro, Navegação, Mídia, Apps) difere do Clássico (Início, Viagens, Mapa, Mídia, Carro). Se a diferença é intencional, não verificado.
- Observado: estado sem dados mostra "AGUARDANDO DADOS" e folha cinza; estado com dados mostra "ECO+ −11,8%" com rótulo SIMULADO. Coerente com a política de simulado.
- Diferença V2 x Clássico: V2 concentra velocidade, autonomia e ECO em faixa de instrumentos; Clássico mantém cards maiores. Comparação visual apenas, sem medição.
- Tudo é AVD simulado: não promove nada a campo.

## 5. Próximas ações
1. Arquiteto/android-developer: corrigir sobreposição saudação x imagem do carro no V2 e aumentar textos de rodapé ECO (ou aceitar com decisão registrada).
2. Arquiteto: confirmar se NwdTripQueryTransport.java:106 (TX_WRITE_CHECKSUM_DATA) é leitura ou escrita e se a regra de guarda cobre; não é função nova desta onda.
3. Arquiteto: decidir se a barra de navegação V2 diverge do Clássico de propósito.
4. Revisar as capturas não listadas acima antes de fechar o marco.
5. Sem PASSOU_CAMPO: nenhum item aqui vale para a central real.
