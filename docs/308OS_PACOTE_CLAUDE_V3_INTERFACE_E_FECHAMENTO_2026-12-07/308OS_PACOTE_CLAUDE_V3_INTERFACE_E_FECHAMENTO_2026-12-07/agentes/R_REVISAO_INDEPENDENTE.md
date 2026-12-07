# R — revisão independente

**Tipo:** code-reviewer. **Modelo:** `sonnet`. **Esforço:** medium. **Tarefas:** V3-14.

## Contexto mínimo

SHA congelado, diff, contratos1–5 do documento01, achados03, critérios04/05, matriz/manifestos e relatórios dos autores. Ler fontes afetados por necessidade.

## Skills aplicáveis

Superpowers de revisão/verificação, 308os-android-legacy, Graphify/rg, RTK; backup-validation no trecho de snapshot.

## Escopo de edição/ação

Somente leitura; nenhum autor aprova sozinho a própria mudança. Pode executar verificações dirigidas não mutáveis no escopo permitido, sem central.

## Passo a passo

1. Verificar que o código revisado é o capturado/testado. Modelo e esforço declarados precisam ter evidência ou limitação honesta.
2. Revisar a primeira atualização, cache CAN, ciclo AA e EQ por cenários, não por contagem de testes. Conferir que novos gates não aprovam ausência.
3. Abrir as capturas atuais e confrontar o caminho real das Views. Verificar temas salvos, nomes, qualidade em dois eixos, dados originais, resets distintos e DriveMode nas novas rotas.
4. Conferir que ferramentas/fixtures não entraram como acesso de teste no APK de campo; dados/assinantes/branding declarados têm prova adequada.
5. Classificar cada achado em bloqueante/importante/menor, com cenário, fonte, impacto e aceite. Autor corrige; revisor confere o delta necessário.
6. Emitir conclusão por área. Um bloqueio físico de instalação pode coexistir com software revisado offline, sem chamar instalação de aprovada.

## Aceite

Relatório independente com evidência concreta; achados importantes resolvidos ou condição bloqueante clara; nenhuma aprovação pelo relatório do autor apenas.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
