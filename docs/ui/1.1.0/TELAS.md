# Livro de telas 1.1.0 (C30) — base para C31–C35

**SIMULADO.** Capturas no AVD `os308_t3_71` (API 25, x86_64, 1024×600@160), APK eval vc104 1.1.0-onda1 gerado com `-Pemu` (sem as `.so` ARMv7; nunca instalar na central).
Data: 2026-12-18T15:01:16 · commit de referência `5791d63`. A árvore de trabalho tinha C34/C35 em andamento (não commitados) no momento do build.
Imagens e PDF fora do Git: `diagnostics/ui_offline/c30b/` (`livro_c30.pdf`). Reproduzir: `python tools/ui_probe_run.py --label <rótulo> --set c30` e `python tools/screen_book.py diagnostics/ui_offline/<rótulo>`.

## Resultado
- 34 de 36 casos capturados; 2 falhas (C30-RAIOX/-DIA). Casos antigos (UI-*, R2-*, FE-*) seguem válidos e não foram repetidos aqui.
- C30-SIMPAINEL/-DIA, C30-TANQUE/-DIA, C30-VOLANTE/-DIA (capturas idênticas dia × noite: tela sem tema dia).
- **Medido na central em 18/12/2026** (APK vc105 LAB, ROM 1.0.0-native, `dumpsys gfxinfo`, 15 s por tela): 2 de 36 linhas do livro com medida real (C30-NAVEGAR, C30-CALIB; FEITO_CAMPO), 34 pendentes (F18, visita 2). Pendentes: todas as demais (APARENCIA, ARQUIVOS, PERFIS, VOLANTE, CAIXAPRETA, RAIOX, ELETRICA, DADOSBRUTOS, ROM, SIMPAINEL, CANBOX, CANBOX-OFF, CANBOX-DADOS, TANQUE, NOTIFICACOES, CALLCARD, CALLCARD-ATIVA, LANES, COCKPITV3, ABERTURA e as variantes -DIA, além de NAVEGAR-DIA e CALIB-DIA). Além disso, 10 telas de nível superior foram medidas (Início, Carro, Mídia, Apps e 6 abas de Ajustes), todas sem linha equivalente exata no livro; ficam na seção de campo. Resumo: 10 telas de campo medidas (1 com ressalva), 34 linhas do livro pendentes.
- **Troca de aba (C31) reprovou**: 20 trocas, 642 quadros, 51 janky (7,94%), p99 61 ms > 32 ms (p90 14 ms, p95 26 ms, 12 *missed vsync*, 38 *slow UI thread*). **F18 REPROVADO** em 18/12/2026; segue assim até nova medição com o C31 corrigido. Evidência: `diagnostics/drive_20261218_1711/c30/gfx.txt`.
- Não cobertos no emulador (só com dado real): chip do diário na Home (C24, exige velocidade real), cartão de chamada com nome/foto (`PHONE_STATUS_ENABLED=false`), tanque "com dado" (simulado nunca gasta tanque).

## Medidas
**Campo 18/12/2026:** primeira medição real na central (seção «Medidas de campo 18/12/2026», abaixo). Nas colunas da central, «>16 ms» usa *janky frames* do gfxinfo (aproximação, não contagem exata de quadros >16 ms) e «>32 ms» mostra só o p99, porque o gfxinfo não dá a contagem exata acima de 32 ms. Linhas sem medida seguem como «pendente F18 (visita 2)». Dados simulados continuam simulados.

`dumpsys gfxinfo` (30 s parado + 30 s em uso; quadros > 16 ms e > 32 ms) **só vale na central** (GPU Mali do T3 ≠ GPU do PC): colunas pendentes do campo F18. Nenhum número de emulador é usado como prova de melhora dos C31–C35.

