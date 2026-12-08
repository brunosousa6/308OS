# Roteiro da próxima visita: 0.8.3-alpha vc33 (V6). PREPARADO, NÃO EXECUTADO

> Este roteiro foi escrito na esteira V6, 100% offline (2026-12-08), e nada aqui foi executado.
> Ele substitui `VISITA_0.8.2_V5.md` para o candidato. A base detalhada fica no pacote V6, `11_ROTEIRO_CAMPO.md`.
> Cada etapa que muda estado exige o usuário presente, o carro parado e uma autorização explícita só para ela.

## Etapa 0: no PC, sem conectar
- Rodar `python tools/apk_candidate_check.py --signer 7b38b249…eb681 --installed-vc <instalado> <apk>` nos dois APKs `backups/apk/33_*` (fora do Git, `GIT_SHA=05e3063`). Resultado esperado: rc=0 nos dois.
  - Manifestos: `docs/plans/v6/V6_CANDIDATO_vc33_{eval,launcher}.json`.
- Nunca usar o APK do CI (a chave é outra).
- Se não houver snapshot legado aprovado e rollback vc27 à mão: **nenhuma troca de HOME**.

## Etapa 1: somente leitura
- Antes de cada comando, confirmar a identidade e o serial (nunca `emulator-*`, nunca IP inferido).
- Conferir `dumpsys package` e `pm path`: HOME vc27 e Eval vc31? Registrar qualquer diferença.
- `ps -A | grep os308`: existe **um único** processo por pacote, iniciado depois de `lastUpdateTime`? (hipótese B de `V6_BKP_RESULTADO.md`)
- `run-as`: só leitura de UID, caminho, owner e mode. Proibido `chown`, `chmod`, `rm`, `pm clear`, desinstalar ou `force-stop`.

## Etapa 2: Eval vc33 como pacote separado (autorização própria)
- Na Home, no AA e no Dividido, cada métrica mostra o estado primeiro, a fonte e o grau:
  - a autonomia Raise aparece como PROVÁVEL;
  - um valor vencido ou retido nunca aparece sem rótulo;
  - parado sem dados novos, o Dividido passa a "vencido" sozinho.
- Rápidas com Wi-Fi, BT, volume e brilho bloqueados. Não mexer em Wi-Fi nos Ajustes do Android.
- Consumo Raise: nenhum valor absurdo (sentinela 0x1999 ou acima de 300 L/100 km).
- HOME vc27 sem mudança de PID e sem crash; a ré tem precedência.

## Etapa 3: OBD
- Rodar 3 conexões RFCOMM independentes de 180 a 300 s cada, com um único SPP por vez.
- Registrar `ATDPN` **depois** do primeiro DATA.
- Rodar `tools/obd_goals.py` com proveniência de campo real, sem relaxar as metas. Sem 3 conexões, o resultado é INCONCLUSIVO.

## Etapa 4: CAN, Trip e painel
- Planilha sincronizada `templates/TRIP_COMPARACAO.csv` do pacote: hodômetro, Trip A e app, no início e no fim, sem reset.
- Proibido o 0x8F do ADR-018, `canapp_debug` permanente ou UART.

## Etapa 5: som, AA e volante
- Bypass antes do EQ e restauração do EQ NWD conferida.
- Ciclo AA → FM → BT → FM → AA.
- Volante: captura **passiva** (`templates/VOLANTE_CAPTURA.csv`). O mapa continua `disabled()`.

## Etapa 6: snapshot legado e troca de HOME. BLOQUEADO
- Exige uma autorização separada e escrita.
- A guarda `Adb308.psm1` continua negando `sh/kill/chmod/pidof`.
- O campo ainda precisa provar: toybox/mksh e SELinux da NWD, a pausa real na T3, o HOME real com Binder/MCU/AA, o caminho canônico e o pull.

## Abortar se
Carro em movimento, energia instável, falta de backup, processo HOME duplicado, assinatura ou UID divergente, crash, regressão de ré ou áudio, ou se qualquer passo exigir permissão além da autorizada.
