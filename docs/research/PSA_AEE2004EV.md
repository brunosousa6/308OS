# PSA-RE: arquitetura AEE2004.ev, sinais candidatos e ECU ME749_EC5

- Data: 2026-12-04. Escopo: leitura de documentação de terceiros (offline). Nada foi enviado ao veículo, à caixa Raise ou à central.
- Fonte: https://github.com/prototux/PSA-RE (Apache-2.0), commit `67f7581e7622410efdbb29c7eda3b86982b9b450`, árvore `42dd4e7ca79ad781823d80c0b1a2ef8595e3ae2c`.
  A pesquisa anterior citou `67f7581e...` como "árvore"; é o **commit** (HEAD). A árvore é a `42dd4e7c...`.
- Clone em `C:\308OS_ext\PSA-RE` (fora do repositório). Só arquivos YAML foram lidos; nada do clone foi executado.
- Confiança de tudo aqui: **documentado no PSA-RE; não validado no veículo**. Dados gerados em `vehicle/psa/` por
  `tools/psa_re_extract.py` (determinístico, só stdlib). Licença/atribuição: `vehicle/psa/LICENSE-PSA-RE` ("PSA-RE by prototux and contributors").

## 1. Ressalva principal (existir no PSA-RE != acessível pela central)

- O PSA-RE descreve o CAN **do carro** (quadros PSA e diagnóstico da ECU). A central NWD não está nesses barramentos: ela recebe
  dados da **caixa Raise**, que traduz o CAN para quadros próprios (IDs Raise != IDs CAN PSA). Não há tabela de tradução (não verificado).
- Portanto cada sinal abaixo é "o carro pode ter esse dado no CAN", não "a central consegue lê-lo". O caminho real continua sendo o
  que `docs/research/NWD_TRIPINFO_RE.md` e `VEHICLE_SIGNAL_MATRIX.md` mapeiam.
- Veículo de referência (alta confiança do usuário): 308 Active 2015, T71 hatch, PF2, EC5 Flex. ECU ME7.4.9 e BSI04EV2 são **prováveis**.
  O PSA-RE lista a ME749_EC5 para o projeto T7 (`cars: [A5, A9, B7, E3, M69, T7]`) e 16 variantes de software T7 (T7_V1..V16, de 112 no total).

## 2. Mapa da arquitetura (como o T7 a define)

- `cars/T7.yml`: versão `hatch_sw_sedan`, códigos T70/T71/T72/T73, anos 2007-2021, `architecture: AEE2004.ev` (BSI "evoluído", caixa de
  fusíveis evoluída, sensor de bateria LIN). Há outras versões T7 (RCZ, CC) com a mesma arquitetura.
- Barramentos do T71: `HS.IS` (CAN 500 kbit/s, "Inter-systems"), `LS.CAR` (CAN 125 kbit/s, carroceria), `LS.CONF` (CAN 125 kbit/s, conforto),
  `LIN.LIN2`. A arquitetura ainda define HS.LAS/HS.DPL/HS.HYB/HS.HCU, mas o T7 não os usa (LAS só com Grip Control).
- Nós declarados no T71: HS = BSI, CMM, BVA, ABS, CAV, DAE, BCP, DSG, AFS, DMTR; LIN = BSI, BECB, ADDGO; LS = 32 nós (BSI, BSM, HDC, CMB, MATT,
  EMF, RAD, BTEL, CLIM_AV, ALARM, AAS, ...). São 43 nós distintos; opcionais marcados em `optional_nodes`. Cada um tem definição
  (`nodes_declared_but_without_definition = []`). IDs diagnósticos: BSI 0x752/0x652, ABS 0x6AD/0x68D, AAS 0x75D/0x65D, CMM 0x6A8/0x688.
- O CMM do T7 aceita 23 modelos de ECU (`ecu_models.CMM`), entre eles `ME749` e `ME749_EC5`.

## 3. Herança AEE2004.ev -> AEE2004.full (como o repositório define)

Regra do próprio PSA-RE (`architectures.yml` + `dbmuxev/database.py`), reproduzida pelo extrator:

- `architectures.yml`: `AEE2004.ev` tem `parent: 'full'` (campo resolvido: cadeia `[AEE2004.ev, AEE2004.full]`).
- **Quadros:** casam pelo **nome do arquivo** (`208.yml`, `208_ALT.yml`), não pelo ID. O arquivo do filho substitui o do pai; arquivos só do
  pai são herdados; um sufixo diferente convive ao lado. Resultado resolvido: HS.IS 175 quadros (57 no ev, dos quais 25 substituem o full;
  118 só do full), LS.CONF 320 (94 no ev, 74 substituem; 226 herdados), LS.CAR 141 (28 no ev, 21 substituem; 113 herdados).
