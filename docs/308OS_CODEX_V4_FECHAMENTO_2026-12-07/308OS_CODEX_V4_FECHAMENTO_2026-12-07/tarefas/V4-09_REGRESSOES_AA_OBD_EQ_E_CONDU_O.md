# V4-09 - Regressoes AA/OBD/EQ e condução

**Responsavel:** agente A5. **Esforco solicitado:** MEDIUM. **Depende de:** V4-00.

## Objetivo

Conferir PCM bloqueado entre sessoes, chamada/re, AA ao conectar, EQ sem baseline, cancelamento Bluetooth, perfil OBD LOW_LOAD ainda desligado.

## Escopo e arquivos

**Escopo:** Aap/SuspendReasons/Obd/CallGuard/NwdEq/DriveMode.

**Arquivos/limites de edicao:** android/app/src/test/; android/aaengine/src/test/; android/app/src/main/ apenas se regressao reproduzida.

## Verificacao obrigatoria

SuspendReasonsTest, AaSuspendReasonsTest, CallAbortConnectTest, EqReferenceAndActivityTest, AaPresentationModeTest, Onda4bDriveModeTest.

## Criterio de aceite

Sem regressao conhecida, bloqueios de condução preservados, sem comandos fisicos ou TX CAN; OBD metas reais continuam INCONCLUSIVAS ate campo.

## Evidencia a entregar

docs/plans/v4/V4-09_AA_OBD_EQ.md.

## Protocolo de retorno do agente

Devolver: arquivos alterados e motivo, comando/testes executados (PASS/FAIL/NAO_EXECUTADO), resultado de caso negativo, limitacao, eventuais dependencias do principal e links para logs; nao criar commit. Se bloqueado, manter protecoes e devolver proposta de proximo experimento, nunca simular um PASS.
