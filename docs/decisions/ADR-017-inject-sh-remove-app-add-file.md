# ADR-017 — Estender `rom/inject.sh` com `remove_app` (disable) e `add_file`

Status: **aceito pelo arquiteto, revisável** (2026-12-06). Complementa ADR-010 (injeção mínima) e sua emenda (`/system/app`, menor privilégio).

## Contexto
`rom/inject.sh` só aceitava `add_app` + `set_prop`; os perfis 0.4 conservador/experimental (remover Chrome/YouTube/dvd/preview360/hdback.catchpic; hosts de privacidade) não eram construíveis. Nada disso grava na central: o script opera em **cópia** do `system.img` (do backup, fora do eMMC) com `debugfs -w` em WSL/Linux; nunca monta, nunca usa `dd of=`, ADB ou dispositivo de bloco.

## Decisão
1. `inject.sh` passa a aceitar `remove_app` e `add_file`, validados por `rom/inject_plan.py` (que também roda `rombuilder.essential_checklist`):
   - **`remove_app`** só `mode=disable`, com `evidence` e `reversal`, pacote fora de `rombuilder.PROTECTED`/essenciais do grafo, caminho `system/(app|priv-app)/[<Dir>/]<arq>.apk`. Implementação: `ln` + `unlink` (equivale a rename; `rename` não existe no debugfs 1.47) do `.apk` para `/.308os-removed/<mesmo caminho>` (inode, modo, dono e rótulo SELinux preservados; **nada é apagado**; diretórios novos herdam metadado/rótulo de `/app`). Se `/.308os-removed` já existir no original, recusa.
   - **`add_file`** só em `system/etc/`, nunca recovery (`install-recovery.sh`, `recovery-from-boot.p`, `recovery-resource.dat`), `src` com SHA-256 conferido, modo sem setuid/setgid, uid/gid 0; rótulo SELinux copiado do arquivo substituído ou de um arquivo-irmão (aborta se ausente).
   - Ops `optional` (hosts de privacidade, whitelist privapp) **não entram por padrão**: exigem `INJECT_OPTIONAL=<id>[,<id>]`.
2. **`DRY_RUN=1`**: valida receita e original (SHA-256 contra manifesto e receita, e2fsck) e imprime os comandos `debugfs`, sem criar imagem.
3. Verificação pós-escrita na cópia: e2fsck sem problema novo, metadado/rótulo/conteúdo de cada item, arquivos de controle inalterados. A imagem final continua **não gravada em lugar nenhum**; flash segue bloqueado (ADR-010: recuperação comprovada + autorização expressa).
4. Operações bloqueadas continuam: `modify_boot`, `modify_bootloader`, `update_mcu`, `rebuild_*`, `sign_ota`.

## Consequências
- Os 3 perfis 0.4 passam a ser construíveis (offline) a partir do `system.img` original; reversão = regravar a imagem original (sha `ed8562d8…bda49`) ou a anterior, ou desfazer o `ln`+`unlink`.
- `remove_app` por `disable` deixa o diretório do app (libs/oat) na imagem; o PackageManager não encontra o APK e ignora o pacote. Efeito real **não verificado em hardware**; cópia do app em `/data` (atualização da Play) sobrevive como app comum (provável).
- `remove_app` não confere o pacote do APK removido (sem aapt no script): a receita é a fonte, conferida por `romprofiles` contra o índice real da ROM.

## Revisitar quando
- Houver recuperação física comprovada e autorização para gravar; ou se o disable por `rename` provocar problema no boot (voltar a remoção para runtime `pm disable-user`).
