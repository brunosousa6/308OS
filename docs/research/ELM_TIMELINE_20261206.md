# Linha do tempo ELM327 — campo 2026-12-06 (gerado por `tools/field_timeline.py`)

Fonte: logcats locais de `diagnostics/session_20261206_101445/` (fora do Git). Só agregados aqui.

- Transações: 3415 (PIDs 01xx: 3118)
- Por classe: DATA=1366, NO_DATA=1626, SEARCHING=65, TIMEOUT=18, OK=235, OTHER=104, EMPTY=1
- Latência DATA: mediana 462 ms, p90 616 ms, máx 1436 ms (n=1366)
- Latência NO_DATA: mediana 401 ms, p90 533 ms, máx 1015 ms (n=1626)
- Latência TIMEOUT: mediana 2000 ms, p90 2000 ms, máx 2002 ms (n=6)
- Eventos: reinit=26, spp_closed=3, released=4, call=147, goc_crash=8

## Blocos de perda (≥3 PIDs seguidos sem DATA): 30

| início | duração s | PIDs sem DATA | classes | reinit no bloco | PID antes (último DATA) | s desde DATA anterior ao bloco anterior | 1º PID com DATA depois |
|---|---|---|---|---|---|---|---|
| 12-06 10:13:47 | 117.0 | 60 | NO_DATA:41 SEARCHING:17 OTHER:2 | 2 | 010B | 0 | 010C |
| 12-06 10:15:57 | 1.3 | 3 | NO_DATA:3 | 0 | 010B | 13 | 010C |
| 12-06 10:15:59 | 266.8 | 461 | NO_DATA:410 SEARCHING:26 OTHER:25 | 3 | 010D | 1 | 010C |
| 12-06 10:24:00 | 24.8 | 15 | NO_DATA:14 SEARCHING:1 | 1 | 010F | 214 | 010C |
| 12-06 10:24:36 | 49.6 | 67 | NO_DATA:66 SEARCHING:1 | 1 | 010C | 12 | 010C |
| 12-06 10:26:14 | 25.6 | 18 | NO_DATA:17 SEARCHING:1 | 1 | 010C | 48 | 010C |
| 12-06 10:28:20 | 1.3 | 3 | NO_DATA:3 | 0 | 010D | 100 | 010C |
| 12-06 10:30:01 | 1.6 | 3 | NO_DATA:3 | 0 | 010D | 100 | 010C |
| 12-06 10:30:13 | 24.1 | 20 | NO_DATA:19 SEARCHING:1 | 1 | 010B | 11 | 010C |
| 12-06 10:32:46 | 1.3 | 3 | NO_DATA:3 | 0 | 010B | 129 | 010C |
| 12-06 10:33:07 | 22.3 | 16 | NO_DATA:15 SEARCHING:1 | 1 | 010B | 20 | 0100 |
| 12-06 10:33:40 | 2.0 | 3 | NO_DATA:3 | 0 | 0105 | 10 | 0106 |
| 12-06 10:33:45 | 53.4 | 5 | NO_DATA:3 TIMEOUT:1 OK:1 | 1 | 010B | 3 | 010C |
| 12-06 10:34:39 | 3.4 | 8 | NO_DATA:8 | 0 | 010D | 1 | 010C |
| 12-06 10:34:57 | 89.5 | 24 | TIMEOUT:1 SEARCHING:1 NO_DATA:21 OTHER:1 | 1 | 010B | 14 | 010C |
| 12-06 10:36:56 | 51.0 | 4 | NO_DATA:2 TIMEOUT:1 OK:1 | 1 | 010D | 30 | 010C |
| 12-06 10:37:48 | 1.6 | 3 | NO_DATA:3 | 0 | 010D | 1 | 010D |
| 12-06 10:37:50 | 1.4 | 3 | NO_DATA:3 | 0 | 010D | 0 | 010C |
| 12-06 10:37:52 | 26.1 | 22 | NO_DATA:20 SEARCHING:2 | 1 | 010C | 0 | 010B |
| 12-06 10:38:20 | 58.7 | 92 | NO_DATA:91 SEARCHING:1 | 1 | 010B | 2 | 010C |
| 12-06 10:39:29 | 1.7 | 3 | NO_DATA:3 | 0 | 010D | 10 | 010C |
| 12-06 10:39:40 | 129.0 | 41 | NO_DATA:40 OK:1 | 0 | 0101 | 9 | 010C |
| 12-06 10:42:00 | 24.1 | 20 | NO_DATA:19 SEARCHING:1 | 1 | 010B | 11 | 010C |
| 12-06 10:43:51 | 38.4 | 25 | TIMEOUT:1 SEARCHING:2 NO_DATA:20 OTHER:2 | 2 | 0100 | 87 | 010D |
| 12-06 10:44:37 | 70.6 | 104 | NO_DATA:102 SEARCHING:2 | 1 | 010D | 8 | 010D |
| 12-06 10:45:55 | 79.6 | 5 | NO_DATA:4 SEARCHING:1 | 0 | 010C | 7 | 010C |
| 12-06 10:47:55 | 72.9 | 212 | NO_DATA:199 SEARCHING:2 OTHER:11 | 2 | 010C | 41 | 010C |
| 12-06 10:49:24 | 65.0 | 46 | NO_DATA:44 TIMEOUT:1 SEARCHING:1 | 1 | 010B | 16 | 010C |
| 12-06 10:50:30 | 56.3 | 86 | NO_DATA:85 SEARCHING:1 | 1 | 010B | 1 | 010C |
| 12-06 10:51:38 | 49.7 | 72 | NO_DATA:71 SEARCHING:1 | 1 | 0104 | 11 | 010C |

- Duração dos blocos: mediana 32.2 s, máx 266.8 s
- Intervalo entre blocos (fim→início): mediana 11 s, min 0 s, máx 214 s
- PID que abre o bloco: {'0142': 1, '0110': 2, '010B': 9, '010C': 3, '010D': 4, '0106': 1, '012F': 1, '0111': 4, '0107': 2, '0105': 1, '010E': 1, '010F': 1}
- Regularidade (CV dos intervalos): 1.54 → não periódico
