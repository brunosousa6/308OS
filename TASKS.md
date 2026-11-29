# TASKS — backlog do 308 OS

Legenda: `[x]` concluído · `[~]` parcial · `[ ]` pendente · `[B]` bloqueado · Executor: S=script, H=Haiku, So=Sonnet, O=Opus
Fase: **OFFLINE** (não conectar à central) · Atualizado: 2026-11-27

## Fase 1B · esteira offline (308_OS_FASE_1B_MODO_ESTEIRA.md) — IDs `1B-Ex`
- [~] 1B-E1 (So `toolkit-developer`) NWD/APKs: `nwd-re` com resume/timeout, catálogo `308os.nwd-catalog/1`, ELF → depois (So `reverse-engineer`) aprofundar kernel.setting/can.setting/áudio/rádio/projeção e atualizar NWD_REVERSE_ENGINEERING.md
- [~] 1B-E2 (So `toolkit-developer`) falso "OK" (etapa 5: 159/160 após queda) corrigido pela verificação por artefato; política opcional SHA-1 origem + SHA-256 local (D1 pendente); status por partição
- [x] 1B-E3 (O) matriz de componentes em HARDWARE.md/KERNEL_RESEARCH.md; host ≠ periférico USB; correção Mali-400
- [~] 1B-E4 (So `android-developer`) Digital Twin: cenário versionado, replay determinístico Python/Java com paridade, cenário no Shell
- [~] 1B-E5 (O) Android Auto: HUR 8.2 + AOA observados na coleta (ANDROID_AUTO.md, NEXT_CONNECTION §4b) — [ ] backend de projeção no Shell (após E4)
- [~] 1B-E6 AUDIO_SYSTEM.md por capacidade/fonte (O) — [ ] APK eval, lint, galeria no AVD `os308_t3` (só `adb -s emulator-NNNN`)
- [ ] 1B-E7 (So `firmware-engineer`) ciclo de laboratório com imagens artificiais; ROM_BUILD_PLAN/RECOVERY_PLAN (FEL)

## Metodologia (308OS_INSTRUCOES_CLAUDE_CODE.md)
- [x] E1 Inventário de ambiente e ferramentas de IA (O) → docs/AI_EFFICIENCY.md
- [~] E2 Ferramentas: [x] RTK hook global (exclusões de filtros com perda) · [x] Context Mode (plugin, só Claude Code) · [x] Find Skills · [x] compatibilidade validada por simulação (`tools/hook_compat.py`) — [ ] próxima sessão: `/context` com e sem Superpowers/Context Mode; confirmar MCP do Context Mode carregado
- [x] E3 8 agentes em `.claude/agents/` — modelos **confirmados pelos transcripts** (`tools/agent_models.py`): Haiku (test-runner), Sonnet (toolkit-developer, android-developer, code-reviewer)
- [x] E4 Memória: CLAUDE.md, TASKS.md, SESSION_HANDOFF.md, docs/decisions (ADR-001..005), docs/knowledge
- [x] E5 8 skills próprias (3 de metodologia + 5 da fase) — carregadas e reconhecidas pela sessão
- [x] E6 Benchmarks: bytes por comando (RTK −14% no conjunto do projeto) e tokens por modelo (docs/AI_EFFICIENCY.md)

## P1 Pesquisa (firmware, BSP, Android)
- [x] FIRMWARE_RESEARCH, FIRMWARE_CATALOG, BSP_RESEARCH, KERNEL_RESEARCH, ANDROID_COMPATIBILITY, ANDROID_UPGRADE (matriz)
- [ ] (H) Rodada 2: ler threads XDA/4PDA manualmente (o fetch automatizado recebe 403) — critério: cada entrada nova com URL, data e classificação
- [B] Download de firmwares — disco/confiança; apenas catalogar

