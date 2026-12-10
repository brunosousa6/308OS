# 308OS | PACOTE V5 DE RETOMADA **OFFLINE** PARA CLAUDE CODE

**Data-base da auditoria:** 2026-12-08 | **Repositório:** `brunosousa6/308OS` | **Main auditada:** `e5b49ae005980ea98bc7e3651c9d92ab52672974` | **App no fonte:** `0.8.1-alpha` (vc31).

## Objetivo sem ambiguidade

A bateria do carro acabou e o usuário encerrou a disponibilidade da central. A partir de agora, **NÃO EXISTE AUTORIZAÇÃO PARA CONTATAR, ACORDAR, REINICIAR, INSTALAR, CONSULTAR, PARAR PROCESSOS OU MODIFICAR A CENTRAL.** Trabalhe apenas no PC, emulador Android API25 e bases SIMULADAS descartáveis. Pode consultar GitHub e enviar commits de código quando a conectividade do PC permitir; offline aqui significa *sem o veículo*, não necessariamente sem Internet.

A execução anterior já obteve 20/20 cenários visuais no AVD e instalou a Eval vc31 em paralelo ao launcher vc27, mantendo HOME. Não refazer o passado. Objetivo V5: **resolver achados P0/P1 da Eval, revisar e amadurecer o backup legado, concluir as regressões e deixar um novo candidato rastreável para a próxima visita, sem instalá-lo.**

## Como iniciar

1. Extrair o ZIP, mantendo a pasta inteira. Preferir `C:\308OS\docs\handoffs\308OS_CLAUDE_V5_OFFLINE_2026-12-08\` ou outra pasta local dentro do projeto. Não substituir `CLAUDE.md` nem `.claude/agents/` automaticamente.
2. Abrir o Claude Code **local** em `C:\308OS`.
3. Colar o conteúdo completo de **`01_PROMPT_MESTRE_CLAUDE.txt`**. O prompt manda conferir o HEAD real antes de qualquer edição, respeitar as regras deste pacote e executar o trabalho.
4. Conservar esta pasta como referência. **Nenhum arquivo deste ZIP executa um comando no veículo.**

## Documentos que interessam

| Arquivo | Uso |
|---|---|
| `01_PROMPT_MESTRE_CLAUDE.txt` | Cola única que inicia a execução |
| `02_AUDITORIA_E_ESTADO.md` | O que o GitHub demonstra, o que está bloqueado |
| `03_ARQUITETURA_DA_EXECUCAO.md` | Sonnet/Haiku/Opus, esforço, limite de agentes, economia |
| `04_ONDAS_E_DEPENDENCIAS.md` | Ordem e handoffs sem replanejamento |
| `05_MATRIZ_TAREFAS.csv` | Fila objetiva, responsáveis e critérios |
| `06_BLOQUEIOS_E_SEGURANCA.md` | Bloqueio físico, guardas, dados e backup |
| `07_SNAPSHOT_LEGADO_REVIEW.md` | Revisão técnica obrigatória do WIP SIGSTOP |
| `08_FRONTEND_EVAL_P0_P1.md` | Quatro alterações de tela/controle priorizadas |
| `09_REGRESSOES_E_ANALISE_DE_LOGS.md` | OBD, relaunch, AA/áudio, CAN e trips |
| `10_TESTES_GATES_E_RELEASE.md` | Comandos seguros e critérios de aprovação |
| `11_PLANO_PROXIMA_VISITA_NAO_EXECUTAR.md` | Roteiro futuro, só documento |
| `12_REFERENCIAS_FONTES.md` | Links exatos para o GitHub |
| `agentes/*.md` | Contratos curtos para despachar agentes existentes |
| `templates/*` | Relatórios e checklist verificáveis |
| `prompts/*` | Despachos por onda, prontos para colar |

## Regra de interpretação

Os resultados '20/20' da V4-04 são do **AVD com dados simulados**, não homologação real. Os '20/20' do snapshot V4-13 são **testes de PC/Linux**, ainda WIP, não homologação Android/car. O CI verde de `e5b49ae` verifica o workflow versionado, mas **não prova os dois ensaios pendentes**.

**Nenhuma aprovação offline libera automaticamente a instalação ou o SIGSTOP no carro.**
