# A1 — CAN, idade e latência

**Tipo:** android-developer. **Modelo:** sonnet. **Esforço:** medium. **Onda:** 1. **Tarefas:** P2-01/02/03. Base: SHA integrado fornecido pelo principal, comparado a `217f1d7`.

## Contrato

Leia C1/C4 e a seção A1 das instruções mestras; E01–E04 dos achados. Skills: `308os-android-legacy`, `308os-token-efficiency`, `308os-agent-orchestration`; skill exposta de depuração/regressão. Graphify query/affected só se ajudar a localizar consumidores; confirme no código.

Edite `vehicle/NwdCarMerger.java`, `NwdCanProvider.java`, `NwdTripLog.java`, `NwdTripStore.java`, `CanLatencyProbe.java`, testes e `tools/canlat_report.py`/testes Python correspondentes. Esta delegação inclui explicitamente esses dois últimos arquivos fora do escopo Android habitual. Binder/`MonoClock`/`BoardFeed`/`BoardModel`/`VehicleApi` são do principal: entregue interface/patch e aguarde cessão de arquivo, sem segundo escritor.

## Execução e aceite

1. Reproduza velocidade 80 em t1/t2/t20/t21: segundo replay após silêncio não pode virar observação nova. Cubra porta/temperatura, rebind, ordem, origem e velocidade constante com evidência nova. Não exija mudança numérica nem descarte todo o snapshot por um campo incerto.
2. Separe recepção, publicação observável, aquisição desconhecida e retenção. Sem prova nova, mostre incerteza; use OBD válido como fallback quando houver. Sem ele, retenção/parcialidade identificadas, sem quilômetros “validados” por cache.
3. Preserve os 30 s observáveis de uma linha TripInfo publicada às 10:40:05 e lida às 10:40:35. Substitua a premissa incorreta do teste de warmup por casos de backlog, hora ausente/futura, ordem, ano/fuso, salto civil e geração velha.
4. Alinhe os relógios mediante contrato; sono de 20 minutos não preserva cache fresco. Conversão civil→mono exige referência validada. Não trocar relógios de deadlines OBD por acidente.
5. Instrumente TripInfo e campos lentos, optativamente e com limite. IDs ligam a mesma amostra; distinguir parse, fim do modelo, layout e pixel. Capture descartes. Relatório precisa N/cobertura/percentis/limites, sem concluir “sem lentidão” a partir de cadência ou sem o canal lento.

Teste o caminho com sonda desligada para confirmar ausência de E/S por evento. Não aumentar polling, habilitar TX, abrir UART ou mudar o limiar de 3 s sem semântica de origem. O resultado pode ser uma incerteza corretamente exposta, não uma taxa de aquisição inventada.

## Entrega

Diff, regressões dirigidas e relatório curto com tempo/qualidade antes/depois; contrato imutável de velocidade para A2 e política de dados para A3. Não commit/push. Retorne o YAML de `02_AGENTES_E_ESFORCO.md`, diferenciando código confirmado, reprodução e campo pendente.
