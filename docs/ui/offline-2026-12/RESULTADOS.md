# Resultados: frontend offline (2026-12-08)

**Status da entrega: APROVADO_OFFLINE — NÃO VALIDADO NA CENTRAL.** Todos os P0 (FE-00..09, FE-21) estão fechados pelo critério de aceite ou não tiveram defeito medido; FE-04 e FE-08 ficaram sem mudança. Ressalva do gate: o desempenho (FE-20) não foi medido. Campo: **NÃO TESTADO NESTA ENTREGA.**

| Campo | Valor |
|---|---|
| HEAD inicial e versão | `3ee5c86`, 0.8.3-alpha / vc33. **Sem** mudança de versão ou assinatura nesta entrega |
| Commits | `499222e` FE-06 (StateLine) · `680a8ba` FE-00/01 · `a67eea4` FE-02/03/16 · `137c2c7` FE-05 + correções da revisão · documentação ao final |
| Gate (árvore `137c2c7` + docs) | Python 719 OK (4 pulados) · pwsh 193/0 · JVM eval 1415/0 e launcher 1415/0 · aaengine 80/0 · audiodsp 30/0 · nwdsim 136/0 · lint (app, nwdsim×4, aaengine, audiodsp) e assemble Eval/Launcher: BUILD SUCCESSFUL |
| AVD | `emulator-5554`, API 25, 1024×600@160. 32 casos antes/depois com sonda e RouteWalk 25/25 (`diagnostics/ui_offline/`) |
| Revisão | `docs/reviews/FE_OFFLINE_REVIEW.md`: 0 crítico, 2 importantes (corrigidos), 6 menores |

## Por ID
| ID | Status | Evidência e o que mudou |
|---|---|---|
| FE-00 | FEITO | `BASELINE.md`, 31 casos + Launcher, manifesto com SHA |
| FE-01 | FEITO | `ROTAS.md` (25 rotas reais; duplicidades e telas sem estado vazio levantadas) |
| FE-02 | FEITO | `core/UiTokens`, com os mesmos valores, sem deriva visual |
| FE-03 | FEITO | Todos os clicáveis ≥48 dp em todos os casos (antes: Música com 4 dp, Dividido com 44 dp). Gerenciamento do Rádio de 46→56 dp |
| FE-04 | SEM MUDANÇA | A sonda não achou defeito na barra superior nem no dock. A densidade foi mantida (UD-05) |
| FE-05 | PASSOU_AVD | `RouteWalk`: 25/25 rotas visíveis + Back; painéis fecham na ré; 20 alternâncias sem crash |
| FE-06 | PASSOU_AVD | `widget/StateLine` (EMPTY/UNAVAILABLE/LOADING estático/SIMULATED) + `StateLineTest`. Home "Minha viagem" sem viagem: uma linha clara no lugar de dois traços soltos (`after2/LAUNCHER-HOME.png`). Apps: estados carregando e vazio (o vazio não foi exercitado). Nav/Música/Perfis não têm lista vazia real |
| FE-07 | PASSOU_AVD (critério de aceite) | Critério do pacote: sem cortes nem sobreposição, 4 métricas com unidade e toque útil. Atendido: sonda 0/0/0/0 em FE-HOME, FE-HOME-DAY e UI-01/02/20. Hierarquia mantida (UD-04) |
| FE-08 | SEM DEFEITO MEDIDO | FE-BORDO, UI-05/06/17/18/19: 0 cortes / 0 alvos pequenos |
| FE-09 | PASSOU_AVD (critério de aceite) | Critério: sem tocar `:aaengine`/Surface, navegação e suspensão preservadas. Atendido: teste de congelamento verde e RouteWalk 25/25. Botão "Layout" do Dividido 44→56 dp. Motor e Surface intactos; UI-21/22 (V6) mantidos |
| FE-10 | PARCIAL | `MusicCard`: "Abrir app NWD" restaurado; rótulos nos controles de mídia |
| FE-11 | PASSOU_AVD | FE-RADIO-EDIT: botões de 56 dp; ◀/▶ com rótulo acessível |
| FE-12 | NÃO INICIADO | FE-SETTINGS sem defeito medido (0/0/0). Reorganização por categorias sem evidência de problema |
| FE-13 | SEM DEFEITO MEDIDO | FE-APPS 0/0/0 |
| FE-14 | VERIFICADO | FE-QS: "Bloqueado na Eval" legível; nada sugere ação executada. Sem mudança |
| FE-15 | PASSOU_AVD | RouteWalk: Back fecha só o painel; ré fecha e recusa painéis |
| FE-16 | PARCIAL | 0 ícones sem rótulo (antes: 3 a 6 por tela). Contraste medido por preset: decisão R-01 pendente |
| FE-17 | PARCIAL | Listeners do `VehicleApi` 2→2 e threads 21→20 após 20 ciclos. Timers sem contador |
| FE-18 | FEITO | `VisualProbe` + `tools/ui_probe_run.py` (rejeita PNG preto e nomes inseguros) + manifestos |
| FE-19 | PARCIAL | Casos com `fontScale` 1.2, dia/noite e strings longas (UI-04) sem corte. Sem 800×480 / 1280×720 |
| FE-20 | NÃO INICIADO (item do gate desmarcado) | Sem `dumpsys gfxinfo` antes/depois. Exigiria recompilar o Eval de `3ee5c86` numa worktree. O AVD x86 não vale como medida da T3 |
| FE-21 | FEITO | Gate completo, revisão, documentação. CI 48131034699 verde em `02adbec`; o CI do HEAD final está registrado no STATUS |
| FE-22..24 | NÃO INICIADO | P2; o pacote exige A–D encerradas |

## Correspondência com a matriz do pacote (UI-01..17 do pacote → casos do harness)
| Pacote | Casos |
|---|---|
| Home | FE-HOME, FE-HOME-DAY, UI-01/02/20 |
| Carro | FE-BORDO, UI-05/17/18/19 |
| Viagens | UI-06 |
| AA desconectado | FE-AA-OFF |
| AA minimizado, dividido e cheio | UI-03/04/09/10/11/15/21/22 |
| Mídia e rádio | FE-MUSIC, FE-RADIO |
| Favoritos | FE-RADIO-EDIT |
| Apps | FE-APPS |
| Ajustes | FE-SETTINGS, UI-07/08/13 |
| Ré | RouteWalk (painéis) e UI-16 |
| Tema e escala | UI-02/15 e casos com 1.2 |
| 20 alternâncias | RouteWalk |
| Eval × Launcher | LAUNCHER-HOME + teste de congelamento |

## Comandos do gate
- `python -m unittest discover -s tests`
- `pwsh tests/test_scripts.ps1`
- `cd android`, depois:
  - `gradlew testEvalDebugUnitTest testLauncherDebugUnitTest :nwdsim:test{Can,Bt,Setting,Radio}DebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest`
  - `gradlew lintEvalDebug lintLauncherDebug :nwdsim:lint{Can,Bt,Setting,Radio}Debug :aaengine:lintDebug :audiodsp:lintDebug assembleEvalDebug assembleLauncherDebug`
- **Após o FE-06:** Python OK, JVM eval 1417/0 e launcher 1417/0, lint e assemble OK.
- **AVD:** `python tools/ui_probe_run.py --label <rótulo>`, depois `am instrument -e case FE-ROUTES`.
