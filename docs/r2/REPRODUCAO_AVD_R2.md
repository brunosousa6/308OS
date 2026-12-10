# Reprodução AVD R2 (agente H) — fixtures SIMULADAS, APK real no emulador

Escopo: APK `eval` (`-Pemu`) no AVD `os308_t3_71` (API 25, 1024x600@160), só `emulator-5676`, `-no-window`. Nada vai à central, ao banco real nem a serviço externo.
Saída (fora do Git): `diagnostics/avd_r2_fixtures/`. Estado: PASSOU_AVD para os 19 casos abaixo (execução de 2026-12-10, SHA do APK no fim).

## Comandos (Git Bash, raiz do repo; JDK 17 já padrão do script)

```
sh scripts/avd_r2_fixtures.sh build      # assembleEvalDebug + :app:assembleEvalDebugAndroidTest -Pemu
sh scripts/avd_r2_fixtures.sh boot       # sobe o AVD; aguarde adb -s emulator-5676 shell getprop sys.boot_completed = 1
sh scripts/avd_r2_fixtures.sh run        # instala os 2 APKs, captura R2-01..R2-19 (um processo por caso), roda cleanup, confere resíduo
sh scripts/avd_r2_fixtures.sh run R2-12-7d-l100-barra   # só um caso
sh scripts/avd_r2_fixtures.sh compose    # lado a lado Clássico x V2 e folha dos estados ECO (Pillow)
sh scripts/avd_r2_fixtures.sh stop       # fecha o emulador
```

## O que a fixture faz (todo em `androidTest`, sem código de produção alterado)

- Viagem em andamento SIMULADA (banco de laboratório em `cache/v4_visual_trip_SIMULADO`, trocado por reflexão no `MyTripService` como no harness `Visual25Instrumentation`): 12,0 km, 1,20 L, 10,0 km/L, 00:20, R$ 6,00/L, ~R$ 7,20. Variantes: 9,5 / 10,4 / 11,1 L/100 km, só marcha lenta (0,0 km, 0,18 L), vazio.
- Semana: `assets/semana_eco_sintetica.csv` (cópia do pacote; conferida com `esperado_semana_eco.json`: 120 km, 12,07 L, 10,0583 L/100 km; dia -4 sem linha = lacuna).
- **Injeção em memória (não vem de `DailyEconomy.build`)**: `DailyEconomy.build` e `EcoPolicy.eligibleForBaseline` descartam viagens `simulated=true` por desenho, e semear `simulated=false` rotularia dado inventado como real. Então a referência ECO é gravada por reflexão em `HomeScreen.baseline` e a série de 7 dias em `TripCostScreen.cur.daily` (+ `bindWeek`). Os números ECO (-5,6 % / +3,4 % / +10,4 %) coincidem com o `esperado_semana_eco.json`.
- Estados `stale` e `marcha lenta`: `stale` usa o comando nativo `sim=base,stale=1`; marcha lenta vem da viagem 0 km. Faixa/pílula SIMULADO exigida na hierarquia (falha o caso se ausente).
- Cada caso salva o tema no início e `cleanup` o restaura; verificado: `os308.xml` idêntico antes/depois, `cache/v4_visual_trip_SIMULADO` ausente, snapshot `v4_visual_theme_backup.xml` vazio, `16_pos_cleanup_modo_normal.png` (app em modo normal, Cockpit V2 padrão, sem viagem da fixture).

## Capturas (1024x600, APK real)

`R2-01` Home V2 noite cheia · `R2-02` Home Clássica (mesma fixture) · `R2-03` V2 dia · `R2-04` vazio · `R2-05..08` ECO+ / NORMAL / ALTO / SEM REFERÊNCIA · `R2-09` marcha lenta · `R2-10` stale · `R2-11` 7 dias km/L · `R2-12` 7 dias L/100 km, barra selecionada · `R2-18/19` idem rolados (rótulos de dia e detalhe) · `R2-13` Carro · `R2-14` Motor · `R2-15` Mídia · `R2-16` Ajustes · `R2-17` cmdstatus · `14_v2_classico_lado_a_lado.png` · `15_eco_estados.png` · `16_pos_cleanup_modo_normal.png`.

## Comparação objetiva Clássico x V2 (mesma fixture)

| Item | Clássico | Cockpit V2 |
|---|---|---|
| Estrutura | herói do carro + coluna de cartões | 3 faixas: carro/velocidade/ECO, "Desde a partida", atalhos/mídia/AA |
| ECO | ausente na Home | folha + estado + delta % + referência 7 dias |
| Viagem em andamento | cartão "Minha viagem" (12,0 km, 20 min) | faixa com km/L, km, L, tempo, gasto e preço |
| Dock | Início/Viagens/Mapa/Mídia/Carro | Início/Carro/Navegação/Mídia/Apps |

## Limitações observadas (relatar ao arquiteto)

1. Em "Viagens e Custos > 7 dias" o gráfico fica em `ScrollView`: a 1024x600 os rótulos dos dias e o detalhe da barra ficam abaixo da dobra (ver `R2-12` x `R2-18`).
2. No modo Simulado a tela mostra "não há viagens simuladas" e o cartão "Viagens" diz "viagens reais" mesmo com a série injetada; o teste só prefixa o texto de tendência com "SIMULADO · fixture de teste injetada" (não troca o resto). Gancho mínimo para eliminar a injeção: caminho `BuildConfig.SIM_PANEL` que alimente `DailyEconomy` com linhas simuladas mantendo o rótulo.
3. Custo semanal fica "—": o CSV do pacote não traz preço e nenhum foi inventado.
4. Sem medição de FPS/PSS neste passe (não executada; nada inventado).

## Checksums do APK testado

```
c38824b9394ddb40b3a440a7cd10255ab5885fd70649b26034b0bc9cbcb2e722  app/build/outputs/apk/eval/debug/app-eval-debug.apk
cb283fdeca2bef3a053840c66a15c37548dda24bb40c48648ee0d943887f4be1  app/build/outputs/apk/androidTest/eval/debug/app-eval-debug-androidTest.apk
```