- **Barramentos:** o filho sobrescreve o pai (ev só acrescenta HS.LAS; HS.IS/LS.CAR/LS.CONF vêm do full).
- **Nós:** o filho vence; campos nulos são preenchidos pelo pai; a lista `bus` é a união (ex.: BSI).
- **Diagnóstico:** vale o primeiro diretório `diag/<variante>/<NÓ>/<ECU>` na cadeia. A `ME749_EC5` só existe no `ev` (o `full` tem `ME749`).
- Detalhe de Windows: 14 arquivos do clone são symlinks do Git que viram texto simples (`../V344/dtcs.yml`). Nenhum está no conjunto usado;
  o extrator falha com arquivo:linha se encontrar um (4 deles, em `diag/AEE2004.*`, foram detectados na validação).

## 4. Sinais candidatos por barramento (sinais filtrados por nome/comentário/quadro; heurístico)

Extração: HS.IS 24 quadros/57 sinais, LS.CONF 39/117, LS.CAR 21/71 (quadros só de nós fora do T7, como GAS/LPG, são descartados).
**36 candidatos pedidos: 36 achados** (33 no CAN; throttle, tempo de injeção e % etanol só no diagnóstico da ECU). "Achado" = nome compatível,
sem garantia de semântica. IDs abaixo vieram dos arquivos; unidades/fatores completos estão no JSON (`coverage` e `buses`).

| Candidato | CAN (barramento, ID, sinal) | Diag ME749_EC5 (LID) |
|---|---|---|
| RPM | HS.IS 0x208 ENGINE_SPEED (0,125 rpm); LS.CAR/CONF 0x0B6 RPM | 0xC0, 0xC1, 0xC2, 0xC4, 0x87 |
| Temp. líquido / óleo / admissão | HS.IS 0x488; LS.CAR/CONF 0x0F6 COOLANT_TEMPERATURE; LS.CONF 0x161 óleo | 0xC0 (líquido, ar, óleo) |
| MAP / pressão atmosférica / carga | HS.IS 0x368, 0x3E8 MAP; 0x588 ATMOSPHERIC_PRESSURE; 0x3E8/0x588 carga | 0xC0, 0xC6 (MAP); 0xC4 (carga) |
| Borboleta / acelerador / avanço | acelerador HS.IS 0x228; avanço 0x3E8 IGNITION_ADVANCE_APPLIED; borboleta **sem** sinal CAN | 0xC0 THROTTLE_ANGLE; 0xC1 IGNITION_ADVANCE |
| Tempo de injeção / tensão / % etanol | tensão só BECB (HS.IS 0x592, bateria LIN); injeção e etanol **sem** sinal CAN | 0xC0 INJECTION_TIME, BATTERY_VOLTAGE, PERCENTAGE_OF_ALCOHOL |
| Consumo inst./médio, autonomia | LS.CONF 0x221 (TRIP_INSTANT_FUEL_CONSUMPTION, AUTONOMY); 0x261/0x2A1 MEAN_CONSUMPTION; 0x0B6 FUEL_CONSUMPTION | - |
| Trip A/B, vel. média, distância, tempo | LS.CONF 0x2A1/0x261 (TRIP_FIRST/SECOND_INFOS: MEAN_SPEED, TOTAL_DISTANCE, TOTAL_TIME) | - |
| Odômetro / nível de combustível | LS.CAR/CONF 0x0F6 TOTAL_MILEAGE; LS.CAR 0x231/0x235 FUEL_LEVEL_*; LS.CONF 0x161 | 0xCF MILEAGE |
| Combustível consumido | HS.IS 0x432 ADDED_FUEL_VOLUME (abastecimento, não consumo) | - |
| Portas, porta-malas, capô | HS.IS 0x412; LS.CONF 0x0E8, 0x14C, 0x220 (DOOR_STATUS), 0x0D6; LS.CAR 0x21E | - |
| Faróis, lanternas, setas | HS.IS 0x412, 0x612; LS.CONF/LS.CAR 0x128, 0x082 | - |
| Freio de estacionamento, ré, ignição | HS.IS 0x412 PARKING_BRAKE_SWITCH; LS.CAR 0x0F6 MAIN_STATUS/REVERSE_STATUS; HS.IS 0x412 IGNITION_SWITCH_* | 0xA0 (opção EPB) |
| Comandos do volante | LS.CAR/CONF 0x0A2 STEERING_WHEEL_COMMANDS; 0x21F RADIO_COMMANDS_3 (SEEK, VOL, SRC) | - |
| Temp. externa, climatização, estacionamento | LS.CAR/CONF 0x0F6 EXTERNAL_TEMPERATURE; LS.CONF 0x16D, 0x210; LS.CONF 0x0E0/0x0E1 PARK_ASSIST | 0xC3 (A/C) |

