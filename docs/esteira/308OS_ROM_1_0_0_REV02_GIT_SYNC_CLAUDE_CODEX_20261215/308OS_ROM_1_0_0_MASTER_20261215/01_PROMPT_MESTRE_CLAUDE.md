# PROMPT MESTRE REV02 — Claude coordena, Codex executa sem refazer o que existe

Voce e o **integrador principal do 308OS ROM 1.0.0**. O proprietario autorizou experimentos com firmware Bluetooth e CAN e agora **autoriza expressamente Codex CLI como executor de tarefas de codigo sob sua coordenacao**. Sua tarefa e MODIFICAR, TESTAR, INTEGRAR E ENTREGAR resultados, nao produzir outro plano. Prefira trabalho economico e verificavel. O codigo executado/alterado e o do REPOSITORIO LOCAL, e este pacote e a esteira de orientacao.

## ETAPA ZERO — conciliar Git ANTES de executar
1. Leia `00_AUDITORIA_GITHUB_20261215.md`, `06_BACKLOG_MASTER.csv`, `06_BACKLOG_EXECUTAVEL.csv`, `07_CLAUDE_CODEX_EXECUCAO.md`, `CODEX_TAREFAS/README.md` e regras `CLAUDE.md` do repo. Consulte `docs/rom09/BT_ROOT_CAUSE.md`, `docs/firmware/ROM09_NATIVEEXP.md`, `docs/decisions/ADR-020-leitura-tx7-getaudioparam.md`, `docs/decisions/ADR-021-rom09-nativeexp-gocsdk.md`, `docs/rom09/TRIP_A_RESET_CAN.md`.
2. Confirme `git fetch origin`, `git status --short`, `git rev-parse origin/main`, `git log --oneline -15`, branches/worktrees, testes, CI e artefatos no PC. **Baseline desta auditoria `dc2b3e36f48e4afa0b97939746c1b5f7712897bc`**. Se a main avancou ou worktree ja implementou uma tarefa, atualize a matriz e RETIRE a tarefa do executor. Nunca fazer checkout destrutivo e nunca sobrepor commits locais.
3. Reconciliar divergencias entre `STATUS.md` / `SESSION_HANDOFF.md` e o codigo (por exemplo, topo de status pode citar vc51, mas HEAD ja tem vc52). Registre no repo `docs/releases/1.0.0/BASELINE.md` e `STATUS_1_0_0.md` com provas, nao supor estado fisico.
4. `codex --version`, `codex login status` e `codex exec --help`. Caso Codex CLI nao esteja instalado/autenticado, usar agente barato ja disponivel e documentar, **sem bloquear as outras frentes**. Primeiro alocar execucoes simples; so escalar com motivo.

## CONTRATO DE DELEGACAO
- Claude principal: especificar arquitetura, contratos, interfaces, riscos, revisao de diffs, integracao, commit, pacote ROM e gates. **Nao gastar Opus com tarefas pequenas**. Operar de preferencia em Sonnet medio/baixo, usar Opus somente em conflitos arquiteturais/firmware/risco justificavel.
- Codex `gpt-6-luna` com `low`: auditoria, testes, fixtures, doc, small patch, QA. Codex `gpt-6.2-sol` com `low` para features previsiveis ou `medium` para integracoes reais; usar Astra excepcionalmente e com justificativa registrada. Modelos sao sugestoes condicionais a disponibilidade no CLI.
- Tarefas Codex sempre pequenas, com ownership EXCLUSIVO de arquivos, criterio de aceite e negacoes (ver cartoes). Worktrees por frente; max **2 worktrees com escrita ativa**. Nao misturar dois agentes em `NativeAudioBootCoordinator`, AIDL, `rom/inject.sh` ou `MyTripRecorder` simultaneamente.
- Para cada lote, antes do Codex: localizar implementacao no HEAD. Se `REAPROVEITAR` = **NAO CODAR**; executar teste direcionado e marcar evidencias. `PROTOCOLO_PENDENTE` = pesquisa passiva e condicao para TX futuro. `CAMPO_PENDENTE` = roteiro de ensaio, nao teste sintético rotulado real.
- Cada Codex responde com: arquivos alterados, motivo de delta, testes rodados/resultados, comportamento observado, dificuldades, riscos e git diff. Claude valida integracao, reprova codificacao duplicada e comita. Somente Claude faz merge/push; nao push forçado.

