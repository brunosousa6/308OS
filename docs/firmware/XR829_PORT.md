# XR829 Wi-Fi (SDIO) — port para o kernel mainline 6.12.120 (C5)

Estado em 2026-12-05. **Fase OFFLINE.** O módulo **compila**, tem o alias SDIO correto e o `vermagic` esperado. Ele **nunca foi
carregado** (nem em kernel rodando, nem em SDIO simulado) e **não foi testado na placa**. O Bluetooth está em
`docs/research/XR829_BT_INIT.md`. Código: `rom/a10/drivers/xr829/`. Matriz: `DRIVER_PORT_MATRIX.md`.

## 1. Avaliação das fontes (somente tarballs; sem `git clone`)

| Candidata | Commit | Licença | Versão / kernel citado | Último push | Resultado |
|---|---|---|---|---|---|
| `YuzukiHD/Xradio-XR829` `main` | `ce6eec69001264ac1f8410fcd88ad376f9ab8f11` | GPL-2.0 (`license`) | base 4.x/5.4 (`KERNEL_VERSION` máx. 5.4.0); `umac/` com 47 `.c` | 2023-07-14 | descartada: não chega a 5.15 |
| `YuzukiHD/Xradio-XR829` `5.15` | `1b1766edef1fbb09530fb44113c2bb0c40df292d` | GPL-2.0 | v2.18.13 `compat5.4-linux5.4-xr829`; citações até 5.15.41 | — | quase idêntica à de Sakura-Pi |
| **`Sakura-Pi/Xradio-XR829` `5.15` (ESCOLHIDA)** | **`b7a426f0b95bf07831186e99441c6a90f5a58b8f`** | GPL-2.0 (`license`) | v2.18.13 `compat5.15-linux5.15-xr829`; testada em H3/Armbian 5.15.93 (README do BT) | 2024-11-15 | **mais recente e completa** (51 `.c` em `umac/`, 128+ arquivos; 179 linhas de diferença para a 5.15 da Yuzuki) |
| `CamberLoid/xr829` `master` | `5d9f3bc491151404dcba0a7f8b497f0c154e1884` | GPL-2.0 (`LICENSE`) | baseada no 5.4.61 do SDK D1, "STILL WIP", sem teste | 2022-05-19 | descartada |

**Por quê Sakura-Pi 5.15:** é a árvore mais nova, a única com adaptações até o 5.15 e já corrige o fork `umac/`. O 6.12 está 7 versões à
frente; nenhuma candidata o suporta, então o port é nosso.
**ID SDIO — confirmado** em `wlan/sdio.c:30-33`: `0x0020:0x2281` (XR819/XRADIO) e `0x0A9E:0x2282` (XR829); a tabela
`xradio_sdio_ids` lista os dois. Nenhuma das fontes tinha `MODULE_DEVICE_TABLE` (corrigido no patch 0008, senão não há alias de
autoload).

## 2. Comparação com o driver/firmware NWD (somente hash e strings; o `.ko` 3.10 não é reutilizado)

| Item NWD (`S212101`, extraído localmente) | sha256 | Observação |
|---|---|---|
| `xr829_core.ko` | `2b08f0d095bf816323e0e486d647fc8bb595f178e18214f738307af7d932c07e` | GPL; vermagic `3.10.65 SMP preempt mod_unload ARMv7 p2v8` |
| `xr829_mac.ko` (fork do mac80211, "IEEE 802.11 subsystem") | `6fb32ab9493e4813255283646afa7e0d727eb480e27d0234bc376a5360f5c317` | **confirma** que o NWD também carrega um mac80211 próprio (o `umac/`) |
| `xr829_wlan.ko` | `81d2260c4bc093ed52ad06f4aa179d75b1eb006334b5856036f0b71cbd5b6a60` | alias `xradio_wlan`; driver `XR_V02.16.77` |
| blobs `boot/fw/sdd/etf_xr829.bin`, `fw_xr829_bt*.bin` | `wifi/fw_expected.sha256` | firmware `XR_C09.08.52.75_DBG_02.135` |

