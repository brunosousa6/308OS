# V4-02 — Fixtures MyTrip no Eval API 25

O runner visual prepara os dados pelo APK `androidTest`, antes de abrir a `MainActivity`. Os registros têm `simulated=true` e identificador `SIMULADO`. O selo da tela vem da fonte simulada de veículo. A fixture grava somente `v4_visual_trip_SIMULADO/fixture.db` no cache privado do Eval. O runner confere o pacote, o emulador API 25 e a configuração do display antes da semeadura.

| Caso | Entrada de laboratório | Resultado esperado no `TripPresenter` ou repositório |
| --- | --- | --- |
| UI-01, UI-02, UI-03, UI-04 | Viagem atual com cobertura completa. 12,0 km, 20 min e 1,20 L estimados | Média `10,0~ km/L`, cobertura completa e custo de R$ 7,20 |
| UI-05 | Três viagens fechadas. Completa, parcial e legado migrado, em ordem decrescente de início | Histórico com três linhas e estados distintos de cobertura |
| UI-06, UI-09, UI-10, UI-11 | 12,0 km registrados, 6,0 km e 10 de 20 min com combustível, 0,75 L estimado e 1,2 km adicionais por retenção | Média `8,0~* km/L`, litros `0,75*`, distância retida separada e custo ausente |
| UI-12 | Registro `migrado` com 4,5 km, 8 min e lacunas desconhecidas | Média e litros `—`, cobertura `Desconhecida (legado)` e custo ausente |
| Autoteste de vazio | SQLite aberto sem linhas semeadas | Histórico vazio, média `—` e leitura sem erro |
| UI-17 | Gatilho SQLite recusa escrita. Depois, a tabela de viagens é renomeada no arquivo de laboratório | A tentativa recusada preserva a viagem anterior. A consulta seguinte retorna lista vazia com `readError` e `writeError` |

O adaptador de teste recupera por ID somente as viagens semeadas para o histórico visual. O autoteste confirma que a consulta normal do repositório exclui esses registros. A viagem atual passa pelo caminho de retomada do gravador. O cleanup desinstala o repositório do processo, fecha SQLite e remove o banco e seus arquivos auxiliares. O autoteste verifica o estado após cada remoção e repete o cleanup para verificar idempotência.

## Verificação

- **PASS** JVM dirigido. 72 testes, 0 falhas. Comando a partir de `android/` — `./gradlew :app:testEvalDebugUnitTest --tests br.os308.shell.TripPresenterTest --tests br.os308.shell.TripRetainedNoteTest --tests 'br.os308.shell.vehicle.MyTrip*Test' --tests br.os308.shell.vehicle.TripReliabilityV2Test --console=plain`. Resultado em `android/app/build/reports/tests/testEvalDebugUnitTest/index.html`.
- **PASS** no AVD API 25 com `adb -s emulator-5676 shell am instrument -w -e case trip-selftest br.os308.shell.eval.test/br.os308.shell.visual.Visual25Instrumentation`. O SQLite de laboratório foi provisionado com o esquema atual antes da conexão pelo repositório real. A reprodução negativa da primeira abertura do banco e os caminhos dos logs estão no [relatório de capturas](V4-04_CAPTURAS.md).
- O aceite das imagens, incluindo coluna do AA e leitura do texto a 1,2×, pertence à matriz visual V4-04.