## P2 Laboratório
- [x] `tools/setup_environment.ps1` (idempotente, relatório, digest GitHub) — apktool 3.0.3, jadx 1.5.7, 7-Zip
- [B] WSL2/OpenixCard/sunxi-tools/binwalk/dtc — elevação (opt-in `-WithWSL`); espaço deixou de ser bloqueio (77 GB livres)

## P3 Scripts da próxima conexão
- [x] Revisão completa (code-reviewer) → guarda por lista de permissões (PS/Python, `tests/guard_vectors.json`), pré-voo/retry no 07, 08 sem overclaim, redação ampliada, NEXT_CONNECTION alinhado
- [x] `scripts/10_observe_nwd.ps1`: observação NWD só com leituras da guarda (substitui `adb shell` manual)
- [ ] (decisão do usuário) Passo 5: `adb install` do APK eval na 1ª conexão (escreve na central)
- [x] Adb308.psm1, 01–09, run_diagnostics (simulate/dry-run/guarda/timeout/retry/redação/MapHash, fallback `partitions=`) — 55 testes

## P4 Toolkit
- [x] Device Manager/Inspector, Backup, Firmware Explorer + fwlib, APK inspector, nwd-re, ROM Builder (experimental), Recovery (sem flash), web UI — 27 testes
- [x] Faixa SIMULADO segue também a origem dos dados do veículo (`/api/status`: device_simulated/vehicle_simulated)

## P5 Android
- [x] Flavors `eval` (sem HOME, para o 1º teste na central) e `launcher` (HOME)
- [x] 308 OS Shell: 12 telas/painéis, dia/noite, APK eval debug 94 KB, emulador 1024×600 sem crash, PSS 53 MB
- [ ] (So `android-developer`) Imagem do emulador API 25 x86 (~1 GB, agora cabe no disco) e teste de compatibilidade
- [x] (So) Cache dos ícones play/pause e da capa no MusicCard
- [ ] (So) Testes instrumentados básicos (precisa de emulador/dispositivo)
- [x] (So) `tools/gen_bootanimation.py` → `assets/bootanimation/build/` (zip STORE, 1024×600, 24 fps; instalação PROIBIDA nesta fase) — 6 testes
- [x] Shell-first G0–G7 PASS (emulador, simulado): popup global, veículo 2D, Home com marca local, painel SIMULADO, galeria v3; PSS estável 54 MB — `docs/SHELL_FIRST_DELIVERY.md`
- [ ] (So) Esfumaçar a borda da foto (CarHero); revisar as capturas da v3 que ainda não foram vistas
- [x] `applicationId` distinto: launcher `br.os308.shell`, eval `br.os308.shell.eval` ("308 OS eval") — 2026-11-28; roteiro H5 em NEXT_CONNECTION §6
- [ ] (decisão do usuário, 2026-11-28) Integração: 308 OS como HOME (H5) com os serviços NWD por baixo; trazer para dentro o que for nosso (player local, ré/faróis/portas, volante, BT se viável); rádio e Android Auto seguem nos apps NWD/HUR com retorno ao HOME; ROM própria só com recuperação FEL/SD testada
- [x] Portas por abertura via `addDoorCallBack` tx 11/12 (ADR-007, 2026-11-28) — [ ] validar bits por porta na central (NEXT_CONNECTION §7)
- [x] Exibição BT (título/artista, chamada sem número) e rádio FM no MediaHub, só leitura (ADR-007) — [ ] validar na central
- [ ] (So) Backlog da revisão 2026-11-28: contadores `volatile ++` cosméticos (NwdCanProvider:151-160); ré forjável por broadcast sem permissão (só informativo)
- [ ] (So) Player de música local próprio (pendrive/cartão), parte da integração decidida em 2026-11-28
- [~] (So `android-developer`) ADR-008: comandos BT (tx 23), EQ (SettingFeature tx 6/31, `arm_ctrl_ic==1`), rádio (fonte 4) dentro do Shell — [ ] validar na central com o usuário ouvindo
- [~] (So `reverse-engineer`) Pedido do usuário 2026-11-29: computador de bordo e todos os dados do carro, "mesmo reconstruindo e interpretando o CAN" → NWD_REVERSE_ENGINEERING §14 + plano de captura em campo
- [~] (So `reverse-engineer`) Pedido do usuário 2026-11-29: integrar Android Auto (HUR `gb.xxy.hr`) ao Shell. Só interoperabilidade: **não** copiar o HUR nem reimplementar o protocolo/certificados do Android Auto → ANDROID_AUTO.md
- [~] Computador de bordo: **errata 2026-11-29**, a caixa provavelmente é **Raise** (TX `FD 06 A7 05 00 00 B2`), não HiWorld. O CarInfo do protocolo Raise traz rpm, temperatura do líquido, consumo inst./médio, odômetro, Trip A/B, cintos e freio de mão, e já chega ao Shell por tx 17/27 (o parser descarta ~90 campos). `TripInfo` 0x33-0x35 é só UI. → reter todos os campos do CarInfo e validar em campo com motor ligado e andando (NWD_REVERSE_ENGINEERING §14.7) (nenhum pacote remoto). Alternativas: OBD ELM327 ou modificar o app NWD (system, proibido nesta fase)
- [ ] (So) Modo "aprender" dos botões do volante (pedido do usuário 2026-11-27): ouvir `com.nwd.action.ACTION_KEY_VALUE` (só leitura), mapear código → ação do Shell, editável ao vivo; padrão `0x07` (fonte) → mudo. A NWD continua tratando a tecla em paralelo (não dá para suprimir sem alterar o app dela). Códigos observados: vol+ 0x0E, vol− 0x0F, próxima 0x05, anterior 0x11, fonte 0x07 (quadro MCU `F00601010002 00<cod><cs>`); teclas do painel: `gt9xx_ts` scanCode 302/303 = Volume_Up/Down. Falta: extras do broadcast (nome/valor da tecla)
- [ ] (central, autorização) H2 lote `system` → ÍNTEGRO; D4; H4 APK eval

