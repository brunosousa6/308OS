# Agente B — Navegação tipada Android Auto

**Modelo:** Claude Sonnet · **Esforço:** alto · **Branch/worktree:** `feat/vc48-aa-typed-navigation`.

## Missão
Levar tipo de manobra real do protocolo AA até o 308OS, preservar a sessão minimizada, compatibilidade de versão e limpeza após término. **Não prometer radar Waze**.

## Arquivos exclusivos

- `android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapNavigationHelper.kt`
- `android/aaengine/src/main/java/br/os308/aaengine/AaSessionListener.kt`
- `android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt`
- `android/aaengine/src/main/aidl/br/os308/aaengine/IAaEngineCallback.aidl`
- `android/aaengine/src/main/java/br/os308/aaengine/EngineState.kt` (apenas se protocolo precisa mudar)
- `android/app/src/main/java/br/os308/shell/projection/AndroidAaEngine.java`
- `android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java`
- testes AA novos sob diretório original do módulo.

## Implementação passo a passo

1. Inspecionar `AapNavigation.kt` e `AapNavigationHelper.prepareFullNavigationMessage` que já têm `nextManeuver`, `turnSide`, `turnNumber`, `turnAngle`, `distanceMeters`.
2. Reutilizar enum/manobra já normalizada em `NightOverlayState.Navigation.icon` ou mapear de uma única fonte, sem parser novo em duplicidade.
3. Reduzir para enum 308OS tipado `LEFT/RIGHT/STRAIGHT/.../UNKNOWN` com tabela documentada e teste por manobra.
4. Preservar callback legado `onNavigation(action, meters, road)`; acrescentar aditivamente `onNavigationRich(...)` no **final** do AIDL (não reordenar).
5. Conferir impacto de ABI AIDL/API, `EngineState.PROTOCOL_VERSION`, bind de versões antigas e atualização dentro do mesmo APK/mesmo pacote.
6. `AaEngineService`: encaminhar typed event sem segurar worker e sem enviar dados completos de localização nos logs.
7. `AndroidAaEngine`: usar `post(g, ...)` na geração atual; nunca publicar nav de callback morto.
8. `EmbeddedAaProjection`: expor `NavigationSnapshot` imutável e eventos de cleanup `onNavigationEnded`, `clearInfo`, sessão desconectada, reconexão, ré/chamada.
9. Testar AA minimizado sem Surface; não criar uma nova `SurfaceView` ou abrir Waze automaticamente.
10. Documento do agente com assinaturas finais dos métodos para o agente de UI.

## Proibido

- Hack de notificações do telefone para extrair Waze;
- supor eventos de radar se não existem no contrato;
- usar texto de rua/direção em logs de produção;
- quebrar `onMedia`, album art, AIDL v6, ou a correção split vc47;
- tornar `Waze` obrigatório para Nav (Maps e outros apps podem emitir evento).
