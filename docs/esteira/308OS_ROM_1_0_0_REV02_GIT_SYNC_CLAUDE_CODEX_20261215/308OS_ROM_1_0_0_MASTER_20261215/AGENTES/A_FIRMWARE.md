> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Agente A — Firmware ARM32 / ROM Builder
MODEL: Claude Sonnet, high. REPORT TO: Opus. WORKTREE: `worktrees/rom100-fw`. OWNER: `rom/`, `tools/re/gocsdk/`, novo `docs/releases/1.0.0/firmware`, firmware/modified (local ignorado).

**Deliverable:** `gocsdk_xr829` SHA13d841..., receita 1.0.0, `system.img`, 3 OTA, testes negativos e `provenance` com leitura de dentro da imagem.

1. Nao reinvestigar a causa do SPP do zero: ler `docs/rom09/BT_ROOT_CAUSE.md` §9.5/§10 e `tools/re/gocsdk/emulate_104f0.py`; validar SHA fonte `358662...` e byte diff 0x104f6..0x10513. Rodar `CODIGO_REFERENCIA/scripts/apply_gocsdk_dualpass.py` como verificador/origem do patch.
2. Testar `tests/test_rom09_bt_emulation.py` e modelo SPP, inclusive variantes 0xff, socket pendente, ordem reversa, 2 conexoes e 0 fds. Documentar risco residual do pendente.
3. Implementar `rom/recipe_guard_100.py`, `rom/make_recipe_100.py`, `rom/build_100.sh`, `rom/ota/stage_100.py`; nao eliminar guardas 0.9. `inject_plan.py` gera replacement, `inject.sh` deve **aplicar de verdade** na imagem de trabalho, readback e metadados. `stage_100.py` fecha os checks de assinatura e SHA.
4. Integrar flags rom 1.0.0, launcher e overlay em `/system/etc/308os_rom_features.json` (caminho real confirmado no baseline da receita). Compilar APK real assinante igual e embutir exatamente esse artefato.
5. Preservar NWD: SystemService, CarSetting, Radio, BT, MCU, Backcar, calls. Ocultar UI OEM sem remover backend. Diferenciar `APK_1.0` vs `ROM_1.0` em teste.
6. Rodar `rom/check_images.sh` com allowlist, `e2fsck`, selinux xattr, hash internal, repo CI; gerar `ROM_100_NATIVE` em pendrive e comparar arquivos depois de reinserir.
7. Nao instalar remotamente sem o operador fisico; experimento autorizado, nao pedir nova permissao para cada RC. Definir rollback ROM08 original e manifest. No fechamento: SHA real, diff logico completo, testes e arquivos gerados.

**DONT:** trocar firmware de XR829 vindo de outra placa; alterar bootloader, boot/recovery, MCU; incluir original NWD no Git; gravar em /dev durante build; liberar `replace_system_binary` genérico por env var; tratar aprovado em Unicorn como validado em campo.
