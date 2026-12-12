# 07 — RECEITA: a navegação REAL do Android Auto chega até a Home

## 0. A oportunidade

Já existem mensagens AA em produção (`AapNavigation.kt`) para status de rota, próximo giro, distância e posição. A Home tem `AaHomeCard.refresh()` que exibe o texto `navAction/navDistance/navRoad` de `EmbeddedAaProjection`. O que NÃO existe é um **modelo tipado para ícone de seta no carro**, com TTL e semântico de sessão.

Não adicionar GPS, backend de mapas ou scraping de tela para criar seta. Reaproveitar o pipeline nativo do `:aa`.

## 1. Caminho atual verificado

```text
Android Auto (telefone)
    ↓ mensagens NAV
AapNavigation.process()                         [AapNavigation.kt]
    ↓ snapshots, types
AapNavigationHelper.prepareFullNavigationMessage
    ↓ ação/rua/distância + icon nativo
AaSessionListener.onNavigationUpdate(...)
    ↓
AaEngineService.onNavigationUpdate / callback
    ↓ IAaEngineCallback.onNavigation(actionText, distance, road) [AIDL v6]
AndroidAaEngine.newCallback()
    ↓ geração validada pela função post(g,...)
EmbeddedAaProjection.onEngineNavigation()
    ↓ navAction(), navDistance(), navRoad()
AaHomeCard.refresh()                             [texto pequeno]
```

**Revisar no checkout** como `NightOverlayState.Navigation.icon` (ou tipo da manobra) chega do Helper até o listener. Há mais campos no Helper do que os 3 argumentos do AIDL atual.

## 2. RED TESTS da etapa N1

Criar testes que falham na base vc47:

- `navAction="Vire à esquerda"`, `distance=320`, rua real → o card atual mostra texto, mas NÃO há seta sobre o carro.
- `onNavigationEnded` → seta de palco inexistente / ou deve limpar; modelo novo não deve continuar mostrando.
- AA morto → mensagem antiga precisa ser descartada.
- Eventos com direção desconhecida não podem exibir seta inventada.
- Ordem de sessões: callback de sessão antiga não atualiza a nova (aproveitar `AaBindingGeneration`).

## 3. Contrato de navegação explícito (N2)

Criar `android/app/src/main/java/br/os308/shell/navigation/NavigationSnapshot.java` imutável, independente de Android:

```java
public enum Source { ANDROID_AUTO, NATIVE_WAZE, NONE }
public enum Maneuver { STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT,
                       ROUNDABOUT, UTURN, EXIT_LEFT, EXIT_RIGHT, UNKNOWN }
public enum Status { ACTIVE, IDLE, ENDED, LOST }
```

Campos:

- `source`, `status`, `maneuver`, `distanceMeters` (`-1` desconhecido), `road`, `actionText`, `eta` opcional;
- `receivedElapsedMs` (SystemClock.elapsedRealtime no Android), `sessionGeneration`;
- `sourceQualified` (`false` se não se sabe se é Waze ou Google Maps); `simulated` e motivo;
- `hasVerifiedCameraAlert`: **sempre false** até existir fonte real verificada; não deduzir pela ação textual ou limite de velocidade.

`NavigationUiPolicy` puro converte `NavigationSnapshot` para `UiState`: `HIDDEN`, `GUIDANCE`, `ACTIVE_NO_TURN`, `STALE` e `DISCONNECTED`, com `arrow` escolhido por enum, não parsing livre de idioma.

Arquivo de referência puro: `CODIGO_REFERENCIA/br/os308/shell/navigation/NavigationUiPolicy.java`.

## 4. O mínimo funcional sem alterar AIDL (N3-A)

É possível ativar uma primeira versão com `navAction`, `navRoad`, `navDistance` de `EmbeddedAaProjection`. Contudo, interpretar "direita"/"left" por texto pode ser frágil a idioma, rotatórias e mudança da versão do telefone.

**Estratégia definida:** usar isso somente para fallback de texto/dado incompleto. A seta **prioritária deve vir do tipo de manobra do AA**, enviado pelo motor no próximo passo. Se não existir tipo, deixar ícone neutro e texto em vez de adivinhar.

## 5. Enriquecer AIDL em compatibilidade (N3-B)

Se `AapNavigationHelper` consegue expor o enum de manobra para o listener, ampliar o caminho de forma **aditiva**:

