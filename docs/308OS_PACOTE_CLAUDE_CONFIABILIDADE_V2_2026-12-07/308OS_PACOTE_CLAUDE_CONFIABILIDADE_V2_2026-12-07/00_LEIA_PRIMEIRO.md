# 308 OS — pacote 2 de confiabilidade do app

**Data:** 07/12/2026, horário de São Paulo. **Base examinada:** `217f1d7076547bdbd39627090b6eeed24275be79`. **Destino:** Claude Code, no repositório `brunosousa6/308OS`.

## Direção

Continuar no app. A 0.7.0 é uma referência de comparação, ainda sem teste físico. A nova revisão encontrou defeitos e lacunas verificáveis sem o carro; eles precisam ser tratados antes de chamar a estabilização de encerrada. O objetivo é chegar à próxima visita com um candidato revisado, um histórico que não exagere sua qualidade e instrumentos que não aprovem medições incompletas.

O pacote anterior continua sendo a base funcional. Este pacote acrescenta a próxima etapa; não manda refazer o que já funciona. Não instala APK na central, não muda ROM e não autoriza envio CAN `0x8F`.

## Como usar

1. Extraia este ZIP uma única vez. Ele tem uma única pasta raiz.
2. Abra o Claude Code na cópia de trabalho habitual de `308OS`.
3. Entregue a pasta e cole o conteúdo de [PROMPT_INICIAL.txt](PROMPT_INICIAL.txt).
4. O Claude lê o estado atual, compara com a base deste pacote e executa as ondas. Se o repositório avançou, preserva os avanços e verifica quais achados ainda existem.
5. O trabalho termina com correções verificadas, revisão independente, candidato novo identificado e roteiro de campo. A etapa física continua pendente até ser executada.

## Arquivos

| Arquivo | Para que serve |
|---|---|
| [01_INSTRUCOES_MESTRAS.md](01_INSTRUCOES_MESTRAS.md) | Ordem de execução, decisões, tarefas exatas e critérios de aceite |
| [02_AGENTES_E_ESFORCO.md](02_AGENTES_E_ESFORCO.md) | Quem faz cada tarefa, modelo, esforço, skills e fronteiras de edição |
| [03_ACHADOS_E_REPRODUCOES.md](03_ACHADOS_E_REPRODUCOES.md) | Evidências que motivam o trabalho; distingue execução sintética de leitura do código |
| [04_VISITA_E_CRITERIOS.md](04_VISITA_E_CRITERIOS.md) | Sequência da próxima visita e interpretação de resultados |
| [05_FONTES_E_REPOSITORIOS.md](05_FONTES_E_REPOSITORIOS.md) | Código de referência, documentação oficial e limites de reaproveitamento |
| [06_BACKLOG.csv](06_BACKLOG.csv) | Fila com responsáveis, dependências e entregáveis |
| [07_MANIFESTO_DA_REVISAO.json](07_MANIFESTO_DA_REVISAO.json) | Identidade da base, CI e natureza das verificações realizadas |
| `agentes/` | Contratos individuais prontos para delegação; não são skills novas |
| `evidencias/` | Saídas sintéticas compactas e registros da revisão |
| `SHA256SUMS.txt` | Integridade de todos os demais arquivos do pacote |

## Resumo de gestão

- Principal: **Opus, esforço médio**, arquitetura e integração. Esforço alto somente em uma decisão crítica delimitada.
- Implementação e engenharia reversa: **Sonnet, esforço médio** nos seis escopos técnicos definidos.
- Inventário, execução de comandos prontos e consolidação: **Haiku, esforço baixo**, quando suportado.
- Revisão independente: **Sonnet, esforço médio**, em instância diferente dos autores.
- Máximo **três subagentes simultâneos**; o pacote usa ondas e reaproveita os papéis.
- Modelos e esforços são configurados e registrados. Ausência de evidência não vira confirmação.
- A aprovação de consulta CAN é uma decisão separada, prevista no ADR-018. Sua ausência não bloqueia as demais correções.

## O que esta entrega comprova

Foi feita uma revisão do código e dos documentos da base acima, consultadas fontes primárias e executadas reproduções pontuais em Python/JVM. O CI dessa base foi consultado e estava verde. Não foi construído nem instalado um APK nesta revisão. Os APKs e logs físicos citados no repositório continuam dependendo das cópias existentes no PC de desenvolvimento e da próxima visita.