**BSP Tina 3.10** (`/root/src/tina310/drivers/net/wireless/compat-wireless/drivers/xradio/`): contém **apenas um `Kconfig`**, sem
fonte do driver XR829 — não há como comparar código com o BSP; a comparação usa só os binários NWD. Versões (strings, **confirmado**):
`XR_V02.16.77_HT40_01.31` em `xr829_core.ko`; `XR_C09.08.52.75_DBG_02.135 2GHZ HT40 Oct 29 2021` em `fw_xr829.bin`.

O driver NWD é **2.16.77** (3.10); o portado é **2.18.13**. **Não verificado** se o `fw_xr829.bin` do NWD é aceito pelo 2.18.13 (o
repositório Sakura-Pi traz um `fw_xr829.bin` diferente, com hash distinto — não baixado nem versionado).

## 3. Estratégia do port

O driver tem duas partes: `wlan/` (driver SDIO/cfg80211, ~30 k linhas) e `umac/` (fork privado do mac80211, ~60 k). Descartamos `umac/` e
usamos o **mac80211 do kernel** (`CONFIG_MAC80211=y`, `CFG80211=y` na config K2001N): o `wlan/` só toca internos do fork em `vendor.c`.
Isso reduz a manutenção, mas **muda a semântica** onde o fork tinha extensões (§4).

Fluxo sem git: `wifi/build.sh` baixa o tarball do commit fixado (`SOURCE.pin`: repo, commit, URL, nº de arquivos e hash SHA-256 da
árvore, **fatal se divergir**), remove `firmware/` e `README.md` do tarball (blobs jamais entram), aplica os patches em ordem (primeiro
`--dry-run`), compila com `make -C <kernel> O=<out> M=<fonte> -j4 CONFIG_XR829_WLAN=m modules` e verifica ELF ARM, `vermagic` e alias.
O kernel de referência é o de `rom/a10/kernel/build_kernel.sh` (6.12.120, `ARMv7 p2v8`, sem `MODVERSIONS`; `Module.symvers` copiado do
`vmlinux.symvers` do build de referência).

| Patch | Conteúdo |
|---|---|
| 0001 | Makefile: só `wlan/`, sem `-I include/` privado nem `$(xradio_mac-y)` |
| 0002 | prefixo `mac80211_*` → `ieee80211_*` |
| 0003 | `bss_info_changed` dividido em `vif_cfg_changed` + `link_info_changed` (+ helper comum) |
| 0004 | assinaturas: `prepare_multicast`/`configure_filter` (sem `vif`), `stop(hw, suspend)`, `conf_tx` com `link_id` |
| 0005 | pequenas: `WLAN_EID_HT_OPERATION`, `get_random_u32`, `tx_status_ni`, `deflink`, `chanreq.oper`, `beacon_get(…, 0)`, `nullfunc_get(…)` |
| 0006 | APIs privadas do fork: stub de `ifdev_move`, `probereq_data_get` (via `ieee80211_probereq_get`), `vendor.c` com helpers públicos |
| 0007 | BSP/sunxi: `get_custom_mac_address` → `-ENODEV`; remove `ieee80211_init/exit` do fork |
| 0008 | `MODULE_DEVICE_TABLE(sdio, …)` |
| 0009 | `%llx` + cast em dois `printk` (u64) |
| 0010 | `%08llx` + cast no `printk` de `BSS_CHANGED_ASSOC` (u64) |

## 4. O que **não** está verificado (semântica alterada ou desconhecida)

1. `xradio_ifdev_move` virou **stub vazio** (era do fork): o caminho de **recuperação de interface** não foi portado. *(decisão do arquiteto)*
2. `get_custom_mac_address` (sunxi `addr_mgt`) retorna `-ENODEV`: o driver cai no MAC padrão/aleatório; origem do MAC da K2001N **não verificada**.
3. Respostas a *probe request* e *null/QoS-null*: trocadas por equivalentes públicos; o comportamento em AP/PS **não foi testado**.
4. A divisão `vif_cfg`/`link_info` e `deflink` assumem **um único link** (sem MLO); `changed` é repassado em `u64`, sem filtrar flags novos.
5. `ieee80211_conf.chandef` × `bss_conf.chanreq.oper` ajustado à mão; um caso de `sta.c` foi revertido por segurança — revisar com `-Warray-bounds`/teste real.
6. Carga do firmware: o driver pede `xr829/boot_xr829.bin`, `fw_xr829.bin`, `sdd_xr829.bin`, `etf_xr829.bin` (nomes do fonte); caminho real em
   `/lib/firmware/xr829/` **não verificado** no 6.12 (`firmware_class`).
