> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Persistencia, historico e integridade cruzada

### Estado atomico
- Perfil de audio UI+boot: transacao com ponteiro de versao + previous. Salvamento incompleto nunca vira perfil ativo no boot.
- WheelBindings: versao/fingerprint de hardware. Mapas de outra central nao ativam sozinhos.
- CalibrationLedger: fator versionado e `effectiveFromTripId`, nao reescrever viagens antigas; rollback de fator.
- TripData: cada amostra carrega `trip_id`, fonte, data e quality; reboot nao funde duas viagens; marcos ACC idempotentes.
- Blackbox: escrita limitada e integridade SHA manifest; nunca recriar evento `field` a partir de replay.
- Bateria/voltagem: origem real e periodo stale; nao transformar ausencia em zero.

### Testes combinados
Mudar perfil e reboot rapido; simular queda de SharedPreferences no meio do commit; duas acoes idempotentes; fechar viagem com TripA reset simultaneo; perder BT no meio do `onMedia` AA; fonte de tempo se move para tras; limpar historico de uma viagem sem destruir outras; restaurar backup da ROM 0.8 e migrar prefs a partir de uma copia.

### Export/migracao
Criar backup 308OS em formato schema versionado de dados do app (sem copiar perfis do Android em bruto): Viagens, AudioProfile, WheelBindings, CalibrationLedger, favoritos FM, manutencao, configs UX. Em importacao, verificar compatibilidade e hashes; backup nao e upload para Git. Testes migram vc50/51 para 1.0.0 sem quebrar trip history.