1. `AaSessionListener.kt`: declarar um callback novo opcional `onNavigationRich(...) {}` com ação, tipo NORMALIZADO, distância, rua, estado (ou novo data class independente da Shell).
2. `AapNavigationHelper.kt`: no ponto que já monta `FullNavigationMessage`, mapear `nextManeuver`/`nextEventType` para enum estável do 308OS (`LEFT`, `RIGHT`, etc.); não passar ordinal bruto do protobuf.
3. `AaEngineService.kt`: entregar evento rico ao callback AIDL e **continuar** a emitir evento legado se necessário para clientes v6.
4. `IAaEngineCallback.aidl`: adicionar `onNavigationRich(String action, int meters, String road, int maneuverCode, int navStatus)` **ao final da interface**, sem reordenar AIDL v6. Adaptar assinatura após verificar todos os callsites/compatibilidade real do build.
5. `EngineState.PROTOCOL_VERSION`: atualizar para v7 de forma coordenada. Guardar fallback para motor v6 quando possível; o shell com novo AIDL não deve falar com um serviço antigo incompatível sem tratamento.
6. `AndroidAaEngine.java`: tratar em `newCallback(g)` usando `post(g, ...)`, nunca bypass de geração.
7. `EmbeddedAaProjection.java`: `onEngineNavigationRich(...)` valida sessão/conteúdo e notifica listeners, `clearInfo()` limpa também o novo snapshot, `onEngineNavigationEnded()` marca ENDED.
8. `AaHomeCard.java`: continuar com título/mídia e usar `NavigationSnapshot` quando disponível; não alterar exibição de capa, progresso ou botões.
9. Testes específicos de versão AIDL, ordem de callback, tamanho e falha de processo.

**AIDL é OPCIONAL se o código já tem outro caminho tipado melhor na main.** O objetivo final é evento tipado, não mudar protocolo por vaidade. Se o type continuar disponível apenas em `NightOverlayState.Navigation`, não fazer duas decodificações concorrentes.

## 6. Confiabilidade, TTL e ciclo de vida (N4)

- A orientação recebida é válida só com sessão AA conectada e status NAV ativo; sem sessão = HIDDEN.
- `onNavigationEnded` deve limpar imediatamente (sem fade longo).
- Desconexão/reconexão ou troca de geração cancela evento anterior.
- Se a última atualização da manobra envelhecer (ex.: 45–60 s, parâmetro validável), não manter seta com distância velha. Mostrar estado neutro de navegação, se rota ativa for confirmada; caso contrário esconder.
- Distância 0, -1 e maiores de 100 km: diferenciar chegada, desconhecido e inválido, sem renderizar números absurdos.
- Atualização repetida do MESMO estado não dispara animação infinita.
- UI usa apenas o último snapshot imutável, publicado na main. Worker do AA nunca espera layout do Shell.
- `isSuspended()` (ré/chamada) bloqueia overlay e controles, sem derrubar sessão, preservando o contrato existente de AA.

## 7. Modelagem da seta (N5)

A Home consumirá exatamente `NavigationUiPolicy.render(snapshot, elapsedNow, isAaLive, isReverse, isCallActive)` ou equivalente.

Regras visuais:

- LEFT / RIGHT: seta angular curta com contorno e haste suavizada.
- STRAIGHT: reta com ponta.
- SLIGHT_LEFT/RIGHT: curva suave.
- ROUNDABOUT: anel com saída quando número disponível, senão apenas símbolo de rotatória.
- UTURN/EXIT_LEFT/EXIT_RIGHT: símbolo compatível ou fallback neutro com texto, **nunca direção trocada**.
- UNKNOWN: mostrar texto curto `Navegação ativa` sem ícone de conversão inventado.

A UI deve permitir tocar na orientação para abrir AA dividido, respeitando restrição de ré/chamada.

## 8. Instrumentação mínima para prova no carro

Adicionar log limitado (sem destino/endereço completo quando não necessário):

```
308os.nav: aa.session=... status=ACTIVE maneuver=RIGHT distance=320 source=AA age_ms=2000 ui=GUIDANCE
308os.nav: nav.end reason=phone_stop clear=true
308os.nav: stale reason=no_update_60s ui=ACTIVE_NO_TURN
```

Não registrar coordenadas, localizações completas ou dados de áudio do telefone em logs exportados. No debug local, redigir texto de rua se não houver consentimento explícito.

## 9. Aceite N

- Seta muda corretamente em transições esquerda/direita/reto/rotatória.
- Distância muda com o evento real, sem interpolar falsas distâncias por GPS.
- Desaparece ao acabar rota/AA; não reaparece de outra sessão.
- Leve: sem overdraw, sem atualização >2Hz na Home para estado visual.
- Nenhuma dependência de app Waze quando a fonte é apenas Android Auto: identificador genérico **Navegação AA**.
