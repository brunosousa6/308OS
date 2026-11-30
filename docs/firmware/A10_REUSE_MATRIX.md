# K2001N — matriz de reaproveitamento para Android 10 (API 29)

Para cada driver/módulo, HAL, serviço nativo e APK do firmware `K2001N_LTDZ_S212101`: origem, licença/redistribuição, ABI,
dependências, interfaces, assinatura e a classe **reaproveitar / adaptar / substituir** (mais **descartar**: não se aplica a esta placa).
Base de hardware em `docs/firmware/K2001N_HARDWARE_MATRIX.md` (mesma legenda confirmado/provável/não verificado e mesmas abreviações de fonte).
Insumos: `firmware/extracted/S212101/{system,boot,recovery,carconfig}` (extraídos do backup `session_20261127_175531`, fora do Git, dono/modo perdidos no 7-Zip) e `diagnostics/session_20261127_121524_full/`.

**As tabelas das §3–§7 são geradas** por `python -m toolkit.fwlib.reuse` (marcadores `GENERATED`; fatos lidos dos próprios arquivos com `toolkit/fwlib/elfinfo.py` e
`apkcert.py`, testes em `tests/test_fwlib_elf.py`). A classe e a justificativa são **julgamento** declarado em `toolkit/fwlib/reuse.py` (`*_META`) e dependem de revisão do arquiteto.
Nada foi executado, carregado nem gravado.

## 1. Premissas do Android 10 e por que o BSP 3.10 não serve

| Fato | Evidência local | Classe |
|---|---|---|
| O kernel da central é 3.10.65 (gcc 4.6.3 Linaro, 2022-12-28), `.ko` com vermagic `3.10.65 SMP preempt mod_unload ARMv7 p2v8` | `S/kernel/version.txt`; `.modinfo` de todos os `.ko` (tabela §3) | confirmado |
| Android 10 exige kernel de linhas `android10-4.9/4.14/4.19` | citado no ADR-011; **fonte oficial (source.android.com, requisitos de kernel/Android Common Kernels) não consultada nesta sessão** | não verificado (valor exato do mínimo) |
| O kernel atual **não tem SELinux**: `# CONFIG_SECURITY is not set`, `# CONFIG_AUDIT is not set`, `# CONFIG_KEYS is not set`; `selinux.txt` = `Disabled`. A diretriz do projeto é manter SELinux enforcing na candidata | `cfg:3368,45,3366`; `S/kernel/selinux.txt` | confirmado (kernel) |
| Sem **DRM/KMS** (`# CONFIG_DRM is not set`): o caminho gráfico é o `disp2` do BSP + blob Mali. O Mesa `lima` e o `drm_hwcomposer` precisam de DRM | `cfg:2299`; `cfg:2330` | confirmado |
| Sem BPF de sistema (`CONFIG_BPF_SYSCALL`/`CGROUP_BPF` ausentes; só `BPF_JIT`), sem `MEMCG`, sem F2FS; o contador de tráfego é `xt_qtaguid` (`NETFILTER_XT_MATCH_QTAGUID`) | `cfg:952,114,3158,792` | confirmado (config); impacto no A10: não verificado (depende do requisito do AOSP 10 por linha de kernel) |
| Binder 32 bits (`ANDROID_BINDER_IPC_32BIT`), `ION` do BSP, `SW_SYNC` | `cfg:2950,2964,2959` | confirmado |
| `VMSPLIT_3G` + `HIGHMEM` com 2 GiB; CMA de 300 MiB na cmdline | `cfg:411,432`; cmdline | confirmado |
| **Risco inverso: kernel novo × userspace do Android 10.** A árvore pinada `v6.12.120` (`rom/a10/kernel/build_kernel.sh`) **não tem `drivers/staging/android`**: sem **ashmem** e sem **ION** (o `k2001n.config` já registra isso, linhas 6-9); só `drivers/android` (binder + binderfs) e `drivers/dma-buf/heaps` (`cma_heap.c`, `system_heap.c`). O userspace do AOSP 10 (libcutils, gralloc/ION do BSP) esperava `/dev/ashmem` e `/dev/ion` | `mainline:drivers/` (listagem local); `rom/a10/kernel/k2001n.config:6-9` | confirmado (ausência no kernel); **provável** (que o AOSP 10 ainda dependa de ashmem/ION — não verificado em fonte oficial) |
| Userspace 7.1: **todo HAL é legado** (`hw_module_t` via `libhardware`, tabela §4), nenhum `*@x.y-impl`/HIDL; não há `vendor/` Treble (só `/system/vendor/{lib,modules,media}`) | listagem de `system/lib/hw`, `system/vendor` | confirmado |
| HALs 32-bit ligados à API 25: para o A10 exigem wrapper/passthrough HIDL ou reescrita; classes `reaproveitar` são **raras** | tabela §4 | provável (comportamento do passthrough do A10: não verificado) |
| Chave de plataforma: 49 dos 66 APKs usam o certificado `715eb4d7…` (CN=Android/O=Android, autoassinado, SHA-1 `b6a1684c74d7899da8954db8957821f920c66a46`), o mesmo do `Settings` e do `SystemUI` (`framework-res.apk` não conferido). Se é a chave pública de teste do AOSP: **não verificado** (comparar com `platform.x509.pem` do tree AOSP quando existir; ADR-010 já o trata como possível). Reaproveitar APK que usa `sharedUserId=android.uid.system` exige **reassinar** com a chave do nosso build (APK modificado: licença não verificada) | §7 | confirmado (fingerprint) |

## 2. Princípios de classificação

- **reaproveitar**: o binário/arquivo roda no A10 sem mudança e a redistribuição é permitida — **nenhum item atende hoje** além de dados de configuração (ex.: tabelas de teclas) lidos como referência.
- **adaptar**: o conhecimento/código é útil, mas exige porte (driver GPL para kernel novo; HAL para HIDL; app que depende de permissão de plataforma).
- **substituir**: há equivalente aberto (mainline, AOSP, Mesa) ou o componente é específico do kernel/BSP 3.10.
- **descartar**: pertence a outra SKU/placa ou a produto fora do escopo (iPod, DiDi, Baidu CarLife, GMS).
- Licença: `MODULE_LICENSE` dos `.ko` é **GPL** (lido do `.modinfo`), o que obriga NWD/Allwinner a fornecer o fonte; **o fonte não foi obtido** (pedido formal de GPL é um passo possível). Blobs de userspace: **proprietários/não verificados**; APKs do Google: **não redistribuíveis**; apps NWD: sem licença identificável ⇒ não redistribuir sem autorização.

## 3. Drivers do kernel

### 3.1 Módulos carregáveis (`system/vendor/modules/*.ko` e ramdisk)

Todos têm vermagic **3.10.65** ⇒ **nenhum é carregável em kernel novo**; a coluna "classe" refere-se ao que fazer com a *função*. `lsmod (coleta)` = estava carregado em 2026-11-27 (não prova que o chip existe).

