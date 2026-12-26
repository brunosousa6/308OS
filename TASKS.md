# TASKS — backlog do 308 OS

## AGORA (2026-12-24) — Kit do carro, vc120
Cards em `docs/308OS_KIT_DO_CARRO_20261223/`; roteiro em `docs/field/ROTEIRO_VC118.md`.
- [ ] K01: ver em tela, na central, os dois itens abaixo (Portas e mala; botão sem texto).
- [x] K02 a K08 e K18: código e testes. Falta o carro.
- [x] K09, K10, K11, K14, K15, K16 e K19: código, testes e documentação. Faltam as peças e o carro.
- [x] Viagens não fecha mais ao abrir pelo Início (vc120).
- [x] Revisão visual de todas as telas, vista no emulador.
- [x] vc121 NORMAL e TESTE geradas, testes completos (25/12).
- [x] `Vc121Instrumentation` no emulador e lint (25/12).
- [ ] Instalar a vc121 TESTE na central e conferir legibilidade e fluidez.
- [ ] Teste de chamadas com a vc121 (roteiro no `SESSION_HANDOFF.md`).
- [x] ADR-031 incluída na ROM 1.1.0, compilada e verificada offline em 25/12.
- [ ] Decisão do Bruno: gravar a ROM 1.1.0 (`docs/field/ROTEIRO_ROM_110.md`, parte B).
- [x] Aba Caixa CAN virou Motor; Mais é o menu.
- [x] K12, K13 e K17: telas de freios, pneus e ar, com testes. Faltam o aviso de pneus no Início, ver em tela e as peças.
- [x] K08: trocar um módulo já autorizado é oferecido quando o autorizado está calado (código e teste; entra na próxima versão).

## AGORA (2026-12-21) — vc109, trabalho offline aprovado pelo Bruno
Nada é instalado na central nesta etapa. Base: vc108 TESTE, em campo.
- [x] Preço do combustível: o abastecimento novo passa a valer no lugar do preço digitado antes; botão "Usar o preço do último abastecimento" em Ajustes › Viagens.
- [x] Tanque: 60 L conferido em fontes públicas; sem mudança.
- [x] F18: encerrado em 22/12 por decisão do Bruno, com p99 de 57 ms (a meta era 32).
- [x] Início: "Portas: sem dados" cabe (954ee7b, visto na central).
- [ ] Início: "Portas e mala: ok" (vc110) no lugar do texto cortado; falta ver em tela.
- [ ] Ajustes › Viagens: botão sem texto corrigido (vc110); falta ver em tela.
- [ ] OBD rápido (ATST19, vc113): validado por 68 s andando; falta viagem longa e partida a frio antes de ligar no NORMAL.
- [x] Tela Carro: causa provável = o mostrador reiniciava a animação a cada leitura (4efce4b). Andando, vc109: ~8 quadros/s, p99 21 ms (antes ~43/s).
- [x] OBD `partial`: vem de 0110/012F com NO DATA (1371cac). NO DATA de PID fora do bitmap não conta (já no código desde o K02).
- [x] Velocidade: mantida como está em 25/12 (CAN primeiro, OBD reserva; aceitar qualquer quadro poderia congelar valor antigo). Proposta original no STATUS (CAN enquanto chegam quadros; OBD relia a velocidade a cada 2,4 s; na vc113, 1,1 s). Decisão do Bruno.
- [x] Combustível no lançamento (f6f779d). Não visto em tela.
- [x] vc109 NORMAL e TESTE; TESTE instalado na central (21/12). Falta: 3B de novo, botões de Ajustes › Viagens, F18 parado (`ROTEIRO_VISITA_2B.md`).
- [x] C37: script, card e roteiro; BSI com n contador (127d777). Falta o log do carro.
- [ ] C41: retestar o botão da Trip parado, com motor ligado (ACC corrigido em 4ef9555).
- [x] Custo das viagens desde 19/12: aprovado pelo Bruno; botão em Ajustes › Viagens, com cópia do banco antes e desfazer. Falta usar no carro.
- [x] Calibração: aviso quando a conta entre abastecimentos não fecha e botão para corrigir a marca de tanque cheio. Bruno confirmou: 13/12 (20 L) foi parcial. Falta usar no carro.

## Release 1.0.0 (REV02 + REV03 corretivo)

