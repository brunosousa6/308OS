> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente B — Wheel Control end-to-end
MODEL Sonnet high, WORKTREE worktrees/rom100-wheel. OWNER `android/app/.../keys`, `media/MediaSourcePolicy`, `media/MediaCommandRouter` mediante contrato, `android/aaengine/.../CommManager.kt`, `KeyDebouncePolicy.kt`, AIDL, wrappers AA. EXCLUSIVE LOCK nos arquivos AA do agente C/F.

**Entregas:** normalizador de eventos, roteador unico por fonte, AIDL append-only de identidade, testes de duas teclas rapidas vs duplicacoes entre rotas, pagina Wheel, wizard e telemetria.

1. Confirmar no codigo e captures: NWD `ACTION_KEY_VALUE` byte tipo2, 5/6/7; NWD filtra 100ms; `KeyEventAdapter` 350; AA `KeyDebouncePolicy` 600 fallback. Documentar caminhos end-to-end com log de `dispatch` e `MediaCommandRouter.lastRoute`.
2. Criar tipos puros `WheelRawEvent`, `WheelCanonicalEvent`, `WheelContext`, `WheelDecision`. Etiquetar origem `NWD_BROADCAST`, `ANDROID_KEY`, `MCU_NATIVE`; fase `UNKNOWN`, `DOWN`, `UP`, `LONG` apenas se origem suporte. Tempo monotonic e identity com provenance; **nao inventar PRESS_ID como se viesse do firmware**.
3. Roteamento: chamada/re conservam controle NWD, radio/BT NWD sem reenvio; AA recebeu? consultar `MediaSourcePolicy`, `MediaKeyRoutingPolicy` e A2DP role; nao presumir NWD 'already handled' sem prova. LOCAL player usa MediaSession unico. Campo de conflito no BlackBox.
4. Alterar AA interface append-only e `EngineState.PROTOCOL_VERSION` (existe 7 no baseline). `sendWheelKey(int code,long gestureId,long monotonicMs)` com bridge old sendKey preserved. `AaEngineService` checa state/suspend. `CommManager` envia com identity positiva unica, sem 600ms fallback; quando a entrega e da rota local sem identity manter comportamento anterior. Integrar `KeyDebouncePolicy` em apenas um ponto logico, nao duplicar guarda no Shell.
5. Aprender: captura bruta, duas toques rapidos, toque longo, efeito OEM manual, botao mapear, persistencia versionada. VOL+/VOL-/MUTE/PHONE em via NWD. Widget 1024x600 navegavel com toque e DriveMode.
6. Testar com eventos sintéticos 100, 150, 250, 600ms; fontes AA FM BT e sessao paused; duplicata de mesma identity; AA reconectando; call/re; perda de broadcast; cross origin. Prova em campo em TESTES matriz.

**DONT:** `sendBroadcast(ACTION_KEY_VALUE)` (pode virar POWER); desativar receptor OEM sem analise; usar gesto LONG sem campo ou KEY_UP inexistente; mapear tabela da NWD de outra variante; usar sleeps no main.
