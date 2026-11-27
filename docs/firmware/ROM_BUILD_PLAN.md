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
| 7 | Reconstruir `system.img` (make_ext4fs/e2fsdroid com contexts SELinux) | WSL | ⛔ bloqueado |
| 8 | Reempacotar IMAGEWTY ou pacote de atualização | OpenixCard / formato NWD | ⛔ bloqueado |
| 9 | Assinatura: build test-keys (o dispositivo aceita test-keys; manter coerência) | apksigner/signapk | planejado |
| 10 | Validação: `fw compare`, `recovery.check_compat`, boot em bancada | toolkit | planejado |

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

## Otimizações candidatas (validar com medição — PERFORMANCE.md)
`dalvik.vm.heapgrowthlimit`/`heapsize` coerentes com 2 GB, `ro.config.low_ram=false`, animações 0,5×, desativar apps de fundo
não usados (iGO duplicado, apps de TV) **com evidência**, zram (se o kernel tiver suporte), dex2oat `speed` para o 308 Shell.

## Bootanimation
`assets/bootanimation/` (a gerar): `desc.txt` 1024 600 30 + frames PNG com a identidade 308 OS.
O BootOverlay do app reproduz o mesmo visual.
