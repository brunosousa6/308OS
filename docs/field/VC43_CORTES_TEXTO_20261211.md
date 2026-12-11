# vc43 (0.14.1-alpha) — cortes de texto em campo, 2026-12-11 17:37–17:39

Fonte: 12 prints reais 1024×600 em `diagnostics/session_20261211_173620/telas/` (fora do Git), carro andando.

| # | Tela | Corte (confirmado no print) |
|---|---|---|
| 1 | Início › card Aberturas | 2ª linha "Portas: indisponível · toque para detalhes" cortada embaixo (altura fixa do card). |
| 2 | Carro › Veículo › Luzes e ré | Lista quebra em várias linhas e é cortada no fim ("Seta direita … não verificado em" some); os parênteses de origem são longos demais. |
| 3 | Carro › Mais | Rótulos "Avanço ignição" e "Correção longa" encostam/cortam no topo do cartão; texto de alerta "mistura muito corrigida — verificar" quebra em 2 linhas no limite. |
| 4 | Mídia › Rádio | Linha "Rádio desligado — toque em Ligar rádio" cortada pela régua do dial (descendentes "g"); rótulos extremos da régua cortados ("4", "1(") — aceitável. |
| 5 | Mídia › Telefone | Botões "Esque-cer" hifenizados em 2 linhas; 3º aparelho pareado cortado pelo rodapé da lista. |
| 6 | Mídia › Som | "(arm_ctrl_ic = 1)" quebra; linha "Bandas DSP (leitura)…" cortada embaixo; painel DSP: "Bluetooth" descrição no limite. Tela densa demais. |
| 7 | Carro › Painel | Sem corte. "Fonte ativa: NWD CAN … aguardando dados" fica colada nos botões. |
| 8 | Navegação, Mídia, Arquivos, Computador, Apps | Sem corte de texto. |

Próximo (offline): corrigir 1–6 no layout V3 com `maxLines`/`ellipsize` ou altura mínima, encurtar textos de origem e validar no AVD 1024×600 antes da vc44.
