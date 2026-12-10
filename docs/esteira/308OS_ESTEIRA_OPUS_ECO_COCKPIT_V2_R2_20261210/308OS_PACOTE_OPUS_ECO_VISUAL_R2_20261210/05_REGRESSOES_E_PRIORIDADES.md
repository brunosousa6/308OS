# 05 — Auditoria de regressões e priorização do restante do código

## Escopo da rodada e classificação

**P0 (não negociar):** Cockpit V2 diferente do Clássico, barras diárias, ECO honesto, preço não fictício, screenshot preenchido, testes do motor/CSV, não regredir ré/OBD/AA/áudio/volante, sem TX ou flash.

**P1 (fechar nesta rodada):** CSV schema 3; CMD02 simulador; VehicleFacts somente leitura; telas Carro/Motor/Mídia/Ajustes coerentes; persistência de preferência V2/Clássico; histórico melhor acessível; QA legibilidade e memória.

**P2 (documentar, não exigir nesta rodada):** CAN externo listen-only, captura etanol/tanque, valores de 400rpm/2s/90s, calibração real, ensaios Raise campo, desempenho Mali-400 real, G11 mídia, G12 recuperação sem boot (risco aceito, sem ser bloqueio de desenvolvimento), instalação física eventual.

## Riscos que o integrador deve revisar em código antes de declarar pronto

1. **Confiabilidade de médias:** `TripStats.aggregate` trabalha com viagens fechadas e `fuelKm/fuelL`; evitar baseline enganoso com registros legados, fontes diferentes ou dias sem cobertura. `TripSummaries.group` agrupa por data da partida.
2. **Dados simulado/real:** `TripCostScreen.sim` vazio; nenhuma fixture de demonstração pode gravar SQLite verdadeiro ou entrar no agregado real.
3. **Legibilidade e densidade:** seis gráficos 200dp hoje, cinco cartões; UX deve privilegiar barras e ocultar detalhes em abas; AVD não prova qualidade Mali-400.
4. **Preço UI:** `SettingsScreen` mostra R$6 como padrão, embora `tripPrice` seja null. Não mudar fórmula de custo legado.
5. **CSV/compatibilidade:** `SCHEMA=2`, CALC 4 já persistido com colunas aditivas; uma ampliação de export não pode fazer migration de banco desnecessária.
6. **Persistência tema:** defaults clássico + `theme_json` antigo; novo usuário deve ver V2, e usuário com escolha explícita deve manter tema; não quebrar parse/roundtrip.
7. **Atualização:** evitar rebuild completo de Home a 1Hz, alterar somente texto quando valor mudou, charts sem alocação em `onDraw`.
8. **Estado de sinais:** velocidade stale não vale para ECO, ACC sinal não confiável não prova motor, `READ_LOGS` inexistente não significa a Raise parou de transmitir.
9. **Comandos:** classes `NwdQueryGuard`, `RealModeGate`, `NwdTxGuard`, `CommandPolicy` continuam protegidas; CMD02 não adiciona transporte real nem broadcast.
10. **Compatibilidade:** Android API25, 2 GB, ARMv7, 1024×600; rádio FM/BT/AA/reverse/MCU funcionam sem dependência de UI reescrita.
11. **Recursos de PC:** armazenamento C: previamente 97% usado, não duplicar `system.img` para simular. Scripts/screenshot e APK eval devem ser controlados.
12. **Gates antigos:** `tests/test_fe_frozen_paths.py` usa BASE fixa por onda; quando alterações visuais intencionais mudarem caminhos, Opus deve ajustar a referência de forma auditada, sem remover o teste por conveniência ou desproteger caminhos críticos.

## Condição de bloqueio de integração

Se um agente precisar alterar `android/aaengine/`, `android/audiodsp/`, MCU/serviço NWD, bytes Raise, `rom/`, firmware, DB schema ou `NwdTxGuard` para cumprir requisito gráfico, **não aplicar automaticamente**: apresentar alternativa sem mexer nesses componentes. Não interromper todo o projeto por um item P2: isolar e seguir outras tarefas.

## Priorização em ordem de valor ao usuário

1. Dados ECO + barras reais do histórico.
2. Experiência visual realmente renovada e demonstrável.
3. Custo/preço correto + exportação CSV e acessos.
4. Tela CMD02 e VehicleFacts observacional.
5. Ensaios de performance e regressão + documentação/entrega.

**Termo de aceite:** nenhum novo componente gráfico pode ser chamado de “validado no carro” sem captura e teste no hardware. `PASSOU_AVD` e `PASSOU_OFFLINE` são estados diferentes de `PASSOU_CAMPO`.