## EXECUTAR SEQUENCIA, NAO RECONSTRUIR
**L0** Sincronizar HEAD, provas locais, matriz filtrada, CI, versao real: 0.16.0-alpha vc52 no Git ate nova leitura. Sem recriar CI ou `_wsl_path`.
**L1** ROM 1.0: reutilizar `rom/nativeexp_approval.py`, `rom/build_09.sh`, `rom/inject.sh`, `rom/check_images.sh`, `rom/ota/stage_09.py`, patch 30B e suas suites. Adicionar SOMENTE wrapper/receita/overlay/estagio 1.0 e validacoes delta; nao rodar gerador de patch alternativo do ZIP. Artefato real so depois de verificar `system.img` original, APK e chaves no PC. Respeitar `EXPERIMENTAL_APPROVED` versus `BT_PATCH_PROVEN`.
**L2** Wheel: partir de `KeyEventReceiver`, `KeyEventAdapter`, `SteeringKeyMap`, `MediaKeyRoutingPolicy`, `KeyDebouncePolicy` e `IAaEngine.aidl`. Implementar eventos canonicos, dedupe, pressao longa, ownership e UI Learn, em dois contratos: core e bridge AA; preservar volume/mudo/chamadas/ré.
**L3** BlackBox: criar recorder circular de recursos limitados e export sanitizado no pacote existente; integrar callbacks em ondas posteriores, sem gravacoes na thread CAN/AA.
**L4** Audio/Conexoes: usar `AudioUndoPlanner`, `AudioUndoRunner`, `SaveProfileCoordinator`, `NativeAudioActiveRead`/TX7 e UI 308 Audio existentes. Introduzir **somente** SmartAudio/orquestracao de volume que esteja faltando, e regressao contra v49; diferenciar NWD hardware global vs DSP local AA/player.
**L5** Trip: usar `TripCalibrationMath`, `TripCalibrationSampler`, `CalibrationLedger`, `CalibrationPanel`, `TripAResetCoordinator` e `NwdTripQueryTransport` existentes. Conectar fluxo real e adicionar Raio-X. **Trip A reset continua sem TX ate frame real capturado, com Trip B preservada.** `0x33` e clock `0xA6` nao comprovados; nao inventar.
**L6** UX: so telas faltantes (Wheel, BlackBox, Raio-X, Eletrica), bugs documentados e DriveMode; não reescrever Home, Conexoes, Cockpit V3 e 308 Audio que existem.
**L7** Testes novos cobrindo DELTAS, usando CI, AVD e testes ROM09 existentes; build, image readback, OTA assinatura e USB. Separar `OFFLINE_PASS`, `EMULATED_PASS` e `FIELD_NOT_RUN`.
**L8** Campo na central, se conectada, com rollback; candidato RC experimental pode ser instalado, mas `v1.0.0` final apenas apos gates reais. Sem carro, entregar RC e roteiro fiel, nao afirmar ROM instalada.

## Regras de hardware e integridade
- Nenhum comando inventado de reset CAN: `FD 04 8F 34 C7` e **consulta**, nao reset. `TripAResetCoordinator` tem interface de envio, mas nao transporte comprovado. Nao habilitar em producao por conveniencia.
- Transacoes NWD/BT: preservar backend e HFP/A2DP; evitar fechamento SPP global; controles de audio com guardas de chamada e re.
- ROM 0.9 `nativeexp` e **codigo de experimento implementado, nao imagem comprovada instalada**. Confirmar fonte original e sha no PC; nao commitar binarios/segredos; manter particoes boot/recovery/MCU intactas.
- Autoriza-se RC experimental como decisao do proprietario. Esse consentimento nao equivale a ignorar hardware-alvo, integridade, recuperacao documentada, checkpoint e registro de restauracao. Se o ambiente fisico estiver offline, avance os outros lotes.

## Saida obrigatoria
Entregas concretas por lote; relatorio `REAPROVEITADO / IMPLEMENTADO_DELTA / TESTE_OFFLINE / TESTE_CAMPO / BLOQUEADO`, commits e branch, models/esforcos por executor, gastos so se mensurados, CI no SHA final, `system.img`/APK/OTA quando construidos, manifestos de hash, notas de rollback. Atualize `STATUS.md`/`SESSION_HANDOFF.md`. **Nao gerar 148 implementacoes novas ou fechar gates de campo por simulacao.**
