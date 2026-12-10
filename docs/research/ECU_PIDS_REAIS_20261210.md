# ECU real do Peugeot 308: PIDs do modo 01 anunciados e consultados (2026-12-10)

Escopo: matriz por PID para o DTO `PidCapability` (`android/app/src/main/java/br/os308/shell/vehicle/PidCapability.java`).
Fonte: somente respostas REAIS de bitmap (`0100`/`0120`/`0140`) e contadores de consulta de logs de campo PRIVADOS (`diagnostics/`, fora do Git).
Nenhum comando novo foi enviado a nada; nenhuma conexão com a central foi feita nesta tarefa (análise offline de logs já coletados).

Legenda: **confirmado** = lido da resposta real em log, mais de uma sessão; **provável** = coerente com a evidência mas sem leitura direta; **não verificado** = sem evidência local.

## 1. Evidência de origem

| Resposta ELM (limpa, sem identificadores) | Ocorrências em texto de `diagnostics/` | Logs de origem (sha256) | Status |
|---|---|---|---|
| `0100` -> `4100BE3EB811` | 63 em 28 arquivos (contagem sem fronteira de palavra: o `\r` do log é literal e cola no `41`) | ver abaixo | confirmado |
| `0120` -> `412080000001` | 34 em 21 arquivos | idem | confirmado |
| `0140` -> `414002000400` | 32 em 21 arquivos | idem | confirmado |

Logs de referência (linhas `308os.obdraw ... DATA ... '<resposta>'`):

- `diagnostics/session_20261206_101445/logcat_campo_0_5_3.txt`, linhas 30936 (0100), 30938 (0120), 30957 (0140); sha256 `67737c6ad38d2bb5899e5b9c2cd5b9cb06f84cb2775e03ae194e7d808de32de5`.
- `diagnostics/session_20261204_field040/logcat_full.txt`, linhas 2060 / 2164 / 2234; sha256 `a9705f777784eecb9e1532f658adab9c01002fcdbf3f2a477b6688d0e2b07ebb`.
- `diagnostics/session_20261201_173549/logcat_live.txt`, linhas 53231 / 53241 (0100/0120); sha256 `46e48cc7f3ef8fedcbcd4e4cd32663914549eedb57a321f922993adb95532762`.

As três respostas são idênticas em sessões de 12-01, 12-04 e 12-06 (e nas demais, ver contagem): conclusão **confirmado** para ESTE carro/ECU (protocolo `ATDPN=A5`, ISO 14230-4 KWP rápido, segundo a foto de campo).

Decodificação (reaproveitando `Obd2Decoder.supported`, conferida em teste `PidCapabilityTest.realBitmaps_decodeToTheAdvertisedSet`):

- `0100` = `BE 3E B8 11`: 01 03 04 05 06 07 | 0B 0C 0D 0E 0F | 11 13 14 15 | 1C 20 (20 = continuação para a faixa seguinte).
- `0120` = `80 00 00 01`: 21 | 40 (40 = continuação).
- `0140` = `02 00 04 00`: 47 | 56. O bit 0x60 NÃO está ligado: não há faixa 0x60 a consultar (e `0160` não está na whitelist).

### Variantes citadas no pedido: `41208400B30E`, `414047075352`, `41200005C747`, `412000000000`

Conclusão: **não são respostas de nenhuma ECU; descartadas como dado do 308.** Método: varredura de TODOS os arquivos de texto de `diagnostics/` com o padrão `41 (00|20|40) + 4 bytes hex`, classificando cada linha (tag `obdraw` / `google-breakpad` / tombstone / fonte jadx / outra) e listando todos os arquivos:

- `41 20 8400B30E`, `41 20 0005C747`, `41 20 00000000` e `41 40 47075352`: 14 linhas cada, **todas** `google-breakpad: S <endereço> <dump de memória em hex>` (crash dump de 11-29), em 14 arquivos de `diagnostics/session_20261129_122525/` (por exemplo `motor_ligado/logcat_motor_ligado.txt:1767`, sha256 do arquivo `08d0dd92ff4d6dda16f1cda40866e3fb33d2639ce274d934b595e6fd294d2380`; `logcat_canapp_debug.txt`, `radio_102_3/nwd/logcat.txt` etc.). Coincidência de bytes `41 20`/`41 40` dentro de memória; **zero** ocorrências em linha `308os.obdraw`, e nessa sessão não há log do app OBD.
- Demais acertos do mesmo padrão (nenhum é resposta ELM): `00 12001620` e `20 72752072` (tombstone do `gocsdk`, ASCII), `00 24083412`/`00 34718427` (fontes jadx), `00 15350084` e `20 17238953` (`session_20261205_field050/logcat_full.log`: id de fluxo do Nearby Sharing e telemetria `OPENHU` de vídeo), e `00 3C199900`/`4B199900`/`5F199900`/`DC199900`/`E6199900` (`session_20261207_field062/logcat_full.txt` e `session_audio_bordo_20261208/logcat/logcat_173910_01.txt`: quadros do barramento de carroceria `D/CAN ... FD0E33004100xx19990000...`, canal NWD CAN, outro protocolo e outra camada que o OBD; não são bitmap de modo 01).
- Nenhuma ocorrência no código (`android/app/src`, `toolkit`, `tests`, `docs`). As fixtures de simulador do app usam outros bitmaps (`9E3E8001`, `983B8003`, `BE1FA813`, `BE3FA813`, `80000000`), ver `CarSim.java:140`, `ObdBtProviderTest.java:46`, `ObdExtendedTest.java:51`: **sintéticas**, nunca usadas como dado do 308.
- Estas variantes ficam como **não verificado** e fora das fixtures reais; só entram nos testes as três respostas confirmadas (e negativos marcados SINTÉTICO).

