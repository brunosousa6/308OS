# 15 — Guias de patch por método: de onde sair, o que mudar e como testar

**Este documento é a cola entre a receita textual e o código.** Compõe instruções por métodos existentes na vc47. Os trechos são orientações/pseudocódigo; os arquivos Android reais devem ser abertos e compatibilizados antes do patch.

## PATCH P-A: áudio auto-restore com perfil manual preservado

### Arquivo base
`android/app/src/main/java/br/os308/shell/media/NativeAudioStateRepository.java`.

**Localizar:**

```java
public String capture()
public Report apply()
public Report restorePrevious()
private Report run(boolean restore)
static List<Control> buildPlan(...)
public boolean confirmEffect()
```

**Mudança estrita:** manter as assinaturas públicas atuais e introduzir **novas assinaturas**, sem remover fluxo manual:

```java
public enum ApplyOrigin { USER, AUTO_BOOT }
public Report apply() { return run(false, ApplyOrigin.USER); }
public Report applyAfterBoot() { return run(false, ApplyOrigin.AUTO_BOOT); }
public Report restorePrevious() { return run(true, ApplyOrigin.USER); }

private Report run(boolean restore, ApplyOrigin origin) {
   // A) verificar o perfil e o Snapshot real pela rotina existente.
   // B) buildPlan(target, current, constraints, ops) permanece.
   // C) USER mantém 'nwd_native_prev' salvo ANTES de tx6.
   // D) AUTO_BOOT: usar store 'nwd_native_boot_before', nunca prevStore.
   // E) exigir save + loadSaved para cada backup necessário.
   // F) retornar NO_CHANGE se nenhum comando.
   // G) enviar tx6 somente via Sender injetado e NwdMediaControl eqSendAndWait.
   // H) readback, relatar APPLIED/REFUSED/UNCONFIRMED; SEM efeito físico inferido.
}
```

**Invariantes antes/depois:**

| Arquivo/store | Operação manual | Operação AUTO_BOOT |
|---|---|---|
| `nwd_native_mine` | nunca muda salvo nova captura explícita | READ ONLY |
| `nwd_native_prev` | salva estado anterior antes de aplicar manualmente | NÃO TOCAR |
| `nwd_native_boot_before` (novo) | não usar | backup próprio, save+readback antes do envio |
| `nwd_native_effect` | confirmação explícita via usuário | não auto-confirmar efeito |
| `native_audio_boot_prefs` (novo) | opt-in ON/OFF e logs | tentativa por boot, commit antes do tx |

**Teste RED:** com um `MemStore prev.rec="perfil_previo"` e `FakeCentral` default pós-boot, auto apply não pode alterar string do store nem em falha após metade dos controles. Executar `NativeAudioStateRepositoryTest`.

### Confirmar o perfil calibrado na NWD sem envio do 308OS

**Localizar:** `NativeAudioStateRepository.capture()` e `confirmEffect()`; `EqScreen.onMineCapture()`, `EqScreen.onMineConfirm()`.

Adicionar método `confirmCapturedProfile()` que:

1. Carrega `nwd_native_mine`, verifica mesma compilação e esquema.
2. Lê o estado atual `reader.baseline()` (sem write).
3. Compara `NwdEqBaseline.mismatches(mine.baseline, current)`: se diferiu, recusa.
4. Exige confirmação de interface após usuário ouvir som nativo. Não deve ser invocado automaticamente pela simples leitura.
5. Persiste atestado específico `{profileHash,buildFingerprint,confirmedAtMs,confirmationOrigin=USER_HEARD_NATIVE}` em arquivo separado.
6. Recaptura ou alteração do perfil invalida atestado.

O hash deve ser calculado sobre **valores normalizados relevantes** (controle suportado/versão/chaves), nunca sobre horário sozinho. Não confiar em um booleano `confirmed=true` desacoplado dos dados.

### Coordenador de boot

**Criar:** `NativeAudioBootPolicy.java`, `NativeAudioBootPrefs.java`, `NativeAudioBootCoordinator.java` no pacote `br.os308.shell.media`.

`NativeAudioBootPolicy` deve ser **puro** (ver código compilável do pacote) e sair com motivo + `READY|WAIT|SKIP`. `Coordinator` coleta estado/boot token/owner. Uma única tentativa por boot.

Pseudocódigo de fluxo:

```text
onLauncherReady:
  if (!enabled) => log SKIP; return
  if (!owner) => log BLOCKED; return
  scheduleWorkersForLimitedBootWindow()

onSnapshot:
  validate_current_mcu_and_arm_ic()
  stableSamples = equals_prior_snapshot ? stableSamples+1 : 1
  decision = BootPolicy.evaluate(...)
  if WAIT: continue limited observation
  if SKIP: finish with reason
  if READY:
    atomically mark attempt BEFORE first tx6
    acquire exclusive process/application lock
    re-read ré, call, mcu state and source
    if changed => abort without commands
    applyAfterBoot()  // NEVER apply()
    readback after settle; store report
    finish_no_infinite_retry()
```

**Nota de concorrência:** apenas marcar `attempted` em SharedPreferences não é trava interprocesso suficiente se duas instâncias concorrentes leem o mesmo estado antes do commit. Usar exclusividade real (arquivo lock/proprietário de processo existente) e autenticar owner antes de gerar comandos. Se não provar exclusividade, desabilitar auto-restore por segurança.

### Integração `MainActivity`

**Localizar:** `onCreate`, `onStart`, `onDestroy` e o ownership O-08 do app.

Preferir ponto pós-inicialização das dependências do Shell; não instanciar coordenador ao montar a tela Som. Criar `NativeAudioBootCoordinator.get(app).onLauncherReady()` com Application Context quando os estados de NWD/owner estiverem configurados. `onDestroy` não deve cancelar uma operação crítica de maneira que permita relançá-la em loop.

