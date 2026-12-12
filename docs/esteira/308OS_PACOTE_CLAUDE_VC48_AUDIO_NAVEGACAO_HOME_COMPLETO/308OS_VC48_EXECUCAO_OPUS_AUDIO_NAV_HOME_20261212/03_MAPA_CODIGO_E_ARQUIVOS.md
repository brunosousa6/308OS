# 03 — Mapa exato de classes, métodos e limites de edição

**Estes caminhos EXISTIAM em `0d70d5f`. Claude deve confirmar no checkout atual e adaptar apenas se o Git avançou.**

## A. Áudio — NWD

| Arquivo | Método/anchor | Ação vc48 |
|---|---|---|
| `android/app/src/main/java/br/os308/shell/media/NativeAudioStateRepository.java` | `capture()`, `apply()`, `restorePrevious()`, `run(boolean restore)`, `confirmEffect()`, `hasProfile()` | Ampliar com modo de aplicação automática SEPARADO ou parâmetro de origem, sem perder rollback manual; nenhum tx31 |
| `android/app/src/main/java/br/os308/shell/media/NwdMediaControl.java` | `nativeAudio()`, `readBaseline()`, `readSnapshot()`, `eqSendAndWait()` | Reutilizar porta e fila existentes; não duplicar Binder |
| `android/app/src/main/java/br/os308/shell/media/NwdMediaGuard.java` | `eqBlockReason()`, `checkEq()`, `eqMax()` | Preservar validadores; não afrouxar allowlist |
| `android/app/src/main/java/br/os308/shell/media/NwdEqBaseline.java` | `VALUE_KEYS`, `restorePlan()`, `parse()`, `serialize()` | Não mudar schema 1 sem migração explícita |
| `android/app/src/main/java/br/os308/shell/media/NwdEqBaselineStore.java` | `Prefs.save()` commit síncrono | Armazenar configuração de restore em arquivo privado PRÓPRIO |
| `android/app/src/main/java/br/os308/shell/screens/EqScreen.java` | `onMineCapture()`, `onMineApply()`, `onMineRestore()`, `onMineConfirm()`, `paintMine()` | Toggle auto-restore + status + teste manual de reboot; não duplicar controles |
| `android/app/src/main/java/br/os308/shell/MainActivity.java` | `onCreate()`, `onStart()`/`onResume()` se presentes | Ponto de reentrada do coordenador. O launcher inicia no boot na ROM instalada. Não executar tx na thread UI |
| `android/app/src/main/AndroidManifest.xml` | `<application>`, `<receiver>` | Adicionar BOOT_COMPLETED apenas se tecnicamente necessário e justificável; preferir reentrada idempotente do launcher se suficiente |
| `android/app/src/test/java/br/os308/shell/media/NativeAudioStateRepositoryTest.java` | `FakeCentral`, `MemStore`, `FakeClock` | Reusar fake central real para reproduzir reset NWD e retorno do som |
| **NOVO** `media/NativeAudioBootPolicy.java` | puro, sem Android | Eligibility/espera/proteções da inicialização |
| **NOVO** `media/NativeAudioBootCoordinator.java` | integra portas existentes | Reentrância, boot token, executor, logs, cooldown, aplicação única |
| **NOVO** `media/NativeAudioBootPrefs.java` | store explícito | enabled, boot_token, attempted, status, last_error, profile_hash |

## B. Android Auto e navegação

