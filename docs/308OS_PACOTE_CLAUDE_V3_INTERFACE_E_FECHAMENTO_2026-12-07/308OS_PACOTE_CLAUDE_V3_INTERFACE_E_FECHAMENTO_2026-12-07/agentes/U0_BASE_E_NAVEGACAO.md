# U0 — base visual e navegação

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** low; escalar a medium só por dificuldade concreta de contrato. **Tarefas:** V3-06.

## Contexto mínimo

Documento04: vocabulário, rotas, compatibilidade, medidas/contraste e gates. Ler MainActivity/SegmentBar/ThemeSpec/ThemeStore/Shortcuts/DriveMode/Ui/Palette e editor nos trechos afetados.

## Skills aplicáveis

308os-android-legacy, Graphify/rg para consumidores, Superpowers de execução/verificação, RTK; disciplina concisa/Caveman se exposto.

## Escopo de edição/ação

Exclusividade temporária dos arquivos comuns definida em02. Devolver MainActivity/Prefs ao principal antes das telas paralelas. Não criar uma segunda navegação ou renomear IDs persistidos.

## Passo a passo

1. Aplicar o vocabulário Painel/Veículo/Minhas viagens/Computador original/Mídia/Som de forma consistente.
2. Para perfil sem theme_json, padrão home/history/nav/music/trip. Para tema salvo, preservar a lista e a ordem; adicionar history às opções aceitas sem regravar JSON personalizado.
3. Garantir tabFor/ícones/editor/atalhos/retorno; manter Apps e demais funções acessíveis. Publicar tabela de rotas e aliases para U1/U2/U3.
4. Dar às novas páginas de edição a mesma proteção de DriveMode das páginas atuais. Desconhecido não é condição para liberar ajuste.
5. Corrigir a combinação padrão noturna de contraste mantendo a identidade; preservar cores explicitamente salvas. Validar fundo/alpha e estados ativos/inativos, não só a cor isolada.
6. Centralizar aplicação de fontScale nas telas alteradas, piso de toque64 dp e componentes de qualidade. Não criar testes unitários para cada string/margem; testar compatibilidade de tema, rotas e gates.

## Aceite

Temas existentes e IDs funcionam; nova navegação não esconde recursos nem contorna gates; escala/contraste compartilhados prontos para as telas.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
