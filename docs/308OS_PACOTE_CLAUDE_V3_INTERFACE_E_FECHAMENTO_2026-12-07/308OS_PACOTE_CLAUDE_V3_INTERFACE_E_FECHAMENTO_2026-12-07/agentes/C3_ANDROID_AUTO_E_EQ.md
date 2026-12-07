# C3a/C3b — suspensão entre sessões e EQ recuperável

**Tipo:** android-developer com cessão delimitada; principal integra patches fora do escopo do tipo. **Modelo:** `sonnet`. **Esforço:** medium, duas etapas sequenciais. **Tarefas:** V3-04 e V3-05.

## Contexto mínimo

Documento03 seçõesV3-04/V3-05; A5_NOTAS; AaEngineService/CommManager/SuspendablePcmIngress/EmbeddedAaProjection; NwdEqReference/Baseline/MediaControl e testes existentes.

## Skills aplicáveis

308os-android-legacy, Superpowers de depuração/regressão/verificação, Graphify/rg, RTK; NWD RE para efeitos já comprovados de EQ.

## Escopo de edição/ação

Gate/razões/gerações AA e referência/envio/restauração EQ. Não editar UI U2/U3, scheduler OBD ou AIDL/MainActivity sem reserva explícita. Entregar patches de aaengine ao principal quando o tipo não puder escrever naquele módulo.

## Passo a passo

1. C3a: controlar o atraso do callback do Shell, manter ré/chamada, encerrar sessão e iniciar transporte/PCM novo antes da reafirmação. Observar PCM aceito/descartado e ACK; máscara sozinha não basta.
2. Se a invariância falhar, corrigir o ciclo de vida da intenção de suspensão, sem depender do tempo de handshake. Se passar, mostrar a ordenação que prova a garantia. Não alegar vazamento sonoro físico sem observação.
3. Cobrir razões nas duas ordens, uma terminando, serviço/vínculo antigo, UNKNOWN/grace existente, retomada e minimizado com áudio. PREPARE_UPDATE mantém seu encerramento próprio.
4. C3b: garantir referência persistida suficiente para o efeito do ajuste nativo. Vazio/null, save falho ou cobertura incompleta sem retorno demonstrável resultam em zero envio e motivo claro.
5. Preservar instante/conteúdo da referência, não recapturar depois de alterar; restauração exige readback do escopo salvo. Não inventar valores de fábrica.
6. Disponibilizar para U3 um resultado estruturado de estado/motivo, reaproveitando contratos existentes; reprodução e DSP local/AA não são bloqueados por ausência de referência NWD.

## Aceite

Prova controlada de suspensão e retomada; sem envios nativos não recuperáveis; nenhuma duplicação de escritor; som físico e efeito no T3 continuam pendentes.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
