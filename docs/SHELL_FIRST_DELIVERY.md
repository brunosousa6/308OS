# Entrega Shell-first (308OS_SHELL_PRIMEIRO_MODO_ESTEIRA.md) — 2026-11-27

> Todo o resultado é **local, em emulador e com dados SIMULADOS**. Nada aqui afirma "pronto para uso no carro".
> Galeria e métricas: `diagnostics/gallery_20261127_v3/` (`gallery.md` e `manifest.json`, fora do Git).

## Gates
| Gate | Resultado | Evidência |
|---|---|---|
| G0 baseline | PASS | Commit b50ec11; suítes e builds medidos (STATUS, entrada G0) |
| G1 Home com assets locais e fallback | PASS | Commit 46b6460. `BrandPack` usa ARGB_8888 e o desenho vetorial quando falta o pacote. Capturas 01, 10, 50 e 54 |
| G2 veículo 2D e portas independentes | PASS | Commit 7b50ade. `VehicleInteractiveView`; capturas 03, 16–19 e 22 |
| G3 popup seguro, contexto e lifecycle | PASS | `VehicleAlertController` (JVM); `AlertOverlay`; capturas 11–15, 65 e 70.mp4; histórico sem duplicação (61); 10 pausas e retomadas (62–64) |
| G4 simulador, Twin e paridade | PASS | Commit 4b7bd7e. 9 cenários com paridade Python/Java; `ManualSimSource`; km/L com 37 vetores |
| G5 12 telas | PASS (emulador) | Capturas 27 e 30–42. A revisão visual deste turno amostrou 11, 17, 26, 50, 60, 61 e 64 |
| G6 testes, lint, builds e manifestos | PASS | Python 194 OK (2 pulados) · PowerShell 171/171 · JVM 148/148 · `lintEvalDebug` sem NewApi/DrawAllocation · `assembleEvalDebug` e `assembleLauncherDebug` OK |
| G7 galeria, relatório, hashes e handoff | PASS | Este documento, `gallery.md`, `manifest.json`, STATUS, TASKS e SESSION_HANDOFF |

## APKs candidatos (debug, locais — não versionar nem distribuir: incluem o pacote de marca do usuário)
| Flavor | Arquivo | SHA-256 | HOME |
|---|---|---|---|
| eval | `android/app/build/outputs/apk/eval/debug/app-eval-debug.apk` | `c1d8900bfbd66040b611451c465e2db24b49a730e028b8ad925b2ca6a5485463` | não (só LAUNCHER); painel SIMULADO ativo |
| launcher | `android/app/build/outputs/apk/launcher/debug/app-launcher-debug.apk` | `174a849946106d4a8004e159b571cf891cc93cdbceb5444fc1897ce6bfdde3fe` | sim (HOME + DEFAULT); painel SIMULADO desligado |

- **Comum aos dois:** `applicationId br.os308.shell` (o mesmo nos dois flavors: instalar um substitui o outro), minSdk 25, targetSdk 34, versão 0.1.0.
- **Permissões (iguais nos dois):** BLUETOOTH, BLUETOOTH_ADMIN, ACCESS_WIFI_STATE, CHANGE_WIFI_STATE, MODIFY_AUDIO_SETTINGS e WRITE_SETTINGS. Nenhuma permissão nova neste ciclo.
- **Tamanho:** o conteúdo comprimido sem marca (`-Pnobrand`) fica em cerca de 216 KB (G0: 223 KB). A marca soma cerca de 703 KB de PNG. O tamanho do arquivo de debug não é comparável (lacunas do empacotamento incremental).
- **Lint:** 2 avisos MissingPermission (BLUETOOTH_CONNECT em `BluetoothAdapter.enable/disable`). Essa permissão só existe a partir da API 31; sem efeito na API 25, mas é preciso proteger se o targetSdk subir.

## Métricas (emulador API 36 x86_64, 1024x600 @160)
- **PSS estável: 54,0 MB** (meta ≤ ~65; v2: 53,7). **Java heap: 11,7 MB** (meta ≤ ~20). Native heap: 21,2 MB. Views: 329.
- **Pico transitório de 111 MB** logo depois de 15 trocas de tela, causado por `.apk mmap` de 60,5 MB que cai a 0,1 MB em 30 s (páginas de APK logo após o boot do AVD). Não é vazamento do app.
- FPS não foi medido. O AVD não representa a Mali-400 nem o ARMv7.

## Limitações
- Não há AVD API 25 local. API 25, ARMv7, GPU, NWD real, HUR/Carlinkit, câmera e comportamento HOME exigem aceite físico.
- As proporções do veículo 2D são ilustrativas. O estacionamento mostra só níveis 0–4, sem metros.

## Próximos passos físicos (cada um exige autorização própria)
1. **H2:** backup do lote `system` e verificação 08, até chegar a ÍNTEGRO. O lote small-critical já está 10/10 OK (PARCIAL) desde 2026-11-27 18:03.
2. Observação de eventos da NWD (D4) e recoleta dos 18 itens sem verificação independente.
3. **H3:** otimização conforme `docs/ANDROID_OPTIMIZATION_PLAN.md`.
4. **H4:** APK eval (D5, só depois de backup ÍNTEGRO).
5. **H5:** launcher como HOME.
