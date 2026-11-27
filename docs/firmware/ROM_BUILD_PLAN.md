# ROM_BUILD_PLAN — plano da Custom ROM 308 OS

Estratégia escolhida: **D agora → A após recuperação comprovada → C em pesquisa** (ANDROID_UPGRADE.md).

## ROM "308 OS 7.1" (estratégia A)
| Etapa | Ação | Ferramenta | Status |
|---|---|---|---|
| 1 | Base = backup B3 da própria central | scripts/07, toolkit fw | aguardando conexão |
| 2 | Identificar formato (ext4 raw/sparse, IMAGEWTY, NAND) | `toolkit fw identify` | pronto (parsers testados com sintéticos) |
| 3 | Extrair `system` (7-Zip/WSL) para `firmware/extracted/` | 7-Zip / debugfs | pronto |
| 4 | Receita JSON (apps, bootanimation, props, branding) | `toolkit rom validate/plan/apply` | ✅ implementado |
| 5 | Debloat apenas de apps **comprovadamente** dispensáveis (exige `evidence`); NWD protegidos | rombuilder `PROTECTED` | ✅ regras |
| 6 | 308 Shell como `priv-app` HOME, mais permissões privilegiadas (whitelist XML) | receita | planejado |
| 7 | Reconstruir `system.img` (make_ext4fs/e2fsdroid; contextos SELinux inertes: central `Disabled`) | WSL | ⛔ bloqueado (ext4: inspeção apenas) |
| 8 | Reempacotar IMAGEWTY ou pacote de atualização | OpenixCard / formato NWD | ⛔ bloqueado (IMAGEWTY: inspeção apenas) |
| 9 | Assinatura: build test-keys (o dispositivo aceita test-keys; manter coerência) | apksigner/signapk | planejado |
| 10 | Validação: `fw compare`, `recovery.check_compat`, boot em bancada | toolkit | planejado |

## Laboratório de ROM (E7) — fixtures artificiais

`toolkit.rombuilder.run_lab(workdir)` (código em `toolkit/fwlib/lab.py`, fixtures em `toolkit/fwlib/fixtures.py`, testes em
`tests/test_romlab.py`) executa **inventariar → extrair → modificar → reconstruir → comparar** por formato, só com arquivos
ARTIFICIAIS gerados em tempo de teste (nada versionado, **nenhuma imagem real**, não aceita entrada externa, exige pasta vazia).
"Reconstrói" = gera um arquivo novo de laboratório a partir de uma fixture; **não** autoriza reconstruir imagem real:
`BLOCKED_OPS` (`rebuild_system_image`, `rebuild_imagewty`, `modify_boot`, `modify_bootloader`, `sign_ota`, `update_mcu`) continua em vigor e
habilitar qualquer escrita de imagem real exige ADR. O resultado é determinístico (SHA-256 das fixtures fixados no teste).

| Formato | Inventariar | Extrair | Modificar | Reconstruir | Suporte | Observações |
|---|---|---|---|---|---|---|
| boot/recovery Android v0 | sim | kernel, ramdisk | sim | sim (`bootimg.repack`) | **reconstrói (fixture)** | roundtrip byte-idêntico; ramdisk = blob opaco (sem cpio) |
| boot/recovery Android v1 | sim | + recovery_dtbo | sim | sim | **reconstrói (fixture)** | idem |
| boot/recovery Android v2 | sim | + dtb | sim | sim | **reconstrói (fixture)** | tail (assinatura) preservado byte a byte, **não revalidado** |
| boot v3+ / vendor_boot | só detecção | não | não | não | **não suportado** | parser recusa `header_version` ≥ 3; `VNDRBOOT` só por magic |
| Android sparse | sim | → raw | sim (no raw) | sim (`raw_to_sparse`) | **reconstrói (fixture)** | chunks RAW/FILL/DONT_CARE; sem CRC32; igualdade byte a byte do sparse depende da escolha de chunks |
| ext4 | superblock | não (7-Zip/WSL) | não | não | **inspeção apenas** | `metadata_csum` lido como flag; checksums internos não verificados |
| IMAGEWTY (clara) | cabeçalho + entradas | sim (por subtype) | não | não | **inspeção apenas** | layout validado só contra sintético; checksums **não verificados** (o parser não lê nenhum campo de checksum) |
| IMAGEWTY (criptografada) | só "encrypted" | não | não | não | **inspeção apenas** | sem magic em claro, `detect` retorna `unknown` (limitação) |
| diretório extraído | manifesto | — | overlay/receita | cópia de trabalho (não gera imagem) | **alvo de overlay** | ver abaixo |