| Caso | Tela | Captura | Sonda de geometria (emulador) | Quadros >16 ms (central) | Quadros >32 ms (central) |
|---|---|---|---|---|---|
| C30-NAVEGAR | Navegação (apps) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | **FEITO_CAMPO 18/12** (tela *Apps*): 4 quadros, janky 1 (25,00%), p50 10 / p90 25 ms; amostra pequena | p99 25 ms (sem contagem exata >32 ms) |
| C30-NAVEGAR-DIA | Navegação (apps) · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-APARENCIA | Aparência (editor de tema) | OK | toque<48dp 22 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-APARENCIA-DIA | Aparência (editor de tema) · dia | OK | toque<48dp 22 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ARQUIVOS | Mídia · Arquivos (player local) | OK | toque<48dp 5 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ARQUIVOS-DIA | Mídia · Arquivos (player local) · dia | OK | toque<48dp 5 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-PERFIS | Perfis | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 1 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-PERFIS-DIA | Perfis · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 1 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-VOLANTE | Diagnóstico · Volante | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-VOLANTE-DIA | Diagnóstico · Volante · dia | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CAIXAPRETA | Diagnóstico · Caixa-preta | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CAIXAPRETA-DIA | Diagnóstico · Caixa-preta · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-RAIOX | Diagnóstico · Raio-X da viagem (com dado) | FALHOU | texto esperado "Histórico de calibração" não visível (fora da área inicial); captura não gerada | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-RAIOX-DIA | Diagnóstico · Raio-X da viagem · dia (com dado) | FALHOU | texto esperado "Histórico de calibração" não visível (fora da área inicial); captura não gerada | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ELETRICA | Diagnóstico · Saúde elétrica | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ELETRICA-DIA | Diagnóstico · Saúde elétrica · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-DADOSBRUTOS | Carro · Mais · Dados brutos da caixa CAN | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-DADOSBRUTOS-DIA | Carro · Mais · Dados brutos da caixa CAN · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ROM | Carro · Mais · ROM e serviços | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ROM-DIA | Carro · Mais · ROM e serviços · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-SIMPAINEL | Painel de simulação (Eval) | OK | toque<48dp 64 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-SIMPAINEL-DIA | Painel de simulação (Eval) · dia | OK | toque<48dp 64 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CALIB | Carro · Mais · Calibração | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | **FEITO_CAMPO 18/12** (bloco `inicio`; ver ressalva na seção de campo): 9 quadros, janky 0 (0,00%), p50 5 / p90 12 ms | p99 12 ms (sem contagem exata >32 ms) |
| C30-CALIB-DIA | Carro · Mais · Calibração · dia | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CANBOX-OFF | Carro · Caixa CAN · chave desligada (fábrica) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CANBOX | Carro · Caixa CAN · ligada, sem fonte | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CANBOX-DADOS | Carro · Caixa CAN · quadros simulados (com um recusado) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CANBOX-DADOS-DIA | Carro · Caixa CAN · quadros simulados · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-TANQUE | Carro · Painel · tanque calculado (sem tanque cheio) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-TANQUE-DIA | Carro · Painel · tanque calculado · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-NOTIFICACOES | Painel de notificações | OK | toque<48dp 0 · corte 1 · sobreposição 26 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CALLCARD | Início V3 · cartão de chamada (entrando) | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-CALLCARD-ATIVA | Início V3 · cartão de chamada (ativa) | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-LANES | Início V3 · AA ao vivo · chegada, total e faixas | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-COCKPITV3 | Início V3 · mídia de demonstração com capa | OK | toque<48dp 0 · corte 2 · sobreposição 0 · sem rótulo 0 | pendente F18 (visita 2) | pendente F18 (visita 2) |
| C30-ABERTURA | Início V3 · porta do motorista aberta (alerta) | OK | toque<48dp 0 · corte 2 · sobreposição 49 · sem rótulo 1 | pendente F18 (visita 2) | pendente F18 (visita 2) |

## Medidas de campo 18/12/2026
**Central real** (APK vc105 LAB, ROM 1.0.0-native), `dumpsys gfxinfo` de 15 s por tela, 18/12/2026 ~17:24–17:30. Evidência: `diagnostics/drive_20261218_1711/c30/gfx.txt` e capturas `diagnostics/drive_20261218_1711/c30/<tela>.png` (fora do Git). Telas com poucos quadros (2–8) têm percentis frágeis: a tela parada quase não desenha, então só confirmam «sem travada grave». Status de cada linha: FEITO_CAMPO.

