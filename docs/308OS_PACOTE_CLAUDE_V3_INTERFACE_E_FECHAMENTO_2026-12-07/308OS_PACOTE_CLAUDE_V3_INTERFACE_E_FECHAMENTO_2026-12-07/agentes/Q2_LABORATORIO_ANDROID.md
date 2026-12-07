# Q2 — fixtures e validação Android API25

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** medium. **Tarefas:** V3-13; H1 executa comandos prontos quando possível.

## Contexto mínimo

Documento05, matriz10, especificação04 e runner A4 atual. Leia os contratos das telas, não todo o backend.

## Skills aplicáveis

308os-android-legacy, 308os-adb-diagnostics, Superpowers de verificação, RTK; ferramenta de UI aprovada no piloto.

## Escopo de edição/ação

Testes/instrumentação visual e fixtures isoladas. Build/runner comum por integração do principal. Nenhuma porta de injeção no launcher de campo; não executar o A4 de banco como runner visual.

## Passo a passo

1. Selecionar/criar runner visual próprio e comando explícito compatível com API25. Confirmar isolamento do pacote/dados e impedir alvo físico.
2. Renderizar as Views reais com fixtures identificadas; usar o mecanismo de teste existente ou extensão mínima revisada. Marcar SIMULADO permanentemente.
3. Capturar os 20 cenários pela rota de laboratório revisada do documento05, com escalas de tema/Android separadas e hashes reais. Confirmar a versão gravada antes do congelamento. Área AA sintética deve ser visivelmente de laboratório. O piloto OpenATX é opcional e não autoriza um canal alternativo de ADB.
4. Medir bounds, ellipsis e alvos quando possível, revisar imagens de fato, conferir contraste e sobreposições. XML sozinho não aprova Canvas/Surface.
5. Entregar achados aos autores, repetir cenários afetados e atualizar manifestos. Não trocar golden ou máscara para apagar erro.
6. Registrar limites: sem prova de USB/vídeo real, som, Bluetooth/GOC, driver NWD, toque real do vídeo ou iluminação da central.

## Aceite

20 cenários reais no Android do laboratório ou bloqueio individual explícito; nenhuma captura antiga/HTML aprovada como UI atual; runner/banco isolados.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
