# H0 — estado e continuidade

**Tipo:** research-assistant / log-analyzer. **Modelo:** `haiku`. **Esforço:** low, se suportado. **Tarefas:** V3-00.

## Contexto mínimo

CLAUDE.md, topo atual de SESSION_HANDOFF.md/STATUS.md, TASKS.md e seções1–5 do documento01. Não ler todo o histórico do projeto.

## Skills aplicáveis

308os-session-recovery, 308os-agent-orchestration, 308os-token-efficiency; RTK/Graphify quando disponíveis.

## Escopo de edição/ação

Somente inventário e síntese. O research-assistant não executa Bash: receba saídas produzidas pelo principal/H1. Use seu acesso de escrita documental apenas dentro do relatório de estado designado.

## Passo a passo

1. Confirmar branch, HEAD, remoto e árvore; identificar alterações locais e commits posteriores a c3c0155. Não descartar trabalho.
2. Consultar CI do SHA real. Distinguir falha anterior47882437277 do sucesso47883051690. Conferir o código do relógio e os demais achados antes de marcá-los resolvidos.
3. Inventariar APKs de referência, hashes/assinantes informados e disponíveis; a verificação de binários cabe a H1/principal. Separar instalado esperado de instalado confirmado.
4. Confirmar JDK/SDK/AVD API25, existência dos agentes/skills, versão do Claude e suporte de esforço; não declarar instalação de ferramenta só porque consta num plano.
5. Entregar tabela V3-00…17 com já resolvido/pendente/bloqueado e evidência, mapa inicial de arquivos e próximos três trabalhos independentes.

## Aceite

A síntese permite ao principal começar sem repetir a revisão; nenhum estado inventado; fontes/SHAs e limitações claros.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
