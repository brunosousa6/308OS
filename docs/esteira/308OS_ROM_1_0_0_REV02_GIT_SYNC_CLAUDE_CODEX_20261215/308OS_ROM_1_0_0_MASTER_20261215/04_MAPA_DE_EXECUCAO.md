# Mapa de execucao por delta — evitar conflito e duplicacao

A ordem agora e **L0 → {L1, L2/L3} → {L4, L5} → L6 → L7 → L8**. Nao e obrigatorio terminar FW enquanto Wheel e BlackBox estao isolados: o owner e as dependencias determinam quais combinacoes podem rodar em paralelo.

| Lote | Acao real | Executor padrao | Restricao de exclusividade |
|---|---|---|---|
| L0 Base/HEAD | conciliar SHA, binarios locais, CI, worktrees e status | Claude + Codex Luna low somente leitura | Ninguem muda ROM enquanto baseline incerto |
| L1 ROM 1.0 | *estender* nativeexp 0.9 para recipe/build/stage 1.0 | Codex Sol medium; Claude revisa firmware | Um owner `rom/`; nao mexer nos 30 bytes do patch |
| L2 Wheel Core e AA | eventos canonicos + roteamento + ponte AIDL | Codex Sol low/medium | AIDL e Engine so depois de contrato Wheel core; um writer por API |
| L3 BlackBox | core puro, registro, export; depois hooks | Codex Luna low para core + Sol low hooks | Primeiro `diagnostics/` puro; sem tocar audio/vehicle no mesmo momento |
| L4 Audio/Conexoes | reparar lacunas, SmartAudio sem dupla autoria | Codex Sol low; QA Luna | `media/` e `screens/audio/` nao podem colidir com hooks BlackBox |
| L5 Trip | integrar sampler existente e construir Raio-X; protocolos pendentes ficam off | Codex Sol low/medium | `vehicle/` apenas uma frente; sem CAN TX inventado |
| L6 UX | telas Wheel/BlackBox/Raio-X, layout e ergonomia | Codex Sol low | UX ocorre apos contratos de dados; preservar Home existente |
| L7 QA/Release | regressao ROM09, suites delta, AVD, build e stage | Codex Luna low; Claude release | CI no SHA final; no device durante desenvolvimento |
| L8 Campo | RC experimental, validacao fisica BT/HFP/Wheel/Audio/Trips, rollback | Claude com usuario e central disponivel | Sem campo, `FIELD_NOT_RUN`; sem final v1.0.0 |

**Execucoes simultaneas recomendadas:** (i) Wheel core + BlackBox core em worktrees isoladas; (ii) Firmware wrapper + audio testes, se arquivos nao se cruzarem; (iii) UX apenas quando contratos estabilizados. Maximo **2 codificadores**. Nao delegar `REAPROVEITAR` como feature nova. Dependencias por arquivo em `CODEX_TAREFAS/README.md`.
