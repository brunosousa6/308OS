# Indice atualizado — ROM 1.0.0 · Revisao Git + Codex

**Auditado em 15/12/2026** no HEAD `dc2b3e36f48e4afa0b97939746c1b5f7712897bc` de `https://github.com/brunosousa6/308OS`. O pacote original usava o SHA antigo `d27f55a9a6c869beb0a2c0d920f57d363f23fb20`. Nao contem imagem de ROM pronta e nao presume validaçao de campo. Leia, em ordem:

1. `00_COMECE_AQUI.md` e `00_AUDITORIA_GITHUB_20261215.md`: escopo, confiabilidade das evidencias e reaproveitamento.
2. `01_PROMPT_MESTRE_CLAUDE.md`: instrucoes de trabalho em repo real.
3. `03_BASELINE_COMPROVADO.md` e `06_BACKLOG_MASTER.csv`: fatos e 148 requisitos classificados; **NÃO EXECUTAR OS 148 COMO CODIGO NOVO**.
4. `06_BACKLOG_EXECUTAVEL.csv`: tarefas com acao pendente de preflight, integracao, build e novos modulos.
5. `04_MAPA_DE_EXECUCAO.md`, `07_ORQUESTRACAO_AGENTES.md`, `07_CLAUDE_CODEX_EXECUCAO.md`, `CODEX_TAREFAS/README.md`: delegacao por modelo, escopo e dependencias.
6. `02_CONTRATO_DE_RELEASE.md`, `RELEASE/`, `TESTES/MATRIZ_CAMPO.csv` (85 cenarios, todos NOT_RUN): gates RC, final, rollback.
7. `DOMINIOS/` (18), `UX/` (4), `AGENTES/` (7): descricao de destino, sempre subordinada a auditoria do Git. `CODIGO_REFERENCIA/` e didatico, nao usar para sobrescrever pipeline implementado no Git.
8. `VALIDAR_PACOTE.py`: checa inventario, integridade do ZIP, backlog filtrado, 85 cenarios sem falso PASS.

## O que deve ser reaproveitado (nao refeito)
- `rom/nativeexp_approval.py`, `rom/inject.sh`, `rom/ota/stage_09.py`, `tools/re/gocsdk/build_nativeexp_candidate.py` ja implementam core do patch dual-pass da ROM 0.9 `nativeexp`; `dc2b3e36` preserva flags do inode.
- 308 Audio, Undo, TX7 read-only, leitura ativa e SaveProfileCoordinator; bootstrap audio corrigido na vc49.
- TripCalibrationMath/Sampler/Ledger e CalibrationPanel, NwdTripQueryTransport piloto, TripAResetCoordinator sem transporte de reset.
- Tela Conexoes, Home e Cockpit V3, KeyEventAdapter/SteeringKeyMap, policy AA, testes de ROM09 e CI GitHub.

## Entregas REALMENTE NOVAS para 1.0
Wheel com ownership e tela Learn, BlackBox circular com export sanitizado, SmartAudio sem dois autores, integracao real da calibracao ao fluxo de trips, Raio-X e UX faltante, receita/stage 1.0 **extendendo** 0.9, QA delta. Reset CAN e clock TX seguem como candidatos OFF ate evidencia real. Entregar RC e referenciar estados com clareza, sem declarar `BT_PATCH_PROVEN` nem `FIELD_PASS` sem hardware.

## Verificacao do pacote em qualquer PC
```bash
python VALIDAR_PACOTE.py
python CODIGO_REFERENCIA/scripts/verify_reference.py
```
A segunda linha depende de JDK; codigo de referencia nao modifica nenhum componente do GitHub.