<!-- BEGIN GENERATED:modules -->
| módulo | onde | tam. | MODULE_LICENSE | vermagic | depends | lsmod (coleta) | função | solução no kernel novo | classe | nota |
|---|---|---|---|---|---|---|---|---|---|---|
| `8189es.ko` | vendor/modules | 1314 KiB | GPL | 3.10.65 ok | - | não | Wi-Fi/BT de outra SKU (Realtek/Broadcom) | n/a | **descartar** | o chip real é XR829 (SDIO 0A9E:2282 no dmesg) |
| `8189fs.ko` | vendor/modules | 1255 KiB | GPL | 3.10.65 ok | - | não | Wi-Fi/BT de outra SKU (Realtek/Broadcom) | n/a | **descartar** | o chip real é XR829 (SDIO 0A9E:2282 no dmesg) |
| `8723bs.ko` | vendor/modules | 1787 KiB | GPL | 3.10.65 ok | - | não | Wi-Fi/BT de outra SKU (Realtek/Broadcom) | n/a | **descartar** | o chip real é XR829 (SDIO 0A9E:2282 no dmesg) |
| `8723bu.ko` | vendor/modules | 1769 KiB | GPL | 3.10.65 ok | - | não | Wi-Fi/BT de outra SKU (Realtek/Broadcom) | n/a | **descartar** | o chip real é XR829 (SDIO 0A9E:2282 no dmesg) |
| `ad5820_act.ko` | vendor/modules | 9 KiB | GPL v2 | 3.10.65 ok | - | não | atuador VCM de foco | n/a | **descartar** | sem câmera com foco |
| `af_alg.ko` | vendor/modules | 11 KiB | GPL | 3.10.65 ok | - | não | AF_ALG (crypto userspace) | config do kernel novo | **substituir** |  |
| `algif_hash.ko` | vendor/modules | 7 KiB | GPL | 3.10.65 ok | af_alg | não | AF_ALG hash | config do kernel novo | **substituir** |  |
| `algif_rng.ko` | vendor/modules | 6 KiB | GPL | 3.10.65 ok | af_alg | não | AF_ALG rng | config do kernel novo | **substituir** |  |
| `algif_skcipher.ko` | vendor/modules | 11 KiB | GPL | 3.10.65 ok | af_alg | não | AF_ALG skcipher | config do kernel novo | **substituir** |  |
| `ar0330.ko` | vendor/modules | 13 KiB | GPL | 3.10.65 ok | - | não | sensor de câmera CSI (BSP) | n/a | **descartar** | a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS |
| `bcmdhd.ko` | vendor/modules | 847 KiB | GPL v2 | 3.10.65 ok | - | não | Wi-Fi/BT de outra SKU (Realtek/Broadcom) | n/a | **descartar** | o chip real é XR829 (SDIO 0A9E:2282 no dmesg) |
| `cyttsp5.ko` | vendor/modules | 92 KiB | GPL | 3.10.65 ok | - | não | toque Parade TrueTouch (variante) | `cyttsp5.c` (mainline) | **descartar** | só carregado com `touch_chip_type=1` |
| `cyttsp5_device_access.ko` | vendor/modules | 63 KiB | GPL | 3.10.65 ok | cyttsp5 | não | ferramenta Parade | nenhum | **descartar** |  |
| `cyttsp5_loader.ko` | vendor/modules | 13 KiB | GPL | 3.10.65 ok | cyttsp5 | não | loader de firmware Parade | nenhum | **descartar** |  |
| `dw9714_act.ko` | vendor/modules | 8 KiB | GPL v2 | 3.10.65 ok | - | não | atuador VCM de foco | n/a | **descartar** | sem câmera com foco |
| `gpio-sunxi.ko` | vendor/modules | 13 KiB | GPL | 3.10.65 ok | - | não | acesso GPIO por usuário (debug) | pinctrl-sunxi + gpiolib (chardev) | **descartar** | ferramenta de bancada do BSP |
| `gspca_main.ko` | vendor/modules | 33 KiB | GPL | 3.10.65 ok | - | não | webcam USB gspca | `gspca` mainline | **descartar** |  |
| `gt2005.ko` | vendor/modules | 20 KiB | GPL | 3.10.65 ok | - | não | sensor de câmera CSI (BSP) | n/a | **descartar** | a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS |
| `gt82x.ko` | vendor/modules | 17 KiB | GPL v2 | 3.10.65 ok | - | não | toque Goodix GT82x (variante) | `goodix.c` | **descartar** | só no ramdisk; sem input device |
| `gt9xx_ts.ko` | vendor/modules | 106 KiB | GPL | 3.10.65 ok | - | sim | toque Goodix GT9xx (único com input device) | `goodix.c` (mainline, `goodix,gt9*`) | **substituir** | endereço I2C/IRQ/reset vêm do DT da placa (não verificado) |
| `hi253.ko` | vendor/modules | 23 KiB | GPL | 3.10.65 ok | - | não | sensor de câmera CSI (BSP) | n/a | **descartar** | a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS |
| `hyn_cst3xx_ts.ko` | vendor/modules | 73 KiB | GPL | 3.10.65 ok | - | sim | toque Hynitron CST3xx (variante) | `hynitron_cstxxx.c` cobre CST3xx: não verificado | **descartar** | carregado, mas não criou input: SKU diferente (provável) |
| `imx214.ko` | vendor/modules | 14 KiB | GPL | 3.10.65 ok | - | não | sensor de câmera CSI (BSP) | n/a | **descartar** | a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS |
| `ion-kernel-use-demo.ko` | vendor/modules | 4 KiB | GPL | 3.10.65 ok | - | não | demo ION | n/a | **descartar** |  |
| `mali.ko` | vendor/modules | 337 KiB | GPL | 3.10.65 ok | - | sim | GPU Mali-400 (kernel do blob ARM, out-of-tree) | DRM `lima` (drivers/gpu/drm/lima, compat `arm,mali-400`) + Mesa | **substituir** | o blob `libGLES_mali.so` só fala com este módulo; não serve ao kernel novo |
| `mdio-sun4i.ko` | vendor/modules | 6 KiB | GPL | 3.10.65 ok | - | não | MDIO do EMAC | `mdio-sun4i` (mainline) | **descartar** | sem Ethernet usada na central |
| `nand.ko` | vendor/modules | 1230 KiB | GPL | 3.10.65 ok | - | não | driver NAND/NFTL Allwinner | n/a: a placa usa eMMC | **descartar** | só ramdisk |
| `nwd_ad_key.ko` | vendor/modules | 61 KiB | GPL | 3.10.65 ok | - | sim | teclas AD do volante/painel (GPADC) | sem equivalente pronto: `sun4i-lradc-keys` não lista o R40 | **adaptar** | escrever driver/binding mínimo ou portar o módulo (fonte GPL não obtida) |
| `pt2313.ko` | vendor/modules | 27 KiB | GPL | 3.10.65 ok | - | sim | processador de áudio PT2313 (I2C; sysfs volume/bass/treble) | nenhum (há `tda7432` em media/i2c; outra peça) | **adaptar** | presença não verificada; interface misc `audioctrl` |
| `qn8035.ko` | vendor/modules | 31 KiB | GPL | 3.10.65 ok | - | sim | FM QN8035 (provável transmissor) | nenhum | **descartar** | carregado por `touch_driver_insmod.sh`; função na placa: não verificado |
| `rda5807m.ko` | vendor/modules | 29 KiB | GPL | 3.10.65 ok | - | sim | rádio FM RDA5807M | nenhum no mainline (verificado) | **adaptar** | presença não verificada |
| `semi_touch_driver.ko` | vendor/modules | 148 KiB | GPL | 3.10.65 ok | - | sim | toque (variante, fabricante não identificado) | nenhum | **descartar** | carregado, sem input device |
| `si4754.ko` | vendor/modules | 30 KiB | GPL | 3.10.65 ok | - | sim | sintonizador/rádio Si475x | `radio-si476x.c`/`si476x.c` cobrem outra família: não verificado | **adaptar** | chip presente na placa: **não verificado**; carregado incondicionalmente pelo init |
| `ss.ko` | vendor/modules | 50 KiB | GPL | 3.10.65 ok | - | não | engine de criptografia Allwinner SS | `sun4i-ss`/crypto do R40 (nó `sun8i-r40-crypto` no dtsi) | **substituir** |  |
| `sunxi_timer_test.ko` | vendor/modules | 8 KiB | GPL | 3.10.65 ok | - | não | teste de timer | n/a | **descartar** |  |
| `sw-device.ko` | vendor/modules | 27 KiB | GPL | 3.10.65 ok | - | não | detecção de dispositivos I2C (CTP) via DT do BSP | DT estático da placa | **descartar** | só ramdisk/recovery |
| `t8et5.ko` | vendor/modules | 13 KiB | GPL | 3.10.65 ok | - | não | sensor de câmera CSI (BSP) | n/a | **descartar** | a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS |
| `tda7703.ko` | vendor/modules | 41 KiB | GPL | 3.10.65 ok | - | sim | processador de áudio/sintonizador TDA7703 | nenhum (há `tda7419.c`, outra peça) | **adaptar** | presença não verificada |
| `tef6851.ko` | vendor/modules | 40 KiB | GPL | 3.10.65 ok | - | sim | sintonizador NXP TEF6851 | `tef6862.c` é outra peça: sem driver | **adaptar** | presença não verificada |
| `xr829_core.ko` | vendor/modules | 429 KiB | GPL | 3.10.65 ok | xr829_mac | sim | Wi-Fi XRadio XR829 (core) | sem driver mainline (verificado na árvore v6.12.120: nenhum `xr8*`) | **adaptar** | portar o driver GPL do BSP (fonte não obtida) para o kernel novo; firmware `*_xr829*.bin` à parte |
| `xr829_mac.ko` | vendor/modules | 247 KiB | GPL | 3.10.65 ok | - | sim | Wi-Fi XRadio XR829 (mac80211 embutido) | idem | **adaptar** | pilha mac80211 própria do BSP |
| `xr829_wlan.ko` | vendor/modules | 3 KiB | GPL | 3.10.65 ok | xr829_core | sim | Wi-Fi XRadio XR829 (wlan) | idem | **adaptar** |  |
| `xradio_core.ko` | vendor/modules | 313 KiB | GPL | 3.10.65 ok | xr829_mac | não | XRadio (variante de nome alternativo) | idem | **adaptar** | carregado só com `persist.sys.goc=1` |
| `xradio_mac.ko` | vendor/modules | 246 KiB | GPL | 3.10.65 ok | - | não | XRadio (variante) | idem | **adaptar** |  |
| `xradio_wlan.ko` | vendor/modules | 3 KiB | GPL | 3.10.65 ok | xr829_core | não | XRadio (variante) | idem | **adaptar** |  |
| `nand.ko` | ramdisk | 1230 KiB | GPL | 3.10.65 ok | - | não | driver NAND/NFTL Allwinner | n/a: a placa usa eMMC | **descartar** | só ramdisk |
| `gt82x.ko` | ramdisk | 17 KiB | GPL v2 | 3.10.65 ok | - | não | toque Goodix GT82x (variante) | `goodix.c` | **descartar** | só no ramdisk; sem input device |
| `sw-device.ko` | ramdisk | 27 KiB | GPL | 3.10.65 ok | - | não | detecção de dispositivos I2C (CTP) via DT do BSP | DT estático da placa | **descartar** | só ramdisk/recovery |
<!-- END GENERATED:modules -->

