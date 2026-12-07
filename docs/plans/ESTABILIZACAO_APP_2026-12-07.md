# Estabilização do app — acompanhamento (pacote 2026-12-07)

Documento único de acompanhamento do pacote `docs/308OS_PACOTE_CLAUDE_2026-12-07/` (SHA256SUMS conferido: 7/7 OK).
Estados permitidos: não iniciado · em execução · corrigido e testado offline · pendente de campo · validado em campo · bloqueado por decisão específica.

## 1. Referência de comparação (STAB-00)

| Item | Valor | Classe |
|---|---|---|
| Branch / HEAD no início | `main` / `1f1526e54c1cdad97fee5f6414c7f965f618d9eb` = base revisada (nenhum commit posterior) | confirmado |
| Árvore de trabalho no início | limpa, exceto o próprio pacote (não versionado) | confirmado |
| Versão no código | 0.6.6-alpha, versionCode 27 (`android/version.properties`) | confirmado |
| Versão instalada (última evidência) | 0.6.6-alpha vc 27, instalada 07/12 08:18 segundo `STATUS.md` l.97-98 / `SESSION_HANDOFF.md` 08:20 | provável (registro textual; o `RESULTADOS.md` de campo só documenta a 0.6.2; confirmar com `dumpsys package` na visita) |
| APK instalado | `backups/apk/27_launcher_50171e1f71b2.apk` SHA-256 `50171e1f71b2caff9bc3f6ca4a6fef53d3100b13690836192a4adf70e440c02b` | hash recalculado nesta sessão |
| APK de retorno com marca | `backups/apk/23_launcher_brand_17c90f94e729.apk` SHA-256 `17c90f94e729e009993fc4e48112d4cbed28ba870b909090a5731bed32599edc` | hash recalculado |
| Assinatura | 27 e 23-brand: mesmo certificado, SHA-256 `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681` (apksigner 36.0.0; só esquema v2) | confirmado |
| Schema do histórico | `TripDbSchema.VERSION = 1` (`mytrips.db`, WAL) | confirmado no código |
| Protocolo OBD | auto (`ATSP0`), `obd_fixed_proto` desligado; ATDPN observado `A5` em 1/3 conexões | confirmado 1/3 |
| DSP / mídia / AA | DSP próprio com bypass na config intocada do AA; AA padrão Minimizado, Dividido 65%, Tela cheia | registro do handoff 06/12 |

### Evidências por classe
- **Reais (campo 07/12, 0.6.2 → 0.6.6):** `mcu_state=1` com motor ligado; 1º DATA ≈17 s após o start do processo; ok/partial alternando 5–20 s em movimento, 1 reinit; ATDPN `A5`; AA reconecta USB em 5 s, áudio 187 kB/s sem descontinuidade; `mytrips.db` gravando; distância "trip local" 92,1 km × Trip A 68 km com Raise vencido há 1 min (causa não determinada).
- **Simuladas:** emulador web da UI (`tools/ui_emulator/`), fixtures JVM. Não valem como campo.
- **Inferências (código):** rejuvenescimento de idade CAN por callback de outro campo; cobertura de combustível 100% com combustível desconhecido em parada (ver DATA-01/TRIP-01).
- **Pendências físicas:** ACC→1º DATA, chamada com OBD (C-00b), AA aberto/dividido, km/L × Trip A, 2 conexões A5 adicionais.

### Já corrigido antes deste pacote (não refazer)
- `07e012c` (0.6.3): Trip A/média vencidas do carro não são trocadas pela viagem local estimada.
- `26c7f72`: UNABLE TO CONNECT logo após DATA recente reprova em 2 s.
- `1f1526e` (0.6.6): Home como no emulador; viagem sobrevive à atualização do app.
- Hipótese A6/`ATSP6` em `docs/research/ELM_STABILITY_ANALYSIS.md`: marcada como superada (correção datada).

## 2. Sessão, modelos e ferramentas
- Claude Code 2.1.337. Principal: Opus 5.5 (`claude-opus-5-5`). Subagentes via Agent com `model` e `effort` explícitos na invocação (parâmetro suportado nesta instalação); definições `.claude/agents/*.md` declaram `model` (sem `effort`). Conferência pós-execução: `python tools/agent_models.py --session <id>`.
- Skills expostas: 308os-* (session-recovery, agent-orchestration, token-efficiency, android-legacy, nwd-reverse-engineering, adb-diagnostics, backup-validation), Superpowers. RTK e Context Mode ativos por hook. Caveman não exposto → concisão própria. Graphify disponível (binário local).

## 3. Donos de arquivo (Onda B)
| Dono | Arquivos |
|---|---|
| Agente T (android-developer, Sonnet médio, worktree) — DATA-01 → TRIP-01 | `vehicle/` NwdCarMerger, NwdCanProvider, BoardModel, NwdTripStore, Raise*, TripEstimator, BoardFeed, MyTrip*, TripSegment, TripRaiseDelta, SqliteTripRepository, TripDbSchema + testes |
| Agente M (android-developer, Sonnet médio, worktree) — AUDIO-01 → MEDIA-01 | `media/`, `screens/EqScreen`, `screens/audio/`, `projection/`, `vehicle/CallMonitor`, `:aaengine`, `:audiodsp` |
| Agente R (reverse-engineer, Sonnet médio, só docs) — NATIVE-01/CAN-01/CAN-02 | `docs/research/NATIVE01_*`, `CAN01_*`, `docs/decisions/ADR-018-*` |
| Principal | `MainActivity`, `core/Prefs`, `core/Apps`, `widget/`, `screens/` restantes, documentos de estado, integração e release |

Restrição de retorno comunicada ao agente T: migração aditiva sem subir `TripDbSchema.VERSION` (a vc 27 não abre um banco de versão maior: `onDowngrade` lança exceção).

## 4. Frentes (fechamento offline 2026-12-07 tarde)
| ID | Estado | Nota |
|---|---|---|
| STAB-00 | corrigido e testado offline | este documento |
| DATA-01 | corrigido e testado offline · pendente de campo | limite 3 s a calibrar |
| TRIP-01 | corrigido e testado offline · pendente de campo | migração no aparelho não verificada |
| UI-01 | corrigido e testado offline · pendente de campo | TripPresenter único |
| NATIVE-01 | corrigido e testado offline · pendente de campo | "tela superior" só fisicamente |
| AUDIO-01 | corrigido e testado offline · pendente de campo | A/B sonoro |
| MEDIA-01 | corrigido e testado offline · pendente de campo | mapa do volante vazio até captura |
| CAN-01 | instrumentado; causa indeterminada · pendente de campo | sonda `canlat.on` |
| CAN-02 | bloqueado por decisão específica | ADR-018 proposta |
| OBD-01 | corrigido e testado offline · medido, ainda experimental | baseline 07/12 reprova metas |
| AA-01 | corrigido e testado offline · pendente de campo | mesma sessão USB |
| RELEASE-01 | corrigido e testado offline | 0.7.0 vc 28, `6ba7db5`, gates verdes; não instalado |

Commits: e8ca967 (NATIVE-01/STAB-00), 7bb8705 (OBD-01), 265b864 (DATA/TRIP), 1490ead (AUDIO/MEDIA), 7dae7f1 (CAN-01), 0abc73c (UI/AA), correções da revisão, 6ba7db5 (release).