### Assinaturas e checksums existentes (registrados, nunca substituídos)
- boot.img: campo `id` do cabeçalho. `bootimg.compute_id` recalcula pelo algoritmo do mkbootimg.py do AOSP (SHA-1 de cada componente + tamanho u32 LE) —
  **provável**, não verificado contra imagem NWD real. `repack` **preserva** o `id` original; após modificar, `id_matches_content` passa a `False`
  (id desatualizado, relatado, não corrigido). Decisão pendente do arquiteto: recalcular ou não o id numa imagem real.
- boot.img tail (assinatura/verity, se houver): preservado como blob; qualquer alteração o invalida. Formato do tail da central: **não verificado**.
- IMAGEWTY: `sha256` por entrada é calculado pelo laboratório (não é checksum da imagem). Checksums/verify da IMAGEWTY: **não verificado**.
- sparse: campo `crc` = 0 nas imagens geradas; sem CRC32 a preservar.
- Chaves: nenhuma é gerada, trocada ou usada; nenhum boot é declarado validado.

### Metadados do diretório extraído (arquivos, permissões, UID/GID, symlinks, xattrs, SELinux)
`toolkit/fwlib/fsmanifest.py` gera o manifesto (tipo, tamanho, sha256, modo, uid, gid, destino de symlink, xattrs, contexto) e compara dois manifestos
campo a campo. Fontes: `stat`/xattr (somente POSIX) e **sidecar `308os_fsmeta.json`** (schema `308os.fsmeta/1`, formato **interno** do 308 OS; **não** é
`fs_config`/`file_contexts` e não foi validado contra make_ext4fs/e2fsdroid). Neste ambiente (Windows) o fs **não** representa modo/UID/GID/xattr/SELinux nem
(sem privilégio) symlinks: esses metadados vêm do sidecar e symlinks ficam `declared_only`. `probe_support()` mede em runtime; os testes POSIX
(modo/symlink/xattr reais) usam `skipUnless` e **não foram executados** no Windows (2 skips). `shutil.copytree` roda com `symlinks=True`; em Linux sem root,
UID/GID/xattr/SELinux não sobrevivem à cópia: têm de ser aplicados pela ferramenta que gerar a imagem (fora de escopo). Contexto SELinux em overlay = metadado inerte + aviso.

## Overlay declarativo (schema `308os.rom-overlay/1`)
Componentes: `launcher` (app com role HOME, priv-app por padrão), `app`, `bootanimation`, `assets` (diretório → destino), `remove_app` (com `evidence`);
cada um aceita `meta` (`mode`, `uid`, `gid`, `selinux_context`, `xattrs`; setuid/setgid recusado). `compile_overlay` converte para a receita existente e **um único**
`validate`/`apply` decide (sem caminho paralelo). `inventory` (`{pacote: caminho do APK}`) permite checar caminhos; sem ele, o mapeamento caminho→pacote
**não é verificável** (limitação; vira aviso).
```json
{"schema": "308os.rom-overlay/1", "name": "308os-ui", "base": "firmware/extracted/system_backup",
 "components": [
  {"kind": "launcher", "name": "Os308Shell", "package": "br.os308.shell", "src": "app-release.apk", "meta": {"mode": "0644", "uid": 0, "gid": 0}},
  {"kind": "bootanimation", "src": "assets/bootanimation/bootanimation.zip"},
  {"kind": "assets", "src": "assets/308os", "to": "system/media/308os"}]}
```

