# MOTOR DE COMANDOS — EXPANDIR ESCOPO SEM TRANSMITIR AS CEGAS

## Visao
O sistema PODE ganhar controles automotivos. O catalogo futuro inclui travamento/destravamento, cortesia de iluminacao, ajustes de conforto da BSI, funcoes de midia/volante via NWD e testes diagnosticos de atuadores nao criticos documentados. **Esses temas nao ficam mais fora do roadmap**. Entretanto cada implementacao tem contrato por comando; a inclusao no backlog nao equivale a liberar uso real.

## Modos e maturidade
`IDEA` (objetivo) -> `SOURCE_FOUND` (documentacao candidata) -> `REPLAY_VERIFIED` (trace real e decoder) -> `SIMULATOR_VERIFIED` (construtor de comando e testes negativos) -> `BENCH_VERIFIED` (hardware isolado) -> `PARKED_PILOT_APPROVED` (decisao humana para comando exato) -> `VEHICLE_VERIFIED` (teste acompanhado) -> `USER_ENABLED` (feature publicada com guardas). Descobertas externas sem correspondencia de modelo/versao ficam em IDEA/SOURCE_FOUND.

## Contrato por comando
`id`, `descricao`, `operacao`, `alvo` (Raise/NWD/BSI/ECU), `versao_hardware_software`, `origem_evidencia`, `protocolo`, `payload_exato`, `checksum`, `precondicoes`, `modo_execucao`, `timeout`, `resposta_esperada`, `idempotencia`, `limite_por_sessao`, `audit`, `efeito_observavel`, `reversao`, `riscos`, `status_homologacao`. Proibir API com `byte[]` livre a partir da tela. A UI mostra status e testes, nao um terminal CAN arbitrario.

## Exemplos de fronteira
- **Midia/volante**: integrar por interfaces NWD existentes e respostas confirmadas; nao enviar quadros fingindo botoes do volante sem evidencias.
- **Iluminacao de cortesia**: elegivel para pesquisa e bancada; piloto no carro apenas com comando identificado para modulo correto, veiculo estacionado, possibilidade de retornar ao estado anterior e observador.
- **Travas**: elegivel para P&D; validar origem, estado da porta e controle, risco de usuario preso/sem chave, acesso de emergencia e reversao antes de piloto; nunca automacao remota desassistida.
- **Atuadores**: somente teste nao critico do fabricante em ambiente controlado, sem acesso a movimento perigoso. Nao implementar injetor, acelerador, direcao, freios, ABS, airbag, imobilizador, partida remota ou comandos de seguranca critica.
- **Telecodificacao/gravar EEPROM**: proposta de pesquisa e analise offline permitida, execucao real requer projeto especifico, backup e autorizacao separada; nunca embutir no fluxo de cockpit.

## Gates da execucao
G0 identificacao hardware/firmware/VIN-redacted; G1 fontes/capturas compatíveis e revisadas; G2 testes de encoding/decoding com controle negativo; G3 simulador; G4 bancada; G5 checklist parado/chave/resgate/rollback/consentimento para operacao especifica; G6 campo com supervisao, log e stop; G7 revisao e flag do usuario. Reprovar qualquer passo se identidade, frame, efeitos ou rollback forem incertos. Nao bloquear tarefas offline de UI/diagnostico por um gate de carro.

## Arquitetura
`VehicleCommandCatalog` imutavel, `CommandPolicy` independente, `CommandTransport` por backend, `SimulatorTransport` padrao, `NwdRaiseTransport` dedicado sem segunda UART, `OemDiagnosticTransport` somente com adaptador explicitamente validado, `CommandAudit` com timestamps e hashes dos contratos. `EmergencyStop` de software interrompe novas TX, nao promete desfazer efeitos fisicos. Ativacao real exige build flag + permissao local explicita; nunca ativada automaticamente pelo backend.
