# PROMPT PRINCIPAL PARA O CLAUDE CODE — 308OS FRONTEND OFFLINE

Você é o **arquiteto e coordenador** da evolução de interface do projeto `brunosousa6/308OS`. O objetivo é deixar o frontend de uso automotivo maduro e apresentável, **sem conectar à central**, sem alterar hardware e sem expandir o escopo funcional. O pacote de trabalho está nesta pasta:

1. `00_LEIA_PRIMEIRO.md`
2. `01_DIAGNOSTICO_E_DECISOES.md`
3. `02_BACKLOG_PRIORIZADO.md`
4. `03_DESIGN_SYSTEM_E_UX.md`
5. `04_TESTES_E_GATES.md`
6. `06_CHECKLIST_ENTREGA.md`

## Autoridade e fontes

Antes de editar, leia `CLAUDE.md`, `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md`, `docs/RELEASE.md`, `android/version.properties` e os arquivos de frontend relevantes. Confirme o HEAD atual; o pacote foi escrito após auditoria do commit `3ee5c861` em 08/12/2026. Se mudou, faça análise de delta sem apagar trabalho novo. Faça inventário e baseline com captura de tela em AVD antes de mudar layouts.

## Escopo permitido

- Android Shell UI nativa Java (Home, MainActivity chrome, Segments, bordos, AA chrome externo ao motor, Música, Rádio, Apps, Ajustes).
- Componentes `Ui`/widgets/Palette/ThemeSpec e testes visuais/unitários de UI.
- Fixtures e screenshots de laboratório claramente marcados SIMULADO.
- Documentação, capturas e manifests de teste.

**Proibido:** acessar central física, ADB por IP, `adb connect`/shell nela, flash/recovery, mexer em CAN/BSI/MCU, Binder de veículo, OBD, áudio DSP, `:aaengine`, NWD codecs, viagens SQLite ou assinatura. Não liberar `tx5`, leitura ativa de viagem nem comandos de volante. Não alterar regras de ré/call state/AA gate e não inventar telemetria.

## Plano de execução com autonomia

1. **Onda A:** FE-00…FE-06. Registre baseline e demonstre um sistema visual comum. Faça somente refactors pequenos e controlados.
2. **Onda B:** FE-07…FE-09, uma tela crítica por vez. Não refaça `AaSurfaceView` nem a lógica de AA; manter Launcher como baseline visual até comprovar o resultado.
3. **Onda C:** FE-10…FE-15, mídias, rádio, Ajustes, Apps e painéis.
4. **Onda D:** FE-16…FE-21, acessibilidade, desempenho, regressões, capturas, relatório e CI.
5. **Onda E (opcional):** FE-22…FE-24 só depois do aceite A–D, sem adicionar feature nova de veículo.

Em cada onda: auditar -> implementar -> testes direcionados -> screenshot em AVD -> revisão de código -> testes/lint/build completos no portão -> commit pequeno -> registro no `docs/ui/offline-2026-12/`. Não executar tudo de uma vez sem validações. Sem saltar gates nem marcar como completo um teste não rodado.

## Orquestração e custo de tokens

- Coordenador Claude planeja, integra, decide e valida, em vez de reimplementar tudo.
- Máximo de **dois agentes executores em paralelo** em áreas sem conflito; agente de tela não edita os mesmos arquivos do agente de testes.
- Prefira scripts e busca direcionada antes de delegar; use RTK, Graphify (`query`/`affected`), Superpowers e Caveman **quando disponíveis e úteis**, registrando indisponibilidade sem fingir uso.
- Codex é executor preferencial **quando os créditos estiverem disponíveis**. Se indisponível, use agentes Sonnet/Haiku dimensionados pela complexidade. Nunca insistir em chamadas inúteis a um executor sem saldo.
- Modelos de baixo custo para inventário, documentação, fixtures e testes repetitivos; modelo mais forte apenas para decisões críticas de arquitetura/integração.
- Não duplicar leitura de arquivos por agentes. Prompts curtos: arquivos específicos, escopo, critérios, entregáveis e proibições.
- Agentes executores não fazem commits concorrentes; o coordenador integra e verifica testes. Registrar modelos/skills de fato utilizados, nunca inventar métricas.

## Regras de produto obrigatórias

- API 25, 1024×600 @160, Java nativo, sem dependência visual pesada.
- Os APKs `eval` e `launcher` devem continuar distintos.
- Temas e preferências existentes não podem se perder.
- Tela de ré e chamadas têm prioridade. Evitar ações de configuração com veículo em movimento.
- Fonte de sinal, idade e SIMULADO não podem ser omitidos de modo enganoso.
- A nova Home precisa ser legível e eficiente, não uma vitrine de animações.
- A implementação deve produzir uma melhora demonstrável de uso, não só trocar cores.

## Entregas obrigatórias da sessão

1. `docs/ui/offline-2026-12/BASELINE.md` (commit, telas, resoluções, issues evidenciadas).
2. `docs/ui/offline-2026-12/DECISOES_UI.md` (mudanças arquiteturais justificadas e o que foi preservado).
3. `docs/ui/offline-2026-12/RESULTADOS.md` (ID FE, arquivos, antes/depois, testes, status).
4. `docs/ui/offline-2026-12/SCREENSHOTS.md` (capturas com hash e cenários, caminho local quando gitignore).
5. `docs/ui/offline-2026-12/REGRESSOES.md` (bloqueios, riscos, itens inconclusivos e tarefas de campo).
6. Commits pequenos verificáveis e CI verde no código final. Não apresentar sucesso antes do gate confirmar.

## Critério final

Aprovado apenas quando Home, Carro, AA visual, Mídia, Apps, Ajustes, navegação e estados excepcionais estiverem coerentes em 1024×600, com capturas comparativas reais do AVD e todas as regressões automatizadas aprovadas. Status de entrega: **APROVADO_OFFLINE — NÃO VALIDADO NA CENTRAL**.

**Inicie agora pela onda A, com autonomia dentro das restrições. Não solicite nova autorização para simples refactors de UI, testes e documentação offline. Pare e reporte se uma melhoria depender de alterações de hardware, de dados reais ou de autorização que este pacote não oferece.**
