# A3 — viagens, consumo e histórico

**Tipo/modelo/esforço:** android-developer / sonnet / medium. **Onda:** 1; acabamento sequencial na 3 se necessário. **Tarefas:** P2-07/08/09. Leia C1/C2, seção A3, E09–E11 e o harness TripAudit.

Skills: Android legacy, token-efficiency, orchestration e regressão/depuração expostas. Use código local e `TRIP_AB_DELTA.md`; não procure uma fórmula universal que esconda as limitações das fontes atuais.

## Arquivos

`vehicle/MyTrip.java`, `MyTripRecorder.java`, `TripEstimator.java`, `TripRaiseDelta.java`, `TripCsv.java`, `TripSummaries.java`; `widget/TripPresenter.java`; `screens/HistoryScreen.java`; testes correspondentes. Schema/repositório/serviço são A4. Alterações Home/AA/BoardModel são patches para o principal ou cessão exclusiva posterior. Entregue a A4 os campos/política antes de ela editar armazenamento.

## Trabalho exato

1. Transformar os probes em regressões: 5% de tempo sem combustível continua parcial; legado com tempo desconhecido não confirma custo; resumos preservam essa incerteza. Separe média parcial útil de viagem completa. Não extrapolar litros faltantes.
2. Cálculo agregado usa soma da distância coberta/soma dos litros correspondentes. Reconciliar Raise/OBD sem duplicar cobertura, distância ou litros. Documentar origem derivada dos acumuladores, quantização/reset e parâmetros estimados. Não recalibrar VE por palpite nem reescrever passado sem dados brutos.
3. Aplicar a mesma apresentação às telas. Distância registrada e retenção são distintas; média principal usa a distância principal. Exemplo 10 km +2 km retidos/1 h deve explicar os dois números. Nota de retenção existe mesmo sem combustível e quando velocidade retida é zero.
4. CSV preserva significado das colunas antigas e acrescenta metadados no final. Documentar esquema/versão, vazios versus zero, vírgula decimal, fuso, escapes, retenção/lacunas, método e base da média. Não encher a Home de detalhes de diagnóstico.
5. Reproduzir a possível diferença de janela em `IDLE_TIMEOUT`: cortar duração parada não pode deixar litros/tempo de combustível da cauda como se fossem da mesma viagem. Corrigir se confirmado; não tratar suspeita como reprodução pronta.
6. Testar relógio civil alterado, perda de velocidade, ACC falso com movimento, retomada planejada, reboot, checkpoint incompleto, escrita falha e fechamento pendente. Distinguir boot de reinício do processo sem depender apenas de elapsed numericamente parecido. Parada de 600 s usa ticks reais do modelo quando o objetivo é cobertura da parada.

## Aceite e entrega

Trip A/B e Minha viagem continuam independentes. Registros não duplicam ID; tempo/litros têm a mesma janela; retenção não desaparece em retomada; custo/qualidade não mudam de sentido entre UI/CSV/resumos. Entregar contrato de persistência para A4, diffs/testes e limites. Sem banco real do usuário, commit/push ou validação física declarada.
