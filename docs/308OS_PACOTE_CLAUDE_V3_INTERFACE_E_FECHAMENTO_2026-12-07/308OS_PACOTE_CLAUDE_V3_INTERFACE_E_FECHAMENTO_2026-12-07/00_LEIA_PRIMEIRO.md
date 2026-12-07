# 308 OS — pacote V3: interface e fechamento de confiabilidade

**Data:** 07/12/2026, São Paulo. **Destino:** Claude Code no repositório `brunosousa6/308OS`.
**Base revisada:** `c3c0155ec207bb8475184ba84f7733df869a63a0`, candidato 0.7.1-alpha, versionCode 29.

## Resultado que queremos

Entregar um próximo candidato do app com navegação simples, viagem e consumo fáceis de entender, Android Auto previsível e as pendências verificáveis da V2 tratadas. A interface deve ser conferida no Android API 25, com imagens atuais e estados de erro, e o procedimento de primeira atualização precisa distinguir versões legadas de versões com backup nativo.

O trabalho continua no app. O escopo desta execução é offline: PC e emulador identificado. Testes na central fazem parte do roteiro de visita e só acontecem quando houver sessão de campo aplicável. Consulta CAN ativa `0x8F` continua fora deste pacote; ADR-018 permanece proposta.

## Como executar

1. Extraia o ZIP, que contém esta única pasta raiz.
2. Abra o Claude Code na cópia habitual do repositório 308OS.
3. Entregue a pasta inteira e cole [PROMPT_INICIAL.txt](PROMPT_INICIAL.txt).
4. O Claude começa pelo estado atual. Se o GitHub avançou, compara o delta e aproveita correções existentes; não volta a base antiga nem refaz tarefas concluídas.
5. A execução segue as ondas de [01_INSTRUCOES_MESTRAS.md](01_INSTRUCOES_MESTRAS.md). Cada agente recebe somente o próprio contrato e as seções necessárias.

Para conferir a integridade dos arquivos extraídos, execute `python VALIDAR_PACOTE.py` dentro desta pasta. O script é somente leitura e usa a biblioteca padrão do Python; não instala nada, não acessa dispositivos e não executa testes do app. Os hashes detectam corrupção/alteração, não constituem assinatura de autenticidade.

## O que mudou desde a última avaliação

- O CI do HEAD **terminou verde**: execução `47883051690`, incluindo testes, lint e APKs. A falha anterior de `RaiseFdTest` continua relevante porque o teste ainda depende de duas leituras diferentes do relógio real.
- A primeira atualização esperada é **vc27 → próximo candidato**, pois vc28 e vc29 foram documentadas como não instaladas. Confirmar a versão real na visita.
- O roteiro da vc29 exige `trip_*` que vc27/vc28 não implementam. O pacote manda construir e ensaiar o caminho legado, preservando o backup antes da instalação. Se faltar uma operação especificamente autorizada, entregar o procedimento pronto e marcar somente a instalação como bloqueada.
- A renovação contínua de velocidade por repetições recebidas em até 3 s ainda merece correção/contrato de evidência; recepção não comprova aquisição nova.
- Foram incluídos um ensaio de suspensão AA entre sessões e o fechamento da exceção de EQ nativo sem referência recuperável.
- A interface recebe tarefas concretas para navegação, Home, histórico, AA, Ajustes, som, legibilidade e estados de dados.

## Mapa do pacote

| Arquivo | Uso |
|---|---|
| [01_INSTRUCOES_MESTRAS.md](01_INSTRUCOES_MESTRAS.md) | Objetivo, contratos, ordem de trabalho, tarefas e entrega |
| [02_AGENTES_E_ESFORCO.md](02_AGENTES_E_ESFORCO.md) | Modelo, esforço, ferramentas, responsáveis e fronteiras |
| [03_CORRECOES_DE_CONFIABILIDADE.md](03_CORRECOES_DE_CONFIABILIDADE.md) | Pendências V2 e regressões que precisam de prova |
| [04_ESPECIFICACAO_FRONTEND.md](04_ESPECIFICACAO_FRONTEND.md) | Mudanças de interface e critérios de layout |
| [05_VALIDACAO_VISUAL_E_FUNCIONAL.md](05_VALIDACAO_VISUAL_E_FUNCIONAL.md) | Testes úteis, 20 capturas, gates e limites das evidências |
| [06_SKILLS_FERRAMENTAS_E_REPOSITORIOS.md](06_SKILLS_FERRAMENTAS_E_REPOSITORIOS.md) | Pesquisa GitHub, ferramentas selecionadas e uso permitido |
| [07_ATUALIZACAO_E_VISITA.md](07_ATUALIZACAO_E_VISITA.md) | Primeira atualização, backup, retorno e visita |
| [08_BACKLOG.csv](08_BACKLOG.csv) | 18 tarefas com dependências e responsáveis |
| [09_MANIFESTO_DA_REVISAO.json](09_MANIFESTO_DA_REVISAO.json) | Base, CI, fontes, versões e natureza desta revisão |
| [10_MATRIZ_VISUAL.csv](10_MATRIZ_VISUAL.csv) | 20 cenários de captura a executar |
| `agentes/` | Contratos individuais para delegação |
| `modelos/` | Modelos de registro de agentes, capturas, release e campo |
| `evidencias/` | Achados desta revisão, sem logs privados ou APKs |
| [VALIDAR_PACOTE.py](VALIDAR_PACOTE.py) | Verifica os hashes e a consistência básica do pacote |

## Uso econômico de agentes

Principal: Opus/médio para arquitetura, integração e decisões delimitadas. Sonnet/baixo para a maior parte da apresentação e scripts; Sonnet/médio para tempo, persistência e ciclo de vida. Haiku/baixo para inventário e execução de comandos prontos. Máximo de três subagentes simultâneos. Esforço é configurado no mecanismo real do runtime e registrado; uma frase no prompt não comprova configuração.

## O que esta entrega comprova

Este é um pacote de instruções baseado em revisão de código, documentos, CI e fontes primárias. Nenhum aplicativo foi alterado, compilado ou instalado por esta preparação. As novas ferramentas foram pesquisadas, não instaladas. Os testes e capturas listados são trabalho a executar pelo Claude. O cálculo de contraste em `evidencias/contraste_padrao.json` foi executado sobre as cores opacas do código; não é medição da tela física.
