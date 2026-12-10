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
| 6 | Cockpit V2: "Arrefecimento sem dados" no 1º print foi logo após reiniciar o app (0105 é SLOW, ~20 s); autonomia sem fonte de tanque (esperado, R8). | provável | print 18:06 |

## Próximo passo proposto (precisa de decisão)
- Decodificar 0x7D como **velocidade candidata** pelo mesmo caminho de log já usado para 0x33/34/35 (`NwdTripLog`/FrameTap), sem transmitir nada; comparar com OBD por mais 1–2 trajetos antes de promover a fonte confirmada e liberar o LOW_LOAD (poupar o 010D).
- Repetir a captura com a tela original do CAN aberta × fechada (V-02) para ver se o NWD passa a preencher `mInstantanSpeed`.
