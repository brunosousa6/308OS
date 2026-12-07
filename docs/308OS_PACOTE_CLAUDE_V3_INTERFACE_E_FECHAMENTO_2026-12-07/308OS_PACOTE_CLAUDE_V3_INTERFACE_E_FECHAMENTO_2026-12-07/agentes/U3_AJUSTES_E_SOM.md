# U3 — Ajustes por assunto e som por fonte

**Tipo:** android-developer. **Modelo:** `sonnet`. **Esforço:** low. **Tarefas:** V3-10 e V3-11.

## Contexto mínimo

Documento04: Ajustes e som; contrato C3/EQ do documento03. Ler SettingsScreen, EqScreen, SourcePane/SourceStatus, NativeSettings, prefs e gates necessários.

## Skills aplicáveis

308os-android-legacy, Superpowers de execução/verificação, RTK, Graphify/rg para preferências/rotas.

## Escopo de edição/ação

Apresentação de Ajustes/categorias/Som/Audio Studio. Não alterar algoritmo DSP, roteamento, fila NWD, referência/restauração backend ou comandos de volante.

## Passo a passo

1. Criar categorias Aparência, Conexões, Viagens, Som, Configurações originais e Avançado. Manter destinos/perfis/backup/apps acessíveis em categorias coerentes.
2. Mover controle de preço e encerramento de viagem para categoria Viagens sem mudar chaves, valores, unidades ou escopo por perfil. Coordenar retirada da UI antiga com U1.
3. Levar protocolos, logs, calibração detalhada e seleção de backend à área avançada. Reutilizar os gates U0; cada nova rota de edição herda proteção.
4. Som mostra fonte atual, processamento do app comprovado e controle disponível. Traduzir estados reais para linguagem simples; UNKNOWN não vira ativo nem som original garantido.
5. Bluetooth/FM mostram controle da central e acesso ao painel nativo; não fazer slider DSP parecer efetivo nessa rota. Preservar Audio Studio completo, presets e A/B; bypass não zera EQ nativo.
6. Mostrar o motivo do bloqueio de ajuste nativo quando faltar referência suficiente; abrir painel original continua disponível. Preservar Hora da central (Android), sem prometer ajuste do visor superior.
7. Preparar UI-07/08/13/14, conferir preferências salvas e enviar patches de rotas para integração.

## Aceite

Funções preservadas, categorias compreensíveis, fonte/controle honestos, proteção existente mantida e nenhum novo escritor de áudio.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
