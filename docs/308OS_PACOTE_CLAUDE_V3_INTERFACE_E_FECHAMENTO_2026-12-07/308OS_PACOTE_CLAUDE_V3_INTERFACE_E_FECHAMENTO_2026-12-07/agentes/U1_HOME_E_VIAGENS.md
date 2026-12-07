# U1 — Home, Minhas viagens e Computador original

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** low; não alterar cálculos para simplificar UI. **Tarefas:** V3-07 e V3-08.

## Contexto mínimo

Documento04: Home, qualidade, viagem atual/histórico e Trip A/B. Ler HomeScreen, HistoryScreen, TripPresenter, BordoScreen e chamadas de reset/recorder somente para preservar semântica.

## Skills aplicáveis

308os-android-legacy, Superpowers de implementação/regressão/verificação, RTK, Graphify/rg para presenter.

## Escopo de edição/ação

HomeScreen, HistoryScreen, apresentação original extraída, TripPresenter e rótulos BordoScreen. Sem alteração de MyTrip/MyTripRecorder/TripRecorder, fórmulas, banco ou coleta.

## Passo a passo

1. Publicar primeiro o contrato de apresentação de origem/cobertura/atualidade para U2, reaproveitando o presenter único; não interpretar strings formatadas para descobrir qualidade.
2. Reequilibrar Home preservando foto/leão/perfil e métricas configuráveis. Minha viagem abre em um toque; histórico em no máximo dois. Qualidade relevante fica junto ao número.
3. Priorizar distância, duração e média na viagem atual; detalhes preservam litros, cobertura, retenção, fonte, custo e gráfico. Preço/regra de encerramento mudam de lugar na UI, sem mudar valor/semântica/perfil.
4. Separar apresentação do computador original Trip A/B da viagem registrada. Reutilizar leitura e estados de idade por campo; nenhuma nova fonte ou reposição fictícia.
5. Lista histórica legível, estado do armazenamento visível, posição preservada quando possível. Legado/parcial não ganham custo total; ausência não vira zero.
6. Renomear reset do percurso legado com alcance explícito; não unir a Encerrar Minha viagem nem zerar Trip A/B. Abrir tela não altera gravador.
7. Conferir mesmos valores/qualificações entre telas e exportações existentes; preparar cenários UI-01/02/05/06/09/12/17/18/19/20 para Q2.

## Aceite

Hierarquia clara, um presenter, números/qualidade coerentes, identidade preservada, nenhum efeito indevido sobre dados e histórico.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