### 3.2 Drivers embutidos no kernel BSP (`CONFIG_*=y` e strings do kernel)

| Bloco | Origem | Licença | Interface | Solução no kernel novo | Classe |
|---|---|---|---|---|---|
| `disp2` (LCD/HDMI/TV, `/dev/disp`), G2D, DI, transform | Allwinner BSP | GPL (kernel) | `/dev/disp`, fb | DRM `sun4i-drm` (mixer + TCON-TV existem; **TCON-LCD do R40 não**) — ver HARDWARE_MATRIX §13 | substituir (com trabalho de kernel) |
| Painel LVDS: tabela de ~16 painéis por `nwd_lcd_type` | NWD | GPL | `androidboot.lcd_type` | painel simples via DT (`panel-lvds`/`panel-simple`) com os timings reais (não verificados) | adaptar |
| `car_reverse` (input) + `sunxi-tvd` + `sunxi-vfe/csi` | Allwinner/NWD | GPL | input `car_reverse.19`, V4L2 `/dev/video*` | CSI/TVD **ausentes** no mainline; PR2000 sem driver | **adaptar (maior risco)** |
| `pr2000` (decoder AHD, I2C) embutido | NWD | GPL | sysfs `pr2000_reg`, `pr2000_color_control` | escrever driver V4L2 subdev (datasheet/fonte: não obtidos) | adaptar |
| `nwdpower` (`arm_mute`, `beep`, DCDC1), `nwd_car_media` (IR TX), `nwd_gpio`, `nwd_ipod`, `sw-board-ctrl` (`hw_ver`) | NWD | GPL | sysfs/`/dev/nwd_*`, input virtuais | `gpio-keys`/`gpio-leds`/`regulator-gpio`/serviço userspace; `hw_ver` vira propriedade do DT | adaptar |
| `ak7604` (DSP de áudio, ausente por `has.dsp=0`) | NWD/AKM | GPL | `/dev/ak7604-dsp` | n/a nesta unidade | descartar |
| ALSA SoC: codec interno `sun8iw11`, `DAUDIO0`, SPDIF | Allwinner | GPL | ALSA `/dev/snd` | codec interno do R40 **sem driver mainline**; I2S sim (`sun4i-i2s` via fallback H3) | adaptar |
| USB: `sunxi-hci` (EHCI/OHCI 0–2), `udc0`, `usb_manager`, `otg_role` | Allwinner | GPL | sysfs `usbc0.2/otg_role` | `ehci-platform`/`ohci-platform` (hosts 1 e 2 no dtsi) + MUSB OTG (nó ausente) | adaptar |
| `mmc-sunxi`, `axp22`, `ths`, `ir-sunxi`, `keyboard-sunxi`, `gmac`, `pwm-sunxi`, `dramfreq`, `cpufreq` | Allwinner | GPL | — | drivers mainline (`sunxi-mmc`, `axp20x`, `sun8i-ths`, `sunxi-cir`, `dwmac-sun8i`, …); LRADC/PWM/codec: **ausentes** no dtsi do R40 | substituir |
| `ion` (`ION_SUNXI`), `CMA`, `SW_SYNC`, binder 32-bit | Android/Allwinner | GPL | `/dev/ion`, `/dev/sw_sync` | **sem ION nem ashmem no 6.12** (§1): gralloc sobre DRM/GEM + `sync_file` + binder/binderfs do kernel novo; compat com o userspace do A10: não verificado | substituir (com risco) |
| `rfkill` (`sunxi-wlan`, `gps-ctrl`) | Allwinner | GPL | `/proc/driver/wifi-pm/power`, `/sys/.../rf-ctrl/power_state` | `mmc-pwrseq-simple`, `regulator-fixed`/GPIO no DT | substituir |

## 4. HALs legados (`system/lib/hw`, 32 bits ARM)

Nenhum é HIDL; todos são `hw_module_t` carregados por `libhardware`. DT_NEEDED relevante em "fora do core".

<!-- BEGIN GENERATED:hals -->
| HAL | tam. | ABI | sha256[:12] | DT_NEEDED (fora do core) | papel | solução A10 | classe | nota |
|---|---|---|---|---|---|---|---|---|
| `audio.a2dp.default.so` | 29 KiB | 32-bit arm | 0dad8830a3fc | (só core) | A2DP AOSP | AOSP/BT próprio | **substituir** |  |
| `audio.primary.default.so` | 17 KiB | 32-bit arm | 3fe333758f82 | (só core) | áudio stub AOSP | AOSP | **substituir** |  |
| `audio.primary.t3.so` | 62 KiB | 32-bit arm | 8ca334ef91a8 | libtinyalsa.so, libaudioutils.so, libcodec_audio.so, libril_audio.so, libaudioroute.so, libaudio_utils.so, lib_aec.so, libAwDenoise.so | HAL de áudio legado (`audio_hw_device`, tinyalsa + AEC/denoise NWD) | `android.hardware.audio@x.0` com HAL próprio sobre ALSA/tinyalsa | **adaptar** | lógica de rotas/mic (`codec_paths*.xml`, `lib_aec`, `libAwDenoise`) vale como referência; blob 32-bit ligado à API 25 |
| `audio.r_submix.default.so` | 33 KiB | 32-bit arm | ca5b0ee9a9c5 | libnbaio.so | r_submix AOSP | AOSP | **substituir** |  |
| `audio.usb.default.so` | 21 KiB | 32-bit arm | 20838ae257f7 | libtinyalsa.so, libaudioutils.so, libalsautils.so | áudio USB AOSP | AOSP | **substituir** |  |
| `audio_policy.default.so` | 93 KiB | 32-bit arm | 5a3e4768e10f | (só core) | audio policy legado | `audio_policy_configuration.xml` (AOSP 10) | **substituir** |  |
| `bluetooth.default.so` | 1270 KiB | 32-bit arm | 0b64467ad4e5 | libz.so, libpower.so, libprotobuf-cpp-full.so, libmedia.so, libchrome.so | Bluedroid AOSP 7.1 | Bluetooth do AOSP 10 (+ vendor lib HCI UART) | **substituir** | o BT real roda em `gocsdk_xr829` (pilha NWD/GOC fora do Bluedroid) |
| `camera.t3.so` | 165 KiB | 32-bit arm | 1bb6beaf581b | libbinder.so, libcamera_client.so, libui.so, libhdr.so, libcamera_decorder.so, libproc.so, libwater_mark.so, libvencoder.so, libfacedetection.so, libSmileEyeBlink.so, libapperceivepeople.so | câmera Allwinner (VFE/ISP, encoder, face) | câmera de ré via V4L2 próprio | **substituir** | a ré é PR2000/AHD comandada pela NWD; HAL de sensor CMOS não se aplica |
| `display.t3.so` | 17 KiB | 32-bit arm | 6095eb3c9c48 | (só core) | display HAL BSP (disp2) | DRM/KMS + `drm_hwcomposer` | **substituir** |  |
| `gps.4752.so` | 126 KiB | 32-bit arm | d02a90e9ea84 | libicuuc.so | GNSS (outra SKU) | n/a | **descartar** |  |
| `gps.47531.so` | 122 KiB | 32-bit arm | 6685b23679cf | libicuuc.so | GNSS (outra SKU) | n/a | **descartar** |  |
| `gps.hxxtUC62XX.so` | 305 KiB | 32-bit arm | 9a20dcd54dae | libhardware.so | GNSS (outra SKU) | n/a | **descartar** |  |
| `gps.td1030.so` | 68 KiB | 32-bit arm | a32e2d79eb79 | libhardware.so | GNSS (outra SKU) | n/a | **descartar** |  |
| `gps.zkwAT6558R.so` | 29 KiB | 32-bit arm | 585677b758a0 | libhardware.so | GNSS ZKW AT6558R (UART `ttyS2`) — o chip desta placa | `android.hardware.gnss@1.x` (impl. NMEA) sobre `ttyS2` | **adaptar** | a função é só abrir a UART e ler NMEA: reescrever é barato; a HAL legada não carrega no A10 sem passthrough |
| `gps.zs1011.so` | 1483 KiB | 32-bit arm | 97ac90923ac6 | (só core) | GNSS (outra SKU) | n/a | **descartar** |  |
| `gralloc.default.so` | 21 KiB | 32-bit arm | 3fe9ada60ac0 | (só core) | gralloc AOSP | AOSP | **substituir** |  |
| `gralloc.sun8iw11p1.so` | 13 KiB | 32-bit arm | 1c6e77edfe4d | libGLESv1_CM.so, libion.so, libhardware.so | gralloc Allwinner (ION) | gralloc do Mesa/`minigbm` sobre DRM/GEM (o ION do BSP não existe no kernel novo) | **substituir** |  |
| `hwcomposer.t3.so` | 70 KiB | 32-bit arm | d26361a0f2d0 | libEGL.so, libGLESv1_CM.so, libsync.so, libion.so | HWC Allwinner (disp2/ION/sync) | `drm_hwcomposer` ou `hwcomposer.drm` | **substituir** | depende de `/dev/disp` e do blob Mali |
| `keystore.default.so` | 13 KiB | 32-bit arm | e1c401b33c20 | libcrypto.so, libkeystore_binder.so, libsoftkeymaster.so | keymaster soft AOSP | AOSP 10 keymaster | **substituir** |  |
| `keystore.exdroid.so` | 17 KiB | 32-bit arm | 1faf43256fff | libkeystore_binder.so, libsunxi_crypto.so | keystore com crypto Allwinner (`libsunxi_crypto`) | keymaster software do AOSP 10 | **substituir** | sem TEE no R40 (não verificado) |
| `lights.t3.so` | 17 KiB | 32-bit arm | 480590e7ef26 | (só core) | backlight (PWM1, provável) | `backlight`/`pwm-backlight` + HAL lights AOSP | **adaptar** | mapeamento do PWM: não verificado |
| `local_time.default.so` | 13 KiB | 32-bit arm | 38823e70490f | (só core) | local_time AOSP | AOSP | **substituir** |  |
| `power.default.so` | 13 KiB | 32-bit arm | c75b187093eb | (só core) | power HAL AOSP | AOSP | **substituir** |  |
<!-- END GENERATED:hals -->

## 5. Serviços nativos e binários NWD/BSP (`system/bin`, `*.rc`)

### 5.1 Serviços do init que importam (`boot/rd/init.sun8iw11p1.rc`, `init.rc`, `init.common.rc`)

| Serviço (linha) | Binário/argumentos | Quando sobe | Interfaces | Classe |
|---|---|---|---|---|
| `gocsdk_xr829` (221) | `/system/bin/gocsdk_xr829 /dev/ttyS1 1500000` | `persist.sys.bluetooth_goc=1` (`rc:232-235`); `init.svc…=running` | ttyS1, tinyalsa (SCO) | substituir |
| `hd_camera_d` (598) | `/system/bin/hd_camera -d` | `persist.sys.nwd.hd_camera.ic=pr2000` | I2C/CSI do PR2000 | substituir |
| `touch_driver` (674) | `sh touch_driver_insmod.sh` | `sys.nwd.insmod.touch=${persist.nwd.touch_chip_type}` | insmod `gt9xx_ts`/`hyn_cst3xx_ts`/`semi_touch_driver` | descartar (DT estático) |
| `insmodlate` | `sh /system/etc/insmodlate.sh` | insmod tardio (gpio-sunxi; modem AW4G) | — | descartar |
| `gps-daemon`/`gps-daemon31`, `startgps`, `checkGpsIc` | `glgps`, `glgps_31`, `check_and_start_gps.sh` | por `hw_ver` (`0x20/0x31` Broadcom; a placa é `0x40`, ZKW) | ttyS2 | descartar |
| `ril-daemon_*` (SIM4G, mc919, 3G, AW4G) | `rild -l …` | por `persist.sys.nwd.mw.ctrl` | ttyUSB*/ttyVCOM | descartar |
| `didisrv`, `z-link`, `mfi_det`, `ipod`, `bdcl` | terceiros | por propriedades | USB/rede | descartar |
| `tvout_enable/disable` | `tve_control -a/-b` | `sys.nwd.tvout.enable` | `/dev/disp` | substituir |
| `boot_init`, `update_config` | `booting_init.sh`, `update_config.sh` | `sys.nwd.boot.init`, `sys.nwd.update.config` | `/dev/carconfig` (partição `carconfig`) | adaptar (configuração de fábrica NWD) |
| `outputkernellog`, `outputlogcatlog`, `logger_*` | scripts | propriedades | `/logger` (partição `alog`) | descartar |
| Serviços AOSP 7.1 (`surfaceflinger`, `audioserver`, `cameraserver`, `mediaserver`, `netd`, `vold`, `keystore`, `installd`, `logd`, `lmkd`, …) | `system/etc/init/*.rc` | — | binder | substituir (AOSP 10) |

Nós de dispositivo que o BSP/NWD espera (`R/ueventd.sun8iw11p1.rc`): `/dev/disp`, `/dev/cedar_dev`, `/dev/ace_dev`, `/dev/mali`, `/dev/ump`, `/dev/ion`, `/dev/pvrsrvkm` (herança),
`/dev/ttyS1–S7` (todos 0777), `/dev/gps`, `/dev/pa_dev`, `/dev/carconfig`, `/dev/NwdRadio`, `/dev/audio`, `/dev/nwd_ipod`, `/dev/sunxi_gps`, `/dev/sunxi_wlan`, `/dev/ctp_config`, `/dev/device_config`, `/dev/sys_rotation`, `/dev/transform`, `/dev/sunxi_mem`,
partições `by-name/{misc,frp,nwdprivate}` e `mmcblk0p11` (`nwdconfig`). `/dev/NwdRadio`: a string não aparece no kernel nem nos `.ko` verificados ⇒ origem desconhecida (não verificado).

### 5.2 Binários não-AOSP

<!-- BEGIN GENERATED:bins -->
| binário | tam. | ABI | sha256[:12] | DT_NEEDED (fora do core) | papel | nós/interfaces | solução A10 | classe |
|---|---|---|---|---|---|---|---|---|
| `bdcf` | 1 KiB | script/texto | ecaf47047797 | — | config Baidu CarLife (texto) | — | n/a | **descartar** |
| `bdcl` | 102 KiB | 32-bit arm | 9abebc915d59 | libcrypto.so | Baidu CarLife (cliente) | rede/USB | n/a | **descartar** |
| `checkGps` | 17 KiB | 32-bit arm | 050b6d87c38c | (só core) | detecção do GNSS | `/sys/devices/platform/sw-board-ctrl/hw_ver` | n/a | **descartar** |
| `cpu_monitor` | 13 KiB | 32-bit arm | f2854e8d3076 | libnetutils.so | monitor de CPU | — | n/a | **descartar** |
| `didisrv` | 73 KiB | 32-bit arm | d8bbf8c86476 | (só core) | serviço DiDi/MiuDrive | — | n/a | **descartar** |
| `glgps` | 3583 KiB | 32-bit arm | 1bb0f6a90493 | libicuuc.so, libssl.so, libcrypto.so, libgui.so, libbinder.so, libhardware_legacy.so | daemon Broadcom GPS (hw v2.0) | ttyS2 | n/a (placa tem ZKW AT6558R) | **descartar** |
| `glgps_31` | 4270 KiB | 32-bit arm | 830f9f222622 | libicuuc.so, libssl.so, libcrypto.so, libgui.so, libbinder.so, libhardware_legacy.so | daemon Broadcom GPS (hw v3.0) | ttyS2 | n/a | **descartar** |
| `gocsdk` | 982 KiB | 32-bit arm | e2a3537cdb47 | libbinder.so, libmedia.so, libtinyalsa.so | pilha Bluetooth GOC (variante 500 kbaud) | ttyS1 | n/a (outra SKU) | **descartar** |
| `gocsdk_xr829` | 986 KiB | 32-bit arm | 3586625bc5b2 | libtinyalsa.so | pilha Bluetooth GOC para XR829 (`/dev/ttyS1` a 1,5 Mbaud, tinyalsa p/ SCO) | ttyS1, ALSA | substituir por BlueZ/Bluedroid + `hci_uart` (firmware `fw_xr829_bt*.bin`) | **substituir** |
| `gpslogd` | 25 KiB | 32-bit arm | b6fe6f3d8267 | libstlport.so | log de GPS | — | n/a | **descartar** |
| `hd_camera` | 13 KiB | 32-bit arm | 005d679b3841 | (só core) | controle da câmera HD PR2000 (`hd_camera -d`) | I2C/CSI (interface exata: não verificada) | daemon próprio sobre V4L2 + driver PR2000 (não existe no mainline) | **substituir** |
| `ipod` | 62 KiB | 32-bit arm | 2762444ff752 | libbinder.so, libstlport.so, libipod-hid.so | daemon iPod/MFi (`/dev/nwd_ipod`) | nwd_ipod | n/a (Android Auto/HUR substituem) | **descartar** |
| `leserver` | 13 KiB | 32-bit arm | 8554bd85a1b4 | (só core) | servidor BLE NWD | — | n/a | **descartar** |
| `memtester_nwd` | 15 KiB | 32-bit arm | 5767417b70ed | (só core) | teste de memória de fábrica | — | n/a | **descartar** |
| `mfi_det` | 17 KiB | 32-bit arm | a575c62909ed | (só core) | detecção MFi | — | n/a | **descartar** |
| `rild` | 21 KiB | 32-bit arm | e31b474c10cd | libril.so | RIL AOSP (modem 3G/4G USB) | ttyUSB* | n/a (central usa Wi-Fi/hotspot) | **descartar** |
| `rild_sim` | 17 KiB | 32-bit arm | b68475b0c012 | libril.so | RIL SIMCom | ttyUSB* | n/a | **descartar** |
| `startmiudrive` | 0 KiB | script/texto | d40ddd074872 | — | script MiuDrive | — | n/a | **descartar** |
| `supl-client` | 65 KiB | 32-bit arm | b6489a93b484 | libtdsupl.so, libtdssl.so, libtdcrypto.so | A-GPS SUPL (libtdsupl/tdssl) | rede | n/a | **descartar** |
| `tianetd` | 9 KiB | 32-bit arm | ad1e57dd1551 | (só core) | daemon de rede de terceiros | — | n/a | **descartar** |
| `tve_control` | 13 KiB | 32-bit arm | 35915ede7e11 | (só core) | saída de TV (CVBS) do BSP | `/dev/disp` | DRM (TCON-TV) se a saída CVBS for mantida | **substituir** |
| `uevents` | 13 KiB | 32-bit arm | 01a273f779a5 | (só core) | ferramenta de uevents NWD | — | n/a | **descartar** |
| `z-link` | 6 KiB | 32-bit arm | 45c6653b8b1b | (só core) | Z-Link (CarPlay/CarLife de terceiros) | USB | n/a (Android Auto via HUR) | **descartar** |
| `z-mdnsd` | 6 KiB | 32-bit arm | 1c1d9cacdba5 | (só core) | Z-Link mDNS | rede | n/a | **descartar** |
| `z-usbmuxd` | 2103 KiB | 32-bit arm | 0aa35afcd8f9 | libz.so | Z-Link usbmuxd (iOS) | USB | n/a | **descartar** |
<!-- END GENERATED:bins -->

## 6. Bibliotecas de usuário (`system/lib`, ~400 arquivos)

Provenance por `.comment` do ELF **não** separa AOSP de BSP (ambos aparecem com `clang 3.8`/`GCC 4.9`); a separação abaixo é por nome. Só os `.ko` têm toolchain própria do BSP (Linaro 4.6.3).

<!-- BEGIN GENERATED:libs -->
| família | origem | arquivos | tamanho | exemplos | solução A10 | classe |
|---|---|---|---|---|---|---|
| DSP de voz/AEC | terceiros/BSP | 7 | 1600 KiB | `lib_aec.so`, `libAwDenoise.so`, `libsonic.so`, `libvadLib-v5.so` | referência; avaliar `webrtc`/AEC do AOSP 10 | **adaptar** |
| CedarX/Allwinner (codecs HW e players) | BSP Allwinner (proprietário) | 58 | 6309 KiB | `libadecoder.so`, `libaw_aacdec.so`, `libaw_alacdec.so`, `libaw_amrdec.so` | decodificação via `cedrus` (V4L2 stateless) + MediaCodec `v4l2_codec2`; sem reaproveitar o stack CedarX | **substituir** |
| ISP/visão/Qt/diversos BSP | BSP/terceiros | 16 | 5171 KiB | `libapperceivepeople.so`, `libbinary_parse.so`, `libbitmaps.so`, `libcalsig.so` | n/a | **descartar** |
| terceiros embutidos (Kuwo, iFlytek, Baidu, DiDi, proxy/túnel) | terceiros | 15 | 5189 KiB | `libDnsProxy.so`, `libkwaac.so`, `libkwaacV7.so`, `libkwape.so` | n/a | **descartar** |
| NWD/serial | NWD (proprietário) | 4 | 128 KiB | `libEcarDTMF.1.1001.1.so`, `libserial_port.so`, `libserial_port_nwd.so`, `libvehicle.so` | reaproveitar só como referência de protocolo; reescrever sobre a Vehicle API (ADR-004/006) | **adaptar** |
| iPod/USB-áudio NWD | NWD/terceiros | 5 | 954 KiB | `libhidcommand_jni.so`, `libipod-hid.so`, `libiPodHW.so`, `libusbaudio.so` | n/a | **descartar** |
| crypto/ION Allwinner | BSP Allwinner | 2 | 539 KiB | `libion.so`, `libsunxi_crypto.so` | alocação via gralloc sobre DRM/GEM (minigbm/Mesa); o ION do BSP não existe no kernel 6.12 (ver A10_REUSE_MATRIX §1) | **substituir** |
| RIL de modem | BSP/terceiros | 5 | 623 KiB | `libr2_t3-ril.so`, `libreference-ril.so`, `libreference-ril_fibcom_mc919.so`, `libreference-ril_sim.so` | n/a | **descartar** |
| restante de `lib/` (AOSP 7.1, GMS/WebView e JNI de apps) | AOSP/Google/apps | 275 | — | — | substituído pelo AOSP 10 / pelos apps escolhidos | **substituir** |
<!-- END GENERATED:libs -->

Cadeia de dependências mais relevante (lida via DT_NEEDED): `audio.primary.t3.so` → `libtinyalsa`, `libcodec_audio`, `libril_audio`, `libaudioroute`, `lib_aec`, `libAwDenoise`; `libvdecoder.so` → `libVE`, `libvideoengine`, `libMemAdapter`, `libcdc_base`; `libawplayer.so` → `libcdx_*`, `libxplayer`, `libaw_output`; `libGLES_mali.so` → `libbinder`, `libui`, `libhardware`; `keystore.exdroid.so` → `libsunxi_crypto`.

## 7. APKs (`system/app`, `system/priv-app`; 66)

Assinatura = certificado v1 (`META-INF/*.RSA`, SHA-256 do cert; equivale a `keytool -printcert -jarfile`, conferido em 1 APK). Todos os APKs têm assinatura v1; v2/v3: não verificado.

<!-- BEGIN GENERATED:apks -->
| pacote | tam. | versionCode | sharedUserId | min/target SDK | ABIs nativas | cert | priv-app? | cert de plataforma (via sharedUserId) | origem | classe | justificativa |
|---|---|---|---|---|---|---|---|---|---|---|---|
| `com.nwd.kernel` | 466 KiB | 184 | com.nwd.kernel.setting | 19/- | armeabi | C1 | não | só entre apps NWD | NWD | **adaptar** | ponte MCU (ttyS3) e configurações; ver ADR-006..009 (leitura por callback) |
| `com.nwd.radio.service` | 476 KiB | 201 | - | 19/- | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.nwd.setting.service` | 711 KiB | 338 | com.nwd.kernel.setting | 19/- | - | C1 | não | só entre apps NWD | NWD | **adaptar** | ponte MCU (ttyS3) e configurações; ver ADR-006..009 (leitura por callback) |
| `com.nwd.backcar` | 4143 KiB | 169 | android.uid.system | 19/19 | - | C1 | não | sim (android.uid.system) | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.bt.bc03` | 559 KiB | 207 | - | 17/- | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.android.bluetooth` | 773 KiB | 25 | android.uid.bluetooth | 25/25 | - | C1 | não | sim (android.uid.bluetooth) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.bluetoothmidiservice` | 5 KiB | 25 | - | 25/25 | - | C1 | não | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.nwd.can.setting` | 16162 KiB | 221229 | - | 19/19 | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.nwd.can.help` | 1956 KiB | 221020 | android.uid.system | 19/21 | - | C1 | não | sim (android.uid.system) | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.android.captiveportallogin` | 60 KiB | 25 | - | 25/25 | - | C1 | não | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.nwd.carad.service` | 2058 KiB | 201014 | - | 8/17 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.media.scanner` | 594 KiB | 107 | - | 19/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.voice.analyze` | 1368 KiB | 125 | - | 19/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.carstore.service` | 1366 KiB | 220416 | - | 8/17 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.android.certinstaller` | 340 KiB | 25 | - | 25/25 | - | C1 | não | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.chrome` | 65750 KiB | 394509305 | - | 19/29 | armeabi-v7a | C2 | não | não | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.android.car.setting` | 1543 KiB | 1013 | com.android.settings | 17/19 | - | C1 | não | só entre apps NWD | NWD (launcher/ajustes) | **substituir** | Shell do 308 OS é o HOME |
| `com.android.launcher` | 7133 KiB | 1115 | - | 17/19 | - | C1 | não | não | NWD (launcher/ajustes) | **substituir** | Shell do 308 OS é o HOME |
| `com.nwd.hdback.catchpic` | 490 KiB | 200731 | - | 8/21 | armeabi | C3 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.preview360` | 287 KiB | 180530 | - | 8/19 | - | C3 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.android.music.ui` | 6297 KiB | 1000 | - | 17/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.android.video.ui` | 12817 KiB | 1001 | - | 17/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.auxin` | 1039 KiB | 1000 | android.uid.systemui | 17/19 | - | C1 | não | sim (android.uid.systemui) | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.auxin.rear` | 355 KiB | 1 | - | 19/19 | - | C3 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.bt.music` | 1151 KiB | 1102 | - | 17/19 | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.nwd.dvd` | 1545 KiB | 1003 | - | 17/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.guidebookskin` | 5225 KiB | 1102 | - | 17/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.radio` | 1266 KiB | 1103 | - | 17/19 | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.nwd.tv` | 1411 KiB | 1020 | android.uid.systemui | 17/19 | - | C1 | não | sim (android.uid.systemui) | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.audioset` | 5103 KiB | 20230131 | - | 18/25 | - | C1 | não | não | NWD | **adaptar** | fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma |
| `com.nwd.filemanager` | 1274 KiB | 220518 | - | 17/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.dvr.front` | 557 KiB | 102 | - | 15/19 | - | C3 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.android.setting.gps.monitor` | 467 KiB | 298 | - | 19/- | - | C1 | não | não | NWD (monitor GPS) | **descartar** | utilitário de fábrica |
| `com.android.keychain` | 91 KiB | 25 | android.uid.system | 25/25 | - | C1 | não | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.nwd.mycar` | 5744 KiB | 230202 | - | 19/21 | arm64-v8a,armeabi,armeabi-v7a,x86_64 | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.factory.setting` | 2028 KiB | 296 | - | 15/19 | - | C1 | não | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.nwd.whole.machine` | 8733 KiB | 20220924 | android.uid.system | 19/19 | - | C1 | não | sim (android.uid.system) | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.android.webview` | 44370 KiB | 275610000 | - | 21/25 | armeabi-v7a | C4 | não | não | AOSP/Chromium | **substituir** | WebView do AOSP 10 |
| `com.google.android.youtube` | 98468 KiB | 1520164288 | - | 21/30 | arm64-v8a,armeabi-v7a,x86,x86_64 | C5 | não | não | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.nwd.android.phone` | 2231 KiB | 1104 | - | 17/19 | - | C1 | sim | não | NWD | **substituir** | UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica |
| `com.android.providers.contacts` | 137 KiB | 25 | android.uid.shared | 25/25 | - | C6 | sim | sim (android.uid.shared) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.defcontainer` | 16 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.providers.downloads` | 399 KiB | 25 | android.media | 25/25 | - | C7 | sim | só entre apps NWD | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.externalstorage` | 22 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.location.fused` | 15 KiB | 25 | android.uid.system | 25/25 | - | C1 | sim | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.google.android.gsf.login` | 8227 KiB | 24 | com.google.uid.shared | 23/23 | - | C2 | sim | só entre apps NWD | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.google.android.gsf` | 3993 KiB | 24 | com.google.uid.shared | 24/24 | - | C2 | sim | só entre apps NWD | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.android.inputdevices` | 213 KiB | 25 | android.uid.system | 25/25 | - | C1 | sim | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.google.android.inputmethod.latin` | 22549 KiB | 24511808 | - | 17/24 | armeabi-v7a | C2 | sim | não | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.android.managedprovisioning` | 744 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.providers.media` | 96 KiB | 800 | android.media | 25/25 | - | C7 | sim | só entre apps NWD | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.packageinstaller` | 4184 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.vending` | 57671 KiB | 82522210 | - | 21/30 | arm64-v8a,armeabi-v7a,x86,x86_64 | C2 | sim | não | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.google.android.gms` | 83789 KiB | 211515015 | com.google.uid.shared | 23/30 | armeabi-v7a | C2 | sim | só entre apps NWD | Google (GMS/Play/Chrome/YouTube) | **descartar** | não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem |
| `com.android.provision` | 4 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.proxyhandler` | 5 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.settings` | 25454 KiB | 25 | android.uid.system | 25/25 | - | C1 | sim | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.providers.settings` | 110 KiB | 25 | android.uid.system | 25/25 | - | C1 | sim | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.shell` | 165 KiB | 25 | android.uid.shell | 25/25 | - | C1 | sim | sim (android.uid.shell) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.statementservice` | 6 KiB | 1 | - | 25/25 | - | C4 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.storagemanager` | 3041 KiB | 25 | - | 24/25 | - | C4 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.systemui` | 9382 KiB | 25 | android.uid.systemui | 25/25 | - | C1 | sim | sim (android.uid.systemui) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.server.telecom` | 2602 KiB | 25 | android.uid.system | 25/25 | - | C1 | sim | sim (android.uid.system) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.providers.telephony` | 133 KiB | 25 | android.uid.phone | 25/25 | - | C1 | sim | sim (android.uid.phone) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.phone` | 5890 KiB | 25 | android.uid.phone | 23/23 | - | C1 | sim | sim (android.uid.phone) | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |
| `com.android.vpndialogs` | 74 KiB | 25 | - | 25/25 | - | C1 | sim | não | AOSP 7.1 | **substituir** | equivalente no AOSP 10 |

Certificados (SHA-256 do certificado de assinatura v1, `META-INF/*.RSA`):

- **C1** `715eb4d74f69a426a5cc8e57c6d8b528cc4967d0b3502005aaaf23aaeb507590` — CN=Android, O=Android; 49 APK(s)
- **C2** `f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83` — CN=Android, O=Google Inc.; 6 APK(s)
- **C3** `0bc6c41478be0d541d3ac3d69719200d98ed3592c2918b32b983a5bbf7757e7e` — CN=nwd, O=nwd; 4 APK(s)
- **C4** `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc` — CN=Android, O=Android; 3 APK(s)
- **C5** `3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a` — CN=Unknown, O=Google, Inc; 1 APK(s)
- **C6** `28bbfe4a7b97e74681dc55c2fbb6ccb8d6c74963733f6af6ae74d8c3a6e879fd` — CN=Android, O=Android; 1 APK(s)
- **C7** `465983f7791f2abeb43ea2cbdc7f21a8260b72bc08a55c839fc1a43bc741a81e` — CN=Android, O=Android; 2 APK(s)
<!-- END GENERATED:apks -->

Colunas de privilégio: "priv-app?" = está em `system/priv-app`; "cert de plataforma" só reflete `sharedUserId=android.uid.*` (exige o mesmo certificado da plataforma). Permissões `signature` pedidas por apps **sem** `sharedUserId` não foram resolvidas (dependem do mapa de permissões do `framework-res`/`etc/permissions`; não verificado). App privilegiado e permissão de assinatura são requisitos distintos: vários apps NWD estão em `system/app` (não priv-app) e dependem da assinatura, não do privilégio.

Leitura dos grupos: **C1** é a chave de plataforma da build (usada por Settings, SystemUI **e pela maioria dos apps NWD**, 49 APKs); **C4/C6/C7** são outras chaves "Android" (provedores com `android.media`/`android.uid.shared`, WebView, StatementService; papel exato não verificado); **C3** (`CN=nwd`, 4 APKs: DVR, preview 360, auxin traseiro, hdback) é chave própria da NWD; **C2/C5** são do Google (GMS/Play/Chrome/YouTube).

## 8. Redistribuição (resumo)

| Categoria | Pode entrar na imagem pública? |
|---|---|
| Drivers `.ko` (GPL) | só **depois** de obter o fonte; aqui valem como referência de comportamento |
| Blobs NWD/Allwinner (HAL, CedarX, Mali, firmware XR829, ganhos de áudio) | **não verificado** ⇒ não redistribuir; usuário mantém no próprio backup |
| APKs NWD | não verificado ⇒ não empacotar; reaproveitar só se o proprietário instalar da própria cópia |
| GMS/Play/Chrome/YouTube/Latin IME | **não** (licença do Google) |
| APKs AOSP 7.1 | substituídos por AOSP 10 (Apache-2.0) |
| `carconfig` (XMLs/INI de fábrica) | dados do proprietário; usar como referência, não distribuir |

## 9. Decisões e riscos para o arquiteto

1. **Descrição da placa** (DTB/boot_package na área bruta do eMMC) é pré-requisito do primeiro boot: autorizar a leitura somente-leitura de `mmcblk0boot0/1` e dos primeiros MiB (HARDWARE_MATRIX §0).
2. **TCON-LCD do R40 inexistente no mainline**: ou se escreve o suporte (kernel), ou a trilha usa o `disp2` do BSP com um kernel 4.9 (vendor) — decisão de compatibilidade de kernel.
3. **PR2000/CSI1/TVD** sem suporte upstream e sem fonte: risco para a câmera de ré (função de segurança).
4. **Wi-Fi XR829 e Bluetooth** exigem porte de driver GPL fora da árvore (fonte não obtida) + pilha HCI/UART: sem rede nem BT no primeiro boot.
5. **Kernel base (decisão de compatibilidade):** (a) kernel mainline 6.12 + ajustes (ganha DRM/lima/SELinux, mas perde ashmem/ION: exige porte/shim ou userspace ajustado, e o A10 foi feito para ACK 4.9–4.19), (b) kernel Android Common 4.x com ashmem/ION e portar o R40 (TCON-LCD/CSI/TVD ainda faltam), ou (c) manter o BSP 3.10 e aceitar Android ≤ 8.x. Nada disto foi decidido nem testado.
6. **Camada NWD (MCU/CAN)**: protocolo e apps dependem de assinatura de plataforma e de `ttyS3/ttyS4`; reaproveitar significa reassinar APKs ou reescrever sobre a Vehicle API (ADR-004/006).
7. Pedido formal do fonte GPL (NWD/Allwinner) é o caminho legal para `adaptar` os drivers; não há evidência de que seja atendido.
