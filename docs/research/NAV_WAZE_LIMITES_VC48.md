# Navegação e Waze pelo Android Auto: o que chega à central (vc48)

Análise do código em 2026-12-12. Nenhuma sessão real foi observada para este documento.

## O que chega

| Dado | Mensagem do canal de navegação | Uso no 308 OS |
|---|---|---|
| Rota ativa, inativa ou recalculando | `NAVIGATION_STATUS` | mostra ou esconde a orientação |
| Tipo da manobra e lado | `NAVIGATION_STATE` (atual) ou `NEXTTURNDETAILS` (antiga) | seta |
| Rua da manobra | as mesmas | texto |
| Distância até a manobra | `NAVIGATION_CURRENT_POSITION` ou `NEXTTURNDISTANCEANDTIME` | "Em 320 m" |
| Saída da rotatória | `NAVIGATION_STATE` | número na rotatória |

A central anuncia esse canal em toda conexão, com intervalo mínimo de 1 s (`ServiceDiscoveryResponse.kt:359-367`). A mensagem não identifica o aplicativo. Por isso a Home diz "navegação", nunca "Waze".

## Correção embutida na vc48

Até a vc47 o texto de navegação não chegava à Home. O motor só o emitia com `showNavigationNotifications` ligado (padrão desligado, e nada no código o liga) e apenas para as mensagens antigas. O evento novo (`onNavigationRich`, AIDL v7) não depende dessa preferência e cobre os dois formatos.

## Radar e câmera

Os tipos de mensagem de navegação que o motor conhece não trazem evento de radar, câmera ou limite de velocidade. A API pública do Waze (deep links) abre o app e uma rota; não entrega alertas. Decisão: **nenhum indicador visual de radar**.

O aviso sonoro é do aplicativo no telefone e sai pelo áudio do Android Auto. Se ele continua audível com o AA minimizado é pendência de campo.

## Como provar em campo

1. AA conectado, rota iniciada no Waze do telefone, AA minimizado.
2. `logcat -s 308os.nav`: deve aparecer uma linha `status=2 maneuver=N` a cada mudança de manobra (sem rua nem destino).
3. Comparar seta e distância com a tela do AA em pelo menos: esquerda, direita, rotatória e fim de rota.
4. Passar por um alerta do Waze com música tocando e anotar se a voz saiu.
5. Repetir com o Google Maps.

Se `308os.nav` ficar vazio com rota ativa, o telefone não está enviando o canal de navegação nessa configuração. Nesse caso a Home fica sem seta, sem inventar direção.
