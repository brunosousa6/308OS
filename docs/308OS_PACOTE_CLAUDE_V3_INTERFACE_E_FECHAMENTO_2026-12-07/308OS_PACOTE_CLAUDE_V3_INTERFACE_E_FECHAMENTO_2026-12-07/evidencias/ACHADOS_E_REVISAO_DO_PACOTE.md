# Evidências e revisão do pacote V3

**Data:** 07/12/2026, São Paulo. **Base:** `c3c0155ec207bb8475184ba84f7733df869a63a0`.

Este registro descreve a preparação das instruções. Não é o relatório da futura implementação do Claude. As fontes pinadas e os procedimentos estão nos documentos 03, 04 e 06; o resultado do CI consultado está em `github_e_ci.json`.

## Achados que originam trabalho

| Item | Natureza da evidência | Direção definida |
|---|---|---|
| `RaiseFdTest.storePersistsRealOnly` | Leitura do teste; falha publicada na execução anterior; CI atual verde | Injetar relógio controlado e preservar igualdade exata significativa |
| Primeira atualização vc27/vc28 | Código legado não produz os campos `trip_*` exigidos pelo roteiro novo | Separar capacidades, ensaiar backup consistente anterior à instalação e documentar condição operacional restante |
| Cache CAN contínuo | Ramo `repeatLive` renova carimbos de um quadro confirmado repetido recentemente | Distinguir recepção de aquisição; não invalidar velocidade constante quando houver evidência nova confiável |
| AA entre sessões | Leitura do gate e das notas A5; janela dependente de ordenação | Contraprova determinística antes de afirmar falha; corrigir somente se o risco se materializar ou provar a barreira |
| EQ nativo sem referência | Retorno `baseline == null || ensurePersisted()` permite ajuste sem referência recuperável | Exigir referência suficiente e persistida para o efeito do comando; manter reprodução/DSP independentes |
| Interface | Leitura das Views, rotas, preferências e presenter atuais | Reduzir densidade, separar conceitos, respeitar preferência AA e preservar personalização |
| Contraste padrão | Cálculo sRGB executado sobre cores opacas do código | Ajustar texto do destaque noturno; conferir fundo/alpha e preservar cores explicitamente salvas |

Nenhum desses achados comprova uma causa única para a diferença histórica entre 92,1 km e 68 km. A leitura do app não mede aquisição real no barramento, estabilidade do adaptador OBD, áudio físico ou interação USB na central.

## Revisão cruzada das instruções

Três leituras especializadas examinaram confiabilidade/fechamento, frontend e ferramentas. As correções abaixo foram incorporadas; os autores das revisões conferiram o fechamento dos respectivos pontos, sem editar código do aplicativo.

| Ponto de revisão | Correção incorporada |
|---|---|
| Incremento de versão depois dos gates poderia invalidar a identidade ensaiada | Versão gravada antes de V3-13/14/15; V3-16 apenas verifica e arquiva; SHA de documentação separado |
| Bloqueio físico de V3-02 poderia travar a revisão e o restante do pacote | Conclusão offline com ensaio/procedimento libera a dependência de V3-14; instalação mantém estado próprio |
| Faltava captura da viagem atual completa | UI-06 cobre Minha viagem/Atual, noite, escala 1,2, parcial e retenção |
| UI-16 atribuía continuidade real de sessão a uma imagem de fixture | Aceite limitado ao motivo e modo apresentados; continuidade exige teste funcional/campo |
| Captura direta e OpenATX não resolviam o contrato dos wrappers | Rota de laboratório existente identificada; captura binária ainda a implementar e integrar; OpenATX opcional e condicionado ao canal permitido |
| `log-analyzer` recebia tarefa de executar comandos | H1 executor fixado como `test-runner`; análise de logs continua somente leitura |
| Aceite de UI-06 podia confundir encerramento manual e automático | Somente preço e regra de encerramento automático vão para Ajustes; ação manual permanece secundária na viagem |

A revisão não promete ausência de outros defeitos. O pacote exige revisão independente da implementação e das evidências reais produzidas pelo Claude.

## Limites e integridade

- Nenhum APK novo, captura nova do app, instalação de ferramenta ou teste físico foi produzido nesta preparação.
- Os testes da base foram consultados no GitHub Actions; não foram repetidos localmente por esta preparação.
- As versões de ferramentas e suas licenças foram verificadas por fontes oficiais; seu funcionamento local permanece sujeito ao piloto delimitado.
- `VALIDAR_PACOTE.py` verifica hashes, arquivos, JSON, tabelas e referências locais do pacote. Não testa o app e não certifica os procedimentos físicos.
- `SHA256SUMS.txt` detecta alteração/corrupção dos arquivos; não é uma assinatura de autenticidade.

O pacote deve ser tratado como base de execução, não como prova de que suas tarefas já foram feitas.
