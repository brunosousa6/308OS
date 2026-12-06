# RECOVERY_CHECKLIST — níveis de recuperação R0–R4 (laboratório B3, offline)

> **Regra:** nenhuma ROM/imagem é "pronta para instalar" sem um nível de recuperação **comprovado** que cubra a falha possível.
> Hoje só R0 (integridade de arquivos) e R1 (camada app) têm evidência; **R2, R3 e R4 NÃO foram comprovados**.
> Este documento não autoriza flash, OTA, FEL, ADB contra a central, remount, setprop nem atualização de MCU.

**Definição única da escala (vale para RECOVERY_PLAN.md, `toolkit/recovery.py:PROCEDURES` e `toolkit/recovery_lab.py`).** O RECOVERY_PLAN só mapeia falha → nível e referencia esta tabela; as numerações antigas do PLAN (R0 app … R4 MCU) foram abandonadas em 2026-12-06.

| Nível | Significado | Falha que cobre |
|---|---|---|
| R0 | backup B3 íntegro em 2 cópias (pré-requisito de tudo; não é "recuperação") | — |
| R1 | reinstalar o app (camada app, ADB) | app trava como HOME |
| R2 | restaurar `system` pelo recovery NWD | /system alterado; boot quebrado com recovery acessível |
| R3 | restaurar eMMC por bancada/FEL (sunxi-fel, PhoenixSuit) | sem boot |
| R4 | unidade sem boot, sem recovery e sem FEL | sem rota comprovada |
| (fora da escala) | atualização/restauração de MCU | **PROIBIDA**, sem procedimento conhecido |

Restaurar arquivo de `/system` por ADB root exige remount rw: proibido nesta fase e **não** é nível de recuperação.

Classes de fato: **confirmado** / **provável** / **não verificado**; "comprovado" = exercitado com resultado registrado; "NÃO COMPROVADO" = nunca exercitado.

## Validação automática (somente leitura)

```
python -m toolkit recovery lab-check <dir_backup> [--candidate <dir>] [--copy <dir_copia> ...] [--json]
```
Padrão de `--candidate`: `firmware/builds/308os-7.1-0.2/`. Confere: `backup.verify` do backup (arquivo, tamanho, SHA-256; política D1 **sem** opt-in),
cada `--copy` (SHA-256 dos itens B3 contra o manifesto do original), a candidata (`manifest.json` × `SHA256SUMS` × `<img>.sha256` × imagem recalculada,
e `input.sha256` = `system` do backup) e imprime R0–R4. Saída 0 = nenhuma divergência de integridade (isso **não** significa recuperável); 1 = artefato
corrompido/divergente/ausente. Falta de cópia ou política D1 pendente aparecem como "parcial"/aviso, não como falha. Nada é escrito (teste de snapshot em `tests/test_recovery_lab.py`).
A independência física do meio das cópias **não** é verificável pelo comando.

---

## R0 — Backup B3 íntegro e em 2 cópias
- **Pré-condições:** backup de partições real (não simulado) com `sha256sum` de origem ou política D1 decidida; segunda cópia em outro meio (`tools/copy_backup.py <backup> <destino>` gera `SHA256SUMS` + `COPY_VERIFY.json`).
- **Artefatos** (`BACKUP_PLAN.md`): `backups/<sessão>/manifest.json`, `system.img` (B3; `vendor` se existir), demais `*.img` by-name; cópias em `--copy`.
- **Evidência:** **confirmado** — `lab-check` real somente leitura (2026-12-05): arquivo, tamanho e SHA-256 do `system` (e demais itens) do backup `session_20261127_175531` conferem com o manifesto; candidata `308os-7.1-0.2` tem `input.sha256` = `system.img` do backup. **Não verificado** — status geral do backup é PARCIAL (política D1 `sha1-origin+sha256` pendente; cobertura 0/12 no veredito estrito, arquivos íntegros) e a 2ª cópia independente depende do usuário. Integridade **não** prova restauração.
- **Parar quando:** qualquer SHA-256 divergir, item ausente/`.part`, backup simulado, ou menos de 2 cópias verificadas. Sem R0, nenhum nível acima vale.

## R1 — Reinstalar o app (camada app)
- **Pré-condições:** ADB utilizável (Wi-Fi intermitente); APK anterior arquivado em `backups/apk/` com SHA-256; alvo = pacote próprio `br.os308.*`.
- **Artefatos:** `backups/apk/*.apk`, `docs/RELEASE.md` §4 (`install -r`, `-d` só em debuggable, mesma chave), reversão no `docs/RUNBOOK_CENTRAL.md`.
- **Evidência:** **comprovado em campo** — atualização 0.5.0 → 0.5.1 por ADB e desinstalação do eval/HUR (STATUS.md, Diário 2026-12-05 10:10–10:45 "CAMPO … 0.5.0 → 0.5.1 instalada" e a linha "Instalado: launcher 0.4.2-alpha … eval e HUR desinstalados"). **Não verificado** — recuperar um HOME travado **sem** ADB (tela inutilizável); desinstalar o app perde configurações (RELEASE.md:32).
- **Parar quando:** ADB não responder, pacote não for o próprio, ou a ação exigir `pm uninstall` de app NWD. Não subir de nível sem autorização.