7. Nenhuma execução: `insmod`, probe SDIO, `cfg80211` scan e host-wake PH18 são **todos não verificados**.

## 5. Avisos do build (log em `firmware/builds/a10-bench-20261205/xr829/xr829-build.log`, fora do Git)

0 erros, **979 avisos**: 956 `-Wempty-body` (macros de log vazias do driver), 22 `-Wmissing-prototypes`, 1 `-Wmisleading-indentation`.
Os 9 avisos `-Wformat` (u64 com `%x`) foram corrigidos pelos patches 0009/0010. Nenhum aviso foi suprimido; o que resta é ruído herdado, não indício de correção.

## 6. Artefatos (fora do Git) — `C:/308OS/firmware/builds/a10-bench-20261205/xr829/`

`xr829.ko` sha256 `b4591cda1e91345ae6a90fb8ed88f20e21a52e7462163678f3e5cf71e2968274`, vermagic `6.12.120 SMP mod_unload ARMv7 p2v8`,
alias `sdio:c*v0A9Ed2282*` presente, ELF ARM. `SHA256SUMS` cobre também o log, o `BUILD_INFO` e os artefatos do BT.
**Rótulo obrigatório: COMPILADO, NÃO VALIDADO NA PLACA.**

## 7. Firmware (blobs)

`wifi/fw_check.sh` confere os blobs locais com `wifi/fw_expected.sha256` (só hashes versionados) e, com `--stage DIR`, copia para
`DIR/xr829/` e `DIR/bt/`; **recusa** destino dentro do repositório (testado: `--stage` dentro da árvore sai com código 4 e não cria diretório; fora, sai com 0). O
"repositório" é deduzido da posição do próprio script: dentro deste worktree protege o worktree; após o merge será `C:/308OS`, e então
`--stage C:/308OS/firmware/...` também seria recusado — usar um destino fora da árvore (ex.: `/root/fwstage`). Os blobs são proprietários da NWD/Xradio e **nunca** entram no Git.

## 8. Device Tree

`rom/a10/kernel/sun8i-t3-k2001n.dts` — `&mmc3` (PI4–PI9, `mmc3_pins`) e `mmc-pwrseq-simple` com `reset-gpios = PA4` e filho `xr829`
com host-wake PH18 (`IRQ_TYPE_LEVEL_HIGH`). **Tudo `status = "disabled"`.** Polaridade do reset (`GPIO_ACTIVE_LOW`) e do host-wake:
**não confirmadas** (PA4 estava em nível alto no vivo: `wlan_regon` out hi, `K2001N_HARDWARE_MATRIX.md` §0.2). O `&mmc3` já existia no
DTS com `okay`; foi **mesclado em um único bloco e desabilitado** (o nó duplicado anterior deixava o `okay` vencer). `dtc` sem erro.

## 9. Pendências / decisões

- Arquiteto: aprovar o abandono do fork `umac/` (§3); aceitar o stub de `ifdev_move` (§4.1); a mudança `&mmc3` `okay`→`disabled` (§8).
- Antes de qualquer teste real: ADR + central ligada (fase de campo): `insmod`, polaridade de PA4, host-wake, blob NWD × driver 2.18.13.

## 7. Variante de laboratório do Wi-Fi no DT (2026-12-06)

`rom/a10/kernel/sun8i-t3-k2001n-lab-wifi.dts` inclui a base e habilita **só** `&wifi_pwrseq` e `&mmc3` (o `mmc3` consome o pwrseq por `mmc-pwrseq`).
A base permanece com os dois `disabled`. Não há `clocks`/`post-power-on-delay-ms` no pwrseq: LPO de 32 kHz e tempos **não verificados** (o
`check_k2001n_dts.py`, variante `lab-wifi`, recusa declará-los sem fonte). Escolha de driver: Sakura-Pi 5.15 (GPL-2.0), ver §1; o 6.12 mainline não tem xradio.
QEMU: boot ok e `allocated mmc-pwrseq`; sem cartão SDIO emulado, `mmc2` falha como esperado. **Validações físicas pendentes (fila):** polaridade de PA4
no boot, origem do LPO 32 kHz, tempos de reset, vmmc/vqmmc.

