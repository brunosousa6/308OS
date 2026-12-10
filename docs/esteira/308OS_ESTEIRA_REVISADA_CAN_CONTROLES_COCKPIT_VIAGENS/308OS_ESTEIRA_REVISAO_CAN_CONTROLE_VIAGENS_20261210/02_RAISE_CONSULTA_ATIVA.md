# Frente RAISE-ACT — do log passivo à consulta ativa controlada

**Objetivo de produto:** o 308 OS consulta diretamente a **caixa Raise por intermédio do serviço CAN da NWD**, obtém Trip A/Trip B/autonomia quando solicitado pelo motorista e exibe proveniência, frescor, confiança e erro. Não precisa abrir Info Car original para atualizar os números. Esta etapa **não** é acesso bruto ao CAN PSA, nem implica leitura do tanque/mistura.

## 1. Evidência já existente — não gastar nova pesquisa para provar os bytes

`docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md`, §1.2 e §1.5:

| Comando de informação | ID do item | Quadro transmitido pela NWD | Array que o Binder tx5 RECEBE |
|---|---|---|---|
| Trip instantâneo / autonomia | 0x33 | `FD 04 8F 33 C6` | `FD 04 8F 33 00` |
| Trip A | 0x34 | `FD 04 8F 34 C7` | `FD 04 8F 34 00` |
| Trip B | 0x35 | `FD 04 8F 35 C8` | `FD 04 8F 35 00` |

**Crítico:** o `ICanRemote4OuterFeature` transact **5** chama `doCheckSumAndWriteData2Uart4CanBox(byte[])`. No APK NWD analisado (`sha256 351d63fc...`), `RaiseCanProtocalFD.calCheckSumAndWrite` **reescreve o último byte** do array. Se enviar **4 bytes** (sem quinto reservado), o método destruirá o dado `0x33/34/35` e produzirá quadro inválido. Construa sempre **5 bytes**, checksum previsto conferido pela implementação e `NwdQueryGuard`, e confirme na captura. Em testes não enviar nada ao hardware; porta de transmissão mockada.

A NWD é **dona única** de `/dev/ttyS4` em 38400 bit/s. Transmitir via seu Binder preserva FIFO/ACK que a NWD já usa. Não abrir UART em segundo processo. **Binder return** não prova escrita, a mensagem `nwdapp_UartCommunication` prova enfileiramento, e **RX válido** no log após TX é a melhor evidência disponível de entrega — ainda correlação temporal, não uma confirmação de transação com ID.

## 2. Execução em ordem

### R01 — Emenda de ADR aprovada sob escopo

Revisar `ADR-018`, registrar autorização expressa do usuário (10/12, consultas informativas), por que o caminho é diferente de escrita de controle, limites e rollback. A API `VehicleProvider` mantém leitura. `NwdTxGuard` continua recusando transação 5; a **exceção é separada**, nunca `NwdTxGuard.ALLOWED += 5`. Não transformar a emenda em liberação para qualquer outro endereço/PID. Contrato em `modelos/RAISE_ACTIVE_CONTRACT.json`.

### R02 — Codificador e guarda puros (sem Android)

Implementar, por exemplo, `RaiseTripQueryFrames` e `NwdQueryGuard` em `vehicle/`:

- Tabela estática imutável de três consultas, IDs 0x33/34/35; nenhuma função pública `sendRaw`, `byte[] payload` ou `String command`.
- `TripQuery.requestTrio()` como operação normal; para primeiro ensaio criar caminho de diagnóstico **interno e build/flag restrita** que possa ensaiar UM quadro, nunca exposto em API genérica e removível após homologação.
- Validar pacote FD, tamanho exatamente 5, prefixo, tipo, byte reservado e checksum esperado. Rejeitar 0x38, 0x7D, `0x8E`, zeros, buffers concatenados, `null` e comprimento inválido.
- Controle de uma consulta em voo, sem múltiplos chamadores simultâneos; limite **≤3 quadros em qualquer janela de 10 s** (o trio ocupa o orçamento), bloqueio de chamadas repetidas. **Não criar polling automático na v1**.
- Timeout inicial de até 1 s, backoff progressivo 10/30/60 s sem nova tentativa automática agressiva; após 3 falhas parar até reativação pelo usuário. Kill switch local.
- Comandos acima só quando: serviço NWD com identidade e versão do APK conferidas, Binder conectado, ACC fresco e ligado, carro parado no primeiro piloto, sem ré/chamada, modo real (nunca SIMULADO), observador de RX funcional. **Desconhecido é bloqueado** para esses estados, mas exibir motivo concreto no 308 OS.

### R03 — Transporte Android por Binder, independente do Link de callbacks