## R2 — Restaurar `system` por recovery
- **Pré-condições:** R0 comprovado; recovery NWD acessível (tecla ADC ou `adb reboot recovery`) com ADB autorizado por USB ou console UART; `ls -la /cache` sem `update.zip`/`onlywipedata`/`otaupdateandwipedata` e nenhum pendrive ligado.
- **Artefatos:** `system.img` do backup (sha conferido), partições `boot`/`recovery`/`env`/`misc`/`bootloader` do backup, `ROLLBACK.md` da candidata (o `lab-check` confere que existem e batem o SHA-256).
- **Evidência:** **NÃO COMPROVADO** — o recovery nunca foi aberto na central; a restauração nunca foi testada (RECOVERY_PLAN.md:11,60-62). **Provável** — o recovery **não tem Wi-Fi** (só `adb` por USB/console serial; RECOVERY_PLAN.md:54), logo sem porta USB OTG identificada não há acesso. **Não comprovado** — reação a `/cache/update.zip` e `/usbhost/update.zip` (apenas strings do binário; `CACHE_UPDATE_ZIP_RE.md`). **Confirmado** — o ramdisk do recovery contém `adbd`, `busybox` e `make_ext4fs`; o que não se sabe é se o PC é autorizado.
- **Parar quando:** o recovery não aparecer; ADB `unauthorized`/ausente; qualquer arquivo de gatilho em `/cache`; hash do `system.img` divergir. Nada de `dd`/`fastboot flash` sem ADR, autorização e ensaio em bancada.

## R3 — Restaurar eMMC por bancada/FEL
- **Pré-condições:** porta USB OTG ou ponto de teste localizado; `sunxi-fel ver` respondendo; ensaio prévio numa 2ª unidade K2001 ou placa de mesmo SoC; backup que inclua `mmcblk0boot0/1` e a área antes da 1ª partição.
- **Artefatos:** imagens by-name do backup, `boot_regions` (scripts/11), `docs/recovery/FEL_RESEARCH.md`.
- **Evidência:** **NÃO COMPROVADO** — FEL nunca respondeu nesta placa; OTG não identificada; cabo A–A falhou (HARDWARE.md:42,55). **Provável** — FEL é recurso da família Allwinner (USB `1f3a:efe8`). **Não verificado** — lacuna do backup: `mmcblk0boot0/1` (4 MiB cada) e `mmcblk0p3` listados em `regions_outside_by_name` com `included: false`; papel desconhecido (RECOVERY_PLAN.md:63).
- **Parar quando:** sem FEL respondendo em bancada não existe R3. Não improvisar na unidade do carro.

## R4 — Unidade sem boot (sem recovery e sem ADB)
- **Pré-condições:** R3 comprovado em bancada, ou unidade/placa sobressalente idêntica; imagem de origem íntegra (R0).
- **Artefatos:** backup R0 em 2 cópias; documentação do fabricante NWD (inexistente no repositório).
- **Evidência:** **NÃO COMPROVADO** — não há procedimento conhecido nem testado (RECOVERY_PLAN.md:13-19). Atualização de MCU permanece proibida justamente por não ter caminho de volta.
- **Parar quando:** sem R3 comprovado, a decisão é do usuário (assistência/fabricante NWD). O toolkit não executa nada.

---

## Quadro resumo (estado em 2026-12-05, offline)

| Nível | Estado | Base |
|---|---|---|
| R0 | **parcial** — arquivos íntegros; D1 pendente; 2ª cópia a confirmar com `--copy` | `lab-check` real, somente leitura |
| R1 | **comprovado** (ADB funcionando); HOME travado sem ADB não verificado | STATUS.md (Diário 2026-12-05, CAMPO) |
| R2 | **não comprovado** | RECOVERY_PLAN.md:11,60-62 |
| R3 | **não comprovado** | HARDWARE.md:42,55 |
| R4 | **não comprovado** | RECOVERY_PLAN.md:13-19 |

Limites do laboratório (B3): os parsers e fixtures (`toolkit/fwlib`, `tests/test_imglab.py`) validam o **toolkit**, não a central. `BLOCKED_OPS`
(`rebuild_system_image`, `rebuild_imagewty`, `sign_ota`, `modify_boot`, `modify_bootloader`, `update_mcu`) continua bloqueado. Toda saída de imagem passa por
`toolkit/fwlib/pathguard.py`; `rom/*.sh` e scripts PowerShell **não** usam essa guarda (pendência registrada).
