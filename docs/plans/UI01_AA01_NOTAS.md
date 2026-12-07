# UI-01 e AA-01: notas

Base 1490ead. Sem commit. Nada tocado na central. Classificação: confirmado = lido/testado na JVM; não verificado = depende de aparelho.

## UI-01
- `widget/TripPresenter` (puro): `board(Reading, RaiseTrip)` -> Cell (valor/unidade/etiqueta/marca OK|ESTIMATED|STALE|PARTIAL|LEGACY|UNAVAILABLE|SIMULATED); `myTrip(MyTrip)` -> MyTripView (id, km, duração, média com `~` estimada e `*` parcial, litros, qualidade, cobertura); `scopeOf/boardName`: TRIP/AVG dizem "Trip A" (origem Raise) ou "viagem local" (estimativa do app), nunca trocados; `retainedNote(ms)` pronto para o estado "velocidade estimada" (campo retainedMs ainda inexistente).
- Escopos: coluna AA tem 3 abas: Bordo (Trip A/velocidade/instantâneo/autonomia, com vencido visível), Minha viagem (UM MyTrip: distância, média, duração, litros, cobertura, vel. média; "salvo há X" = checkpoint, não idade do dado ao vivo), Motor (OBD). `aa_tc_view` aceita bordo|viagem|motor (compatível).
- Home (cartão e herói "Média viagem"), Histórico (tiles, linha, qualidade) e SplitScreen usam o presenter. Viagem legada nunca é "completa" ("legado (cobertura desconhecida)").
- Histerese de apresentação (`LiveDebounce`, 2 s para vencer, 1 s para voltar): só texto na Home e na coluna AA; não altera dado nem integração.

## AA-01
- `widget/AaModeGate`: ré/suspensão bloqueiam dividido/cheio com motivo; minimizar nunca. `MainActivity.setAaMode` mostra Toast, guarda o motivo (`aaBlockNote()`, some quando a ré/suspensão acaba), mantém o modo real e NÃO reaplica o pedido sozinho.
- AutoScreen: "Preferência para a PRÓXIMA conexão" separada de "Modo agora" (Minimizar/Dividir/Tela cheia sempre com sessão viva, modo real destacado); AaHomeCard mostra o bloqueio.
- Queda do OBD: a aba Bordo só lê o BoardModel (CAN); sem uso de linkState (teste `obdDropKeepsValidCanOnTheColumn`).

## Fora dos meus arquivos (patch descrito)
- `vehicle/TripCsv`: exportar `quality`, `legacyFuel()` e a marca parcial; hoje a linha não distingue legado de completa. Usar `TripPresenter.myTrip(t).quality`.
- `HeroMetrics.myTripAvg` (vehicle/) segue sem `*`/legado; Home já não o usa. Pode ser removido ou delegado.
- Getters faltantes: `MyTrip` sem "última atualização ao vivo" (só `checkpointMs`); `retainedMs/retainedKm` (outro agente).

## Validação física
Aba Minha viagem a 1024x600 (texto de 2 linhas nas etiquetas), ciclo minimizado→aberto→dividido→invertido→cheio, bloqueio por ré/chamada, histerese a cruzeiro com CAN real, toque nas bordas.
