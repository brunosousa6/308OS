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
Python 178 OK (2 pulados) · PowerShell 171/171 · Android JVM 59/59, lint/assemble eval OK.

## Em andamento (NÃO commitado)
- **Redesenho visual do Shell** (agente `android-developer`), conforme os 3 mockups do usuário em `assets_local/referencia/`:
  - tema editável `308os.theme/1` com editor no app;
  - pacote de marca local `assets_local/marca/` (fotos recortadas; logo Peugeot a ser fornecido pelo usuário; nunca versionar);
  - animação da porta e logo no BootOverlay.
- As mudanças podem estar parciais em `android/`. **Revisar o `git diff -- android` antes de qualquer coisa:** rodar `gradlew testEvalDebugUnitTest`, depois commitar ou descartar.

## Decisões pendentes do usuário
D1–D6 (STATUS.md). Novas:
- ADR para callbacks de leitura em KernelService/CanService (exportados sem permissão e com superfícies de ESCRITA; hoje proibidos).
- `id` do boot.img em imagem real.
- systemui como obrigatório.
- Backup de mmcblk0boot0/1 e de `alog`.
- AVD API 25 (download de ~1 GB) para medir na mesma API.

## Próxima ação
1. Revisar/concluir o redesenho (acima) e gerar a galeria v2.
2. Pedir ao usuário o `logo.png` (leão, fundo transparente).
3. Ligar o `run_lab` e o overlay à CLI (`toolkit/__main__.py`).
4. Na central (autorizado): NEXT_CONNECTION §2 → §3 (gates) → §4 (com `-Snapshot` físicos) → §4b.
