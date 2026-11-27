# ROADMAP — 308 OS

| Fase | Objetivo | Critério de saída | Risco ao hardware |
|---|---|---|---|
| **0. Offline** (atual) | Pesquisa, ferramentas, scripts, toolkit, UI e Vehicle API simulados | Entregáveis do §16 prontos; NEXT_CONNECTION.md | Nenhum |
| **1. Levantamento** | Executar `run_diagnostics.ps1` na central (somente leitura) | Mapa de partições, APKs NWD e vendor coletados e verificados (SHA-256) | Nenhum (leitura) |
| **2. Backup completo** | Dump de partições autorizado, verificação e cópia offline dupla | Backups validados e catalogados no Recovery Manager | Baixo (leitura de blocos) |
| **3. Recuperação comprovada** | Identificar e **testar** um caminho de recuperação (PhoenixSuit/FEL/cartão SD) | Restauração bem-sucedida documentada | Médio — exige autorização |
| **4. 308 OS como app/launcher** | Instalar o APK como app comum, depois como HOME | Ré, volante, rádio, áudio, BT intactos | Baixo (removível) |
| **5. Vehicle API real** | Adaptadores somente-leitura a partir da engenharia reversa NWD | Dados reais do carro na UI | Baixo |
| **6. Custom ROM estratégia A/D** | ROM baseada no firmware original (7.1.1) com 308 OS integrado | Imagem reconstruída, validada e restaurável | Alto — só após fase 3 |
| **7. Android mais recente** | Estratégia B (port) ou C (AOSP), se a matriz confirmar viabilidade | Ver `docs/firmware/ANDROID_UPGRADE.md` | Alto |

**Prioridade vigente (2026-11-27, decisão do usuário: Shell-first):**
1. Terminar o Shell offline (gates G0–G7).
2. H1 leitura → H2 backup → H3 otimização reversível do Android original ([ANDROID_OPTIMIZATION_PLAN.md](docs/ANDROID_OPTIMIZATION_PLAN.md)) → H4 `eval` → H5 `launcher` como HOME.

As fases 6–7 (ROM e Android mais recente) ficam no **backlog**, sem compromisso. ROM Builder, AOSP e downloads pesados estão suspensos. Os ADRs 001 e 004 continuam valendo sem relaxamento.

A ordem 3 → 6 é obrigatória: **nenhuma modificação de partição antes de recuperação testada.**
