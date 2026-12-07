# V4-01 | Documentação e evidências

## Escopo desta rodada

V4 é uma validação offline da candidata 0.8.0-alpha vc30. Não houve conexão ADB/IP nem acesso à central; as verificações visuais foram feitas no AVD API 25 com Eval sintético. O único registro de campo é a sessão vc27 descrita em [RELATORIO_FINAL](RELATORIO_FINAL.md), consultada como referência de risco e estado legado.

## Estado consolidado

- A3 concluiu 20 casos visuais no AVD API 25 com Eval sintético; todos os 20 foram aceitos. O relatório A3 mantém os detalhes e limites do simulador.
- A4 concluiu o ensaio fail-closed para o backup legado. Foram aprovados 25 casos no AVD API 25, 30 testes de preparação e 23 testes da política de backup no PC. A vc27 não anuncia `trip_*`; por isso o gate mantém a instalação bloqueada.
- A avaliação de campo continua limitada ao vc27. Não se inferem resultados da vc30 no veículo a partir do AVD.
- Não foram gerados artefatos novos nem alterados versão, changelog ou pacote.

## Referências

- [Inventário](V4-00_INVENTARIO.md)
- [Fixtures de Minha viagem](V4-02_MYTRIP_FIXTURES.md)
- [Ensaio de backup](V4-06_BACKUP_ENSAIO.md)
- [Runbook do gate](V4-07_GATE_RUNBOOK.md)
- [Gates locais e CI](V4-10_GATES.md)
- [Relatório final e captura de campo](RELATORIO_FINAL.md)

Capturas, APKs e logs detalhados permanecem em `diagnostics/` fora do Git; este documento registra somente resultados resumidos e limites.
