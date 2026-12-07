# V4-07 • Verificador e runbook por versão

**Gate de instalação da vc27 fechado.** O comando `gate` devolve separadamente os estados `transporte_liberado`, `capacidade_ausente`, `backup_confirmado` e `instalacao_liberada`. A resposta completa de transporte da vc27 ou vc28 sem campos `trip_*` termina com saída 1, inclusive se houver um backup de outra sessão no PC. A capacidade depende da versão instalada e da resposta do receptor correspondente. O gate não executa PREPARE, pull ou instalação.

| Resultado | Saída |
|---|---:|
| Transporte e backup nativo local confirmados | 0 |
| Transporte, identidade, capacidade ou backup insuficientes | 1 |
| Argumentos inválidos do comando | 2 |
| Resposta ilegível | 3 |
| PREPARE ou pull expirado no PC e informado ao verificador | 4 |

O orçamento da chamada PREPARE no PC é 30 s. O pull tem orçamento próprio de 120 s por arquivo para o banco pequeno e o manifesto, como ponto inicial de operação. Em caso de expiração, passar `--timed-out` para PREPARE ou `--pull-timed-out` para uma transferência de backup nativo. Um timeout do pull mantém o resultado de transporte já recebido e bloqueia a confirmação do backup, mesmo que uma cópia anterior tenha o mesmo hash.

Para a exportação nativa, o arquivo `.db` e o manifesto precisam corresponder à resposta. O verificador confere os campos `trip_*` do manifesto e recusa sidecars SQLite e intermediários `.part`. Ele abre uma cópia temporária somente para leitura e cruza tamanho, SHA-256, `integrity_check`, contagens de viagens abertas e fechadas, trechos e SHA-256 dos IDs. `trip_content_sha256` é comparado entre o manifesto e a resposta. Seu recálculo no PC exigiria reproduzir a formatação de valores `REAL` do Java, que esta rodada manteve a cargo do emissor nativo.

**Evidência offline.** `python -m unittest discover -s tests -p 'test_prepare*.py' -v` passou 30 testes, incluindo manifesto trocado com SHA do banco válido, pull interrompido com arquivo final antigo, timeout nas duas etapas, candidato de outra versão e arquivo misturado a um WAL externo. `python -m unittest discover -s tests -p 'test_backup_policy.py'` passou 23 testes. Log local do gate `diagnostics/v4_backup/test-prepare-v4.log`. O [roteiro da visita](../../testing/VISITA_0.8.X_V4.md) inclui o portão por versão e o risco de sobrescrita de metadados no retorno.
