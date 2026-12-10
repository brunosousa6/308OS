# O1/O2 | OBD-II: diagnóstico e estabilização verificável

## Estado comprovado no 308OS

Arquivos: `vehicle/Obd2VehicleProvider.java`, `BluetoothTransport.java`, `ElmSession.java`, `ObdScheduler.java`, `ObdGuard.java`, `ObdLink.java`, `GocSppGate.java`, `ObdProtocol.java`, `ObdProtocolMemory.java`; ferramentas `tools/field_timeline.py`, `tools/obd_goals.py`.

**Medição de campo vc27, 432,3 s:** primeiro DATA 23,2 s (meta 20), gap RPM 79,2 s (meta 30), cinco reinicializações (meta 1). Outra captura anterior: 3.415 transações, DATA 1.366, NO DATA 1.626, SEARCHING 65, 30 blocos longos de perda, alguns com mais de 100 s. Não é “OBD funcionando bem”; o problema existe.

**Fato decisivo:** a captura de 07/12 registrou `ATDPN = A5` **depois do primeiro DATA**: protocolo 5 do ELM (ISO 14230-4 KWP fast init) em seleção automática. Leituras `A0` logo após reset significam “automático ainda não determinado”. A antiga suposição `A6`/CAN/`ATSP6` foi explicitamente corrigida em `ELM_STABILITY_ANALYSIS.md`.

O firmware do adaptador pode ser clone ELM e não obedecer fielmente ao datasheet. `ATSTC8` nominalmente corresponde a ~800 ms no ELM genuíno, mas foi observado `NO DATA` em ~400 ms: não concluir que a ECU respondeu em 400 ms nem que o timeout foi de fato aplicado.

## Protocolo de diagnóstico por CAMADAS (solução principal)

`APP -> Bluetooth RFCOMM/SPP -> adaptador ELM -> protocolo KWP/ECU -> sinal individual -> UI`

1. **SPP**: `BluetoothSocket.connect()` termina com êxito? Uma única tentativa viva? O adaptador se desconecta em chamada/ACC? O GOC está pronto 20 s após despertar? Registrar errno/cancel/geração e origem do fechamento, sem MAC em logs públicos.
2. **ELM**: chegou prompt `>` e eco coerente? `ATZ`, `ATE0`, `ATDP[N]` são reconhecidos? Um buffer antigo após reset está contaminando a próxima resposta? Diferenciar resposta `NO DATA`, `SEARCHING`, timeout sem prompt e erro de conexão.
3. **ECU**: houve `41xx` válido de ao menos um PID? Quando foi o último DATA? O protocolo identificado só vale após DATA; `A5` pertence a uma sessão observada, não prova absoluta de todas as sessões.
4. **Agendamento**: quantas consultas por segundo, quais prioridades, como `NO DATA` muda o plano e se PIDs rápidos estão penalizados por PID desconhecido? Não trocar `ATAT`/`ATST` sem medição.
5. **Sinal**: carimbo monotônico SOMENTE na chegada de resposta daquele PID; stale/sem dado não vira 0. Sintetizado ou replay nunca vira evidência de campo.

Estado único recomendado com causa tipada:
`SPP_INDISPONIVEL`, `SPP_ABERTO_ELM_NAO_SINCRONIZADO`, `ELM_OK_ECU_SEM_DATA`, `ECU_INTERMITENTE`, `ECU_OK`, `PAUSADO_CHAMADA`, `ESPERA_GOC`, `BLOQUEIO_RECONEXAO`.
Não renomear os enums existentes se a semântica já estiver coberta; mapear para textos e logs.

## Correções OFFLINE específicas, sem “tentar protocolos no escuro”

### O1 — protocolo / parser / prompt
- Adicionar fixture `A0 -> primeiro 41xx DATA -> A5` com timestamp e encerramento de sessão; armazenar protocolo **por sessão RFCOMM** e invalidar quando a sessão morre.
- Caso negativo: `ATDPN A0` ANTES de DATA não é `protocolo 0 real`; não autorizar protocolo fixo.
- Testar `ATZ` eco residual (`ATST19`), `SEARCHING...` fragmentado, buffer sem `>`, prompt tardio. Nenhum novo comando de PID sai enquanto sessão está DESYNCHRONIZED; permitir recuperação apenas por mecanismo de sincronização com timeout.
- Não enviar consultas “para quebrar silêncio” fora do allowlist de `ObdGuard`. `04` (clear DTC), alterações de ECU, headers arbitrários etc. seguem proibidos.
- `ATSP5` é **somente hipótese futura de teste controlado**, não default. Exigir 3 sessões reais compatíveis, gate desligado, ensaio de reversão. **NUNCA ATSP6 porque o carro supostamente usa CAN.**

