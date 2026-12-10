# 04 — Fechamento de CSV, preço, simulador, CMD02 e VehicleFacts

## 4.1 CSV: o que existe e o que falta

`vehicle/TripCsv.java` usa `SCHEMA=2` e possui 39 colunas terminando com `base_media_velocidade;esquema_csv`. O motor da viagem está em CALC 4, que é **versão do cálculo, não schema do CSV**. Atualizar o CSV para **schema 3**, adicionando colunas no final, preservando ordem e significado das colunas anteriores.

Novas colunas mínimas (nomes de referência para o agente):

- `motor_ligado_s`, `inicio_base`, `litros_precificados`, `custo_precificado`, `custo_parcial`, `alteracoes_preco`.
- `confianca_consumo` (`NONE/LOW/MEDIUM`, nunca "alta"), `cobertura_distancia_pct`, `calibracao_versao`, `calibracao_validada`, `fonte_combustivel_detalhada`.
- `eco_estado` e `eco_referencia_l100`: só quando possível reproduzir histórico comparável de forma determinística; caso contrário, campos vazios + documento de indisponibilidade. Jamais inventar um ECO retroativo por viagem sem baseline armazenado ou recalc reproduzível.
- `custo_conhecido_parcial_brl`, `origem_preco` e `confianca_preco` quando correspondentes a campos verificáveis.
- Datas devem seguir documentação atual (fuso local, `;`, decimal `,`, UTF-8). Campos nulos ficam vazios, sem falso zero. Escaping válido para `;`, aspas, quebras de linha. Testar 29 registros legados **com cópia/fixture, nunca no banco real**.

API: preservar `TripCsv.build(List<MyTrip>, TimeZone)` ou criar overload com contexto `CalibrationLedger`/baseline, sem quebrar chamadas existentes. Calcular confiabilidade a partir de TripStats se puder; caso contrário indicar `UNKNOWN` corretamente.

## 4.2 Preço

Atualmente `MyTripService.tripPrice()` já retorna `null` sem preço, mas `SettingsScreen` exibe `pricePerL()` que cai em `DEFAULT_PRICE=6,00`. Isso é inconsistente com o novo motor e confunde o usuário.

- Em **Configurações**, sem preço manual ou de abastecimento, exibir `Sem preço cadastrado · custos indisponíveis` e botão para configurar, não "R$ 6,00 padrão".
- Mudança de preço no meio da viagem deve usar contabilidade por tick já existente, com aviso se custo parcial. Não recalcular automaticamente viagens legadas.
- Validar ação de aumentar/diminuir o preço quando **ainda não há preço**: abrir entrada/editável, não partir do valor inventado de 6.
- Preços por combustível selecionado: só criar múltiplos se a estrutura atual já suportar com segurança; caso contrário preservar preço por litro atual e registrar backlog explícito. Não chamar mistura estimada de sensor.

## 4.3 Modo demo que finalmente demonstra

O modo "Simulado" atual da tela `TripCostScreen` retorna lista vazia de propósito. Adicionar uma camada **debug/eval-only**, explicitamente `SIMULADO`, que injete **MyTrip sintéticas em memória** com início/fechamento, litros, preços, origem, histórico de 7 dias, viagem atual e estados ECO variados.

- Fixture **somente** em `src/androidTest` / flags de laboratório sem conexão real, nunca importada no repositório persistente ou `MyTripService` de produção.
- Não habilitar um modo público capaz de forjar dados reais sem rótulo; release launcher deve distinguir claramente dados artificiais, ou não expor essa função.
- Cadastrar um caminho determinístico para **instrumented test** configurar a tela e tirar screenshots do APK real no AVD 1024×600. Se a versão atual do runner aceitar fixtures, reutilizá-lo antes de criar framework.
- Testar retornos ao modo real: não importar dados sintéticos, não alterar histórico, não persistir preço falso, não abrir uma viagem automática verdadeira pelo simulador.

## 4.4 CMD02

Construir a interface de **diagnóstico de comandos**, sem TX: listar o catálogo fechado `vehicle/command/VehicleCommandCatalog`, a maturidade, o payload conhecido (se for apropriado e sanitizado), pré-condições e por que envio real **não está habilitado**. Estados por comando: `somente simulador`, `pesquisa`, `sem transporte`, `bloqueado`, `erro` com texto explícito. Simulação de consulta `0x8F` apenas com `SimulatorTransport` e replay dos quadros reais pré-capturados. Sem ligar o `NwdTripQueryTransport`, sem mudar `RealModeGate`, flag ou wire de `requestTrio()`.

## 4.5 VehicleFacts somente leitura

A interface `vehicle/command/VehicleFacts.java` já existe. Implementar um adaptador Android somente observacional baseado em sinais já expostos pelo projeto: ACC fresca, estacionário com velocidade fresca, ré, chamada ativa, modo simulado, status Binder, identidade NWD. **UNKNOWN** quando ausente, vencido ou contraditório; nunca inferir `stationary=true` apenas porque velocidade está 0 do cache. Não criar polling novo no CAN/MCU nem mexer em transmissão.

Critérios de teste: ACC null/antigo, velocidade stale, ré, ligação BT/chamada, binder morto, simultaneidade da ré, dados simulados, diferença entre `FALSE` e `UNKNOWN` e failsafe de permissivos. Adapter não deve ser usado para “autorizar” TX real nesta rodada, apenas permitir mostrar estado técnico à tela CMD02.

## 4.6 Continuidade CAN/ECU/Raise

A pesquisa existente aponta candidatos (não comprovados neste carro): combustível CAN `0x612`/`0x161`, etanol ECU LID `0xC0` em ME749_EC5, arquitetura AEE2004. Esta rodada **não** abre esses canais. O agente técnico deve apenas organizar a fila de evidências de campo e preservar distinção entre CAN PSA bruto, FD Raise e K-line OBD, sem dizer que um ID PSA já está disponível no Android.
