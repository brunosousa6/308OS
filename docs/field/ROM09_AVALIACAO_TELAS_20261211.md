# Avaliação visual das telas · central real · vc39 · 2026-12-11 08:17–08:19

Prints 1024×600 tirados na central (10.170.112.34) com o carro em movimento, a pedido do usuário. Arquivos fora do Git em `diagnostics/session_20261211_080509/telas/` (01–16) e `home_eco*.png`. Avaliação feita pelo Opus (sessão principal). Critérios: imagem em baixa resolução, texto cortado, densidade sem organização.

## Prioridade alta (afeta leitura ao dirigir ou passa ideia de defeito)
| # | Tela | Problema | Tipo |
|---|---|---|---|
| A1 | Início | Card "Aberturas:…" cortado: título com reticências e "Portas: indis-ponível · toqu" quebrado no meio da palavra | texto cortado |
| A2 | Início | Origem da autonomia "Carro (original) — PROVÁ…" cortada | texto cortado |
| A3 | Mídia | "Sem mídia · Sem acesso às notificações" enquanto o AA toca música (a Início mostra a faixa). `enabled_notification_listeners` contém `br.os308.shell/...NotificationService`, mas o app diz que não tem acesso; a gaveta de notificações também pede "Conceder acesso" | estado incoerente |
| A4 | Mídia | Lista "Fontes": último botão "Arquivos (interno / USB)" cortado pelo dock, sem indicação de rolagem | texto cortado |
| A5 | Navegação | Botões "Centralizar / Mapas / Tela cheia" e "+/−" sobrepõem a caixa "Mapa offline não instalado" | sobreposição |
| A6 | Viagens › Gráficos | A 2ª linha de gráficos ("R$ por viagem", "R$/km por viagem") fica cortada pelo dock; metade de cima tem um gráfico vazio "Sem dados no período" ocupando 50% | cortado + espaço desperdiçado |
| A7 | Carro › Computador | Números sem unidade: "184", "6,3", "20" (km, km/L, km/h) | legibilidade |

## Prioridade média (densidade sem organização)
| # | Tela | Problema |
|---|---|---|
| M1 | Carro › Mais | 16 cartões de PID, 5–6 mortos ("não suportado", "só se a ECU declarar suporte"); painel ELM327 com ~10 linhas de microtexto técnico (protocolo, contadores, PIDs anunciados). Esconder PIDs sem suporte e mover os contadores para Diagnóstico. "Correção longa +53,1%" é o único destaque e merece alerta próprio (provável mistura rica/etanol ou falha) |
| M2 | Carro › Veículo | 6 células "desconhecida (sem dado)" + capô "não monitorado": painel inteiro sem informação. Mostrar um estado único "Aberturas indisponíveis (CAN sem dados)" em vez de 6 repetições |
| M3 | Carro › Painel | Linha de topo "Carro (original): autonomia 115 km · A 6,3 km/L 20 km/h 183 km · B 6,5 km/L 27 km/h 11 km" é técnica e longa; "Temp. externa — sem leitura" é cartão morto; "Consumo médio … vencido há 1 min" ao lado de "Instantâneo" confunde |
| M4 | Viagens › Resumo | Cartões altos (~170 px) com 1 número e muito vazio; 4 linhas de nota técnica embaixo; "Período: 30 dias · 30 dias" duplicado |
| M5 | Início | Cabeçalho "DESDE A PARTIDA · Estimado (OBD) · R$ 4,65/L · informado · precisão não validada · agora" com 5 rótulos; card ECO com muito espaço vazio quando aguarda |
| M6 | Viagens › Diário | Frase "Toque numa barra para ver…" e nota de rodapé ocupam 2 linhas; "Maior km/L é melhor" em 12–13 sp |
| M7 | Viagens › Viagens | Cabeçalho "Confiança" não é pílula como os demais; última linha cortada sem indicação de rolagem |
| M8 | Navegação | Cartões laterais com metade da altura vazia |

## Imagens em baixa resolução
| # | Tela | Item |
|---|---|---|
| I1 | Apps | Ícones da NWD "Câmera Frontal", "Config. Ctrl. Vol.", "Desligar Tela" e o ícone em branco da 4ª linha: lavados/borrados, em escala diferente dos outros (vêm do APK da NWD em baixa densidade) |
| I2 | Início | Folha do ECO só em contorno fino e cinza, parece ícone vazio |
| I3 | Início | Foto do carro pequena (~150 px) e com o fundo recortado sem suavização; legível, mas é o ponto mais "baixa resolução" da Home |
| I4 | Apps | "Android Auto — Headunit Reloaded não instalado": legenda pequena e o ícone usa outra linguagem visual |

## O que está bom
- Viagens › Diário: barras com valor, referência ECO visível, "sem combustível"/"sem viagem" distintos; cabe inteiro.
- Painel: velocímetro grande e legível; Início no geral cabe em 1024×600.
- Tema claro consistente entre as telas.

## Observações
- Gate 3 (no-scroll): Início, Diário, Painel, Computador e Veículo cabem; Gráficos, Mídia (Fontes), Viagens e Apps cortam no dock sem indicação de rolagem.
- Na varredura, um toque levou à tela do Android "Acesso a notificações" (08:19). Nenhum interruptor foi tocado (não houve diálogo de confirmação); a lista de listeners lida depois já continha o 308 OS. A central voltou à Início.
- Ajustes (engrenagem) não foi capturado: o toque caiu na tela de Viagens.
