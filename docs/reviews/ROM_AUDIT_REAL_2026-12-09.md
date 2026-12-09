# Auditoria offline da imagem REAL — ROM 7.1-0.4 (2026-12-09)

Origem: `docs/308OS_AUDITORIA_TECNICA_ROM_2026-12-09.md` (procedimento de 9 passos + P0). Tudo offline, somente leitura nas imagens
(`e2fsck -fn`, `debugfs` sem `-w`, `dumpe2fs -h`). Relatórios brutos fora do Git: `firmware/builds/audit_20261209/`.
Workspace: `08d8d3271b21cd79ba5f4e4b42791e01c64b2269` + branch `fix/rom-p0-audit-20261209`.

## Decisão

**Imagem `system_308os-7.1-0.4-conservador.img`: REPROVADO_OFFLINE.** Mesmo um APROVADO_OFFLINE não liberaria flash; a regra de decisão
da auditoria (integridade + firmware original verificável + R2 demonstrado na placa + aprovação específica) segue não atendida.

Motivos (todos CONFIRMADOS):
1. O APK dentro da imagem é o **vc23 0.6.2-alpha** (`482694…b766`), não o vc33 0.8.3-alpha que passou em campo em 2026-12-08.
2. **Sem proveniência:** não existe `firmware/builds/308os-7.1-0.4-conservador/` (o `build_dir` da receita). Estão AUSENTES o manifesto,
   o SHA256SUMS, o DIFF_REPORT, os logs de e2fsck, a cópia da receita e o `INJECT_OPTIONAL` usado. Só existe `…img.sha256`.
   O build 0.3 tem todos esses artefatos.
3. O Chrome foi desativado na imagem (movido para `/.308os-removed/app/Chrome/Chrome.apk`). A ADR-017 aceita isso, mas não houve teste R0
   em execução (`pm disable-user`), e a auditoria (item 9) exige desativação reversível, um componente por vez e com medição antes.
   O campo `gate` da receita conservador ("NÃO APLICAR sem ADR") estava desatualizado em relação à ADR-017.

## Resultados por passo

| # | Verificação | Resultado | Grau |
|---|---|---|---|
| 1 | Imagem candidata | Única 0.4 existente: `firmware/builds/system_308os-7.1-0.4-conservador.img`, 2 147 483 648 B, 2026-12-06 19:54, sha256 `c9ab81186baa2db12ac02a1888c7fc7d78a1db0175092af6e0679ca478d32a2e` (= `.sha256`). Imagem `minimo` AUSENTE (só dry-run). | CONFIRMADO |
| 2 | Artefatos de build | manifest/SHA256SUMS/DIFF_REPORT/e2fsck/receita: **AUSENTES** | CONFIRMADO |
| 3 | Base | `backups/session_20261127_175531/system.img` sha256 `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` = manifesto `items.system.sha256` = `orig_sha256` das receitas (hash completo) | CONFIRMADO |
| 4 | APK na imagem | `/app/Os308Shell/Os308Shell.apk` = vc23 `482694…`; assinante `7b38b249…eb681` (**Android Debug**). O vc33 launcher `1ab4e749…` tem o mesmo assinante, então a atualização em `/data` sobre o app de sistema é compatível na assinatura. A precedência após reset não foi testada. | CONFIRMADO (assinatura) / NÃO TESTADO (reset) |
| 5a | e2fsck original | código 4, único problema: `Padding at end of inode bitmap is not set. Fix? no` (tolerado) | CONFIRMADO |
| 5b | e2fsck candidata | código 0 (limpo; o debugfs regravou o bitmap) | CONFIRMADO |
| 5c | Diff de árvore | +6: `/app/Os308Shell` + apk, `/.308os-removed/app/Chrome/Chrome.apk` + 3 diretórios; −1: `/app/Chrome/Chrome.apk`; ~1: `/build.prop`; xattr_diff=0, sem xattr=0; 2309 de 524288 blocos diferentes. Nada em framework, kernel, recovery, carconfig, drivers, GOC, CAN, MCU, GMS ou update. | CONFIRMADO |
| 5d | build.prop | só `persist.nwd.launcher.default` (com.android.launcher → br.os308.shell) e `+ro.308os.rom=7.1-0.4-conservador` | CONFIRMADO |
| 5e | Opcionais | `/etc/hosts` e o XML privapp **não** foram injetados | CONFIRMADO |
| 6 | Testes | ROM direcionados: 84 OK (inclui 34 e2e WSL reais em ext4 pequeno). Suíte Python completa: 758 OK (relato do agente). `tests/test_scripts.ps1`: **NÃO CONCLUÍDO** (encerrado por falta de memória no PC). Android/CI: **NÃO TESTADO** (sem mudança em `android/`). AVD não substitui K2001N. | — |
| 7 | Staging | nenhum `update.zip` ou `nwd_update_param.xml` em `C:\308OS` nem nas unidades D: a G (profundidade 3) | CONFIRMADO |
| — | Prova e2e da `minimo` vc33 no 2 GB real | **NÃO TESTADO**: o build foi encerrado pelo sistema por falta de memória na etapa [1], antes de copiar. Não ficou `.part`, imagem nem processo. | — |

