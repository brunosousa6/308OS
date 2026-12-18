# Livro de telas 1.1.0 (C30) — base para C31–C35

**SIMULADO.** Capturas no AVD `os308_t3_71` (API 25, x86_64, 1024×600@160), APK eval vc104 1.1.0-onda1 gerado com `-Pemu` (sem as `.so` ARMv7; nunca instalar na central).
Data: 2026-12-18T15:01:16 · commit de referência `5791d63`. A árvore de trabalho tinha C34/C35 em andamento (não commitados) no momento do build.
Imagens e PDF fora do Git: `diagnostics/ui_offline/c30b/` (`livro_c30.pdf`). Reproduzir: `python tools/ui_probe_run.py --label <rótulo> --set c30` e `python tools/screen_book.py diagnostics/ui_offline/<rótulo>`.

## Resultado
- 34 de 36 casos capturados; 2 falhas (C30-RAIOX/-DIA). Casos antigos (UI-*, R2-*, FE-*) seguem válidos e não foram repetidos aqui.
- C30-SIMPAINEL/-DIA, C30-TANQUE/-DIA, C30-VOLANTE/-DIA (capturas idênticas dia × noite: tela sem tema dia).
- Não cobertos no emulador (só com dado real): chip do diário na Home (C24, exige velocidade real), cartão de chamada com nome/foto (`PHONE_STATUS_ENABLED=false`), tanque "com dado" (simulado nunca gasta tanque).

## Medidas
`dumpsys gfxinfo` (30 s parado + 30 s em uso; quadros > 16 ms e > 32 ms) **só vale na central** (GPU Mali do T3 ≠ GPU do PC): colunas pendentes do campo F18. Nenhum número de emulador é usado como prova de melhora dos C31–C35.

| Caso | Tela | Captura | Sonda de geometria (emulador) | Quadros >16 ms (central) | Quadros >32 ms (central) |
|---|---|---|---|---|---|
| C30-NAVEGAR | Navegação (apps) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-NAVEGAR-DIA | Navegação (apps) · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-APARENCIA | Aparência (editor de tema) | OK | toque<48dp 22 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 | pendente F18 |
| C30-APARENCIA-DIA | Aparência (editor de tema) · dia | OK | toque<48dp 22 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 | pendente F18 |
| C30-ARQUIVOS | Mídia · Arquivos (player local) | OK | toque<48dp 5 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 | pendente F18 |
| C30-ARQUIVOS-DIA | Mídia · Arquivos (player local) · dia | OK | toque<48dp 5 · corte 0 · sobreposição 0 · sem rótulo 4 | pendente F18 | pendente F18 |
| C30-PERFIS | Perfis | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 1 | pendente F18 | pendente F18 |
| C30-PERFIS-DIA | Perfis · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 1 | pendente F18 | pendente F18 |
| C30-VOLANTE | Diagnóstico · Volante | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-VOLANTE-DIA | Diagnóstico · Volante · dia | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CAIXAPRETA | Diagnóstico · Caixa-preta | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CAIXAPRETA-DIA | Diagnóstico · Caixa-preta · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-RAIOX | Diagnóstico · Raio-X da viagem (com dado) | FALHOU | texto esperado "Histórico de calibração" não visível (fora da área inicial); captura não gerada | pendente F18 | pendente F18 |
| C30-RAIOX-DIA | Diagnóstico · Raio-X da viagem · dia (com dado) | FALHOU | texto esperado "Histórico de calibração" não visível (fora da área inicial); captura não gerada | pendente F18 | pendente F18 |
| C30-ELETRICA | Diagnóstico · Saúde elétrica | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-ELETRICA-DIA | Diagnóstico · Saúde elétrica · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-DADOSBRUTOS | Carro · Mais · Dados brutos da caixa CAN | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-DADOSBRUTOS-DIA | Carro · Mais · Dados brutos da caixa CAN · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-ROM | Carro · Mais · ROM e serviços | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-ROM-DIA | Carro · Mais · ROM e serviços · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-SIMPAINEL | Painel de simulação (Eval) | OK | toque<48dp 64 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-SIMPAINEL-DIA | Painel de simulação (Eval) · dia | OK | toque<48dp 64 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CALIB | Carro · Mais · Calibração | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CALIB-DIA | Carro · Mais · Calibração · dia | OK | toque<48dp 0 · corte 0 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CANBOX-OFF | Carro · Caixa CAN · chave desligada (fábrica) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CANBOX | Carro · Caixa CAN · ligada, sem fonte | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CANBOX-DADOS | Carro · Caixa CAN · quadros simulados (com um recusado) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CANBOX-DADOS-DIA | Carro · Caixa CAN · quadros simulados · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-TANQUE | Carro · Painel · tanque calculado (sem tanque cheio) | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-TANQUE-DIA | Carro · Painel · tanque calculado · dia | OK | toque<48dp 0 · corte 0 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-NOTIFICACOES | Painel de notificações | OK | toque<48dp 0 · corte 1 · sobreposição 26 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CALLCARD | Início V3 · cartão de chamada (entrando) | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-CALLCARD-ATIVA | Início V3 · cartão de chamada (ativa) | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-LANES | Início V3 · AA ao vivo · chegada, total e faixas | OK | toque<48dp 0 · corte 1 · sobreposição 1 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-COCKPITV3 | Início V3 · mídia de demonstração com capa | OK | toque<48dp 0 · corte 2 · sobreposição 0 · sem rótulo 0 | pendente F18 | pendente F18 |
| C30-ABERTURA | Início V3 · porta do motorista aberta (alerta) | OK | toque<48dp 0 · corte 2 · sobreposição 49 · sem rótulo 1 | pendente F18 | pendente F18 |

## Pendências
- Campo F18: gfxinfo por tela na central (parado/em uso) — preenche as duas últimas colunas.
- C30-RAIOX: ajustar o caso para rolar até "Histórico de calibração" ou trocar o texto exigido.
- Telas sem tema dia (capturas idênticas): avaliar no C32/C35.
