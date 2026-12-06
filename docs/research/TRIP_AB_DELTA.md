# Trip A/B (Raise) como fonte de "Minha viagem" — investigação 0.6.0

Escopo: usar a diferença dos acumulados da Trip A/B do computador de bordo original (quadros Raise FD 0x34/0x35, só leitura)
para os litros e km de UMA viagem do 308 OS. Implementação: `TripRaiseDelta`, `MyTripRecorder`, `MyTrip`.

## O que é confirmado, provável e não verificado

| Fato | Classe | Base |
|---|---|---|
| Trip A/B: consumo médio = L/100 km x 10 (u16), km inteiro (u16), vel. média inteira km/h | confirmado | campo 2026-12-06 (`RAISE_CAPTURE_ANALYSIS.md`, `NwdTripFrame`) |
| Resolução: distância 1 km, consumo 0,1 L/100 km | confirmado (pelo formato inteiro) | quadros FD |
| Arredondamento é para o mais próximo (erro +-0,5 km / +-0,05 L/100) e não truncamento | não verificado | assumido como pior caso simétrico |
| Litros acumulados do trip = km x consumo / 100 | provável | definição de média acumulada; não medida contra o bocal |
| O acumulador só zera pelo painel (queda do km = reset) | provável | uso normal; sem captura de reset |
| O quadro chega só quando a tela da NWD abre | confirmado (campo) | por isso o Raise raramente cobre a viagem inteira |
| Trip A e B acumulam sobre períodos diferentes e independentes | provável | painel Peugeot |

## Método

1. A cada quadro novo (chegada deduplicada por instante) guarda-se uma observação: km acumulado, L/100 e os acumulados próprios
   da viagem (OBD) no mesmo instante.
2. Janela = primeira observação até a última sem reset. Litros = L(fim) - L(início), com L = km x L100 / 100 (km 0 = 0 L).
3. Queda do km acumulado (> 0,5 km) = reset: fecha a janela, abre outra. O intervalo entre a última leitura antes e a primeira
   depois do reset volta para o OBD/estimativa (a viagem soma "medido nas janelas" + "estimado fora delas").
4. Uma janela só vale se: diferença >= 5 km; distância compatível com a medida pelo 308 OS (tolerância 1,5 km + 3%; mais o que
   cabe em lacunas de velocidade a 130 km/h); litros > 0; erro de arredondamento `(kmIni+kmFim) x 0,05/100 + 2 x 0,5 x L100/100`
   <= max(0,1 L, 20% da diferença). Salto do km maior que o medido fecha a janela (reset não visto ou quadro velho).
5. Trip A e B são avaliadas em paralelo; usa-se a de maior cobertura (`raise_trip`).

## Limites que a resolução impõe

- Trip com 900 km acumulados: erro de +-0,05 L/100 sobre 900 km = +-0,45 L, maior que os litros de uma viagem de 6 km: a janela é
  recusada (teste `janelaCurtaOuComErroGrandeNaoServe`). Só após o reset da Trip (acumulado pequeno) o Raise serve para viagens curtas.
- Distância inteira: viagens < 5 km nunca usam o Raise.
- Sem quadro no início ou no fim (tela da NWD fechada): sem janela; a viagem segue pelo OBD ("estimado"). Quadro de execução anterior
  (restaurado) só vale como observação inicial com a viagem recém-aberta.

## Decisões de contabilidade

- Consumo médio = km cobertos / litros desses km (`MyTrip.avgKmPerL`); nunca a média dos km/L instantâneos nem km totais / litros parciais.
- Cobertura "medida" = km das janelas Raise / distância; "estimada" = km com vazão de ar válida fora das janelas / distância; o resto é "sem dado".
- Custo só com cobertura >= 90% e preço; senão "—".
- Hodômetro real (delta) para cobrir lacunas de distância quando o OBD cai: AVALIADO e NÃO implementado nesta versão — o CAN só publica
  na mudança, tem resolução de 1 km e `BoardModel.odometerKm` expira em 10 min; o ganho (distância em lacunas) não compensa a incerteza. Fica
  como evolução: a lacuna já aparece como "sem dado" e a janela Raise tolera lacunas até 130 km/h.

## Validação pendente no carro (não verificado)

1. Zerar a Trip A no painel, rodar 10 km, comparar os litros do delta com o consumo estimado pelo OBD e com o abastecimento seguinte.
2. Registrar 2+ quadros 0x34 antes e depois de um reset real e confirmar a queda do km (e o que o consumo mostra com km 0).
3. Confirmar arredondamento (meio km acima/abaixo) lendo o painel enquanto o km vira.

## Decisão: retomada de viagem após reboot (fora do Raise, registrada aqui)

A viagem aberta só é retomada se o último checkpoint tinha velocidade > 5 km/h (`MyTripRecorder.START_KMH`), a volta ocorreu em até
3 min e a ACC não está falsa. Reboot com o carro a <= 5 km/h (fila, manobra) é tratado como carro desligado: fecha como "queda de
energia" e a próxima viagem abre separada. Escolha deliberada: no pior caso divide uma viagem, nunca funde dois ciclos de ignição
(sem ACC confiável não há como distinguir os dois casos). Um checkpoint é forçado na transição movimento -> parado para o limite valer.