Implementar adaptador `NwdTripQueryTransport` que **reutilize** a referência ao `CanService` ou se vincule ao **mesmo serviço NWD**, sem iniciar serviço extra e sem abrir UART. O `NwdCanBinderLink.call` atual escreve Binder token + callback, portanto **NÃO pode ser reaproveitado** para tx5: ali o payload esperado é **byte[]**, não callback Binder. Criar serialização `Parcel` correta segundo decompilado Stub/Proxy do APK, com `writeInterfaceToken` + `writeByteArray` e `readException` quando aplicável, mas validar com testes de Parcel/AVD antes do carro. Não publicar Binder genérico do processo em broadcast/exported service.

Associar `DeathRecipient`: morte do serviço desativa operação pendente e impede pedidos até reconexão. Enfileiramento/NWD retorna pode falhar silenciosamente: o app **nunca** apresentar sucesso com base só no retorno do transact.

### R04 — Recepção, qualidade e medição

- Reutilizar `NwdTripFrame`, `NwdTripLog`, `NwdTripStore`, `RaiseTrip`, `RaiseConfidence`.
- Receber apenas quadros com checksum/comprimento corretos; comparar timestamp **monotônico** de RX à janela da solicitação. Os tipos 0x33 e 0x35 não foram vistos espontâneos na amostra, mas também não trazem request ID: registrar `TEMPORAL_ASSOCIATION`. Tipo 0x34 é `AMBIGUOUS` pois pode ser espontâneo.
- Manter `MISSING`, `STALE`, `LIVE`, `SIMULATED`, `ESTIMATED`; quadro sentinela `0xFFFF`/`0x1999` não é dado legítimo. Nenhum campo ausente vira 0, nem vira combustível estimado.
- Painel avançado: hora último TX, status da solicitação, último RX por tipo, latência aparente, timeout, nº de quadros rejeitados, razão de recusa, estado `canapp_debug` e `READ_LOGS`. Um app com `canapp_debug=0` talvez não consiga receber RX via logcat: mostrar `SEM_RX_OBSERVAVEL`, não `CAIXA_NAO_RESPONDEU`.
- Criar replay dos 21 quadros reais de 06/12 e negativos de mutação; registrar latência e distribuição sem depender do carro.

### R05 — Limitação de log vendor: plano de médio prazo

`canapp_debug=1` é lido pelo processo `com.nwd.can.setting` na inicialização, e `CanLog.print` pode gravar logcat, ALog e contribuir para upload de logs do fornecedor. **Nunca ligar depuração em produção sem controlar rede/retencão.** Primeiro ensaio com o usuário, central sem rede e coleta temporária; guardar arquivos privados fora do Git e desligar depois. Pesquisar, como trilha técnica separada, **ponte de RX dentro do processo NWD** ou proxy compatível que não dependa de logcat; hoje não há Binder público com `TripInfo` e o APK de `carconfig` usa assinatura NWD. Não prometer integração completa via troca simples de `/system`.

### R06 — Ativação gradual, não bloqueio eterno

1. OFFLINE: codificador, transporte, UX e testes com fake Binder.
2. AVD: nenhuma escrita real; confirmar crashes, Parcel, lifecycle e kill switch.
3. CAMPO supervisionado, carro parado: testar **um 0x33** em modo interno (ou um quadro da tabela escolhido pela engenharia), verificar **TX exato e RX válido**; abortar qualquer anomalia. Depois um trio, com limite de taxa.
4. Após 3 testes válidos e regressões de rádio/ré/chamada/OBD, habilitar botão manual `Atualizar Info Car` com trilha de auditoria. Periodicidade automática futura precisa de medição real e nova pequena emenda: não autorizar 1 Hz às cegas.

## 3. Testes mínimos (hard gate)

- `NwdTxGuardTest` **não altera** os códigos permitidos: somente 11/12/17/18/27/28.
- Negativos `NwdQueryGuardTest`: todos códigos distintos, payloads alterados, frames truncados, concatenação, sessão simulada, serviço morto, ACC desconhecido, ré, telefone, leitor sem RX, 3 tentativas em 10 s, timeouts, corrida multi-thread.
- Parcel `transact(5)` fake recebe `FD 04 8F <33|34|35> 00`, simula checksum da NWD e valida `FD048F33C6/34C7/35C8`; código deve reconhecer retorno do Binder distinto de RX.
- `RaiseTripFrame` 21 quadros reais; tx+rx atrasado, RX espontâneo 0x34, checksums incorretos, tempo fora da janela e relançamento de app.
- Verificação estática de que `:aaengine`, `:audiodsp`, portas, MCU, NWD vendor APK, UART e controles automotivos não mudaram.

**Entrega:** `docs/research/RAISE_ACTIVE_RESULT.md` + testes JVM + tela diagnóstico + estado PENDENTE_CAMPO ou APROVADO_CAMPO, jamais `PASSOU_CARRO` a partir de AVD.