Não adicionar `BOOT_COMPLETED` receiver sem provar que o launcher não é iniciado ou sem modelar o gatilho duplicado. Se adicionar receiver, usar componente não exportado, permissões necessárias, contrato e testes, e **não** aplicar EQ diretamente dentro de `onReceive`.

---

## PATCH P-B: ponte AA NAV tipada (usar a infraestrutura existente)

### Arquivos do motor

- `AapNavigation.kt` (já processa várias mensagens NAV)
- `AapNavigationHelper.kt` (`prepareFullNavigationMessage` e `sendFullNavigationBroadcast`)
- `AaSessionListener.kt` (`onNavigationUpdate` textual)
- `AaEngineService.kt` (`onNavigation` textual por Binder)

**Localizar:** `sendFullNavigationBroadcast`, `FullNavigationMessage.nextManeuver`, `NightOverlayState.Navigation.icon`.

No ponto em que a manobra é decidida:

```kotlin
// Exemplo conceitual: manter a estrutura exata existente.
val maneuverStable = mapAaTurnTo308Enum(prepared.nextManeuver, prepared.turnSide)
onNavigationRich?.invoke(prepared.actionText, prepared.distanceMeters ?: -1,
    prepared.road, maneuverStable, navigationStatus)
```

**Não adicionar 2 parsers protobuf**. Se `NightOverlayState.Navigation.icon` já contém o ícone, mapeá-lo diretamente a uma enum de UI estável.

### AIDL compatível

Arquivo `android/aaengine/src/main/aidl/br/os308/aaengine/IAaEngineCallback.aidl`.

**Não alterar:** callbacks existentes, inclusive `onAlbumArt` e `onNavigation`. Acrescentar **depois**:

```aidl
void onNavigationRich(String actionText, int distanceMeters, String road,
                      int maneuverCode, int navigationStatus);
```

A assinatura acima deve ser revisada com o contrato real AIDL e os callsites. Considerar `oneway` da interface atual e novo `PROTOCOL_VERSION` do motor. `registerCallback` deve realizar fallback/recusa coerente quando Shell e motor diferirem de versão, não fingir compatibilidade.

`AndroidAaEngine.newCallback(g)`:

```java
@Override public void onNavigationRich(String a, int d, String r, int m, int status) {
    post(g, t -> t.onEngineNavigationRich(a, d, r, m, status));
}
```

`EmbeddedAaProjection.onEngineNavigationRich`: converter para snapshot com `SystemClock.elapsedRealtime()`, geração do vínculo e estado; notificar listeners; evento legado continua para texto na Home/AA.

`onNavigationEnded` e `clearInfo` devem invalidar snapshot e token/generation; callback antigo não pode pintar nova sessão.

---

## PATCH P-C: seta sobre o carro (não alterar grid V3)

### Arquivo
`android/app/src/main/java/br/os308/shell/widget/CockpitVehicleStage.java`.

**Localizar:** construção de `FrameLayout carFrame`, `CarHero hero`, `carFrame.addView(hero, Ui.fill())`.

Inserir `NavigationArrowView` como View overlay de palco **depois** de montar o `CarHero`, com `FrameLayout.LayoutParams` em `Gravity.TOP | Gravity.CENTER_HORIZONTAL`, margem de altura existente, evitando bloquear os pixels de identificação de abertura e faróis.

**Criar `NavigationArrowView`:**

- geometria por `Path` predefinido e `Canvas` antialias;
- state `LEFT/RIGHT/STRAIGHT/ROUNDABOUT/UNKNOWN` com switch tipado;
- transição curta em alpha e scale somente em atualização real;
- evite `invalidate()` em loop e alocação em onDraw;
- não registrar `click` que impeça acessar car/status; se clique útil, deve encaminhar `host.setAaMode(SPLIT)` respeitando guardas;
- animação desativada em `Motion.light()` ou fora da Home.

`CockpitV3Layout.java` **já em `screens/`**, não em widget: expor `stage.setNavigation(uiState)` sem refazer 27/40/33 do grid.

`HomeScreen.java`: no ciclo `onShow()` ligar `EmbeddedAaProjection.infoListener` existente; `onHide()` remover. Atualizar snapshot no thread de UI com throttling de valor e sem acionar recálculo de viagem quando só a rota mudou.

Se o evento AA tem rota ativa mas manobra desconhecida, desenhar apenas um ponto/legenda neutra, não uma seta para frente arbitrária.

---

## PATCH P-D: Waze minimizado e áudio

`Prefs.aaMode()` já retorna MINIMIZED. `MainActivity.aaEvents` já mantém sessão minimizada. `NavScreen` possui Waze local. Fazer UI para reabrir split sem reset de sessão. `Apps.WAZE` só abre pacote local HU, não app no telefone.

No teste de campo, Waze precisa estar selecionado **no Android Auto do telefone**, com alertas habilitados no próprio Waze. Verificar som do aviso ao minimizar; não tentar interceptar dados de áudio para construir alerta gráfico de radar.

---

## PATCH P-E: QA AVD e release

O projeto já possui `scripts/avd_clickable.ps1`. **Não recriar**. Usar `-Build` no Windows. Colocar fixtures em modo eval e adicionar cenários de seta, sem afetar dados de produção.

Versão `vc48` sugerida; atualizar com método `bumpVersion` do `android/app/build.gradle` ou pipeline equivalente. O gatilho de instalação real é `scripts/14_deploy_apk.ps1` e PREPARE, nunca instalado sem confirmação do usuário.

Ao terminar, entregar APK eval, launcher, hash e documentação de rollback. O eventual estudo de ROM 0.9 não autoriza flash nem patch de HAL nesta branch.