Backlog de fechamento: [docs/releases/1.0.0/BACKLOG_FECHAMENTO.csv](docs/releases/1.0.0/BACKLOG_FECHAMENTO.csv).

## Arquivo

## AGORA (2026-12-07 noite) — confiabilidade V2; próxima visita = `docs/testing/VISITA_CONFIABILIDADE_0.7.1.md`
- [x] (superado pela vc120) Instalar **0.7.1 vc 29** `backups/apk/29_launcher_bfab75576968.apk` só depois de `PREPARE_UPDATE` confirmado por `tools/prepare_check.py` (exit 0) e `adb pull` do backup + manifesto.
- [ ] Campo: P2-01/02 (cadência/fuso), P2-03 sonda, P2-05/06 três conexões OBD com `--provenance campo`, P2-10 caminho físico do backup, P2-11/12/13 som/EQ no T3, P2-14 hora/tela superior/volante.
- [ ] Decidir: ligar perfil OBD de carga mínima (pré-condição: consumo pela velocidade CAN); ligar exportação do volante na UI; ADR-018 (continua PROPOSTA).
- [x] Teste frágil: `RaiseFdTest.storePersistsRealOnly` (relógio real, 1 ms) → relógio injetado.

## ANTERIOR (2026-12-07) — estabilização do app (superada pela V2); próxima visita = `docs/testing/VISITA_ESTABILIZACAO_0.7.0.md`
Offline concluído (estado por frente em `docs/STATE_MATRIX.md`). Pendências exatas:
- [x] (superado pela vc120) Instalar **0.7.0 vc 28** `backups/apk/28_launcher_c95aa9420799.apk` (PREPARE_UPDATE + backup db/-wal/-shm) e conferir migração e retorno à vc 27 no aparelho.
- [ ] V-01: qual entrada é a "tela superior"; hora do painel segue a do Android?; A/B sonoro com bypass.
- [ ] V-02: sonda `canlat.on` tela NWD fechada × aberta → calibrar `SPEED_LIMIT_MS` (3 s) e decidir sobre o tick de 1 s do VehicleApi.
- [ ] V-03: 3 conexões OBD contra `tools/obd_goals.py`.
- [ ] V-04: captura das teclas do volante por fonte → preencher `SteeringKeyMap` (hoje vazio).
- [ ] V-05: AA minimizado → aberto → dividido → invertido → cheio → minimizado; ré/chamada.
- [ ] Trajeto passivo: Minha viagem × Trip A no mesmo intervalo (caso 92,1 × 68 km).
- [x] ADR-018: consulta TripInfo autorizada pelo Bruno em 25/12, só o trio 33/34/35 pelo botão, parado (emenda, seção 9). Falta o ensaio no carro.
- [x] CallAbortConnectTest: corrida no próprio teste, corrigida em 25/12.

## AGORA (2026-12-06 tarde) — retomar do branch `wip/2026-12-06-tarde`
- [ ] Achado 1 da revisão (P0, cancelamento pegajoso antes de `sock.connect()`) + teste com BluetoothTransport real; achados 2–8 (`docs/reviews/REVIEW_20261206_CALLSTATE.md`).
- [ ] Revisar UI 0.5.7 (Aberturas, 48dp, idade/grau Raise, "OBD pausado (chamada)"); mesclar; **0.5.7 vc 20**; arquivar APK.
- [ ] Drivers Grupo 1: `tools/check_k2001n_dts.py` (D-01) + `docs/firmware/DRIVERS_GROUP1.md` + boot do DTB no QEMU lab.
- [ ] Digital Twin ELM (clones: perde após N, ECU muda, NO DATA rápido, fragmentado, prompt atrasado, SEARCHING) + variante H1 (ATDPN após 1º DATA → ATSPn) atrás de chave desligada.
- [ ] ROM 7.1-0.4: rerodar `python -m toolkit rom-profiles --write --shell-apk <apk 0.5.7>`; imagem só depois.
- [ ] Bridge (plano B), DSP medição, ondas 4c/5a–5c, galeria de telas, Android moderno (`device/nwd/k2001n`), recovery offline.

> Reescrito em 2026-12-04 pela consolidação (diretriz §4). **Estado de cada funcionalidade: [docs/STATE_MATRIX.md](docs/STATE_MATRIX.md)** — aqui fica só
> a fila de trabalho. Versão anterior (2026-11-27, com itens já concluídos em campo marcados como pendentes) no histórico do Git.
> Executor: S=script · H=Haiku · So=Sonnet · O=Opus (sessão principal). Legenda: `[ ]` pendente · `[~]` em andamento · `[B]` bloqueado.