## Correções P0 (branch `fix/rom-p0-audit-20261209`)

| P0 | Feito |
|---|---|
| 1 Versionamento | O gerador `toolkit/romprofiles.py` passou a usar o vc33 launcher como padrão (`SHELL_APK_DEFAULT`), com assinantes medidos. As receitas 0.4 foram regeneradas pelo gerador, não editadas à mão. |
| 2 Integridade ext4 | Novo `rom/fsck_gate.sh`, compartilhado: aceita só códigos 0/4 de `e2fsck -fn`. Código ≥8 ou outro é falha operacional e nunca vira "limpo". Código 4 sem problema identificável também é falha. O conjunto de problemas é comparado ao baseline (original = só o padding; candidata = conjunto do original). `check_images.sh` agora **sai ≠0** (3/4/7). |
| 3 Destino | `inject.sh` canonicaliza a saída com `realpath -m` e exige `<raiz>/firmware/builds/`. Recusa: symlink em OUT/.part, OUT igual ao original (inclui hardlink), `backups/`, `/dev`, `/proc`, `/sys`, `.part`/sidecar preexistentes e arquivo especial. Um trap remove `.part` e sidecars em toda saída antes do `mv`. `cmp` falho sai com exit 4. |
| 4 Allowlist | `check_images.sh --recipe <receita>`: os caminhos permitidos vêm das ops. Qualquer adição, remoção, alteração ou diferença de xattr fora deles, ou chave de build.prop fora de `set_prop`, gera `ALLOWLIST_VIOLATIONS.txt` e exit 6. |
| 5 Recuperação | Sem mudança: R2/R3 seguem não demonstrados. Nenhum gatilho de instalação criado. |
| 6 Manifesto | `inject.sh` grava `<saida>.manifest.json`: sha da base, da candidata, da receita e do APK; signer; versionCode; commit; ops; `INJECT_OPTIONAL`; versões das ferramentas; gates. Status fixos: `boot_status=NAO_TESTADO`, `recovery_status=R2_NAO_COMPROVADO`, `field_status=NAO_INSTALADO`. |

Exit codes do `inject.sh`:
- 2 = destino ou uso
- 3 = receita ou original
- 4 = candidata
- 5 = debugfs
- 7 = e2fsck operacional

Exit codes do `check_images.sh`:
- 0 = ok
- 3 = original
- 4 = candidata
- 5 = relatórios
- 6 = allowlist
- 7 = operacional

Limitações conhecidas:
- Há uma janela TOCTOU entre as checagens e o `mv`, reduzida por uma re-checagem.
- Em DRY_RUN, um OUT existente continua aceito.
- Os testes e2e pulam sem WSL Ubuntu.

## Próximo passo para fechar a prova (com memória livre no PC)

```bash
# em WSL, a partir de /mnt/c/308OS (cria só uma CÓPIA em firmware/builds/)
bash firmware/builds/audit_20261209/run_build.sh
```

O script:
- gera `firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img` com o vc33;
- roda `check_images.sh --recipe`;
- roda um controle negativo: a imagem conservador contra a receita minimo **deve** sair com 6.

## P1 (não implementados nesta branch; etapas separadas)

7. Garantir uma instância única do processo do Shell (o vc27 órfão disputava o ELM327 e o SQLite).
8. Fazer o A/B dos adaptadores BT.
9. Fazer o debloat por medição, começando por R0 com `pm disable-user` no Chrome antes de qualquer imagem com remove_app.
10. Medir a thread GPS a ~200% no `system_server`.
11. Raise Bridge, só com prova de dados.
12. Áudio e AA: medir a troca AA-FM-BT.

Também fica como P1: a chave **Android Debug** no APK de sistema. Trocar a chave exige reinstalação limpa; nunca re-assinar o vc33 com outra chave.

