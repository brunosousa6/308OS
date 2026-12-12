# Relatório final da vc48 — preencher com fatos (não previsão)

## Baseline
- HEAD inicial e final:
- Branch/commits:
- Versão da candidata:
- CI run URL e status:
- SHA-256 eval / launcher:
- Backup rollback vc47:

## Entregas
| Tarefa | Commit | Testes executados | Resultado | Restrições |
|---|---|---|---|---|
| Áudio auto-restore opt-in | | | | |
| Captura/confirm perfil nativo | | | | |
| NAV tipado Android Auto | | | | |
| Seta acima do carro | | | | |
| Waze minimizado / limites | | | | |
| AVD clicável | | | | |

## Diagnóstico de áudio pós-reboot
- Perfil capturado e fingerprint:
- Pre-boot Settings observados:
- Boot Settings e horários:
- Evento NWD que reconfigura:
- Como o algoritmo espera estabilização:
- Número de tx6 e resultado (solicitado/aceito/publicado):
- Som físico confirmado? Por quem/quando? (ou pendente):
- Backup manual `nwd_native_prev` permaneceu igual? Evidência:
- Status ré/chamada durante envio:
- Resultado FM / BT / AA e fonte:
- É necessário alterar ROM/HAL? Prova ou não comprovado:

## Navegação
- App fonte no telefone (se conhecido):
- AA nav snapshot real capturado (sem coordenadas privadas):
- Manobras comprovadas:
- Término/stale/reconnect:
- Radar gráfico: suportado / não suportado (evidência):
- Alerta sonoro Waze em minimizado: observado / não observado / pendente:

## Testes
- Comandos exatos:
- JVM suites, quantidade real e resumo:
- Python/PowerShell/lint:
- AVD janela gráfica aberta e UI manual:
- `probe_counts`, clipping e screenshots:
- Regressões AA capa/split vc47, CAN/OBD/viagem, chamadas e ré:

## Gate por nível de prova
| Gate | Estado | Evidência | Motivo da pendência |
|---|---|---|---|
| G00 | | | |
| G01 | | | |
| G02 | | | |
| G03 | | | |
| G04 | | | |
| G05 | | | |
| G06 | | | |
| G07 | | | |
| G08 | | | |
| G09 | | | |
| G10 | | | |
| G11 | | | |
| G12 | | | |

## Deploy e rollback
- APK para instalar na central? (não instalado sem autorização):
- Comando/runbook oficial e condição de carro parado:
- Confirmou assinatura, versionCode, arquitetura ARMv7:
- Como voltar a vc47 preservando banco:
- Riscos conhecidos (inclui O-08 processos duplicados):

## O que depende do usuário
- Teste auditivo pós-reboot no veículo parado:
- Aprovação visual do AVD:
- Verificação alertas Waze por áudio real:
