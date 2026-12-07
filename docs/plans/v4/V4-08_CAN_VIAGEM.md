# V4-08 — CAN, combustível e Minha viagem

**JVM: 218 testes aprovados em 21 classes, sem falhas ou skips.** O filtro de `:app:testEvalDebugUnitTest` selecionou `*NwdSpeedEvidenceTest`, `*NwdSignalAgeTest`, `*Trip*Test` e `*Fuel*Test`. O comando compartilhado com V4-09 compilou também `:app:assembleEvalDebug` e `:app:assembleEvalDebugAndroidTest` com `--offline -Pemu`. [Log Gradle local](../../../diagnostics/v4/a5-android.log)

| Caso | Evidência da regressão |
|---|---|
| Velocidade CAN constante | A sequência de quadros que mantém fluxo vivo renova a observação. Um quadro de porta, temperatura ou mudança isolada de média deixa a idade avançar. |
| Replay e timestamps | Quadros idênticos após silêncio, rebind ou sono de 20 min permanecem retidos. Um quadro fora de ordem deixa intactos valor e carimbo aceitos. As fixtures usam relógio controlado. |
| Fallback | OBD recente cobre CAN vencido. Com CAN e OBD inválidos, a velocidade fica indisponível e a janela deixa de integrar distância. |
| Cauda E11 | `TripReliabilityV2Test` verifica que o fechamento por inatividade remove litros da marcha lenta da cauda descartada e conserva a consistência entre duração, tempo de combustível conhecido e lacuna. |
| Qualidade | `TripPresenterTest` cruza base medida/estimada/mista com cobertura completa/parcial. A estimativa conserva sua base com cobertura plena, o legado conserva sua classificação e dados indisponíveis têm apresentação própria. Motor parado comprovado e ausência de combustível têm tratamentos distintos. |

`python -m pytest -q tests/test_canlat_report.py tests/test_obd_goals.py tests/test_field_timeline.py` passou com 54 testes, incluindo o parser de latência CAN com dados sintéticos. O caso de campo de 92,1 km no registro local e 68 km em Trip A permanece com causa em aberto. Uma nova comparação exige as duas leituras no mesmo intervalo e a cadência/idade da fonte CAN. [Log Python local](../../../diagnostics/v4/a5-python.log) · [Procedimento de comparação](../../testing/VISITA_CONFIABILIDADE_0.7.1.md)

## Primeira abertura SQLite no API 25

O banco novo já contém `calc_ver`. Na versão anterior, `PRAGMA table_info` podia retornar uma lista vazia fora da transação após a criação em WAL. O `ALTER` posterior via conexão de escrita via a coluna e falhava, deixando `writeError` registrado. A correção em `SqliteTripRepository` fixa a consulta do esquema e os `ALTER TABLE` na conexão primária da mesma transação. Uma lista vazia produz um erro explícito, a escrita continua transacional e a projeção de leitura vem das colunas completas após o commit. Em falha ou modo somente leitura, a projeção usa as colunas disponíveis, com piso v1. O `user_version` continua em 1.

- **Antes — falha reproduzida.** O runner novo executou contra o Eval vc30 base `2cbad96`, cópia de laboratório recompacotada e assinada para x86_64, SHA-256 `f235d9067ee5fff1d9dc205ac0f6744a319a2003f74909fa67e212f6af78275d`. A primeira abertura sinalizou `duplicate column name: calc_ver`. [Log anterior local](../../../diagnostics/v4/a5-schema-before.log)
- **Depois — aprovado.** O mesmo runner no Eval vc31 compilado de `c7e0179` com a correção em trabalho e `-Pemu` passou na criação/reabertura e na migração/reabertura do esquema vc27. Confirmou `user_version=1`, saúde do repositório, valores legados e persistência dos campos aditivos após novo `SQLiteOpenHelper`. Foram usados bancos temporários com nomes exclusivos e DDL legado literal do asset `vc27_schema.sql`. APK Eval SHA-256 `8483564afc5a8c1e9a991dfb3dda67cea6f4761ea7852b96d5d314802a029b5c` e APK de teste `111954d8c7f2395ffce58493bfe9ec164040ffce05953a5c61ff16640c4836b5`. [Log posterior local](../../../diagnostics/v4/a5-schema-after.log)

Repetição em Eval de laboratório no AVD API 25 x86_64 com `adb -s emulator-5676 shell am instrument -w br.os308.shell.eval.test/br.os308.shell.vehicle.V4TripSchemaInstrumentation`. A regressão da primeira abertura é evidência do candidato em laboratório. O ensaio de backup físico da primeira atualização segue condicionado ao [gate por versão](V4-07_GATE_RUNBOOK.md).