- Observação: o "consumo" CAN é um contador/valor de injeção em mm3 (fator 80), não L/100 km; o instantâneo em L/100 km é o 0x221 (emissores BSI e ICSV).
- Velocidade do veículo (extra, fora dos 36): HS.IS 0x389/0x38D/0x608, LS.CAR/CONF 0x0B6.

## 5. ECU ME749_EC5 (diagnóstico, CMM)

- Endereçamento: CAN-TP, requisição **0x6A8**, resposta **0x688** (tomada de diagnóstico e HS.IS). Tester present `3E` a cada 1000 ms.
  Identificação: `21 FE` (referência da ECU nos bytes 22-24, BCD, dá a variante de software).
- Protocolo: **não verificado.** O `ecu.yml` declara `protocols: [UDS, KWP-PSA2000]` e o endereçamento como UDS, mas o conjunto de serviços
  (`0x11 0x14 0x17 0x21 0x27 0x30 0x31 0x34 0x3E 0x81 0x82`) e os identificadores são KWP2000/KWP-PSA2000 (`21 <LID>`). Não foi resolvido.
- **Leitura utilizável (2 serviços + 3 de sessão):** `0x17` (status de DTC), `0x21` (leitura por LID); `0x3E`, `0x81`, `0x82` só gerenciam sessão.
- **17 LIDs legíveis, 138 parâmetros** (9 "live": 0xB0, C0, C1, C2, C3, C4, C5, C8, C9; 6 "other"; 2 identificação: 0x80, 0xFE).
  Bits no formato `byte.bit-byte.bit` (bytes a partir de 1), físico = bruto x fator + offset. Exemplos do 0xC0 (32 bytes): ENGINE_SPEED
  fator 40 rpm, COOLANT_TEMPERATURE 0,75 x - 48 °C, PERCENTAGE_OF_ALCOHOL 0,39 %, INJECTION_TIME 0,853 ms, THROTTLE_ANGLE offset -128 °.
  Alguns blocos são calibração/aprendizado (0xC7, 0xA0 codificação): são leitura, mas não parâmetros de painel.
- **192 DTCs** documentados (código, raw e nome); leitura apenas.
- **Proibido (`forbidden` no JSON, nunca usável):** serviços `0x11` reset, `0x14` limpeza de DTC, `0x27` security access (nível 0x83),
  `0x30` atuação, `0x31` rotinas, `0x34` download/programação; resets `0xD2/0xD3/0xFF`; 16 ioctls (injetores, bobinas, ventoinhas, EVAP...)
  e 5 rotinas (0x28, 0xB0, 0xB3, 0xBF, 0xDFAE), listados só por nome. Qualquer serviço fora da lista branca sai como proibido por padrão.

## 6. O que NÃO está documentado

- Tradução Raise <-> CAN PSA e quais quadros a caixa Raise realmente repassa para a central.
- Se a ECU da unidade brasileira (EC5 Flex, código NFN) responde com esse protocolo/IDs; os três barramentos lidos não trazem sinal de etanol/flex.
- Semântica real de campos pouco usados (alguns sinais têm `alternatives` com observações conflitantes) e escalas de cada quadro no T71 BR.
- Resposta real a timeouts/erros e o algoritmo de seed/key (existe no PSA-RE para BSI/UDS; **não** foi lido nem é usado aqui).
- Para a ME749_EC5 não há `dids/` (UDS 0x22): só LIDs. Não há periodicidade para LIDs (são por requisição).
- Equivalência entre os "candidatos" e a matriz de sinais da central (`VEHICLE_SIGNAL_MATRIX.md`): a cruzar em campanha futura.

## 7. Reprodução

```
python -I tools/psa_re_extract.py C:\308OS_ext\PSA-RE --out vehicle/psa/ --date 2026-12-04 --tree 42dd4e7ca79ad781823d80c0b1a2ef8595e3ae2c
python -m unittest tests.test_psa_re_extract
```
Saída: `aee2004ev_signals.json` (~129 KB) e `me749_ec5_diag.json` (~67 KB). O parser YAML mínimo foi comparado com PyYAML em mais de 5 mil arquivos
do clone (quadros ev/full, nós, cars, arquitetura, protocolos, diag ev/full): 0 divergências e 4 symlinks quebrados reportados com erro explícito.
