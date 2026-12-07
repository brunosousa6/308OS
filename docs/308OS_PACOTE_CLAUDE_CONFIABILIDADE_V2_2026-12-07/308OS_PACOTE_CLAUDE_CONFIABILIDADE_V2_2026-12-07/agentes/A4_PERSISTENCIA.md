# A4 — banco, atualização e retorno

**Tipo/modelo/esforço:** android-developer / sonnet / medium. **Onda:** 2, depois de C2/A3. **Tarefa:** P2-10. Skills: Android legacy, backup-validation, adb-diagnostics, token-efficiency e verificação exposta.

## Dono do armazenamento

`vehicle/SqliteTripRepository.java`, `TripDbSchema.java`, `TripRepository.java`, `MyTripService.java`, testes Android/fixtures e procedimento de backup. `PrepareUpdateReceiver` fica reservado ao principal; integrar depois de coordenar com A5. Nada de alterar transporte AA/OBD por conta própria.

## Ensaio obrigatório

1. Identificar AVD API25 e confirmar serial/emulação antes de ADB. API36 não comprova compatibilidade API25. Se faltar runtime, preparar teste e declarar o gate pendente; o restante segue.
2. Construir banco sintético compatível com vc27: fechadas, aberta, legado, segmentos e preços. Upgrade ao candidato, ler/gravar, reiniciar processo, voltar à vc27 e ao candidato. Usar APK/certificado certos quando o ensaio envolver instalação.
3. Verificar IDs/contagens, esquema/defaults, qualidade, integridade, viagem aberta e perda específica de colunas novas por REPLACE antigo. Não declarar “sem perda” porque VERSION ainda é 1.
4. Simular escrita/migração falha, somente leitura e interrupção no limite do checkpoint. Preservar acesso aos registros íntegros; distinguir erro de consulta de histórico vazio, erro de gravação de salvo. Coordenar política com A3.

## Preparação consistente

`PREPARE_UPDATE` não é sinônimo de processo parado. Contrato precisa confirmar checkpoint, fila drenada, proibição temporária de novas escritas, liberação AA/OBD e mecanismo de cancelamento/retomada. Parse de resposta por campos, não substring com ordem fixa. Recurso pendente não ganha rótulo de liberado.

Escolher snapshot disponível no API25 ou quiescência comprovada antes da cópia. Não pressupor VACUUM INTO nem sqlite3 instalado. WAL quando presente pode conter dados; SHM é reconstruível; sidecar ausente após fechamento pode ser normal. Validar restauração em ambiente descartável, nunca no único banco real.

Respeitar guarda ADB: leitura por ferramenta existente; não criar bypass para cp/touch/force-stop. Buscar exportação pelo app + pull permitido quando isso resolver. Nomear caminho físico ainda indisponível; não parar todos os testes por essa dependência. Regras do projeto permitem concluir tarefas offline autorizadas sem nova confirmação genérica.

## Aceite

Evidência de SQLite real/API25 ou bloqueio explicitado; backup corresponde a transação coerente; ensaio de retorno documenta limites; cancelar preparação não congela o app; retomada não duplica viagem. Entregar roteiro operacional com comandos conferidos, não placeholders apresentados como executados. Sem commit/push e sem central.