## Atualização 2026-12-09 tarde · prova da `minimo` vc33 no 2 GB real (CONFIRMADO)

- `inject.sh` (exit 0) gerou `firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img`, sha256
  `4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc`. Gerou junto `.manifest.json` (boot NAO_TESTADO · R2_NAO_COMPROVADO · NAO_INSTALADO).
- `check_images.sh --recipe minimo` (exit 0): `added=2` (`/app/Os308Shell` + apk vc33 de 11 097 982 B), `removed=0`, `changed=1` (`/build.prop`),
  xattr_diff=0, sem_xattr=0, 2 chaves de build.prop alteradas, **allowlist=OK**. e2fsck: original tolerado (código 4), candidata limpa (código 0).
- Controle negativo: a imagem conservador antiga, comparada com a receita minimo, saiu com **exit 6**. Pegou os 4 caminhos de `/.308os-removed`, a remoção de
  `/app/Chrome/Chrome.apk` e o `ro.308os.rom` errado.
- **Decisão da imagem `minimo` vc33: APROVADO_OFFLINE** (integridade e conteúdo). Isso **não libera flash**: o boot não foi testado e a R2 não foi demonstrada.
- Cópia de staging inerte em `F:\308OS_STAGING\308os-7.1-0.4-minimo\` (pendrive FAT32 de 15,6 GB). Contém a imagem, o .sha256, o manifesto, a receita,
  os logs, `SUMMARY.txt`, `tree_diff.txt` e `LEIA-ME.txt`. Não há `update.zip`, `nwd_update_param.xml` nem gatilho de atualização (contagem 0).
- **Anomalia:** a 1ª leitura do SHA-256 no F: deu `128901a6…9786`. A 2ª e a 3ª deram `4d3c356a…fdffc`, igual ao original. A causa provável é uma leitura
  instável do pendrive logo após a cópia (não verificado). **Reconferir o SHA-256 no F: imediatamente antes de qualquer uso** e trocar de pendrive se divergir de novo.
- `pwsh tests/test_scripts.ps1`: segue NÃO CONCLUÍDO.

## Atualização 2026-12-09 noite · roteiro profundo (O-00…O-12)

Fonte: `docs/308OS_AUDITORIA_PROFUNDA_ROM_E_ROTEIRO_OFFLINE_2026-12-09.md`.

| ID | Resultado |
|---|---|
| O-00 | `docs/reviews/OFFLINE_BASELINE_2026-12-09.md` |
| O-01 | Varredura do F: limpa. **Reinserção pendente do usuário** (ejetar, reconectar, recalcular SHA-256) |
| O-02 | Gate de conteúdo por SHA-256; o teste de alteração com mesmo tamanho dá exit 6. Na imagem real: content=OK |
| O-03 | APK medido (apksigner/manifesto) × receita; divergência dá exit 3 |
| O-04 | set_prop estrito (2 chaves); falha fechada nas dependências essenciais |
| O-05 | PowerShell 254/0; Python 793 OK (4 pulados); Android JVM 1454/0 |
| O-06 | `docs/reviews/APPROVAL_OFFLINE_0.4-minimo.md` (imagem somente leitura) |
| O-07 | Vehicle Bridge v1 passiva (`vehicle/bridge`), zero TX com teste de varredura. Integração ao cockpit pendente. NÃO_TESTADO_AVD/CARRO |
| O-08 | `ObdOwnership`: LocalServerSocket abstrato, entre processos e UIDs, prioridade launcher > eval; viagem só com a trava. Não cobre o órfão vc27 sem trava. NÃO_TESTADO_AVD/CARRO |
| O-09 | `docs/field/MEDICAO_PROXIMA_VISITA.md` |
| O-10 | `docs/recovery/RECOVERY_READINESS.md`: instalação BLOQUEADA. `/res/keys` = `otacerts` (testkey AOSP, provável); a aceitação de pacote não foi verificada |
| O-11 | **BLOQUEADO**: os critérios exigem P1 provado em campo. Nenhuma 0.5 gerada |
| O-12 | STATUS, HANDOFF e STATE_MATRIX atualizados; docs 0.4 antigos marcados HISTÓRICO; textos das receitas corrigidos |

Ficou para decisão do usuário/arquiteto (detalhes no `RECOVERY_READINESS.md` §6):
- política D1/segunda cópia: `C:\308OS_BACKUP_COPIA1` e `D:\308OS_BACKUP` **não existem hoje**;
- divergências documentais de boot0 e R0;
- O-08: fail-open quando a trava não está disponível;
- integração da bridge ao cockpit.
