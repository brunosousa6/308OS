# Referências verificadas em 2026-12-12

## Repositório 308OS

- GitHub: `https://github.com/brunosousa6/308OS`.
- HEAD observado durante elaboração: `0d70d5f38dad9d194a584a816e8d3113cc31c373` (vc47, 0.14.5-alpha), commit de documentação de instalação e correções do AA dividido; CI `https://github.com/brunosousa6/308OS/actions/runs/48878420671` concluiu `success`.
- `SESSION_HANDOFF.md` e `STATUS.md`: vc47 consta como instalada na central, **relato no Git**; não há observação direta em tempo real do aparelho nesta tarefa.

### Código auditado (caminhos exatos)

- `android/app/src/main/java/br/os308/shell/media/NativeAudioStateRepository.java` — captura/aplicação manual + guardas/backup; sem auto-restore de boot.
- `android/app/src/main/java/br/os308/shell/media/NwdMediaControl.java` — leitor Settings.System + transação nativa tx6 protegida.
- `android/app/src/main/java/br/os308/shell/media/NwdMediaGuard.java` — `arm_ctrl_ic`, faixas e intervalo mínimo.
- `android/app/src/main/java/br/os308/shell/media/NwdEqBaseline.java` — conjunto de chaves.
- `android/app/src/main/java/br/os308/shell/media/NwdEqBaselineStore.java` — SharedPreferences privados .commit.
- `android/app/src/main/java/br/os308/shell/screens/EqScreen.java` — botões de captura, aplicar, restaurar, confirmar efeito.
- `android/app/src/main/java/br/os308/shell/MainActivity.java` — Activity principal que inicializa Shell.
- `android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapNavigation.kt` — mensagens NAV existentes.
- `android/aaengine/src/main/java/com/andrerinas/openheadunit/aap/AapNavigationHelper.kt` — `nextManeuver`, `turnSide`, `turnNumber`, `turnAngle`, `distanceMeters`, modelo de overlay.
- `android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt` — reencaminha NAV texto para Binder.
- `android/aaengine/src/main/aidl/br/os308/aaengine/IAaEngineCallback.aidl` — atualmente `onNavigation(action,distance,road)`; metadados tipados não chegam à Home.
- `android/app/src/main/java/br/os308/shell/projection/AndroidAaEngine.java` — `post(g,...)` da geração ativa.
- `android/app/src/main/java/br/os308/shell/projection/EmbeddedAaProjection.java` — campos NAV textuais e ciclo de sessão.
- `android/app/src/main/java/br/os308/shell/screens/CockpitV3Layout.java` — 27%/40%/33%; centro com estágio do carro.
- `android/app/src/main/java/br/os308/shell/widget/CockpitVehicleStage.java` — FrameLayout de carro e status.
- `android/app/src/main/java/br/os308/shell/widget/AaHomeCard.java` — player com capa, barra e texto NAV já implementados.
- `android/app/src/main/java/br/os308/shell/screens/NavScreen.java`, `core/Apps.java` — Waze local, Maps, AA.
- `android/app/src/main/java/br/os308/shell/media/NotificationService.java` — notificações da CENTRAL, não do Waze de telefone via AA.
- `scripts/avd_clickable.ps1` — AVD visível para clique do usuário já existente.
- `docs/research/AUDIO_NATIVE_PATH.md` e `docs/research/NWD_AUDIO_KEYS_CONTRACT.md` — evidência estática de NWD/áudio, hipóteses de default e hardware não comprovado.

## Contexto de produtos externos (usar para limites, não supor implementações)

- Waze Deep Links: `https://developers.google.com/waze/deeplinks` — intents/links para **abrir Waze no mesmo dispositivo**, não uma API de feed de radares do telefone via Android Auto.
- Android for Cars / Navigation: `https://developer.android.com/training/cars/apps/navigation` — modelo de navegação automotiva; não concede ao HU acesso a eventos internos de radares Waze.
- NotificationListenerService: `https://developer.android.com/reference/android/service/notification/NotificationListenerService` — notificações locais, com permissão e restrições.
- Audio HAL Android: `https://source.android.com/docs/core/audio/implement` — mudanças na HAL exigem separação de serviço/driver e testes físicos.

**NÃO VERIFICADO:** existência de evento individual de radar no protocolo AA que o projeto utiliza, início do Waze no telefone por API de HU, persistência do EQ no hardware real após reboot, disponibilidade de todas as bandas do perfil no IC instalado.