## PRÓXIMA SESSÃO NA CENTRAL — roteiro único: `docs/RUNBOOK_CENTRAL.md` passo 3f (0.5.0-alpha). Itens abaixo de 2026-12-04 estão cobertos por ele.
- [ ] Integrar/testar a fusão CAN+OBD (agente em andamento ao desligar) → 0.4.8; conferir aba Carro e Home contra o painel.
- [ ] Passo 7 Raise com dados móveis do celular desligados; comparar com Trip A/B anotados (125 km/5,2/17 · 1444 km/6,0/21).
- [ ] AA: toque nas bordas, Maps, voz (pedir RECORD_AUDIO também na autoconexão), dia/noite, ré, replug, boot frio com celular plugado.
- [x] AA: ByeBye no onDestroy (`AaEngineService`); falta medir a recuperação no carro.
- [ ] AA: atualizar o cartão da Home a cada mudança de estado do motor (hoje só no plug/reabrir).

## PRIORIDADE (2026-12-04 noite) — 0.4.0 Alpha "Field Test" antes de 4b/4c
> Pedido do usuário: testar AA embutido + bordo novo na central já. Consolidar 0.3.0 + correções + AA (etapas 1–3) + o que estiver pronto e testado
> (4a só se terminar a tempo). Checklist: raízes USERTrust no Git [x] 5736650 · build em checkout limpo [x] · testes + lint [x] · API 25/ARMv7 [x] ·
> inicialização do app e do `:aa` (variante emu sem nativas no AVD API 25) [x] · APKs eval/launcher arquivados com SHA-256 [x] `4_*` · runbook passo 3e [x]. **Pronta (ffda921) — aguardando "central ligada".**
> Na central: eval primeiro (coexiste), sem OBD duplo nem HUR × embutido no USB; launcher só com aprovação. Diagnóstico ampliado desligado.

## P0 (diretriz 2026-12-05, Complemento 3) — bordo/veículo + Audio DSP
| Onda | Agente (modelo) | Entrega | Estado |
|---|---|---|---|
| P0-AA | android-developer (Sonnet) | Mic na autoconexão, cartão da Home por estado do motor, ByeBye + drain de sessão velha → 0.4.9 | [x] 0f9519d |
| P0-L | log-analyzer (Haiku) | Latências/NO DATA/TIMEOUT/reinit por PID dos logs de 2026-12-04 | [x] (~420 ms/PID; 0110/012F/0142/0146 nunca respondem) |
| P0-B1 | android-developer (Sonnet) | Timestamp por variável (monotônico), publicação por PID, níveis rápido/médio/lento com orçamento, fusão CAN+OBD sempre ativa e independente da tela | [x] 12e2c82 + 8d29a7f |
| P0-B2 | android-developer (Sonnet) | Carroceria: estado triplo, leitura inicial NWD, ré/ignição/setas/luzes/odômetro/temp. externa | [x] b1f4eec + 8d29a7f (ré imediata) |
| P0-D1 | android-developer (Sonnet) | `:audiodsp` (RBJ, 10 bandas, paramétrico, pré-amp, bass, HPF/LPF, limitador, presets, bypass bit-exato) + testes de sinal | [x] a197cce |
| P0-D2 | research (Haiku) | `docs/research/AUDIO_DSP.md`: bibliotecas/licenças, rotas de áudio (AA, player, apps, A2DP NWD, FM, chamadas, navegação), PT2313/HAL | [x] 416a982 |
| P0-D3 | android-developer (Sonnet) | DSP no AA (mídia antes do mix) + player MediaCodec→DSP→AudioTrack | [x] ed1d1d6 + 79b34d6 |
| P0-D4 | android-developer (Sonnet, UI/UX Pro Max) | Audio Studio 1024×600 (sozinho: screens/Settings/Prefs) | [x] 01767ad |
| P0-R | code-reviewer (Sonnet) + testes completos | Revisão → APK de campo 0.5.0-alpha + runbook (Raise passo 7 obrigatório, `dumpsys media.audio_flinger` em BT/FM, A/B DSP) | [~] testes completos OK (776 JVM, 261 Py, 184 PS, lint); runbook 3f escrito; **falta: revisão code-reviewer (interrompida), bump 0.5.0, APK + hashes** |

