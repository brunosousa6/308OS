# Fontes primárias usadas na auditoria

**Repositório:** https://github.com/brunosousa6/308OS (main, consulta de 2026-12-08).

## Commits e CI

- HEAD `e5b49ae` (2026-12-08): https://github.com/brunosousa6/308OS/commit/e5b49ae005980ea98bc7e3651c9d92ab52672974
- CI desse HEAD, 3 jobs verde: https://github.com/brunosousa6/308OS/actions/runs/48053176631
- `7e97384` — instalação Eval vc31 e campo: https://github.com/brunosousa6/308OS/commit/7e973848c532a36366d9fbf2885fe8dc5f35d1db
- `c552005` — primeira abertura/migração SQLite API25: https://github.com/brunosousa6/308OS/commit/c5520057720bd915efe43ebabca97f387d153ec7
- `3a4e78a` — visual V4, backup, testes: https://github.com/brunosousa6/308OS/commit/3a4e78a2f672cbba0f65d45bc1abcc870dde042f

## Documentos

- https://github.com/brunosousa6/308OS/blob/main/SESSION_HANDOFF.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/RELATORIO_FINAL.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-13_lab_resultado.json
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-04_CAPTURAS.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-05_FIXES_UI.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-08_CAN_VIAGEM.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-09_AA_OBD_EQ.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-10_GATES.md
- https://github.com/brunosousa6/308OS/blob/main/docs/plans/v4/V4-07_GATE_RUNBOOK.md
- https://github.com/brunosousa6/308OS/blob/main/docs/testing/VISITA_0.8.X_V4.md
- https://github.com/brunosousa6/308OS/blob/main/docs/DIRETRIZES_EXECUCAO_ECONOMIA.md
- https://github.com/brunosousa6/308OS/blob/main/android/version.properties
- https://github.com/brunosousa6/308OS/blob/main/.github/workflows/ci.yml

## Código do novo snapshot (WIP)

- `tools/legacy_snapshot.sh`
- `tools/legacy_snapshot_check.py`
- `tools/legacy_snapshot_lab.py`
- `tests/test_legacy_snapshot.py`

Todos localizados no `main` auditado. Os arquivos de `diagnostics/`, bancos e APKs arquivados não foram copiados para este pacote, e a avaliação não substitui executar os testes no workspace do usuário.
