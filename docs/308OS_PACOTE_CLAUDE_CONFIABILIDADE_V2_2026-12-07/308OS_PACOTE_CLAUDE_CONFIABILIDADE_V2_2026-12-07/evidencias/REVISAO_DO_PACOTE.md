# Revisão independente das instruções

Em 07/12/2026, três revisores que haviam examinado separadamente CAN/NWD, OBD e AA/áudio conferiram as instruções mestras, configuração de agentes e classificação de evidências. Depois revisaram os trechos correspondentes do roteiro de visita e dos briefs. Esta é revisão do **pacote de instruções**, não aprovação de um novo APK.

## Ajustes incorporados

| Frente | Risco encontrado | Ajuste feito |
|---|---|---|
| AA/atualização | Preservar USB/TLS durante pausa poderia ser aplicado indevidamente a PREPARE_UPDATE | Ré/chamada preservam transporte; atualização conclui gravações e libera recursos e bloqueia reconexões |
| Prova JVM | Texto podia sugerir relógio Android real | Registrado relógio controlado, classes reais e motor/callbacks falsos |
| OBD | Perfil com 010D reduzido poderia continuar avaliado pela taxa antiga incondicional | Metas por perfil/janela, disponibilidade da velocidade e fallback separados |
| Metas | Falta de suficiência explícita ou ausência de DATA mascarada como amostra insuficiente | Critérios definidos antes; janela completa com PID obrigatório sem DATA reprova |
| CAN/tempo | Proibição literal de misturar clocks parecia proibir a conversão necessária | Conversão permitida com par de referência validado; subtração indevida continua proibida |
| CAN/constância | Correção de replay poderia rejeitar velocidade constante realmente renovada | Caso de nova evidência com mesmo valor obrigatório; não descartar snapshot inteiro |
| CAN/laboratório | “Sem TX em produção” poderia ser interpretado como TX permitido em flavor experimental | Nenhum transporte real em qualquer variante antes de aprovação; só fake |
| NWD/painel | Entrega do agente parecia prometer identificação física offline | Destinos/evidências verificados; tela superior pendente quando necessária |
| Áudio/visita | A/B de DSP em FM/BT nativos pressupunha processamento não demonstrado | DSP testado em AA/player próprio; fonte nativa usa controles comprovados e teste de não concorrência |
| Papéis | H0/RE/H1 poderiam receber tarefas fora das ferramentas previstas | Principal/test-runner executam inventário; A6a RE e A6b Android sequenciais; principal escreve fechamento |

As recomendações materiais foram incorporadas antes de gerar o ZIP. Os revisores de CAN e OBD não encontraram novos problemas importantes na segunda leitura; o ajuste de áudio da segunda leitura foi aplicado explicitamente. Não se inferiu modelo ou esforço interno dos revisores. A tabela Opus/Sonnet/Haiku do pacote é a proposta para a execução futura no Claude.

## Limites preservados

Não houve teste na central, build completo novo, ensaio SQLite/API25 nem acesso aos APKs privados. A revisão não atribui causa física definitiva à divergência de distância, instabilidade OBD, som ou atraso NWD. Essas questões têm medições e critérios próprios no roteiro.
