# Baseline 1.0.0 — precheck de 15/12/2026

## Identidade Git e árvore

- HEAD: `2b2b5337f33fffb73e509b55b4c5b57d5e0dd220` (`docs(field): ROM 0.9 nativeexp installed on the head unit; first BT/OBD cycle`).
- `origin/main`, `origin/HEAD` e branch local `main` apontam para o mesmo SHA. A branch de trabalho atual é `feat/rom09-nativeexp-bt-audio-tripcal`, também sincronizada com sua referência remota nesse SHA.
- O SHA auditado no pacote anterior (`dc2b3e36f48e4afa0b97939746c1b5f7712897bc`) é ancestral; os commits subsequentes visíveis são `eb97040` (piloto de consulta Trip A), `c67c4b6` (ROM 0.9 staged/handoff) e `2b2b533` (registro de campo).
- Worktree já tinha conteúdo não rastreado em `docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/`; preservado. Não houve fetch, checkout, staging ou commit.

## Delta desde a auditoria antiga

- O diff `dc2b3e36..HEAD` tem 26 arquivos, +736/-1 linhas; concentra-se em documentação de esteira/pacote e em `docs/field/CAMPO_20261215_ROM09_NATIVEEXP.md`. Não foi observado delta de código nesse intervalo.
- A anotação de campo registra ROM `7.1-0.9-nativeexp` e APK `0.16.0-alpha vc52` instalados na central, confirmação de readback da imagem e daemon GOC vivo. Isso atualiza o antigo status documental “não instalado”; é prova documental de campo, não uma nova inspeção independente.
- BT segue `BT_PENDENTE`: o teste desligou BT do celular e o OBD continuou sem lacuna, mas não exercitou a queda SPP do celular; reconexão HFP provocou reinício de `nwdbt_main` e queda de sockets, com OBD reconectado automaticamente em cerca de 30 s. A causa do reinício é descrita como já presente no daemon original.
- O perfil NWD/CAN foi alterado em campo; revalidar quadros Trip A/B `0x34/0x35` antes de usar calibração.

## Backlog e reaproveitamento

- `06_BACKLOG_MASTER.csv`: 148 entradas. É rastreio, não autorização para executar todas; estados iniciais não são evidência do estado atual.
- A coluna `acao_delta` contém 24 entradas “NAO IMPLEMENTAR NOVAMENTE” e outras orientações explícitas de reaproveitamento incremental. Há evidência listada para pipeline nativeexp/patch de 30 bytes, staging ROM 0.9, áudio/Undo e leitura TX7, consulta/calibração Trip A, conexões, Cockpit/AA e infraestrutura QA. Revalidar caminho e comportamento antes de qualquer alteração.
- Pendências de protocolo/campo permanecem: exercitar SPP com 20 ciclos; investigar reinício HFP; evidenciar/reset CAN da Trip A sem inventar frame; validar consumo/quadros após mudança NWD; comprovar restauração da imagem original e demais gates de release.

## CI e verificação

- `.github/workflows/ci.yml` define jobs Python, PowerShell e Android (testes JVM, lint, APKs). Isso prova configuração do workflow, não resultado verde.
- Não foi obtido status de execução de CI para `2b2b533`; não declarar jobs verdes. Esta tarefa não executou testes locais nem hardware.
- Comandos observados: `git status --short --branch`, `git status --porcelain=v1`, `git rev-parse HEAD`, `git log -5 --oneline --decorate`, `git branch -vv`, `git diff --stat dc2b3e36..HEAD`, `Import-Csv`/agrupamento das 148 linhas e `rg` no backlog.

## Classificação

**JA_EXISTE / REAPROVEITAR:** base de código e pipeline 0.9, componentes e testes listados no backlog. Evolução documental confirmada no SHA `2b2b533`; nenhuma funcionalidade de código nova foi identificada no delta desde `dc2b3e36`.

**PENDENTE:** run CI verde no SHA atual não comprovado; gates de campo acima não concluídos. Preservar QA base e caminho ROM 0.9/nativeexp, sem criar pipeline paralelo. Nenhum código foi editado.
