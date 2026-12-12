# 01 — Estado real do GitHub, evidências e limites

## Referência congelada

| Fato | Resultado confirmado na consulta |
|---|---|
| Repo | `brunosousa6/308OS` |
| HEAD main | `0d70d5f38dad9d194a584a816e8d3113cc31c373` |
| Release app no HEAD | `0.14.5-alpha vc47` |
| Último CI | `https://github.com/brunosousa6/308OS/actions/runs/48878420671`, **success** |
| Instalação | `SESSION_HANDOFF.md`: vc47 instalada 11/12; não temos um dump novo de boot/som após seu relato |
| ROM base | 0.8-integrado (instalada segundo `ENTREGA_ROM_08/RESUMO_EXECUTIVO.md`) |

## Mudanças JÁ implementadas depois da vc42

- `a3c9f9b` — `NativeAudioStateRepository`: captura do áudio nativo, perfil, cópia anterior, `apply()` / `restorePrevious()` manuais, verificação de `Settings.System`; **não tem auto-restore no boot**.
- `692ea1d` — capa do AA transportada pelo AIDL v6 e mostrada no player da Home.
- `fa99061` — split padrão `Minha viagem` via `TripNowPresenter`.
- `daaf5ed` — ECO folha vetorial e estados.
- `71229a6` — Cockpit V3 central.
- `b7d7f66` — `scripts/avd_clickable.ps1` disponível.
- `fc1671b` — velocidade V3 não corta 2+ dígitos.
- `479348f` — dock Navegação abre AA split se a sessão está viva.
- `f8d8a00`, `a18c23d` — split 75% / 25%, top bar escondida e recorte da SurfaceView.
- `0d70d5f` — estado congelado vc47; CI verde.

## Áudio: confirmado pelo código

1. `NativeAudioStateRepository.java` está em `android/app/src/main/java/br/os308/shell/media/`, NÃO em `/audio/`.
2. Controles existentes: PRESET(type5), TREBLE(0), TENOR(1), BASS(2), HEAVY(7), FADER(12), BALANCE(13), LOUDNESS(17).
3. `NwdMediaControl.nativeAudio()` cria o repositório, com stores `nwd_native_mine`, `nwd_native_prev`, `nwd_native_effect` e `Build.FINGERPRINT`.
4. `NativeAudioStateRepository.apply()` e `restorePrevious()` só rodam por clique explícito de `EqScreen`. **Nada inicia sozinho no boot.**
5. `NwdMediaGuard` só admite os tipos autorizados; as 10 bandas `dsp_eq_*` aparecem em leitura, tx31 não é enviada pela rotina do perfil.
6. `docs/research/AUDIO_NATIVE_PATH.md` classificou o elo entre NWD `Hardware.setAudioParamArm` e o resultado físico como **não verificado offline**. Não confundir reflexo em Settings com prova acústica.
7. `docs/research/NWD_AUDIO_KEYS_CONTRACT.md` documenta resets da NWD durante a inicialização, inclusive `mcu_system_volume`, fonte/mudo. **Isso é evidência estática, não uma medição da falha exata de EQ após o seu reinício.** Coletar antes/depois.

## Navegação: confirmado pelo código

1. `AapNavigation.kt` já trata mensagens AA: próximo giro, distância, estado de navegação e posição corrente.
2. `AapNavigationHelper.kt` monta `NightOverlayState.Navigation` com manobra, distância, rua e ícone interno.
3. `AaEngineService.kt` emite `onNavigation(actionText, distanceMeters, road)` pelo AIDL.
4. `AndroidAaEngine.java` passa para `EmbeddedAaProjection.onEngineNavigation`.
5. `AaHomeCard.refresh()` atualmente mostra o texto de navegação em uma faixa fina, **mas o palco central do carro não tem seta de manobra**.
6. `NavScreen.java` pode abrir `com.waze` se instalado na própria central (`Apps.WAZE`).
7. `Prefs.aaMode()` já retorna minimizado por padrão. É comportamento da apresentação do **AA**, não ordem automática para abrir o Waze no telefone.
8. O protobuf `NavigationStatus.java` expõe manobras e estado de navegação; nesta auditoria **não foi identificado contrato confiável para alerta individual de radar/speed camera**.

## Pendências físicas e hipóteses

- **Áudio volta desconfigurado após reinício:** relato do usuário, plausível pela arquitetura NWD; falta verificar precisamente quais parâmetros e em qual instante mudam.
- **Waze continua alertando minimizado?** Depende de o aplicativo no telefone estar ativo, emitir avisos e o áudio do motor AA permanecer roteado; precisa de ensaio real. Não declarar validado por AndroidTest.
- **Radares individuais:** não há API oficial de leitura desses alertas via Waze Deep Links. Não prometer ícone de câmera até obter evento comprovado e autorizado.
- **Usabilidade visual:** AVD/API25 não reproduz exatamente a Mali-400 da central; testar FPS/memória e foco de áudio no carro.

## Fontes externas públicas úteis

- Waze Deep Links: `https://developers.google.com/waze/deeplinks` (abrir app/navegação, NÃO API de radar).
- Android Auto app navigation: `https://developer.android.com/training/cars/apps/navigation` (metadados de manobra, não acesso arbitrário a outros apps).
- Android NotificationListenerService: `https://developer.android.com/reference/android/service/notification/NotificationListenerService` (apenas notificações efetivamente postadas **no mesmo dispositivo**, se o usuário conceder acesso; não lê automaticamente avisos do Waze que estão no telefone).

**Leitura deste pacote = código do HEAD 0d70d5f + documentos de repo. Os pontos de hardware são proposições para validar, não fatos já medidos.**
