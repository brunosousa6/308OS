# 308OS — PACOTE V6 | Integração, confiabilidade e fechamento funcional

**Data da pesquisa:** 08/12/2026  
**Repositório:** https://github.com/brunosousa6/308OS  
**HEAD auditado:** `1b72f5530fc6b9f692daf0fd37cafb4eaaa3601b` (main, 08/12/2026 13:48 UTC)  
**CI verificado:** https://github.com/brunosousa6/308OS/actions/runs/48074179648 — `success` no HEAD auditado.  
**Código candidato local:** 0.8.2-alpha vc32 (Eval e Launcher ARMv7); **não instalado fisicamente**.  
**Última evidência física conhecida:** HOME vc27 (0.6.6-alpha), Eval vc31 (0.8.1-alpha). **Confirmar antes de qualquer operação**; não é telemetria atual.

## Objetivo

Transformar o 308OS em um launcher comprovadamente estável para uso diário: som, Android Auto, OBD, CAN/Trip A-B, comandos de volante, UI e atualização segura. Não ampliar escopo por estética, ROM ou funcionalidades sem evidência. Trabalhar em **esteira de engenharia**: inventário -> hipótese -> correção mínima -> autoteste negativo -> revisão independente -> CI -> evidência -> decisão.

**Este pacote é uma proposta de execução, não uma prova de que as correções já foram aplicadas.** A pesquisa externa valida propriedades de Android/ELM/SQLite; somente a central pode confirmar a integração NWD específica.

## Como iniciar

1. Copiar esta pasta para `C:\308OS\docs\packages\V6_...` ou manter fora do repo (preferível para não versionar relatórios temporários). Não sobrescrever documentos antigos.
2. Abrir `01_PROMPT_MESTRE_CLAUDE.txt` e colar integralmente na sessão principal do Claude Code.
3. O Claude DEVE inspecionar `git status`, `git rev-parse HEAD` e a documentação V5. Se HEAD mudou, recalcular o delta e não reaplicar cegamente instruções.
4. Priorizar `CLAUDE.md`, a skill `308os-session-recovery` e as skills internas `.claude/skills` antes de delegar; nosso limite de 2 subagentes é mais conservador do que o máximo de 3 do repo. Realizar primeiro as ações offline; acesso à central só por modo autorizado com usuário presente.
5. Consumir `02_MATRIZ_PROBLEMAS.csv` como backlog, arquivos 03–11 como especificações de execução e `templates/*` para evidência.
6. O **primeiro resultado exigido** é uma matriz atualizada com bloqueios reais e tarefas por agente, antes de modificar código.

## Navegação rápida

| Arquivo | Finalidade |
|---|---|
| `01_PROMPT_MESTRE_CLAUDE.txt` | Mensagem pronta que delega autonomia com limites |
| `02_MATRIZ_PROBLEMAS.csv` | Rastreabilidade ID, sintoma, solução, prova, prioridade |
| `03_ONDAS_E_DEPENDENCIAS.md` | Ordem da esteira, agentes, paralelismo, gates |
| `04_BACKUP_INSTALACAO.md` | SQLite legado, run-as, APKs, assinatura, rollback |
| `05_OBD.md` | Diagnóstico KWP/ELM/GOC e metas quantitativas |
| `06_CAN_TRIP_AJUSTES.md` | Leitura Raise, Trip A/B e pesquisa de comandos sem TX |
| `07_SOM_E_ANDROID_AUTO.md` | DSP, NWD FM/BT/EQ, AA e testes de concorrência |
| `08_VOLANTE.md` | Captura física, mapa conservador, antiduplo-comando |
| `09_FRONTEND.md` | Proveniência, navegação, acessibilidade, stress visual |
| `10_TESTES_GATES_RELEASE.md` | Testes, comandos, critérios de promoção e veto |
| `11_ROTEIRO_CAMPO.md` | Passos de visita ordenados, sem executar automaticamente |
| `12_PESQUISA_E_FONTES.md` | Fontes oficiais, distinção entre fato e inferência |
| `13_MODELOS_DE_ENTREGA.md` | Relatório, decisão, registro e passagem de turno |
| `agentes/*` | Prompts curtos por especialidade |
| `manifest.json` | Escopo, versão e regras de segurança verificáveis |

## Decisões que NÃO estão dadas pelo pedido

- **Não há aprovação** para `transact(5)` no `CanService`, quadros `0x8F`, `/dev/ttyS4`, comandos de ajuste CAN, BSI/ECU, `ACTION_DEBUG_CMD`, flash de ROM, factory reset ou edição do firmware NWD.
- **Não há autorização automática** para `adb install`, alterar HOME, ativar `canapp_debug`, congelar processo (`SIGSTOP`), alterar arquivos `/data`, tomar controle do ELM, trocar fonte de áudio no carro ou operar a central sem presença do usuário.
- Pesquisar o caminho exato e criar testes com buffers **puros e sem envio** é permitido offline. Se faltar prova física ou aprovação, registrar `BLOQUEADO_CAMPO` ou `BLOQUEADO_DECISAO` e avançar nas outras frentes.
- Preservar `NwdTxGuard`, as regras do ADB e a assinatura existente. Testar não pode significar burlar o bloqueio.
- Sem achados inventados, dados sintéticos classificados como reais, falsa conclusão “CI verde = carro aprovado” ou execução de comandos na central por proximidade de IP.

## Onde está a verdade hoje

Leitura prioritária no repositório: `docs/STATE_MATRIX.md` (seção V5), `docs/plans/v4/V5_RELATORIO_FINAL.md`, `docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md`, `docs/plans/v4/V5_UI_CAPTURAS.md`, `docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md`, `docs/research/ELM_STABILITY_ANALYSIS.md`, `docs/research/CAN01_MATRIZ_LATENCIA.md`, `docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md`, `docs/testing/VISITA_0.8.2_V5.md` e o código efetivo. Documentos antigos `STATUS.md`/`ROADMAP.md` têm tabelas históricas desatualizadas: não tratar resumos antigos como fatos atuais.