## ESTEIRA 0.9.0 (diretriz de 2026-12-04, Complemento 2) — fila ativa
> Etapas = marcos internos (0.3.0 bordo · 0.4.0 Android Auto · 0.5.0 multimídia/UI · 0.9.0 integração). Só a 0.9.0 vai para a central.
> Máx. 3 agentes simultâneos; agentes que editam `screens/`, `MainActivity`, `SettingsScreen` ou `Prefs` **nunca** em paralelo entre si.
> Ao fechar cada onda: build + testes + lint, commit local, APK arquivado em `backups/apk/` (versão + SHA-256), STATUS/STATE_MATRIX.

| Onda | Agente (modelo) | Entrega | Estado |
|---|---|---|---|
| 1a | toolkit-developer (Sonnet) | PSA-RE clonado, extrator, `vehicle/psa/*.json`, testes, `PSA_AEE2004EV.md` | [x] (commit da onda) |
| 1b | android-developer (Sonnet) | Perfil T71, 1587 cm³ + migração, L/h, cut-off, FuelLog/calibração, autonomia original×estimada, export/import de Ajustes | [x] a89d6c4 |
| 1c | android-developer (Sonnet) | Open Headunit: clone, `OPEN_HEADUNIT_ARCH.md`, `OpenHeadunitProjection` (Etapa A), ADR-015 | [x] dd2ed04 |
| 2a | Vehicle Dev (Sonnet) [~] | Raise 0x33–0x35 → BoardModel (origem "original"), histórico de viagens, manutenção, gráficos de sensores, tela de carroceria | [x] (commit da onda; falta conferência visual) |
| 2b | OBD Dev (Sonnet) | Guarda proposta (ATDPN, 09 00/04/0A, 07, 0A) atrás de chave **desligada** até aprovação; `PsaDiagnosticProvider` experimental com fixtures/replay da ME749_EC5; respostas negativas, timeout, frequência; histórico de DTC | [x] (commit da onda) |
| 2c | code-reviewer (Sonnet) | Revisão da guarda ampliada e do bordo → **0.3.0** | [x] 92408ea (APK 3 / 0.3.0) |
| 3a | Android Auto Dev (Sonnet, esforço alto) [~ ADR-016] | Compilar o OHU original; módulo Gradle incorporado (Etapa B): USB, vídeo (SurfaceView), áudio/mic, toque, volante, sessão, dia/noite, reconexão, ré/chamada com prioridade; Wi-Fi se compatível → **0.4.0** | [~] etapas 1-2 (motor + serviço :aa + Surface; foreground e microfone na etapa 3; falta validar no carro, volante, chamada) |
| 4a | Media Dev (Sonnet) | Rádio favoritos, gerência de pareados + reconexão com backoff, player local/USB, prioridade de fontes, volume por fonte, ducking | [x] 3721833 (na 0.4.0-alpha) |
| 4b | UI Dev (Sonnet, UI/UX Pro Max) | Home definitiva, central de notificações, configurações rápidas, atalhos, menu de apps, modo condução, 308 com portas/faróis | [ ] |
| 4c | Performance Dev (Sonnet) | Thread principal (StrictMode no eval), animações, BT/OBD, recuperação automática → **0.5.0** (OBD USB retirado em 2026-12-05: usuário só tem ELM327 BT) | [ ] |
| 5a | Test Runner (Haiku) + Sonnet | Injeção de falhas (CAN/OBD/BT/Wi-Fi/AA perdidos, respostas inválidas, dado velho, reinício, troca de fonte, morte de processo), AVD + Digital Twin + simulador NWD, monkey | [ ] |
| 5b | code-reviewer (Sonnet) + Opus | Revisão completa (API 25, ARMv7, segurança, concorrência, persistência) → correções → reteste | [ ] |
| 5c | Documentation (Haiku) | Pacote da visita: APKs 0.9.0 + eval + AA + anterior, hashes, galeria, compatibilidade, instalação, reversão, roteiro único (24 itens) → **0.9.0** | [ ] |

