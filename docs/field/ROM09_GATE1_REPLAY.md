# ROM 0.9 Gate 1: replay offline do Raise 0x7D contra OBD 010D

Classificação: **evidência OFFLINE** (log de campo ROM 0.8 já gravado, 2026-12-10; nenhuma conexão à central). Hipótese de
velocidade = **PROVÁVEL (forte), não confirmada**.

- Fonte: `diagnostics/logcat_20261210_1808_rom08.txt` (fora do Git). Fixture reduzida no Git: `tests/fixtures/rom08_speed_excerpt.txt` (30 linhas).
- Comando: `python tools/raise_speed_replay.py diagnostics/logcat_20261210_1808_rom08.txt [--table]`
- Quadro: `FD 08 7D 03 LL HH xx xx CS`, km/h = (HH<<8|LL)/100, CS = soma(len..payload) & 0xFF. Só sub 0x03 e len 8 (o `FD 07 7D 09` antigo é recusado).
- Pareamento: cada 0x7D com a resposta OBD `010D` (tag `308os.obdraw`) mais próxima de t_CAN + 0,5 s, |dt| <= 0,5 s. Amostras OBD repetem (010D é mais lento): pares não independentes.

| quadros 0x7D válidos | respostas 010D | pares | Δ médio (CAN-OBD) | \|Δ\| médio | \|Δ\| máx |
|---|---|---|---|---|---|
| 187 | 113 | 93 | +0,10 km/h | 1,19 km/h | 4,00 km/h |

Limites: um único trajeto; OBD tem resolução de 1 km/h; sem verdade-terra (painel/GPS). Não prova o significado do campo nem
cobre baixa velocidade/ré/parada. O app roda em modo SHADOW (`raise_speed_mode`): CAN calculado e logado em `308os.speed`, nunca selecionado.
