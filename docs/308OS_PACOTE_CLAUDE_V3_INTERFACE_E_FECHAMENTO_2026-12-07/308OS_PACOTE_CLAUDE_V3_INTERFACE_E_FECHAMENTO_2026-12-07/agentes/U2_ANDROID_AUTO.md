# U2 — Android Auto previsível e legível

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** medium. **Tarefas:** V3-09.

## Contexto mínimo

Documento04: AA; contrato C3 do documento01. Ler AaModeController, AutoScreen, AaTripColumn, AaHomeCard e gates/callbacks necessários; C3 já entregou suspensão.

## Skills aplicáveis

308os-android-legacy, Superpowers de depuração/regressão/verificação, Graphify/rg, RTK.

## Escopo de edição/ação

Controlador de modo e telas/cartões AA. MainActivity/Prefs por integração. Não alterar negociação do protocolo, resolução, transporte, crop/fit ou gate PCM para obter aparência.

## Passo a passo

1. Fazer a conexão manual respeitar Ao conectar, como a automática. Abrir/Dividir são ações explícitas; Agora não altera a preferência da próxima sessão.
2. Preservar estratégia antes do handshake. Mudar apresentação não chama disconnect/connect; minimizar mantém áudio/sessão; desconectar encerra. Recusa por ré/chamada mantém modo real e mostra motivo legível.
3. Simplificar tela de conexão: estado/telefone, ações e duas escolhas curtas Agora/Ao conectar. Backends e notas técnicas vão para Avançado, sem mudar seleção salva.
4. Coluna65/35: três métricas prioritárias por conteúdo, seletor amplo, Inverter no cabeçalho, Expandir/Minimizar no rodapé, qualidade em área legível. Preservar aa_tc_view salvo e rótulo real de origem.
5. Botões FULL com alvos reais64 dp ou maiores, contraste estável e eventos consumidos pelo Shell; fora dos alvos, AA continua recebendo toque. Não inventar que uma fixture prova coordenadas reais do vídeo.
6. Reusar o presenter U1 e a escala U0. Cobrir preferências/manual/auto, Agora, retorno, inversão, bloqueios e ausência de sessão. Preparar UI-03/04/10/11/15/16.

## Aceite

Comandos previsíveis, estado real/pref separados, layout legível, nenhuma reconexão por mudança de modo e nenhum gate de suspensão enfraquecido.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