## 2. Matriz por PID (bitmap REAL x consulta em `logcat_campo_0_5_3.txt`)

Contagens de consulta = linhas `308os.obdraw: 01xx <status>` do log 0.5.3 (sha256 acima). "D/N" = DATA / NO DATA. O PID alterna DATA/NO DATA na mesma ECU (~40% de NO DATA em PIDs anunciados), comportamento já tratado pelo `ObdScheduler` (nova tentativa imediata, nunca silencia quem já respondeu).

| pid | nome SAE (J1979, nomenclatura pública) | bitmap da ECU real | consulta 0.5.3 (D/N) | decoder no app | observação |
|---|---|---|---|---|---|
| 01 | Monitor status since DTCs cleared | ADVERTISED (confirmado) | 18 / 18 | sim | |
| 03 | Fuel system status | ADVERTISED (confirmado) | não consultado | **não** | `NO_DECODER`; não está na whitelist |
| 04 | Calculated engine load | ADVERTISED (confirmado) | 58 / 40 | sim | |
| 05 | Engine coolant temperature | ADVERTISED (confirmado) | 20 / 17 | sim | protegido no scheduler |
| 06 | Short term fuel trim, bank 1 | ADVERTISED (confirmado) | 17 / 18 | sim | conferir bytes `41 06` e `(A-128)*100/128` antes de interpretar o valor da foto (+1,6%) |
| 07 | Long term fuel trim, bank 1 | ADVERTISED (confirmado) | 18 / 19 | sim | idem (foto: +53,1%); leitura bruta fica privada |
| 0B | Intake manifold absolute pressure | ADVERTISED (confirmado) | 202 / 127 | sim | MAP |
| 0C | Engine speed | ADVERTISED (confirmado) | 205 / 123 (+40 UNABLE TO CONNECT) | sim | protegido |
| 0D | Vehicle speed | ADVERTISED (confirmado) | 206 / 123 | sim | protegido |
| 0E | Timing advance | ADVERTISED (confirmado) | 21 / 14 | sim | |
| 0F | Intake air temperature | ADVERTISED (confirmado) | 58 / 41 | sim | |
| 11 | Throttle position | ADVERTISED (confirmado) | 60 / 39 | sim | |
| 13 | Oxygen sensors present | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 14 | Oxygen sensor 1, bank 1 | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 15 | Oxygen sensor 2, bank 1 | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 1C | OBD standards the vehicle conforms to | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 21 | Distance traveled with MIL on | ADVERTISED (confirmado) | 20 / 16 | sim | |
| 47 | Absolute throttle position B | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 56 | Long term secondary O2 trim (banks 1/3) | ADVERTISED (confirmado) | não consultado | não | `NO_DECODER` |
| 10 | MAF air flow rate | NOT_ADVERTISED (confirmado) | 0 / 7 | sim | ver nota MAF |
| 1F | Run time since engine start | NOT_ADVERTISED (confirmado) | não consultado | sim | o scheduler só o consulta se declarado |
| 2F | Fuel tank level input | NOT_ADVERTISED (confirmado) | 0 / 6 | sim | autonomia fica `—` sem outra fonte |
| 31 | Distance since codes cleared | NOT_ADVERTISED (confirmado) | não consultado | sim | idem 1F |
| 33 | Absolute barometric pressure | NOT_ADVERTISED (confirmado) | não consultado | sim | idem 1F |
| 42 | Control module voltage | NOT_ADVERTISED (confirmado) | 0 / 15 | sim | tensão do ELM (`AT RV`) é outra grandeza e outro rótulo; não entra |
| 46 | Ambient air temperature | NOT_ADVERTISED (confirmado) | 0 / 15 | sim | |
| 52 | Ethanol fuel % | NOT_ADVERTISED (confirmado) | não consultado | sim | motor flex, mas a ECU não anuncia o PID por OBD |
| 5C | Engine oil temperature | NOT_ADVERTISED (confirmado) | não consultado | sim | |
| 5E | Engine fuel rate | NOT_ADVERTISED (confirmado, faixa 0x40 lida) | não consultado | **não** | não está na whitelist e a ECU não o anuncia; nada a fazer |
| 61 e acima | (faixa 0x60+) | UNKNOWN | n/a | n/a | `0160` nunca foi consultado nem é permitido: desconhecido, nunca "não suportado" |

