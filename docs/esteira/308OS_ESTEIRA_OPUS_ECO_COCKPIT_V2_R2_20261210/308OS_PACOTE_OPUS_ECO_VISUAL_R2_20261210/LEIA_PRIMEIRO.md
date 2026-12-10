# 308OS — PACOTE COMPLETO R2: Cockpit V2 visual, consumo diário, ECO e fechamento funcional

**Data da auditoria:** 10/12/2026. **Repositório:** https://github.com/brunosousa6/308OS  
**BASE Git auditada:** `028eeab548e25737bcb5ff691a912f79da38a029` (`main`, ROM 0.6 candidata).  
**CI consultado:** `028eeab` = `completed/success`. **Não é aprovação da interface no veículo.**

## O que é este arquivo ZIP

Este é um **pacote de engenharia para execução integral pelo Claude Code**, não um prompt isolado. Contém diagnóstico do código real, escopo técnico e gráfico, contratos de agentes, dependências, arquivos permitidos por agente, política de esforço, fixtures, gates de aceite, plano de integração e verificador do próprio pacote. **Não contém código já modificado, APK, ROM nem resultado de testes futuros.** O objetivo é que o Claude execute tudo na cópia local do repositório, sem confundir estas instruções com trabalho já realizado.

## Governança — decisão do proprietário

- **Claude Opus = arquiteto, gestor, integrador e executor das decisões críticas**. Opus divide, coordena, revisa, resolve conflitos e faz os commits/pushes.
- **Agentes executores = Claude Sonnet e Claude Haiku**, com modelos e esforço definidos em `08_ORQUESTRACAO_GIT_MODELOS.md` e `agentes/`. **Não usar Codex**, nem como subagente, nem como executor padrão, nem como substituto silencioso.
- Scripts determinísticos têm preferência a qualquer agente. Usar RTK, Graphify, Superpowers e Caveman conforme disponibilidade real.
- **Máximo de 2 agentes simultâneos nesta rodada** (mais conservador que o teto 3 do projeto), em arquivos sem colisão. Esforço alto só na tarefa gráfica, se justificado.
- **Sem reabrir a construção ROM 0.6**. Sem flash, sem transmitir comandos Raise/CAN, sem instalar ou alterar nada na central nesta rodada.
- **Recuperação sem boot (G12) NÃO bloqueia o avanço desta rodada** por decisão do proprietário. Registrar risco, não transformar de novo em impeditivo genérico. Nenhum comando de flash está autorizado por este pacote.

## Ordem de leitura para o Opus

1. `00_PARTIDA_E_BASE_GIT.md` — conferir base, estado local e caminhos.
2. `01_AUDITORIA_REPO_GAPS.md` — diagnóstico confirmado vs. inferido.
3. `02_PRODUTO_DADOS_ANALYTICS_E_ECO.md` — algoritmo, limiares, dados ausentes.
4. `03_DESIGN_VISUAL_E_NAVEGACAO.md` — mudança realmente visível.
5. `04_EXPORTACAO_SIMULACAO_E_FUNCOES.md` — CSV, preço, CMD02, VehicleFacts e fixtures.
6. `08_ORQUESTRACAO_GIT_MODELOS.md` + `agentes/` — rodadas, roteamento, propriedade dos arquivos.
7. `09_TESTES_GATES_EVIDENCIAS.md` e `10_ENTREGA_CONTINUIDADE.md` — critérios e relatório.

## Critérios inegociáveis

**Produto:** gráfico de barras diário (7 dias) + referência semanal correta; folhinha ECO com estado INDISPONÍVEL honesto; visual realmente diferente do Clássico; viagem em andamento PREENCHIDA em screenshot do APK real no AVD 1024×600; tela Viagens e Custos encontrável em 1–2 toques; exportação completa e compatível; nenhuma regressão CAN/OBD/AA/áudio/ré/volante.

**Engenharia:** fonte e confiança visíveis, dados SIMULADOS segregados, testes de borda (dias sem viagem, dados parciais, marcha lenta, mudança de combustível/calibração, horário/DST), CI verde no commit final, caminhos congelados preservados, entrega rastreável. Não aprovar só porque testes unitários estão verdes: capturas reais e revisão humana dos layouts são obrigatórias.

## Início resumido

No repositório local, depois de extrair o ZIP em `docs/esteira/308OS_PACOTE_OPUS_ECO_VISUAL_R2_20261210/` (ou outro local de trabalho):

- Leia este `LEIA_PRIMEIRO.md` e `00_PARTIDA_E_BASE_GIT.md`.
- Execute o inventário sem alterar a árvore; **não faça checkout destrutivo**.
- Use `agentes/` como contratos de execução, não como texto para copiar sem checagem.
- Não conclua a rodada sem preencher `modelos/GATES_R2_TEMPLATE.json`, gerar as evidências e atualizar `STATUS.md`/`SESSION_HANDOFF.md`.

> A base é o SHA **confirmado na auditoria de 10/12**, não uma suposição de que o HEAD ficará imutável. Se `origin/main` avançar antes da execução, o Opus compara os novos commits e registra a decisão de integração sem descartar alterações locais.