| Bloco (gfx.txt) | Hora | Quadros | Janky | p50 / p90 / p99 (ms) | Slow UI thread | Linha do livro | Captura |
|---|---|---|---|---|---|---|---|
| `inicio` | 17:24:20 | 9 | 0 (0,00%) | 5 / 12 / 12 | 0 | C30-CALIB (ver ressalva) | `inicio.png` |
| `carro` (Painel) | 17:24:45 | 58 | 1 (1,72%) | 6 / 9 / 20 | 0 | sem linha equivalente | `carro.png` |
| `midia` (aba Mídia) | 17:25:08 | 67 | 0 (0,00%) | 5 / 9 / 12 | 0 | sem linha equivalente (ARQUIVOS = sub-aba, pendente) | `midia.png` |
| `apps` | 17:25:34 | 4 | 1 (25,00%) | 10 / 25 / 25 | 0 | C30-NAVEGAR | `apps.png` |
| `ajustes_topo` | 17:26:01 | 3 | 0 (0,00%) | 8 / 12 / 12 | 0 | sem linha equivalente | `ajustes_topo.png` |
| `ajustes_aparencia` | 17:26:26 | 2 | 0 (0,00%) | 9 / 9 / 9 | 0 | sem linha equivalente (editor de tema, pendente) | `ajustes_aparencia.png` |
| `ajustes_conexoes` | 17:26:52 | 3 | 1 (33,33%) | 11 / 21 / 21 | 1 | sem linha equivalente | `ajustes_conexoes.png` |
| `ajustes_viagens` | 17:27:17 | 8 | 3 (37,50%) | 11 / 38 / 38 | 2 | sem linha equivalente | `ajustes_viagens.png` |
| `ajustes_som` | 17:27:40 | 3 | 1 (33,33%) | 10 / 25 / 25 | 0 | sem linha equivalente | `ajustes_som.png` |
| `ajustes_avancado` | 17:28:04 | 81 | 0 (0,00%) | 8 / 9 / 15 | 0 | sem linha equivalente | `ajustes_avancado.png` |
| `C31_20trocas_fim_midia` | 17:28:58 | 642 | 51 (7,94%) | — / 14 / 61 (p95 26) | 38 (12 missed vsync) | troca de aba (C31) | `C31_fim.png` |
| `C33_inicio_30s` | 17:29:36 | 211 | 0 (0,00%) | — / 6 / 10 | 0 | C33 (Início) | `C33_inicio.png` |
| `C33_inicio_real_30s` | 17:30:42 | 48 | 8 (16,67%) | — / 18 / 34 | 7 | C33 (Início, uso real) | `C33_inicio_real.png` |

- **Ressalva `inicio`:** a captura `inicio.png` mostra *Carro · Mais · Calibração* (não a tela Início). A medição vale para essa tela de Calibração; a tela Início propriamente dita **não** foi confirmada e fica pendente F18 (visita 2).
- **>32 ms:** o gfxinfo só dá percentis; acima de 32 ms ficam `ajustes_viagens` (p90/p99 38 ms), o C31 (p99 61 ms) e `C33_inicio_real_30s` (p99 34 ms). Não há contagem exata de quadros acima de 32 ms.
- **Ajustes · Viagens** (3 de 8 quadros janky, 2 *slow UI thread*) e **C33 em uso real** (16,67% janky) são os pontos a olhar no C31/C33 antes da próxima medição.
- **Troca de aba (C31): REPROVADO.** 20 trocas, 642 quadros, 51 janky, p99 61 ms > 32 ms. Registrado em `TESTES/MATRIZ_CAMPO.csv` (F18).
- Linhas ausentes: ver «Pendências» (todas marcadas «pendente F18 (visita 2)»).

## Pendências
- Campo F18 (**REPROVADO em 18/12/2026**, troca de aba p99 61 ms): 34 das 36 linhas seguem «pendente F18 (visita 2)». Repetir o gfxinfo por tela (parado/em uso) com o C31 corrigido; incluir a tela Início de fato, o editor de tema, Mídia · Arquivos e as telas de Diagnóstico/Caixa CAN.
- C30-RAIOX: ajustar o caso para rolar até "Histórico de calibração" ou trocar o texto exigido.
- Telas sem tema dia (capturas idênticas): avaliar no C32/C35.
