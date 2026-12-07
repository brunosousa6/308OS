# Como usar este pacote

Este pacote transforma a revisão do 308 OS em tarefas para o Claude Code executar no PC do projeto. A prioridade é **estabilizar o aplicativo e preparar uma validação objetiva no carro**.

## Em três passos

1. Extraia a pasta `308OS_PACOTE_CLAUDE_2026-12-07` em um local acessível ao Claude, de preferência na raiz do checkout existente do 308OS. Não substitua `.claude/`, `CLAUDE.md` nem arquivos do app.
2. Abra a sessão do Claude Code que já trabalha nesse projeto, ou uma nova sessão na raiz do mesmo checkout.
3. Cole o conteúdo de [PROMPT_INICIAL.txt](PROMPT_INICIAL.txt). Se extraiu em outro lugar, informe o caminho real da pasta.

O Claude deve verificar o estado atual antes de executar. A base de revisão é `1f1526e54c1cdad97fee5f6414c7f965f618d9eb`; correções posteriores devem ser preservadas e comprovadas, não refeitas.

## Arquivos

| Arquivo | Função |
|---|---|
| [308OS_INSTRUCOES_CLAUDE_ESTABILIZACAO.md](308OS_INSTRUCOES_CLAUDE_ESTABILIZACAO.md) | Documento principal e autossuficiente: missão, agentes/esforço, skills, execução, fontes, limites e aceite |
| [01_DELEGACAO.md](01_DELEGACAO.md) | Briefings prontos para os agentes existentes e regra de integração |
| [02_TESTES_E_VISITA.md](02_TESTES_E_VISITA.md) | Casos de regressão, critérios físicos e formulário de evidência |
| [03_FONTES_E_EVIDENCIAS.md](03_FONTES_E_EVIDENCIAS.md) | Código de referência, upstreams, revisões, licenças e utilidade |
| [04_BACKLOG.csv](04_BACKLOG.csv) | Fila inicial importável, com dependências e responsáveis |
| [PROMPT_INICIAL.txt](PROMPT_INICIAL.txt) | Texto para iniciar o trabalho |
| [SHA256SUMS.txt](SHA256SUMS.txt) | Integridade dos arquivos que compõem o pacote |

O documento principal governa o pacote. Os anexos detalham execução e comprovação; não concedem autorização adicional para alterações no carro. Conflitos com o estado atual devem ser resolvidos por evidência e pelas instruções mais recentes do usuário.

## Decisões já tomadas

- Foco no app; ROM fora da próxima visita.
- Aproveitar histórico, AA incorporado, skills e agentes que já existem.
- Principal Opus; implementação Sonnet; triagem/testes Haiku; até três subagentes ao mesmo tempo.
- Corrigir validade dos sinais e combustível desconhecido antes de tratar médias como confiáveis.
- Recuperar o acesso às configurações originais NWD.
- Consolidar mídia e volante antes de acrescentar mais controles concorrentes.
- Medir CAN/OBD por camada; consultar o upstream AA já incorporado e a documentação do protocolo observado.
- Concluir a fila offline e deixar somente validação física e decisões específicas pendentes.

Este pacote contém documentos, não um instalador ou patch automático. Não houve instalação na central nem alteração do código do aplicativo para produzi-lo.
