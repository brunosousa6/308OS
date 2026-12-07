# C2a/C2b — relógio determinístico e evidência CAN

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** C2a low; depois C2b medium, em invocações registradas. **Tarefas:** V3-01 e V3-03.

## Contexto mínimo

Documento03 seçõesV3-01/V3-03; RaiseFdTest/FakeMono/NwdTripStore; NwdCarMerger, NwdCanProvider e testes; consumidores SpeedSample/BoardModel/VehicleApi/gravador/scheduler apenas pelo impacto.

## Skills aplicáveis

308os-android-legacy, 308os-token-efficiency, Superpowers de depuração/regressão, Graphify/rg, RTK; NWD RE somente se houver dúvida concreta de semântica.

## Escopo de edição/ação

Teste de relógio; merger/provedor e testes de evidência. BoardModel/BoardFeed/VehicleApi/MonoClock somente por cessão. Nenhum transporte CAN novo, TX ou ativação LOW_LOAD.

## Passo a passo

1. C2a: substituir relógio real por FakeMono no teste de restauração. Manter a igualdade exata e demonstrar o avanço da idade sem mudar o timestamp. Rodar o teste dirigido; não usar sleep, tolerância artificial ou retries.
2. C2b: reproduzir velocidade confirmada seguida de objetos idênticos a1Hz por30s. Registrar o caminho que renova at/evAt.
3. Identificar o que é aquisição observável na fonte. Mudança de equallySpeed ou speedUnit isoladamente não comprova leitura nova de instantanSpeed. Contador de callbacks locais não é sequência CAN.
4. Implementar o contrato conservador: recepção/cache sem nova evidência não renova VALID; reter com idade e usar fallback válido. Constante legítima com evidência nova continua válida. Ausência não vira zero/parado.
5. Cobrir rebind,2–4 repetições, silêncio, média/unidade, porta/temperatura, geração, fora de ordem, relógio civil e consumidores de distância/consumo.
6. Corrigir os resumos que prometiam confirmação só por mudança real de valor. Limite3s e cadência física continuam pendentes de campo.

## Aceite

Teste de relógio determinístico; cache contínuo não se passa por aquisição nova; consumo/distância/UI/fallback seguem o mesmo contrato; nenhum protocolo ou dado de campo inventado.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