## P6 Vehicle API / NWD
- [x] Contrato JSON + Java + Python, paridade testada; OBD decoder; NWD bloqueado
- [x] (So) `toolkit/obd_elm.py`: ELM327 TCP/serial/replay, lista fechada de comandos (AT de init + modo 01), 5 transcrições SIMULADO, `--obd-replay`/`--obd-host` — 24 testes; hardware não verificado
- [x] `decode` Python/Java: rejeita resposta truncada e aceita ATS0 (achado da revisão; paridade testada)
- [x] (So) Obd2VehicleProvider Java: ElmTransport/Replay/Tcp, ObdGuard (mesma lista fechada do Python, único ponto de escrita), 23 testes JVM; inativo por padrão
- [ ] (decisão do usuário) Permissão INTERNET no manifest e ponto de injeção no VehicleApi para OBD real
- [x] NwdVehicleProvider → substituído pelo provider `nwd_can` (ADR-006/007)

## P7 Consolidação
- [x] Documentação obrigatória (§14) completa · NEXT_CONNECTION.md
- [~] (So `code-reviewer`) Revisão do diff 95da252..HEAD feita (sem críticos; 1 importante e 2 menores corrigidos) — [ ] revisão completa do repositório antes da 1ª conexão

## Bloqueios de hardware
| # | Atividade | Motivo | Desbloqueio |
|---|---|---|---|
| H1 | Mapa real de partições / bootloader | central offline | NEXT_CONNECTION §2 |
| H2 | Extração dos APKs NWD | central offline | NEXT_CONNECTION §2 |
| H3 | Teste do APK no hardware | central offline | NEXT_CONNECTION §5 |
| H4 | Backup e caminho de recuperação (FEL/SD) | central offline + acesso físico | NEXT_CONNECTION §3, RECOVERY_PLAN |

## Bloqueios de ambiente/autorização
| # | Item | Ação do usuário |
|---|---|---|
| E4 | AOSP (estratégia C) | máquina Linux com ~400 GB |
