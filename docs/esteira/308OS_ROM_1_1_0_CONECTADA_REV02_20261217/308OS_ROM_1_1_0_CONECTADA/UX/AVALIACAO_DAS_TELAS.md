# Avaliação das telas

**Como avaliei:** lendo o código das telas. As 8 capturas do Git são de 27/11, antes do Cockpit V3, e não servem para julgar a aparência de hoje. O card C30 gera as atuais; com elas, dá para refinar cor, espaço e proporção.

## O que está bom e deve ficar

- Contraste calculado e corrigido em dia e noite.
- Início V3 com três colunas, sem número inventado quando falta dado.
- Animações param no modo leve, e a entrada de tela é suprimida ao dirigir.
- Arco da velocidade só redesenha quando o valor muda.

## O que melhorar

| Achado | Onde | Card |
|---|---|---|
| Troca de tela pisca: a antiga some e a nova nasce transparente | `MainActivity.show` | C31 |
| Três tempos diferentes de animação (300, 360, 380 ms) | `Motion` | C31 |
| Letra de 13 sp ou menos: 20 pontos em Som, 9 em Áudio 308, 7 no Cockpit V3 | várias | C32 |
| Botões de 44 e 46 dp no Mapa, onde se mexe com pressa | `MapScreen` | C32 |
| Disco gira sem parar na tela Mídia | `MusicCard` | C33 |
| Duas telas de viagens quase iguais | `HistoryScreen`, `TripCostScreen` | C34 |
| Só o gráfico diário responde ao toque | `TripBarChart`, `TripCostChart` | C34 |
| Calibração, Caixa-preta, Elétrica e Volante só por Diagnóstico | `DiagScreen` | C06, C34 |
| Janela padrão do Android em 6 telas | várias | C35 |
| "Viagem excluída" aparece mesmo quando a exclusão falha | `TripCostScreen` | C29 |

## Regras de movimento da 1.1

1. Animação mostra mudança; não decora.
2. Uma contínua por vez. Nenhuma com o Android Auto na tela.
3. Toque 110 ms, entrada 160, cartão 220.
4. Dirigindo: só transparência, 100 ms.
5. Número de velocidade nunca é animado.
