# O-00 · Baseline offline congelado (2026-12-09)

Fonte: `docs/308OS_AUDITORIA_PROFUNDA_ROM_E_ROTEIRO_OFFLINE_2026-12-09.md` §7. Workspace = `bc34366d0e9f1bdf51bc51a7678ea70996e870f6`
(`main` = `origin/main` no início; a auditoria referencia o mesmo commit, então não há delta a reconciliar).
Os pacotes de documentos não rastreados foram deixados de fora e intocados:
- `docs/308OS_CLAUDE_V5_OFFLINE_2026-12-08/`
- `docs/308OS_PACOTE_FRONTEND_OFFLINE/`
- `docs/308OS_V6_ESTEIRA_CLAUDE_2026-12-08/`
- `docs/308OS_PROMPT_COCKPIT_V2_CLAUDE.md`
- `docs/308OS_VISITA_FOCO_AUDIO_BORDO_2026-12-08.md`

## Hashes (SHA-256 completo, medidos em 2026-12-09)

| Artefato | Caminho | Tamanho | SHA-256 | Medição |
|---|---|---|---|---|
| system original (base) | `backups/session_20261127_175531/system.img` | 2 147 483 648 | `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` | `sha256sum` WSL 15:30 e `inject.sh` 16:0x; = manifesto `items.system.sha256` = receitas |
| ROM 0.4-minimo vc33 (aprovada offline) | `firmware/builds/308os-7.1-0.4-minimo/system_308os-7.1-0.4-minimo.img` | 2 147 483 648 | `4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc` | `inject.sh` e `Get-FileHash` (16:2x); **somente leitura** (`attrib +R`) |
| ROM 0.4-conservador vc23 (reprovada) | `firmware/builds/system_308os-7.1-0.4-conservador.img` | 2 147 483 648 | `c9ab81186baa2db12ac02a1888c7fc7d78a1db0175092af6e0679ca478d32a2e` | `sha256sum` WSL 15:30 |
| Cópia USB F: | `F:\308OS_STAGING\308os-7.1-0.4-minimo\system_308os-7.1-0.4-minimo.img` | 2 147 483 648 | 1ª leitura `128901a6…9786` ✗; 2ª e 3ª `4d3c356a…fdffc` ✓ | `Get-FileHash`; somente leitura. O-01 aguarda o usuário |
| APK Shell vc33 (launcher, HOME) | `backups/apk/33_launcher_1ab4e749d71c.apk` | — | `1ab4e749d71c44c0414a81fa86ed1b900198bb8ba1979b9a1e4c715ea03e7fe6` | `sha256sum` + `apksigner` (signer `7b38b249…eb681`, Android Debug) |
| Receita minimo | `rom/308os-7.1-0.4-minimo.json` | — | ver `git log` (`7992a5a`) | gerada por `toolkit/romprofiles.py` |

## Estado da varredura do USB F: (2026-12-09)

- Os arquivos presentes são só os 9 do staging, mais `System Volume Information`.
- A varredura recursiva não achou `update*.zip`, `nwd_update_param.xml`, `recovery.nwd`, `command`, `*.nwd`, `ota*`, `*.sh` nem `autorun*`.
- Não há texto `--wipe`, `wipe_data`, `wipe_cache` ou `--update_package` fora da imagem.

## Limitações registradas

- O roteiro prefere o Codex como executor, mas ele não existe neste ambiente. Os executores são subagentes Sonnet, com no máximo 2 simultâneos.
- O PC está com pouca RAM livre (~1,9 GB). Os jobs de 2 GiB rodam em primeiro plano, um por vez, porque os de segundo plano foram encerrados pelo sistema.
