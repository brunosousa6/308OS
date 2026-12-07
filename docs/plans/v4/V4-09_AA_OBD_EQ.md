# V4-09 — Android Auto, OBD, EQ e condução

**JVM: 322 testes aprovados em 28 classes, sem falhas ou skips.** `:app:testEvalDebugUnitTest` selecionou `AaSuspendReasonsTest`, `CallAbortConnectTest`, `EqReferenceAndActivityTest`, `AaPresentationModeTest`, `Onda4bDriveModeTest` e `*Obd*Test`. `:aaengine:testDebugUnitTest` selecionou `SuspendReasonsTest` e `SuspendablePcmIngressTest`. Ambos rodaram offline. [Log Gradle local](../../../diagnostics/v4/a5-android.log)

| Caso | Evidência da regressão |
|---|---|
| PCM e suspensão | A máscara de chamada/ré e a entrada PCM preservam a suspensão durante troca de sessão e rebind. Remover uma razão deixa a outra ativa. A intenção local bloqueia entrada enquanto o ACK está pendente. |
| AA ao conectar | Conexão e reconexão respeitam o modo configurado. Alternar entre minimizado, dividido e tela cheia durante a sessão evita nova conexão. A ré sobrepõe o modo e a sessão é preservada. |
| EQ | `EqReferenceAndActivityTest` cobre ausência da referência e a política de atividade de áudio. O fluxo sem baseline evita escrever configuração sem referência. |
| Cancelamento Bluetooth | `CallAbortConnectTest` cobre chamada no preflight, aborto do socket e connect cujo `close` não desbloqueia a thread. A espera retorna e o transporte conserva uma única tentativa ativa. |
| Condução | Histerese, limite para considerar o carro parado e velocidade antiga/ausente preservam os bloqueios de configuração. `TripPresenterTest` também verifica motivo visível do bloqueio e permissão para minimizar. |
| Perfil OBD | `ObdP206Test` cobre `BASELINE` como padrão, `LOW_LOAD` desativado em replay e as condições para suspender o PID de velocidade quando CAN elegível está presente. O candidato mantém o perfil padrão. |

O teste Python compartilhado com V4-08 passou em 54 casos. Cenários negativos do analisador cobrem replay rotulado como campo, conexões duplicadas, amostra curta, `fallback` tardio e cauda sem dados. Os ensaios foram locais, com dados sintéticos e sem TX CAN. [Log Python local](../../../diagnostics/v4/a5-python.log)

## Evidência de campo vc27

- A conexão OBD elegível de 432,3 s **reprovou** no perfil baseline. O primeiro DATA chegou em 23,2 s (meta ≤20 s), o maior intervalo de RPM foi 79,2 s (meta ≤30 s) e houve cinco reinicializações (meta ≤1). A disponibilidade e repetibilidade do candidato seguem sem medida em campo. A evidência existente contém uma das três conexões elegíveis exigidas para julgar independência e repetibilidade. [Relatório de campo](RELATORIO_FINAL.md)
- A `MainActivity` falhou no relaunch quando o sistema tentou carregar o APK de `br.os308.shell-2`. A leitura de confirmação encontrou a instalação em `br.os308.shell-1`, com o caminho anterior ausente. O gatilho e a reprodução seguem em aberto. [Relatório de campo](RELATORIO_FINAL.md)
