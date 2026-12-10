# Campo 2026-12-10 18:00–18:16 · ROM 0.8 instalada · por que o CAN NWD não chega ao app

Central 10.170.112.34, ROM `7.1-0.8-integrado`, app vc38. Carro rodando (0–49 km/h). Log: `diagnostics/logcat_20261210_1808_rom08.txt` (fora do Git). Só leitura; flag `canlat.on` criada em `/sdcard/Android/data/br.os308.shell/files/` (remover com `rm`).

## Achados
| # | Fato | Classificação | Evidência |
|---|---|---|---|
| 1 | O app se inscreve no CanService NWD (`addCarInfoCallBack` + `addCanCarInfoCallBack` + portas) sem erro, mas recebe **0 callbacks** em 2 janelas de 30 s (`308os.canlat ... cb=0 ch_speed=0/0/0 ch_trip33..35=0/0/0`). | confirmado | logcat `308os.nwdcan`, `308os.canlat` |
| 2 | O próprio NWD não tem velocidade de CAN: `GpsSpeedParser ... mInstantanSpeed ---> 0`, e usa a do GPS (`gps speed ---> 31`). Ou seja, o CarInfo do NWD não muda e não dispara callback. | provável (causa do #1) | tag `Can`, pid do `com.nwd.can.setting` |
| 3 | A caixa Raise manda ao CanService o quadro **FD 08 7D** a ~5 Hz; payload `03 LL HH xx xx CS`. **`HHLL` (little endian) ÷ 100 = velocidade em km/h.** | provável (forte) | 187 quadros × 113 respostas OBD `010D`: com atraso de 0,5 s, 93 pares, diferença média 0,1 km/h, média absoluta 1,2, máx. 4 km/h; bate também com o GPS |
| 4 | Também chegam FD 0E 33 (Trip) e FD 07 3A (não identificado). | confirmado (chegada) | tag `Can` |
| 5 | OBD saudável: todos os PIDs anunciados com DATA, 0 TIMEOUT; `0110/012F/0142/0146` = NO DATA (não anunciados, esperado). ATAT0 padrão. | confirmado | `308os.obdraw` |
| 7 | **Bug do app:** o leitor de quadros Raise (`NwdTripLog.CMD`) roda `logcat -s CAN:V`, mas hoje a NWD loga com a tag **`Can`** (`com.nwd.can.setting--DataHandler.java--distribution--443------FD…`). Tags do logcat diferenciam maiúsculas: o app não vê nenhum quadro (`ch_trip34=0`). Nas capturas de 06–07/12 a tag era `CAN` (`SourceFile--distribution--1------`). O parser (`NwdTripFrame`, marca `distribution--` + `------`) já aceita os dois formatos. Correção: filtrar `CAN:V` **e** `Can:V`. | confirmado | `diagnostics/session_20261206_101445` × logcat de hoje; READ_LOGS concedida |
| 8 | Trip A (0x34) casou com o painel às 18:27: `00A0 0014 00AA` = 160 → 16,0 L/100 km = **6,25 km/L** (painel 6,2), **20 km/h**, **170 km**. O painel mostra km/L. Trip B (0x35) `00A4 0015 065E` = 16,4 L/100 km, 21 km/h, 1630 km. | confirmado | anotação do usuário 18:27 + logcat |
| 9 | Config NWD: `can_config_app_cartype_json` → `carcase.peugeot.raise.CanManager`, `can_carversion_key=carversion_peugeot_308_2012_12_15_all`, `canapp_debug=1`; app CAN `CanAllInOne.apk` v22.12.29A em /system. Formato do 0x7D mudou de `FD 07 7D` (07/12) para `FD 08 7D` (hoje). | confirmado | `settings list`, `dumpsys package` |
| 6 | Cockpit V2: "Arrefecimento sem dados" no 1º print foi logo após reiniciar o app (0105 é SLOW, ~20 s); autonomia sem fonte de tanque (esperado, R8). | provável | print 18:06 |

## Próximo passo proposto (precisa de decisão)
- Decodificar 0x7D como **velocidade candidata** pelo mesmo caminho de log já usado para 0x33/34/35 (`NwdTripLog`/FrameTap), sem transmitir nada; comparar com OBD por mais 1–2 trajetos antes de promover a fonte confirmada e liberar o LOW_LOAD (poupar o 010D).
- Repetir a captura com a tela original do CAN aberta × fechada (V-02) para ver se o NWD passa a preencher `mInstantanSpeed`.
