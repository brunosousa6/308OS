# 308OS / Pacote CODEX V4 - Fechamento, laboratorio visual e primeira atualizacao

**Data-base da auditoria:** 07/12/2026. **Repositorio:** https://github.com/brunosousa6/308OS. **Commit observado:** `68170782525bfa6d63c66ec57ef57f343a1a3266` (`main`).

**ESTE DOCUMENTO NAO E UMA ORDEM PARA INSTALAR NADA NA CENTRAL.** Esta rodada acontece no PC e no emulador Android 7.1.1/API25, salvo autorizacao posterior e especifica do usuario para uma visita.

## Fatos verificados no GitHub

- **CI do commit 6817078:** sucesso total nas frentes Android, Python e PowerShell: https://github.com/brunosousa6/308OS/actions/runs/47908096793 . O CI anterior 1090f19 falhara em `NwdSpeedEvidenceTest`; o commit seguinte ajustou os testes e passou. Nao reaplicar o reparo sem identificar defeito novo.
- **Codigo:** `android/version.properties` define **0.8.0-alpha vc30**. Interface e correcoes V3 ja estao integradas no codigo. Revisao V3-14 corrigiu problemas de rotulos na coluna AA, aba mae Som e categoria das fontes de dados.
- **Candidato vc30 no PC, segundo documento de fechamento:** `backups/apk/30_v3_candidate/308os-0.8.0-alpha-vc30-launcher-debug.apk`, SHA-256 `0e1dcbc57149f4643eea1b6755a2ac2291b19b36da13bf6a8bfbf6aeaa93a368`; Eval SHA-256 `4b785a1463fe96ca9407b8c6d2f5fa88bd223da96458b527042d552de5098d8d`. **Os bytes locais nao foram verificados nesta auditoria; so o registro no GitHub.** APK da CI usa assinante diferente; nao serve para atualizar a central.
- **Instalada na central no ultimo registro fisico:** 0.6.6-alpha vc27. Confirmar no proprio aparelho antes de qualquer plano de instalacao; as vc28/vc29/vc30 nao estao comprovadas como instaladas.
- **Visual V3:** runner `Visual25Instrumentation` compila, mas **0 de 20 cenarios foram aprovados com captura real API25**. Faltam fixtures MyTrip/historico, Raise, AA simulado, audio/re e chamada. Nao aprovar tela por screenshot antiga, mock HTML, teste unitario nem XML isolado.
- **Backup legado V3-02:** `PREPARE_UPDATE` da vc27 nao disponibiliza `trip_*`; `tools/prepare_check.py gate` reprova corretamente. O metodo alternativo de snapshot da base SQLite ainda NAO foi demonstrado no emulador. **Instalacao bloqueada ate prova e autorizacoes aplicaveis.**
- **Fonte NWD:** velocidade constante sem mudanca de valor pode vencer aos 3 s, por ausencia de prova de aquisicao nova. Fallback OBD e necessario; o limite fisico nao esta calibrado.
- **CI verde nao prova carro funcionando.** USB real, HFP, SPP, AA, CAN, volume/EQ e mediacao de viagem permanecem pendencias de campo.

## Como usar este pacote

1. Leia `09_PROMPT_INICIAL_COPIAR.txt` e cole no Codex aberto em `C:\308OS`.
2. O coordenador deve ler `CLAUDE.md`, `SESSION_HANDOFF.md`, `STATUS.md`, `docs/STATE_MATRIX.md`, `docs/plans/INTERFACE_E_FECHAMENTO_V3_2026-12-07.md`, V3-15 e V3-13 antes de mudar codigo.
3. Confira `git status`, `git remote -v`, `git log -5 --oneline` e a situacao de `main`/`origin/main`. Nao sobrescrever alteracoes locais nem fazer reset.
4. Cumpra as ondas em `01_ORQUESTRACAO_CODEX.md`, contratos de `agentes/` e tarefas numeradas em `tarefas/`.
5. Ao terminar, preencha `modelos/RELATORIO_FINAL.md`, `modelos/MANIFESTO_CANDIDATO.json` e `11_MATRIZ_TAREFAS.csv` no workspace com evidencias reais.

**Foco de produto:** um launcher Peugeot 308 simples, legivel, rapido e confiavel no Android 7.1.1 de 1024x600; nao iniciar uma nova arquitetura de ROM.
