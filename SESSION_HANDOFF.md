# SESSION_HANDOFF

**Sessão:** 2026-11-27 (Opus 5.5, arquiteto) · **Fase:** 1B — esteira offline (`308_OS_FASE_1B_MODO_ESTEIRA.md`)

## Concluído (commits locais)
| Lote | Commit | Entrega |
|---|---|---|
| E3+E5 docs | 6cbadf4 | HARDWARE/KERNEL (matriz), ANDROID_AUTO (HUR 8.2 + AOA 18d1:2d00 observados), NEXT_CONNECTION §4b |
| E4 | 1880563 | Digital Twin `308os.twin-scenario/1`, replay Python/Java com paridade, provider no Shell; AUDIO_SYSTEM |
| E5/E6 | 9a0564c, 0edbc04 | backend de projeção; estados honestos; galeria API 36 em `diagnostics/gallery_20261127/`; gates D1–D6 |
| E1 | 011e282, 4e23eaa | `nwd-re` (28/28: 9 completos, 19 parciais, 0 falhos); quadro MCU F0 validado (3 178 amostras); broadcasts passivos |
| E2 | 1e8bf77 | falso OK corrigido (verificação por artefato); `-HashPolicy`/`-DoubleRead`/`-Batch` (D1 pendente) |
| E7 | 1a25d8c | laboratório de ROM com fixtures artificiais; overlay com obrigatórios |
| redação | 38a0d08 | IMEI não apaga hex do MCU |
| coleta | (este commit) | 05 coleta /nwdappconfig + framework NWD compilado; 10 lê `settings get system mcu_*` |

## Testes (último resultado)
Python 180 OK (2 pulados) · PowerShell 171/171 · Android JVM 78/78, lint/assemble eval OK.

## Redesenho visual (concluído, `ad8fe01`)
- Tema `308os.theme/1` + editor; pacote de marca local `assets_local/marca/` (nunca versionar); galeria v2 em `diagnostics/gallery_20261127_v2/`.
- Pendente: esfumaçar a borda da foto do carro; `logo.png` do usuário; validar layout/desempenho na central (API 25).

## Decisões pendentes do usuário
D1–D6 (STATUS.md). Novas:
- ADR para callbacks de leitura em KernelService/CanService (exportados sem permissão e com superfícies de ESCRITA; hoje proibidos).
- `id` do boot.img em imagem real.
- systemui como obrigatório.
- Backup de mmcblk0boot0/1 e de `alog`.
- AVD API 25 (download de ~1 GB) para medir na mesma API.

## Próxima ação (atualizado 2026-11-27 19:50)
- **Central:** backup ÍNTEGRO 12/12 (`backups/session_20261127_175531`). APK eval **instalado** (H4). Provider `nwd_can` conecta, mas a caixa CAN **não** envia rotação nem temperatura do motor.
1. Corrigir o destaque do botão de fonte em Ajustes; ligar ré, faróis e portas aos broadcasts confirmados (STATUS, entrada de 19:50) no provider `nwd_can`.
2. Modo aprender do volante (TASKS).
3. OBD ELM327 Bluetooth quando o usuário tiver o adaptador (caminho B para rotação e temperatura).
4. H5 (tela inicial) só com nova autorização.
- Ao ligar o motor, o ADB pelo Wi-Fi pode cair; reconectar com `adb connect`.