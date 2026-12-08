# V6 U1: capturas UI04/UI05 (AVD, sintético)

AVD `os308_t3_71` (`emulator-5554`, API 25, 1024x600@160), APK Eval `-Pemu` (sem libs ARM, só laboratório). Dados: quadros FD **sintéticos**
gravados em NwdTripStore isolado e nunca salvo (NÃO é dado real; selo "SIMULAÇÃO AVD" na tela). Runner: `Visual25Instrumentation`
(casos novos UI-21 = coluna AA em "Computador original", UI-22 = Dividido; variantes live|stale|held). PNGs fora do Git em `diagnostics/ui_v6/`.

| Arquivo | Caso | Observado |
|---|---|---|
| UI-21_live.png | AA ao vivo | "Carro (original)" (média, confirmado) e "Carro (original) — PROVÁVEL" (autonomia): grau por variável |
| UI-21_stale.png | AA vencido | "vencido há 4 min · Carro (original) …" primeiro o estado |
| UI-21_held.png | AA retido (histerese) | "retido · Carro (original) …" |
| UI-22_live.png / UI-22_stale.png | Dividido | rótulo "Consumo médio · Trip A (km/L)", valor "(vencido)", fonte+frescor em 2 linhas |

Medição (V6R-01): coluna AA ~25 caracteres/linha a 16 sp; pior tag real (52) cabe em 3 linhas dentro do card. Rótulo da média no AA encurtado para
"Média · Trip A" (a 18 sp "Consumo médio · Trip A" era cortado). Limites: Raise real/hardware não exercitado; velocidade segue SIMULADO (base do AVD);
"restaurado há" não foi capturado (exigiria tocar Raise*).
