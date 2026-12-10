# Relatório final R2 — consumo diário, ECO e Cockpit V2 (2026-12-10)

Base `028eeab` · branch `work/308os-eco-cockpit-r2` · gates `docs/r2/GATES_R2.json`. Nada instalado na central, nada transmitido, ROM 0.4/0.5/0.6 intactas.

## Entregue (commits)
| Onda | Agente (modelo) | Commit | Conteúdo |
|---|---|---|---|
| 0 | Opus | `1564eb8` | contratos `docs/r2/CONTRATOS_R2.md` |
| 1 | B (Sonnet baixo) | `14b6ad7` | CSV schema 3 (+15 colunas no fim), preço sem "R$ 6,00 padrão" |
| 1 | A (Sonnet médio) | `b0755e0` | `DailyEconomy`, `EcoScore` (histerese), `EcoPolicy` |
| 2 | F (Sonnet baixo) | `04e8cf1` | CMD02 só simulado (`cmdstatus`), VehicleFacts somente leitura |
| 2 | C (Sonnet médio) | `e736315` | gráfico de 7 barras + linha de referência |
| 4 | E (Sonnet médio) | `152fd85` | guia "7 dias" em Viagens e Custos, export schema 3 |
| 3 | D (Sonnet alto: UX 1024×600) | `e7853db` | Home V2 em 3 faixas, folha ECO, V2 padrão de instalação |
| 4 | H (Sonnet baixo) | `640386d`^ | fixture sintética + 19 capturas AVD reprodutíveis |
| 3 | G (Haiku baixo) | — | QA: `evidencias/QA_HAIKU.md` do pacote |
| 5 | Opus | `640386d` | gráfico/dias acima da dobra, rótulo fora da linha de referência |

## Testes
JVM 1856 (eval) + 1856 (launcher), Python 851 OK, PowerShell 254/254. AVD: 19/19 casos, sem resíduo (prefs iguais antes/depois).

## PRONTO_OFFLINE / AVD
Agregação diária, ECO, barras, CSV/preço, CMD02, Home V2 preenchida com SIMULAÇÃO (`diagnostics/avd_r2_fixtures/`, fora do Git).

## NÃO VERIFICADO
Mali-400 (FPS/PSS), toque real, AA ao vivo/ré com V2, 29 viagens reais no aparelho, limiares ECO (decisões de UX, não fatos da ECU).

## Riscos e decisões registradas
- V2 vira padrão só sem tema salvo; tema salvo (Clássico ou personalizado) é respeitado. Na central atual, se não houver tema salvo, a Home muda para V2 no próximo APK.
- Capturas ECO/7 dias usam baseline injetada por reflexão no teste (produção descarta dado simulado, corretamente). Gancho de produção para simulação não foi criado.
- Comparabilidade ECO usa origem + calibração; combustível (etanol) não entra porque `TripStats.Current` não o expõe.
- G12 (recuperação sem boot) não bloqueou esta rodada, por decisão do proprietário; continua sem prova.