### Componentes originais OBRIGATÓRIOS (`toolkit/fwlib/required.py`)
29 nomes: os **28 pacotes coletados** da central (24 `com.nwd.*` + `com.android.launcher`, `com.android.car.setting`, `com.android.settings`, `com.bt.bc03`)
mais o framework `android` e tudo sob `system/framework/`. Proveniência: `diagnostics/session_20261127_121524_full/packages.json` (`simulated:false`, `mode:Live`,
`data.collected`, 28 itens); só nomes foram copiados (sem caminhos/versões/APKs); os testes nunca leem `diagnostics/` (conferência manual:
`python -m toolkit.fwlib.required <packages.json>`). `PROTECTED` = lista histórica ∪ obrigatórios. O builder **recusa**: remover/desativar obrigatório (por pacote **ou** por `apk_path` via inventário),
sobrescrever o APK de um obrigatório, substituir `com.android.launcher` (o launcher 308 é **adicionado**; a escolha de HOME é preferência de runtime, fora do overlay),
tocar `system/framework/`, destinos fora da raiz (`..`), setuid/setgid e `remove_app` sem `evidence`/`package`. Defesa em profundidade: pós-verificação por sha256 na cópia de trabalho
(falha → cópia apagada). O critério "obrigatório" é decisão de projeto (a revisar pelo arquiteto), não fato do firmware.

## Exemplo de receita
```json
{
  "name": "308os-7.1-alpha",
  "base": "firmware/extracted/system_backup",
  "operations": [
    {"op": "add_app", "name": "Os308Shell", "priv": true, "src": "android/app/build/outputs/apk/release/app-release.apk"},
    {"op": "set_bootanimation", "src": "assets/bootanimation/bootanimation.zip"},
    {"op": "set_prop", "key": "persist.308os.version", "value": "0.1.0"},
    {"op": "remove_app", "package": "com.example.bloat", "apk_path": "/system/app/Bloat/Bloat.apk", "evidence": "não referenciado por nenhum serviço NWD (relatório nwd-re)"}
  ]
}
```

## Fatos novos que condicionam o plano (coleta real session_20261127_121524_full)
- eMMC `mmcblk0` com `mmcblk0boot0`/`mmcblk0boot1` (4 MiB cada) e `mmcblk0p3` de 1 KiB (provável contêiner estendido): `partitions/proc_partitions.txt:6,21-22` (confirmado).
  As áreas boot0/boot1 do eMMC **não** aparecem no by-name: cobertura no backup e papel (boot0 Allwinner?) **não verificados**.
- by-name com 16 partições (`boot` p6 16 MiB, `recovery` p14 32 MiB, `system` p12 2 GiB): `partitions/byname.txt`, `kernel/cmdline.txt` (confirmado).
- `carconfig` (p8) montada **rw** em `/nwdappconfig` (ext4): `partitions/mounts.txt:15` (confirmado). Fora de qualquer receita/overlay: nenhum caminho de `/nwdappconfig` é alvo.
- Kernel 3.10.65 **sem SELinux compilado** (`kernel/config.gz:3368` `# CONFIG_SECURITY is not set`, sem linhas SELINUX) e SELinux `Disabled` (`kernel/selinux.txt:1`, `hardware/getprop.txt:177`) — confirmado. Contextos SELinux/`add_service`
  não têm política a respeitar nesta central, mas a ausência de MAC é fato de segurança, não folga.
- FEL (BootROM Allwinner, `1f3a:efe8`) é recurso da **família** (provável); depende de acesso a **USB OTG e da placa**: porta OTG **ainda não identificada**, cabo A–A falhou
  (não repetir). Sem FEL comprovado, nenhuma imagem real é reconstruída/gravada (RECOVERY_PLAN.md).

## Otimizações candidatas (validar com medição — PERFORMANCE.md)
`dalvik.vm.heapgrowthlimit`/`heapsize` coerentes com 2 GB, `ro.config.low_ram=false`, animações 0,5×, desativar apps de fundo
não usados (iGO duplicado, apps de TV) **com evidência**, zram (se o kernel tiver suporte), dex2oat `speed` para o 308 Shell.

## Bootanimation
`assets/bootanimation/` (a gerar): `desc.txt` 1024 600 30 + frames PNG com a identidade 308 OS.
O BootOverlay do app reproduz o mesmo visual.