Notas:

- **Consulta de PID NÃO anunciado:** os PIDs 10, 2F, 42 e 46 receberam só NO DATA mesmo não anunciados, coerente com o bitmap (isso é consistência, não prova adicional). Estado resultante: `UNSUPPORTED_BY_ECU` (fato do bitmap lido), nunca `UNRESPONSIVE`.
- **MAF ausente (10):** o consumo do app é ESTIMATIVA por MAP/RPM/IAT (speed-density, já existente no `BoardModel`; não alterado aqui). Não foi afirmado nem investigado por que a ECU não anuncia o PID.
- **Nomes:** referência pública J1979 (cf. `docs/esteira/.../03_OBD_E_CATALOGO_DE_PIDS.md`); não conferidos contra a norma paga. Os nomes não inferem hardware.
- As contagens D/N dos PIDs anunciados incluem rajadas de NO DATA do sistema antes do ajuste `ATSTC8` (versão 0.5.3); servem como evidência de alternância, não de taxa atual.

## 3. Regras implementadas (DTO puro, sem comando novo)

- `bitmap`: `ADVERTISED`/`NOT_ADVERTISED` só com a faixa lida por inteiro (`41 <base>` + 4 bytes) E a cadeia de continuação aberta e TRANSITIVA desde a faixa 0x00 (cada faixa anterior lida e anunciando `base+0x20`). Resposta truncada, NO DATA, faixa não lida ou continuação não anunciada = `UNKNOWN`. Um bitmap válido todo zero (`412000000000`, SINTÉTICO) = `NOT_ADVERTISED`.
- `query` (última evidência): `DATA`/`NO_DATA`/`TIMEOUT`/`NOT_QUERIED`/`DECODER_ERROR`; acrescentado `ADAPTER_ERROR` (ERROR/UNABLE TO CONNECT das métricas) para não rotular falha de adaptador como NO DATA.
- `availability`, precedência: DATA observado (`AVAILABLE`, ou `STALE` acima do limite do nível do PID no `ObdScheduler`) > `UNSUPPORTED_BY_ECU` (NOT_ADVERTISED lido) > `NO_DECODER` (anunciado sem `Obd2Decoder.pidLen`, ou resposta que o decoder rejeitou) > `UNRESPONSIVE` (critério do escalonador: PID em `unsupported()` ou `NEVER_MISSES`=10 NO DATA sem nenhum DATA, e a ECU respondeu a outro PID; TIMEOUT não conta) > `NOT_TESTED`.
- `last_valid_at`: `agora - ageMs` do `ObdPidMetrics` (relógio do provedor), -1 se nunca. `source` = `OBD_MODE01`.
- Integração (leitura): `Obd2VehicleProvider.capabilities()` e as respostas de bitmap guardadas por conexão (nenhum comando enviado a mais); `ObdScreen` mostra o resumo (4 situações distintas) e a linha de taxa com `N válidas / M tentativas`, nº de PIDs consultados e "sem amostra" com zero tentativas.

## 4. Pendências e limites

- **DECODER_ERROR em campo:** `Obd2VehicleProvider` grava como DATA nas métricas uma resposta `DATA` que `decodeReply` rejeita (ver `~1272-1287`; o escalonador a trata como NO DATA). O estado `DECODER_ERROR` só existe hoje por entrada pura do DTO. Corrigir exigiria mexer na gravação das métricas: decisão do arquiteto.
- As métricas (`ObdPidMetrics`) são acumuladas desde a criação do provedor (não zeram por conexão), então a taxa C04 é "acumulado do app". Janela deslizante: não implementada.
- Sem replay/AVD nesta etapa; a validação é por teste JVM (`PidCapabilityTest`: 21, `ObdRateLineTest`: 4; Gradle `testEvalDebugUnitTest testLauncherDebugUnitTest`: 1569 testes, 0 falhas).
- Evidência do bitmap é do firmware/ECU atual deste carro (`ATDPN=A5`); outra ECU, adaptador novo ou carro diferente exigem nova leitura (o DTO limpa e relê a cada conexão).
