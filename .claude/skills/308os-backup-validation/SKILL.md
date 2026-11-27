---
name: 308os-backup-validation
description: Validação de integridade de backups do 308 OS (tamanho, SHA-256, .part, manifesto). Use após qualquer backup ou antes de usar um backup para recuperação.
---

# Validação de backup — 308 OS

- Partições: `pwsh scripts/08_verify_backups.ps1 -BackupDir backups/<sessão>` (exit 0 = íntegro).
- Arquivos (toolkit): `python -m toolkit backups verify <nome>`.
- `ok-unverified` (sem hash remoto) → ler 2× e `python -m toolkit fw compare-images a.img b.img`.
- Backup simulado nunca vale como recuperação. Backups nunca vão ao Git nem a serviços externos.
- Registrar o resultado em SESSION_HANDOFF.md e, no primeiro backup real, em docs/recovery/RECOVERY_PLAN.md.
