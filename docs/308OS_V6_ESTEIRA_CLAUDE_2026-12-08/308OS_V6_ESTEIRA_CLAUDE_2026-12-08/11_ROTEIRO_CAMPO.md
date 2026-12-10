# V6 — Roteiro para próxima conexão FÍSICA (preparar, NÃO executar automaticamente)

**Princípios:** usuário presente; carro parado e ambiente seguro; energia/rede estáveis; log privado; autorização explícita para cada ação que modifica o estado; nenhuma transmissão CAN/BSI/ECU por engenharia reversa; não usar `adb shell` fora da guarda. O arquivo é plano, não autorização.

## Etapa 0 — pré-voo no PC sem conectar
- Conferir versão do Git (SHA), `STATE_MATRIX` e `V6_GATES.json`.
- Conferir build/fingerprint `apksigner`, sha256, ABI ARMv7, minSdk25, versionCode, flavor. Pacote de rollback vc27 e snapshot local existem? Se não: **nenhuma troca HOME**.
- Preparar cartões/roteiro de medições. Não usar o CI debug key como atualizador.
- Se o usuário não estiver no carro ou central sem energia, terminar com `BLOQUEADO_CAMPO` e roteiro.

## Etapa 1 — somente leitura, após confirmação do operador
- Confirmar **identidade do dispositivo e serial ADB** antes de cada comando; nunca aceitar `emulator-5554` como central nem IP inferido.
- Consultas via camada aprovada: `getprop` Android/API/ABI/firmware, `dumpsys package`, `pm path`, `ps`/PID, `packages.list` quando permitido, `logcat` de status; não alterar Wi-Fi.
- Confirmar que HOME permanece vc27 e Eval vc31 ou registrar diferença; não corrigir versão por instinto.
- Diagnosticar `run-as` por UID/caminho/owner/mode e processo órfão por timestamps/paths. **Não `chown`, `chmod`, `rm`, `pm clear`, `uninstall` ou force-stop**.

## Etapa 2 — Eval, somente se autorizada instalação separada
- Instalar a Eval candidata como pacote separado SEM substituir HOME. Parar caso versão/assinatura divergir; manter registro.
- Conferir Home, Carro, Histórico, Ajustes, proveniência e Wi-Fi/BT/volume/brilho intactos.
- Testar sem dois coletores OBD disputando o único SPP: escolher qual versão tem a conexão e confirmar que a outra está realmente passiva sem interferir na Home.
- Ré tem precedência em toda tela. Regressão de câmera/áudio -> parar.

## Etapa 3 — OBD (atividade de leitura da ECU, consentida)
- Rodar 3 conexões independentes baseline, >=180s cada, ideal 300s, com motor/ACC no estado acordado combinado com operador. **Não realizar medições olhando telas enquanto dirige.**
- Registrar ELM `ATDPN` após primeiro `41xx DATA` (não apenas depois de ATZ), `A0` versus `A5`, prompts, latência de cada PID, NO DATA, RFCOMM e GOC.
- Testar chamada HFP e reconexão enquanto parado. Um SPP por vez, nenhuma tentativa concorrente.
- Usar `tools/obd_goals.py` com proveniência campo real e sem janelas inventadas; reprovação preserva metas. Se adaptador clone insistir em falhar, registrar plano de A/B com segundo hardware, não ativar protocolo fixo automaticamente.

## Etapa 4 — CAN/Raise/painel
- Preparar planilha de instantes sincronizados: hora, hodômetro, Trip A, combustível/unidade, velocidade, origem e idade; comparar começo/fim.
- Estacionado: observar abertura/fechamento de portas, setas, luz, ré, campos ausentes; sem abrir console ou manipular UART bruta.
- Viagem só com condutor focado no trânsito e coleta passiva por outra pessoa / automática previamente configurada; nenhum controle de tela durante condução.
- Sem `canapp_debug` permanente; qualquer habilitação temporária só mediante consentimento específico, com cuidado com telemetria/upload da NWD.
- Dado 0x34 ocasional não prova consulta fresca. Não clicar automaticamente na NWD para disparar pedidos.
- NÃO enviar o trio 0x8F do ADR-018 a partir do app; ele continua PROPOSTA.

## Etapa 5 — som, AA, volante
- Testar som apenas com operador controlando volume e carro parado. Baseline bypass antes de EQ; documentar referência.
- Audição rádio/FM/BT/AA/local, NWD fonte 0/4, A2DP unmute, e EQ hardware com restauração. Alteração EQ/fonte só com clique e aprovação.
- Sessão AA: minimizado/dividido/fullscreen, guia, chamada, microfone, retorno da ré, PSS e xruns; preservar HUR fallback.
- Registrar botões do volante **passivamente**: toque curto/longo/rápido, tipo/código, ação nativa observada. Não ativar mapping na mesma visita sem revisão/compilação/testes e novo consentimento.
- No fim: nenhuma configuração nativa diferente do baseline ou declarar divergência e providenciar restauração pelo procedimento autorizado.

## Etapa 6 — snapshot legado/atualização HOME: BLOQUEADO ATÉ AUTORIZAÇÃO INDEPENDENTE
Mesmo após todas etapas anteriores:
- Precisará aprovar explicitamente mecanismo SIGSTOP, evidência de toybox/mksh/SELinux da NWD, orçamento de pausa, retomar processos, Wi-Fi pull, restauração e retorno ao vc27.
- Manter `Adb308.psm1` recusando `sh/kill/chmod/pidof` até decisão pontual por escrito e execução supervisionada do protocolo revisado. Nenhum bypass oculto.
- Não instalar HOME se segundo PID, banco não íntegro, certificados divergentes, câmera/AA não seguros ou conexão oscilante.
- Não mudar `can_carversion_key`, ROM, MCU, BSI, recuperação/factory reset ou partições.

## Abortar imediatamente
Carro em movimento enquanto operador mexe na central; energia instável; falta de backup; processo HOME duplicado; divergência de assinatura/UID; crash; janela de emergência de áudio/ré; script exige permissão além do previsto; logcat do CAN mostra envio não autorizado; acesso a dados pessoais sem consentimento.

## Saídas da visita
`V6_CAMPO_LOG.md` com horários, versões, logs privados/sha, erros e uma linha de aprovação por cenário; `V6_OBD_goals.json`, comparação sincronizada CAN/Trip, tabela de volante e audição; `V6_GATES.json` revisado. Uma visita parcial pode terminar em “BLOQUEADO” corretamente.