| Arquivo | Anchor | Ação vc48 |
|---|---|---|
| `android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapNavigation.kt` | `process()` | Verificar dados reais de manobra recebidos, não inventar radar |
| `android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapNavigationHelper.kt` | `prepareFullNavigationMessage()`, `sendFullNavigationBroadcast()` | Usar direção/tipo de manobra calculado; preferir tipo já existente a parser de texto |
| `android/aaengine/src/main/java/br/os308/aaengine/AaSessionListener.kt` | `onNavigationUpdate` | Acrescentar callback tipado mantendo fallback legado, se necessário |
| `android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt` | `override fun onNavigationUpdate`, `broadcast()` | Encaminhar evento sem perder legado, throttling e ciclo de vida |
| `android/aaengine/src/main/aidl/br/os308/aaengine/IAaEngineCallback.aidl` | `onNavigation(...)`, `onNavigationEnded()` | **Somente se preciso**, append método novo ao FINAL; atualizar versão, testes de compatibilidade |
| `android/aaengine/src/main/java/br/os308/aaengine/EngineState.kt` | `PROTOCOL_VERSION` | Bump coordenado se AIDL mudar, nunca reordenar transações |
| `android/app/src/main/java/br/os308/shell/projection/AndroidAaEngine.java` | `newCallback()`, `post(int g, Call)` | Encaminhar evento com proteção por geração já existente |
| `android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java` | `onEngineNavigation()`, `onEngineNavigationEnded()`, `clearInfo()`, `navAction/Distance/Road()` | Publicar `NavigationSnapshot` com timestamp monotônico, sessão, validade e clear |
| **NOVO** `navigation/NavigationSnapshot.java` | puro | contrato tipado central |
| **NOVO** `navigation/NavigationUiPolicy.java` | puro | TTL, status, texto, seta, alerta, precedência |
| **NOVO** `widget/NavigationArrowView.java` | Canvas Android | manobra vetorial e animação de transição |
| `android/app/src/main/java/br/os308/shell/widget/CockpitVehicleStage.java` | `carFrame`, `hero`, `applyState()` | Adicionar seta acima do Peugeot; não esconder estado de portas/faróis |
| `android/app/src/main/java/br/os308/shell/screens/CockpitV3Layout.java` | `stage = new CockpitVehicleStage(...)` | Expor `stage.bindNavigation(...)` sem recriar layout |
| `android/app/src/main/java/br/os308/shell/screens/HomeScreen.java` | `buildV3()`, `onShow()`, `onHide()`, `onVehicle()`, `infoTick` | Binding de nav e lifecycle junto ao listener do AA já registrado |
| `android/app/src/main/java/br/os308/shell/widget/AaHomeCard.java` | `refresh()`, nav text existing | Não criar pipeline paralelo; texto de nav pode ser resumido quando seta estiver ativa |
| `android/app/src/main/java/br/os308/shell/screens/NavScreen.java` | Waze button | UX de Waze local; estado real e instruções de retorno à Home |
| `android/app/src/main/java/br/os308/shell/core/Apps.java` | `WAZE`, `launch()`, `navigate()` | Deep Links apenas com app local e ação explícita |
| `android/app/src/main/java/br/os308/shell/media/NotificationService.java` | `onNotificationPosted()` | Somente um experimento OPT-IN para notificações locais do Waze se houver evidência, nunca scraping de notificação do telefone AA |

## C. QA, build e entrega

- `scripts/avd_clickable.ps1`: **já existe**, usa API25 1024x600, janela gráfica, pacote `eval`. Não recriar.
- `tools/ui_probe_run.py`: valida PNG 1024x600, luma e JSON de sonda. Usar e checar `probe_status`.
- `android/app/src/androidTest/java/br/os308/shell/visual/Visual25Instrumentation.java`: adicionar estados de navegação no SIMULADO.
- `android/version.properties`: usar mecanismo existente de bump, não editar diretamente os números em múltiplos arquivos.
- `scripts/14_deploy_apk.ps1`: **somente com autorização, carro parado, PREPARE_UPDATE, checker/rollback**.
- `SESSION_HANDOFF.md`, `STATUS.md`: adicionar topo do estado novo, sem sobrescrever histórico.

## Regra ao criar arquivos
Se uma classe já existir no HEAD mais novo, editar a existente. Não criar um segundo `NavigationEngine`, `AudioManager` ou `MediaHub` concorrente.