## Na próxima visita à central (`docs/RUNBOOK_CENTRAL.md`)
- [ ] Instalar o launcher 0.2.0 `10def7a411ae…02ba` (passo 3d); conferir fluidez (`gfxinfo`), Bass Boost/loudness, sentido balanço/fader.
- [ ] **Passo 7 (prioridade do usuário):** captura autorizada dos quadros Raise 0x33/0x34/0x35 com `canapp_debug`; desfazer no fim.
- [ ] ~~Passo 8: ensaio de recovery sem gravar.~~ (retirado pelo Bruno em 25/12/2026) · Bits por porta/capô. · Botão Música → BT (ADR-014). · Telefone com celular real.
- [ ] Medições da frente A: PSS em repouso, CPU, temperatura, inicialização, Wi-Fi × BT música × SPP OBD.

## A · Estabilidade e desempenho
- [ ] (So) Script de medição na central (só leitura, pela guarda): `dumpsys meminfo/gfxinfo/cpuinfo`, temperatura, ANRs → relatório.
- [ ] (O) Decidir o lote 1 de otimização (GPS NATIVE THREAD) — aprovação da lista pelo usuário.
- [-] ~~Avaliar OBD-II por USB~~ — fora da esteira (2026-12-05; parcial em `C:/308OS_ext/parked_obd_usb_20261205`).

## B · Interface e UX
- [ ] (So) Portar o visual novo para Veículo, Apps, Ajustes e Rádio; revisão com UI/UX Pro Max em 1024×600.
- [ ] (So) Modo condução (redução de distrações), atalhos configuráveis, central de notificações.
- [ ] (So) Esfumaçar a borda da foto (CarHero).

## C · CAN, OBD-II e computador de bordo
- [~] (H) Matriz de sinais PSA-RE/OpenLEO × Raise × OBD (`docs/research/VEHICLE_SIGNAL_MATRIX.md`).
- [ ] (So) Ligar `NwdTripFrame` à Vehicle API após a captura do passo 7 (origem "original", prioridade sobre MAP).
- [ ] (So) Histórico de abastecimentos → calibração da VE do `SpeedDensity`; custo/km.
- [ ] (So) DTC somente leitura (modo 03/07) na lista fechada do `ObdGuard`, histórico de falhas, gráficos de sensores.

## D · Áudio, Bluetooth e Android Auto
- [ ] (So) Ler o código do open-headunit (ABI armeabi-v7a, MediaCodec, AOA) → plano de teste como APK separado (AGPL: sem linkar ao Shell). HUR segue fallback.
- [ ] (So) Player local USB. · Modo aprender do volante (códigos em `docs/research/NWD_REVERSE_ENGINEERING.md`).
- [ ] (O) AudioProvider: prioridade entre fontes, volume por fonte, ducking do GPS, retomada.

## E · Android 7.1 otimizado
- [x] Ensaio de recovery: **retirado do cronograma por decisão do Bruno em 25/12/2026**; deixa de ser portão da ROM. A volta para a ROM original segue NÃO ENSAIADA. Gravação: só com aprovação específica.
- [ ] (So `firmware-engineer`) Ciclo de laboratório com imagens artificiais; diff da imagem candidata vs. original (permissões, metadados, assinaturas).

## F · Android 10+
- [ ] (H) Pesquisa GloDroid (H3 ARM32 histórico), Lima, drm_hwcomposer, memfd × ashmem/ION no kernel 6.12 — complementar `docs/research/A10_MAINLINE_ANDROID.md`.
- [ ] (So `firmware-engineer`) DTS da placa (`sun8i-t3-k2001n.dts`) e imagem de bancada por SD (U-Boot mainline + kernel 6.12 + initramfs).
- [B] AOSP: disco (~400 GB) → SSD externo.

## G · Testes, documentação e recuperação
- [~] GitHub Actions — primeiro run verde no GitHub.
- [~] Lint como portão (baseline), versionamento e reversão (`docs/RELEASE.md`).
- [ ] (decisão do usuário) Chave de release: manter assinatura debug local (atualização sem desinstalar) ou migrar para chave própria (exige desinstalar uma vez).
- [ ] (So `code-reviewer`) Revisão completa do repositório.
- [ ] (So) Testes instrumentados no AVD API 25.

## Bloqueios
| # | Item | Tipo | Desbloqueio |
|---|---|---|---|
| H-visita | Tudo que exige a central (acima) | hardware | "central ligada" → runbook |
| E4 | AOSP | ambiente | SSD externo / máquina Linux ~400 GB |
| R1 | Gravação da ROM | segurança | Aprovação específica do Bruno (recovery sem Android segue não ensaiado) |
