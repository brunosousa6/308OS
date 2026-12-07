# V4-06 • Ensaio de backup legado SQLite/WAL

**Instalação da vc27 BLOQUEADA.** O PREPARE legado libera recursos de transporte e grava uma preferência de reinício planejado. O código da vc27 não drena a fila de viagens, trava escritores SQLite ou exporta `trip_*`. A condição para a primeira atualização é demonstrar um método autorizado que obtenha uma visão transacional consistente do histórico legado, confira a transferência no PC e permita restaurar uma cópia descartável. Se o método precisar controlar escritores do Launcher HOME, validar o comportamento do HOME em bancada e obter autorização específica para essa operação antes de propô-la em campo.

## Material de laboratório

- O código de referência é 0.6.6-alpha vc27 (`1f1526e`). O Eval arquivado `27_eval_8fb5a8c0ad64.apk` tem SHA-256 `8fb5a8c0ad64ee226b2bdc011f465c30c8e711afb7826fa63e2b24715a36775a`. O Eval recompacotado para o AVD x86_64 remove as bibliotecas ARM e recebe assinatura de laboratório. As 239 entradas de ZIP fora de `lib/` e `META-INF/` permanecem idênticas, incluindo os DEX e o manifesto. O SHA-256 recompacotado é `51b9deb9530f75a826bf132ed60048537a6c6ae729e2065e5345f09a3eeda3b7`.
- Os bancos têm dados **SIMULADOS** (`simulated: true`) e usam o DDL de `android/app/src/androidTest/assets/vc27_schema.sql`. `A4Instrumentation` executa a fase `v4legacy` exclusivamente no Eval vc27 em emulador API 25. O pacote de teste é produzido por `gradlew.bat :app:assembleEvalDebugAndroidTest -Pemu --offline`.
- No PC, `python -m unittest discover -s tests -p 'test_prepare*.py' -v` cobre backup transacional com um escritor que confirma outra transação após a leitura fixar sua visão, restauração em outro banco, cópias truncada e vazia, divergência de hashes e manifesto, corrupção com SHA e contagens esperadas, e WAL de outra captura com as mesmas contagens. [Resultado do gate](V4-07_GATE_RUNBOOK.md)

## Resultado no API 25

O emulador descartável isolado `emulator-5680` confirmou QEMU 1, API 25, `generic_x86_64/ranchu` e SQLite **3.9.2**. A execução `adb -s emulator-5680 shell am instrument -w -r -e phase v4legacy br.os308.shell.eval.test/br.os308.shell.vehicle.A4Instrumentation` terminou com **25 verificações aprovadas, 0 falhas**. O Eval vc27 respondeu ao PREPARE com os quatro campos de transporte e sem `trip_*`. AA e OBD estavam inativos no ensaio. O gate reproduziu saída 1, `capacidade_ausente=true` e `instalacao_liberada=false`.

| Caso | Resultado observado no AVD |
|---|---|
| Commits somente no WAL | Copiar só o arquivo principal produziu zero viagens e `integrity_check=ok`. |
| Pausa do escritor e retomada | Os hashes do par conferiram durante a pausa controlada. O commit seguinte mudou o hash do WAL. |
| Restauração em outro banco | Preservou o ID `v4-1` e um trecho. O rollback de uma alteração no destino preservou essa viagem e o escritor original avançou para duas viagens. |
| Checkpoint entre cópias | O SHA-256 do arquivo principal mudou. A cópia de gerações diferentes abriu com zero viagens, dois trechos órfãos e `integrity_check=ok`. |
| Transferência interrompida | A truncagem simulada mudou o SHA-256 do arquivo recebido. |

Evidências locais em `diagnostics/v4_backup/avd-v4legacy.log`, `prepare-vc27.txt` e `gate-vc27.json`. A primeira janela de boot de 120 s expirou. O AVD descartável terminou a inicialização, a execução foi retomada no mesmo serial isolado e o AVD foi encerrado ao fim.

No SQLite 3.50.4 do PC, uma reprodução adicional copiou o arquivo principal, confirmou o checkpoint no escritor, gravou um novo trecho e então copiou o WAL. O SHA-256 da origem mudou. A cópia mista abriu com `integrity_check=ok`, zero viagens e dois trechos órfãos, enquanto a origem tinha duas viagens. Esse caso reproduz a falsa confirmação de integridade quando o arquivo principal e o WAL vêm de gerações diferentes.

Durante uma pausa controlada do único escritor, o par `db` e `-wal` representa a visão observada de laboratório. Em campo, igualdade de hashes e tamanhos em leituras sequenciais indica estabilidade observada durante a coleta. A prova de atomicidade exigiria uma visão transacional ou uma exclusão de escritores que cubra a captura. `integrity_check` testa estrutura SQLite e pode aprovar tanto uma cópia principal desatualizada quanto uma cópia que combina gerações diferentes. Receber um arquivo estruturalmente válido sem referência do histórico não fecha o gate.

O ensaio prévio de retorno vc27 → vc28 → vc27 → vc28 provou a perda dos metadados novos nas linhas regravadas pela vc27. A análise V4 não presume que voltar ao APK anterior devolve os dados anteriores. [Ensaio prévio e limites](../A4_NOTAS.md)