### O2 — recuperação de SPP e gocsdk
- Respeitar `GocSppGate` pós-ACC e período de resfriamento; serializar o connect por identificador de geração; descartar connect que voltou depois de cancelamento/chamada.
- Testar socket cujo `close()` não desbloqueia `connect()` imediatamente; nenhuma nova tentativa concorrente e UI nunca bloqueia.
- Priorizar fechamento limpo do SPP em chamada; após chamada, reavaliar GOC e estado do ACC antes de conectar.
- `BluetoothAdapter.cancelDiscovery()` é recomendação oficial antes do connect, **mas deve ser avaliada dentro da política de efeitos globais da NWD**; não adicioná-la na Eval sem teste porque pode afetar outras conexões.

### O3 — agendamento e cobertura
- Preservar `FAST={010C,010D,010B}`, `MEDIUM={010F,0104,0111}`, `SLOW` do código, orçamentos 2200/3500 ms.
- Se o PID não responde, registrar `NO DATA` sem interpretar como ausência de ECU quando há DATA recente em outro PID. Retestes espaçados para PIDs realmente não suportados, mas RPM/velocidade/ECT protegidos.
- Se CAN velocidade estiver efetivamente fresca, o experimento `can_010d_reduced` só pode ser testado sob gate experimental, com telemetria de fallback. Não desligar `010D` pelo simples fato de CarInfo não nulo.
- Avaliar, a partir de dados, `ATAT0` versus modo adaptativo genuíno; **não ativar automaticamente**. O datasheet recomenda o adaptativo em casos normais.
- Não mexer no limite das metas `obd_goals.py` para obter verde. Se o clone ELM seguir instável, comparar com segundo adaptador confiável usando o MESMO roteiro; trocar hardware é uma decisão de teste, não pressuposto.

## Critérios quantitativos já adotados no repo

`tools/obd_goals.py` é a fonte de verdade para a aprovação:
- **3 conexões RFCOMM realmente independentes**, cada uma com janela elegível >=180 s (planejar 300 s). ATZ/reinit dentro da mesma conexão não vale como “outra conexão”.
- primeiro DATA <=20 s;
- maior gap de RPM `010C` <=30 s;
- máximo de 1 reinicialização por conexão;
- taxa de DATA `010C` e `010D` >=0,5/s cada; `010B` >=0,4/s;
- gap de temperatura ECT `0105` <=15 s;
- se perfil reduzido for ensaiado futuramente: disponibilidade de velocidade >=90%, CAN/OBD fresco <=5s e fallback <=5s.
- saída 0 APROVADO, 1 REPROVADO, 2 INCONCLUSIVO, 3 FALHA_TECNICA. `--provenance campo` só se houver medição verdadeira; replay nunca é campo.

**Sem 3 conexões e comparação física, resultado = INCONCLUSIVO, mesmo com mil testes JVM.**

## Prova negativa mínima para o executor
1. Clone devolve `NO DATA` para todos e depois recebe `SEARCHING...`: nenhuma leitura falsa nem inferência de ECU ativa.
2. Fragmentação de `>`: zero comandos sobrepostos.
3. Socket preso depois de chamada: uma tentativa no máximo, sem crash nem main-thread bloqueada.
4. ACC desliga e volta: esperar GOC sem assumir imediatamente SPP pronto.
5. Um PID real envelhece enquanto outro ainda responde.
6. `A0` não promove fixed protocol, `A5` isolado não ativa `ATSP5`.
7. Um log sintético com três conexões não pode ser declarado prova de campo.
8. Reinit não cria uma nova conexão artificial para aprovar o critério de independência.
9. Falha do adaptador não quebra AA nem rádio NWD.

## Artefatos
`V6_OBD_HIPOTESES.md` com confiança C/P/N, `V6_OBD_FIXTURES.json`, log resumido por camada, saída JSON de `obd_goals`, tabela comparação vc27 versus nova candidata (se e somente se houver campo). Não usar números sintéticos como medições da ECU.

## Fundamentação
- Pesquisa interna: `docs/research/ELM_STABILITY_ANALYSIS.md`, `docs/research/ELM_TIMELINE_20261206.md`, `docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md`.
- Datasheet do fabricante ELM: https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf (capítulo “Setting Timeouts – AT ST and AT AT Commands”; protocolo automático).
- API Android: https://developer.android.com/reference/android/bluetooth/BluetoothSocket e https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices
