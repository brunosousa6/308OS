# K2001N — Grupo 1 de drivers (DTS + defconfig) e verificação estática

Estado em 2026-12-06. **Fase OFFLINE. Nada abaixo foi bootado na central** (só compilação, checagem estática e, antes, boot em
emulador). Classes: **confirmado** = lido do DTB do BSP / coleta viva / fonte do kernel 6.12.120 citado; **provável** =
inferência; **não verificado** = depende de bancada.

Arquivos: `rom/a10/kernel/sun8i-t3-k2001n.dts` (+ variantes `-lab`, `-pwm-pb2`, `-pwm-pb3`), `k2001n_drivers.config`,
`tools/check_k2001n_dts.py`, `tools/compile_k2001n_dts.sh`, `tools/k2001n_compat_known.txt`, `tests/test_check_k2001n_dts.py`.

## 1. Como verificar (reprodutível)

```
# WSL (Ubuntu com dtc/cpp; árvore 6.12.120 já existente em /root/k2001n/linux-6.12.120, só leitura)
wsl -u root -e bash -c 'cd /mnt/c/308OS && bash tools/compile_k2001n_dts.sh /root/k2001n/g1chk'     # cpp + dtc -@, 4 variantes
cp /root/k2001n/g1chk/*.dts.txt firmware/builds/a10-dts-check/                                       # fora do Git
python tools/check_k2001n_dts.py firmware/builds/a10-dts-check/*.dts.txt                             # estático, roda no Windows
wsl -u root -e bash -c 'cd /mnt/c/308OS && python3 tools/check_k2001n_dts.py --ksrc /root/k2001n/linux-6.12.120 firmware/builds/a10-dts-check/*.dts.txt'
python -m unittest discover -s tests -p "test_check_k2001n*"
```

`compile_k2001n_dts.sh` copia os dtsi do 6.12.120 para um temporário, aplica a parte DTS do patch 0004 (nó `pwm`) e compila
com `cpp` + `dtc`. Resultado em 2026-12-06: **as 4 variantes compilam; 1 aviso herdado por variante**
(`graph_child_address` em `sun8i-r40-tcon-lcd.dtsi:89`, não é de nó do projeto). `dtbs_check` (dtschema) segue indisponível.

O checker lê o DTS **decompilado** (`dtc -I dtb -O dts` de um DTB `-@`): phandles resolvidos, includes expandidos.

| Regra | O que exige | Nível de evidência |
|---|---|---|
| REQ | `stdout-path`=serial0:115200n8; memória `<0x40000000 0x80000000>`; aliases (serial0-4, i2c0/2, mmc0=eMMC `&mmc2`, mmc1=SD, mmc2=SDIO); `uart0-4`, `i2c0-3`, `mmc0`, `mmc2`, `de`, `tcon_lcd0`, `usbphy` habilitados; `uart1` com `uart-has-rtscts`; eMMC 8 bits non-removable; `pmic@34` `x-powers,axp221` em i2c0; painel `panel-lvds` 1024x600 @52 MHz com `power-supply`=dc1sw | valores do DTB/coleta (confirmado) |
| D-01 | por **enumeração** dos 20 trilhos do `axp22x.dtsi`: os 16 ligados ao vivo têm `regulator-always-on` e min=max=tensão lida; os 4 desligados (dcdc4, dldo4, eldo2, dc5ldo) não têm always-on/boot-on e nenhum nó habilitado os usa em `*-supply`; `cpu@0` sem `cpu-supply` | tabela `LIVE_ON`/`LIVE_OFF` = `diagnostics/session_20261130_174049/hw_a10_readonly.txt` seção `regulators` (confirmado) |
| PIN | nenhum pino por dois consumidores habilitados (grupos `pinctrl-N`, `gpio`/`*-gpios`, `interrupts` com parent=pio) | estático |
| SAFE | nó habilitado que comanda GPIO (`mmc-pwrseq-simple`, `regulator-fixed` com gpio) precisa de consumidor habilitado | achado desta rodada, §2 |
| COMP | todo `compatible` de nó habilitado tem ao menos um item existente no 6.12.120 (strings de `drivers/`, `sound/`, `arch/arm`) ou nos patches 0001/0003/0004; lista embutida = só `tools/k2001n_compat_known.txt` (46 itens, gerados por `--emit-known` a partir do scan; nada escrito à mão, p.ex. `allwinner,sun8i-r40-musb` é reprovado) | `--ksrc` (confirmado no fonte) |
| FUNC | (`--ksrc`) cada (pino, função) de grupo **usado** existe para o R40 em `pinctrl-sun4i-a10.c` | confirmado no fonte |
| VAR | base: `ctp`, `usb_otg`, `ehci0`, `ohci0`, `pwm`, `backlight`, `mmc3`, `wifi_pwrseq`, `reg_lcd_1v8`, `reg_arm5v` **desabilitados**; lab liga `ctp`+USB0; `pwm-pb2`/`pwm-pb3` ligam só `pwm`+`backlight` (canal 0/PB2 e canal 1/PB3); `mmc3` e `wifi_pwrseq` sempre juntos | política "elétrica não confirmada = disabled" |

Resultado: **0 erros nas 4 variantes**, com e sem `--ksrc`. Testes: **32** (`tests/test_check_k2001n_dts.py`: 3 do parser, 26 com amostra sintética e 3 sobre o DTS compilado real, estes pulados se
`firmware/builds/a10-dts-check/` não existir; duas mutações reais — religar o pwrseq e remover `regulator-always-on` do dcdc1 — são
detectadas). O checker **não prova eletricidade**: só coerência interna, existência de drivers e a
política D-01.

Config: os **32** símbolos `=y` de `k2001n_drivers.config` estão presentes no `.config` final do build `firmware/builds/a10-kernel-drivers1/`
(32/32, grep). **Os DTBs/zImage em `firmware/builds/a10-kernel*/` são anteriores à correção do `wifi_pwrseq` (§2): não usar até rodar
`build_kernel.sh` de novo.** Regra D-01 em `dc1sw`: o D-01 exige min=max também nele (switch sem controle de tensão; a tensão é a da
entrada dcdc1): **não verificado** se há precedente mainline; a regra foi mantida.

## 2. Correção feita nesta rodada (achado por revisão do código do kernel)

`wifi_pwrseq` (`mmc-pwrseq-simple`, `reset-gpios = <&pio 0 4 GPIO_ACTIVE_LOW>` = PA4) estava **sem `status`**, isto é, habilitado,
mesmo com `&mmc3` desabilitado. `pwrseq_simple_probe` (`drivers/mmc/core/pwrseq_simple.c:124`) faz
`devm_gpiod_get_array("reset", GPIOD_OUT_HIGH)`: com ACTIVE_LOW isso leva PA4 a **0 no boot**, sem nenhum consumidor, mudando um pino
que ao vivo está "out hi" (`wlan_regon`). Agora `status = "disabled"` e a regra SAFE/VAR impede reabilitar um sem o outro.
Efeito elétrico real de PA4 baixo na central: **não verificado** (a decisão segue a regra do projeto).

## 3. Estado por driver (Grupo 1)

| Driver / função | DT | Config (`k2001n_drivers.config`) | Estado |
|---|---|---|---|
| I2C0-3 (`mv64xxx`, 400/200/200/50 kHz) | okay; pinos do dtsi | `I2C_MV64XXX=y` | **Compilado**; frequências/pinos confirmados no DTB; i2c4 sem dispositivo, desabilitado |
| PMIC AXP221s (0x34) + reguladores | okay; 16 trilhos always-on na tensão lida; sem `cpu-supply` | `MFD_AXP20X(_I2C)`, `REGULATOR_AXP20X` | **Compilado**; "axp221s" tratado como `axp221` (diferença **não verificada**); DVFS de tensão desligado de propósito (D-01) |
| Toque Goodix GT9xx (I2C2 0x5d) | **disabled** (base); okay só em `-lab` | `TOUCHSCREEN_GOODIX=y` | **Compilado**; chip exato (`gt911` é palpite), IRQ PH21 e reset PA6 **provável/não verificado** |
| GPIO/pinctrl R40 | okay | `PINCTRL_SUN4I_A10=y` | **Compilado**; funções de todos os grupos usados conferidas no fonte (FUNC) |
| UART0 (console) / UART1 (BT, RTS/CTS) / UART2 (GNSS) / UART3 (MCU) / UART4 (CAN Raise) | okay | 8250 do defconfig | **Compilado**; pinos confirmados (pinmux vivo); protocolos nos UARTs 2-4 ficam em userspace |
| eMMC (&mmc2, 8 bits), SD (&mmc0, cd PI19) | okay | `MMC_SUNXI` do defconfig | **Compilado**; modos HS200/HS400 não validados; polaridade do cd **provável** |
| USB host (EHCI/OHCI1 e 2) | okay | `USB_EHCI/OHCI_HCD_PLATFORM`, `PHY_SUN4I_USB` | **Compilado**; VBUS por regulador **não definido** (dados contraditórios) |
| USB0 (musb OTG + EHCI0/OHCI0) | **disabled** (base); okay em `-lab` | `USB_MUSB_SUNXI=y` | **Compilado**; compatible `sun8i-a33-musb` é **provável**; VBUS/ID PI18/PI15 **não verificado** |
| Display (DE2 mixer + TCON-top + TCON-LCD0 + painel LVDS) | okay (sem backlight) | `DRM_SUN4I`, `SUN8I_MIXER`, `TCON_TOP`, `PANEL_LVDS` | **Compilado** (patches 0001/0002); timings **provável** (divisão front/back); luz do painel desligada |
| PWM R40 (patch 0003) + backlight | **disabled**; variantes `-pwm-pb2/-pb3` | `PWM_SUN8I_R40=y`, `BACKLIGHT_PWM=y` | **Compilado, nunca rodou**; canal PB2×PB3 em disputa (decisão do arquiteto) |
| Wi-Fi XR829 (`&mmc3` + `wifi_pwrseq`) | **disabled** ambos | — (módulo out-of-tree) | **Implementado/disabled**; polaridade/tempos de PA4 e LPO 32 kHz **não verificado** |

## 4. Validações físicas indispensáveis (não substituíveis por esta checagem)

1. Medir/observar o brilho e o canal PWM do painel (PB2 × PB3) com a variante `-pwm-pbN` numa bancada (nunca na central sem decisão).
2. Confirmar o ID do chip de toque (leitura I2C 0x5d) e IRQ/reset (PH21/PA6) com a variante `-lab`.
3. Confirmar a polaridade de PA4 (`wlan_regon`) e o clock LPO de 32 kHz antes de habilitar `&mmc3`+`wifi_pwrseq`.
4. Medir VBUS do USB0/ID (PI18) e PI15 antes de habilitar `usb_otg`/`ehci0`/`ohci0`.
5. Conferir a variante "axp221s" vs `axp221` lendo os registradores do PMIC (somente leitura) numa bancada.
6. Qualquer boot do kernel mainline na central depende de ADR e de autorização do usuário (fase offline até lá).
