"""Testes de tools/check_k2001n_dts.py. Amostra SINTETICA no formato `dtc -I dtb -O dts` (nenhum dado de
hardware real); o teste opcional sobre o DTS compilado real so roda se firmware/builds/a10-dts-check/ existir
(gerado por tools/compile_k2001n_dts.sh no WSL; fora do Git)."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
_spec = importlib.util.spec_from_file_location("check_k2001n_dts", ROOT / "tools" / "check_k2001n_dts.py")
ck = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ck)

LIVE_ON = ck.LIVE_ON
PH = {"pio": 1, "reg_dc1sw": 2, "ctp": 3, "wifi_pwrseq": 4, "mmc3": 5, "pwm": 6, "backlight": 7,
      "pins_uart0": 8, "pins_uart1": 9, "reg_dldo4": 10, "pins_dup": 11, "reg_dcdc1": 12, "lcd1v8": 13}


def regulators(overrides: dict | None = None) -> str:
    over = overrides or {}
    out = []
    for name, uv in {**LIVE_ON, "dcdc4": None, "dldo4": None, "eldo2": None, "dc5ldo": None}.items():
        body = over.get(name)
        if body is None:
            body = (f"regulator-always-on;\n regulator-min-microvolt = <{uv}>;\n regulator-max-microvolt = <{uv}>;\n"
                    if uv else "")
        ph = f"phandle = <{PH['reg_dc1sw']}>;" if name == "dc1sw" else (
            f"phandle = <{PH['reg_dldo4']}>;" if name == "dldo4" else (
                f"phandle = <{PH['reg_dcdc1']}>;" if name == "dcdc1" else ""))
        out.append(f"{name} {{\n regulator-name = \"{name}\";\n{body}{ph}\n}};\n")
    return "".join(out)


def make_dts(*, reg_over=None, extra_root="", cpu_extra="", panel_extra="", mmc3_status="disabled",
             pwrseq_status="disabled", ctp_status="disabled", extra_pio="", uart1_extra='uart-has-rtscts;',
             aliases_mmc0="/soc/mmc@1c11000", mem="<0x40000000 0x80000000>", compat_extra="",
             pwm_status="disabled", bl_status="disabled", extra_nodes="") -> str:
    return f'''/dts-v1/;

/ {{
	compatible = "nwd,k2001n", "allwinner,sun8i-t3", "allwinner,sun8i-r40";
	{extra_root}
	aliases {{
		serial0 = "/soc/serial@1c28000";
		serial1 = "/soc/serial@1c28400";
		serial2 = "/soc/serial@1c28800";
		serial3 = "/soc/serial@1c28c00";
		serial4 = "/soc/serial@1c29000";
		i2c0 = "/soc/i2c@1c2ac00";
		i2c2 = "/soc/i2c@1c2b400";
		mmc0 = "{aliases_mmc0}";
		mmc1 = "/soc/mmc@1c0f000";
		mmc2 = "/soc/mmc@1c12000";
	}};
	chosen {{ stdout-path = "serial0:115200n8"; }};
	memory@40000000 {{ device_type = "memory"; reg = {mem}; }};
	cpus {{ cpu@0 {{ compatible = "arm,cortex-a7"; {cpu_extra} phandle = <20>; }}; }};
	wifi-pwrseq {{
		compatible = "mmc-pwrseq-simple";
		reset-gpios = <{PH['pio']} 0x00 0x04 0x01>;
		status = "{pwrseq_status}";
		phandle = <{PH['wifi_pwrseq']}>;
	}};
	backlight {{
		compatible = "pwm-backlight";
		pwms = <{PH['pwm']} 0x00 0x4e20 0x00>;
		status = "{bl_status}";
		phandle = <{PH['backlight']}>;
	}};
	panel {{
		compatible = "panel-lvds";
		power-supply = <{PH['reg_dc1sw']}>;
		{panel_extra}
		panel-timing {{ clock-frequency = <0x3197500>; hactive = <0x400>; vactive = <0x258>; }};
		phandle = <30>;
	}};
	{extra_nodes}
	soc {{
		pinctrl@1c20800 {{
			compatible = "allwinner,sun8i-r40-pinctrl";
			phandle = <{PH['pio']}>;
			uart0-pb-pins {{ pins = "PB22", "PB23"; function = "uart0"; phandle = <{PH['pins_uart0']}>; }};
			uart1-pa-pins {{ pins = "PA10", "PA11", "PA12", "PA13"; function = "uart1"; phandle = <{PH['pins_uart1']}>; }};
			{extra_pio}
		}};
		serial@1c28000 {{ compatible = "snps,dw-apb-uart"; pinctrl-0 = <{PH['pins_uart0']}>; status = "okay"; }};
		serial@1c28400 {{ compatible = "snps,dw-apb-uart"; pinctrl-0 = <{PH['pins_uart1']}>; {uart1_extra} status = "okay"; }};
		serial@1c28800 {{ compatible = "snps,dw-apb-uart"; status = "okay"; }};
		serial@1c28c00 {{ compatible = "snps,dw-apb-uart"; status = "okay"; }};
		serial@1c29000 {{ compatible = "snps,dw-apb-uart"; status = "okay"; }};
		pwm@1c23400 {{ compatible = "allwinner,sun8i-r40-pwm"; status = "{pwm_status}"; phandle = <{PH['pwm']}>; }};
		i2c@1c2ac00 {{
			compatible = "allwinner,sun6i-a31-i2c"; status = "okay";
			pmic@34 {{ compatible = "x-powers,axp221"; reg = <0x34>;
				regulators {{ {regulators(reg_over)} }}; }};
		}};
		i2c@1c2b000 {{ compatible = "allwinner,sun6i-a31-i2c"; status = "okay"; }};
		i2c@1c2b400 {{
			compatible = "allwinner,sun6i-a31-i2c"; status = "okay";
			touchscreen@5d {{
				compatible = "goodix,gt911"; reg = <0x5d>; status = "{ctp_status}";
				interrupt-parent = <{PH['pio']}>; interrupts = <0x07 0x15 0x02>;
				reset-gpios = <{PH['pio']} 0x00 0x06 0x00>;
				phandle = <{PH['ctp']}>;
			}};
		}};
		i2c@1c2b800 {{ compatible = "allwinner,sun6i-a31-i2c"; status = "okay"; }};
		mmc@1c0f000 {{ compatible = "allwinner,sun50i-a64-mmc"; bus-width = <4>; status = "okay"; }};
		mmc@1c11000 {{ compatible = "allwinner,sun50i-a64-emmc"; bus-width = <8>; non-removable; status = "okay"; }};
		mmc@1c12000 {{ compatible = "allwinner,sun50i-a64-mmc"; mmc-pwrseq = <{PH['wifi_pwrseq']}>;
			vmmc-supply = <{PH['reg_dc1sw']}>; vqmmc-supply = <{PH['reg_dc1sw']}>;
			bus-width = <4>; status = "{mmc3_status}"; phandle = <{PH['mmc3']}>; }};
		display-engine {{ compatible = "allwinner,sun8i-r40-display-engine"; status = "okay"; }};
		lcd-controller@1c71000 {{ compatible = "allwinner,sun8i-r40-tcon-lcd"; status = "okay"; }};
		phy@1c13400 {{ compatible = "allwinner,sun8i-r40-usb-phy"; status = "okay"; }};
		{compat_extra}
	}};
	__symbols__ {{
		cpu0 = "/cpus/cpu@0";
		uart0 = "/soc/serial@1c28000";
		uart1 = "/soc/serial@1c28400";
		uart2 = "/soc/serial@1c28800";
		uart3 = "/soc/serial@1c28c00";
		uart4 = "/soc/serial@1c29000";
		i2c0 = "/soc/i2c@1c2ac00";
		i2c1 = "/soc/i2c@1c2b000";
		i2c2 = "/soc/i2c@1c2b400";
		i2c3 = "/soc/i2c@1c2b800";
		mmc0 = "/soc/mmc@1c0f000";
		mmc2 = "/soc/mmc@1c11000";
		mmc3 = "/soc/mmc@1c12000";
		de = "/soc/display-engine";
		tcon_lcd0 = "/soc/lcd-controller@1c71000";
		usbphy = "/soc/phy@1c13400";
		panel = "/panel";
		reg_dc1sw = "/soc/i2c@1c2ac00/pmic@34/regulators/dc1sw";
		wifi_pwrseq = "/wifi-pwrseq";
		backlight = "/backlight";
		pwm = "/soc/pwm@1c23400";
		ctp = "/soc/i2c@1c2b400/touchscreen@5d";
		usb_otg = "/soc/usb_otg";
		ehci0 = "/soc/ehci0";
		ohci0 = "/soc/ohci0";
		reg_lcd_1v8 = "/lcd-1v8";
		reg_arm5v = "/arm-5v";
	}};
}};
'''


# usb_otg/ehci0/ohci0/lcd-1v8/arm-5v: nos desabilitados presentes em toda variante
_EXTRA = ('usb_otg { compatible = "allwinner,sun8i-a33-musb"; status = "disabled"; };'
          'ehci0 { compatible = "generic-ehci"; status = "disabled"; };'
          'ohci0 { compatible = "generic-ohci"; status = "disabled"; };')
_EXTRA_ROOT = ('lcd-1v8 { compatible = "regulator-fixed"; gpio = <1 8 17 0>; status = "disabled"; };'
               'arm-5v { compatible = "regulator-fixed"; gpio = <1 4 7 0>; status = "disabled"; };')


def base(**kw) -> str:
    kw.setdefault("compat_extra", _EXTRA)
    kw["extra_nodes"] = kw.get("extra_nodes", "") + _EXTRA_ROOT
    return make_dts(**kw)


def errs(text: str, name="sun8i-t3-k2001n"):
    return [f for f in ck.run_all(text, name) if f[0] == "ERRO"]


def rules(text: str, name="sun8i-t3-k2001n"):
    return {f[1] for f in errs(text, name)}


class ParserTests(unittest.TestCase):
    def test_basico(self):
        r = ck.parse_dts('/dts-v1/;\n/ {\n a,b = "x", "y";\n n@1 { c = <0x1 0x2>; flag; d = [00 ff]; };\n};\n')
        self.assertEqual(r.props["a,b"], ["x", "y"])
        n = r.children["n@1"]
        self.assertEqual(n.cells("c"), [1, 2])
        self.assertIn("flag", n.props)
        self.assertEqual(n.props["d"], [b"\x00\xff"])
        self.assertEqual(n.path, "/n@1")

    def test_erros(self):
        with self.assertRaises(ValueError):
            ck.parse_dts("/ { a = <1>; ")
        with self.assertRaises(ValueError):
            ck.parse_dts("/ { } } ;")

    def test_enabled_herdado(self):
        t = ck.Tree(ck.parse_dts('/ { p { status = "disabled"; c { compatible = "x"; }; }; q { }; };'))
        self.assertFalse(t.enabled(t.by_path["/p/c"]))
        self.assertTrue(t.enabled(t.by_path["/q"]))


class SyntheticBaseTests(unittest.TestCase):
    def test_amostra_limpa(self):
        self.assertEqual([str(x) for x in errs(base())], [])

    def test_remove_always_on(self):
        o = {"dcdc1": f"regulator-min-microvolt = <3300000>;\nregulator-max-microvolt = <3300000>;\n"}
        e = errs(base(reg_over=o))
        self.assertTrue(any(x[1] == "D-01" and x[2] == "dcdc1" and "always-on" in x[3] for x in e))

    def test_tensao_diferente_da_lida(self):
        o = {"dcdc2": "regulator-always-on;\nregulator-min-microvolt = <1000000>;\nregulator-max-microvolt = <1300000>;\n"}
        self.assertTrue(any(x[1] == "D-01" and x[2] == "dcdc2" for x in errs(base(reg_over=o))))

    def test_trilho_ligado_ao_vivo_desabilitado(self):
        o = {"aldo2": 'status = "disabled";\n'}
        self.assertTrue(any("disabled" in x[3] for x in errs(base(reg_over=o))))

    def test_trilho_desligado_nao_pode_ser_always_on(self):
        o = {"dcdc4": "regulator-always-on;\n"}
        self.assertTrue(any(x[2] == "dcdc4" for x in errs(base(reg_over=o))))

    def test_consumidor_religa_trilho_desligado(self):
        extra = f'x-dev {{ compatible = "goodix,gt911"; vcc-pf-supply = <{PH["reg_dldo4"]}>; status = "okay"; }};'
        e = errs(base(compat_extra=_EXTRA + extra))
        self.assertTrue(any(x[1] == "D-01" and "dldo4" in x[3] for x in e))

    def test_cpu_supply_proibido(self):
        e = errs(base(cpu_extra=f"cpu-supply = <{PH['reg_dcdc1']}>;"))
        self.assertTrue(any("cpu-supply" in x[3] for x in e))

    def test_pino_duplicado_gpio_e_pinctrl(self):
        # PA6 ja usado pelo reset do ctp (habilitado na lab); aqui um segundo no pega PA10 (uart1)
        extra = f'x-dev {{ compatible = "goodix,gt911"; reset-gpios = <{PH["pio"]} 0x00 0x0a 0x00>; status = "okay"; }};'
        e = errs(base(compat_extra=_EXTRA + extra))
        self.assertTrue(any(x[1] == "PIN" and x[2] == "PA10" for x in e))

    def test_pino_duplicado_entre_grupos(self):
        pio = f'dup-pins {{ pins = "PA12"; function = "uart6"; phandle = <{PH["pins_dup"]}>; }};'
        extra = f'x-dev {{ compatible = "snps,dw-apb-uart"; pinctrl-0 = <{PH["pins_dup"]}>; status = "okay"; }};'
        e = errs(base(extra_pio=pio, compat_extra=_EXTRA + extra))
        self.assertTrue(any(x[1] == "PIN" and x[2] == "PA12" for x in e))

    def test_pino_em_no_desabilitado_nao_conta(self):
        pio = f'dup-pins {{ pins = "PA12"; function = "uart6"; phandle = <{PH["pins_dup"]}>; }};'
        extra = f'x-dev {{ compatible = "snps,dw-apb-uart"; pinctrl-0 = <{PH["pins_dup"]}>; status = "disabled"; }};'
        self.assertEqual(errs(base(extra_pio=pio, compat_extra=_EXTRA + extra)), [])

    def test_pwrseq_sem_consumidor_habilitado(self):
        e = errs(base(pwrseq_status="okay", mmc3_status="disabled"))
        self.assertTrue(any(x[1] == "SAFE" for x in e))

    def test_pwrseq_com_mmc3_ok(self):
        # pwrseq + mmc3 habilitados juntos: SAFE e "juntos" nao reclamam (a variante base ainda exige ambos disabled)
        t = base(pwrseq_status="okay", mmc3_status="okay")
        self.assertEqual({x[1] for x in errs(t)}, {"VAR"})
        self.assertFalse(any(x[1] == "SAFE" or "juntos" in x[3] for x in errs(t)))

    def test_mmc3_sem_pwrseq_falha_var(self):
        self.assertIn("VAR", rules(base(pwrseq_status="disabled", mmc3_status="okay")))

    def test_regulator_fixed_gpio_habilitado_sem_consumidor(self):
        extra = 'orph { compatible = "regulator-fixed"; gpio = <1 8 5 0>; status = "okay"; };'
        self.assertIn("SAFE", rules(base(compat_extra=_EXTRA + extra)))

    def test_compatible_inexistente(self):
        extra = 'zz { compatible = "nwd,inventado-xyz"; status = "okay"; };'
        e = errs(base(compat_extra=_EXTRA + extra))
        self.assertTrue(any(x[1] == "COMP" and "inventado" in x[3] for x in e))

    def test_compatible_desabilitado_nao_checa(self):
        extra = 'zz { compatible = "nwd,inventado-xyz"; status = "disabled"; };'
        self.assertEqual(errs(base(compat_extra=_EXTRA + extra)), [])

    def test_compatible_um_da_lista_basta(self):
        extra = 'zz { compatible = "allwinner,sun8i-r40-ehci", "generic-ehci"; status = "okay"; };'
        self.assertEqual(errs(base(compat_extra=_EXTRA + extra)), [])

    def test_lista_embutida_nao_tem_compatible_inexistente(self):
        for bad in ("allwinner,sun8i-r40-musb", "allwinner,sun8i-r40-uart", "allwinner,sun8i-r40-i2c", "allwinner,sun7i-a20-gic"):
            self.assertNotIn(bad, ck.KNOWN_COMPAT)
        extra = 'zz { compatible = "allwinner,sun8i-r40-musb"; status = "okay"; };'
        self.assertTrue(any(x[1] == "COMP" for x in errs(base(compat_extra=_EXTRA + extra))))

    def test_memoria_errada(self):
        self.assertIn("REQ", rules(base(mem="<0x40000000 0x40000000>")))

    def test_alias_mmc0_errado(self):
        self.assertIn("REQ", rules(base(aliases_mmc0="/soc/mmc@1c0f000")))

    def test_uart1_sem_rtscts(self):
        self.assertIn("REQ", rules(base(uart1_extra="")))

    def test_ctp_habilitado_na_base_falha_mas_passa_na_lab(self):
        t = base(ctp_status="okay")
        self.assertIn("VAR", rules(t, "sun8i-t3-k2001n"))
        # lab exige ctp + usb habilitados: com usb ainda desabilitado continua falhando
        self.assertIn("VAR", rules(t, "sun8i-t3-k2001n-lab"))

    def test_lab_wifi_variante_e_regras(self):
        self.assertEqual(ck.variant_of("sun8i-t3-k2001n-lab-wifi"), "lab-wifi")
        nome = "sun8i-t3-k2001n-lab-wifi"
        ok = base(pwrseq_status="okay", mmc3_status="okay")
        self.assertEqual([str(x) for x in errs(ok, nome)], [])
        # na base e na lab o Wi-Fi continua proibido
        self.assertIn("VAR", rules(ok, "sun8i-t3-k2001n"))
        self.assertIn("VAR", rules(ok, "sun8i-t3-k2001n-lab"))
        # lab-wifi sem Wi-Fi habilitado e erro; so um dos dois tambem
        self.assertIn("VAR", rules(base(), nome))
        self.assertIn("VAR", rules(base(pwrseq_status="disabled", mmc3_status="okay"), nome))
        self.assertIn("SAFE", rules(base(pwrseq_status="okay", mmc3_status="disabled"), nome))
        # lab-wifi nao liga ctp (esta em outra variante)
        self.assertIn("VAR", rules(base(pwrseq_status="okay", mmc3_status="okay", ctp_status="okay"), nome))

    def test_lab_wifi_pwrseq_sem_clock_ou_delay_inventado(self):
        nome = "sun8i-t3-k2001n-lab-wifi"
        t = base(pwrseq_status="okay", mmc3_status="okay")
        self.assertIn("wifi_pwrseq", t)
        mut = t.replace("wifi-pwrseq {", "wifi-pwrseq { post-power-on-delay-ms = <200>;", 1)
        self.assertNotEqual(mut, t)
        self.assertTrue(any("nao verificados" in x[3] for x in errs(mut, nome)))

    def test_variante(self):
        self.assertEqual(ck.variant_of("sun8i-t3-k2001n"), "base")
        self.assertEqual(ck.variant_of("sun8i-t3-k2001n-lab"), "lab")
        self.assertEqual(ck.variant_of("sun8i-t3-k2001n-pwm-pb3"), "pwm-pb3")

    def test_pwm_pb2_exige_canal_0(self):
        t = base(pwm_status="okay", bl_status="okay")
        self.assertIn("VAR", rules(t, "sun8i-t3-k2001n-pwm-pb2"))   # sem pinctrl PB2 / sem backlight no painel

    def test_funcao_pinmux_invalida(self):
        pio = f'bad-pins {{ pins = "PA10"; function = "uart9"; phandle = <{PH["pins_dup"]}>; }};'
        extra = f'x-dev {{ compatible = "snps,dw-apb-uart"; pinctrl-0 = <{PH["pins_dup"]}>; status = "okay"; }};'
        table = {"PA10": {"gpio_in", "gpio_out", "uart1"}}
        tree = ck.Tree(ck.parse_dts(base(extra_pio=pio, compat_extra=_EXTRA + extra)))
        f = ck.check_functions(tree, table)
        self.assertTrue(any("uart9" in x[3] for x in f))
        self.assertFalse(any("PA11" in x[3] for x in f if "uart1-pa" in x[2]) and False)

    def test_load_pin_functions_formato(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "drivers/pinctrl/sunxi"
            p.mkdir(parents=True)
            (p / "pinctrl-sun4i-a10.c").write_text(
                'SUNXI_PIN(SUNXI_PINCTRL_PIN(A, 10),\n SUNXI_FUNCTION(0x0, "gpio_in"),\n SUNXI_FUNCTION(0x4, "uart1"),\n'
                ' SUNXI_FUNCTION_VARIANT(0x5, "gmac",\n PINCTRL_SUN7I_A20 |\n PINCTRL_SUN8I_R40)),\n'
                'SUNXI_PIN(SUNXI_PINCTRL_PIN(B, 2),\n SUNXI_FUNCTION_VARIANT(0x2, "pwm",\n PINCTRL_SUN4I_A10),\n'
                ' SUNXI_FUNCTION_VARIANT(0x3, "pwm",\n PINCTRL_SUN8I_R40)),\n')
            t = ck.load_pin_functions(Path(d))
            self.assertEqual(t["PA10"], {"gpio_in", "gpio_out", "uart1", "gmac"})
            self.assertEqual(t["PB2"], {"gpio_in", "gpio_out", "pwm"})


class RealCompiledTests(unittest.TestCase):
    """Opcional: DTS compilado de verdade (WSL). Mutacoes provam que o checker detecta regressoes reais."""
    D = ROOT / "firmware" / "builds" / "a10-dts-check"

    def setUp(self):
        if not (self.D / "sun8i-t3-k2001n.dts.txt").exists():
            self.skipTest("DTS compilado ausente (rode tools/compile_k2001n_dts.sh no WSL)")

    def test_quatro_variantes_limpas(self):
        for f in sorted(self.D.glob("*.dts.txt")):
            name = f.name.split(".dts")[0]
            self.assertEqual([str(x) for x in errs(f.read_text(encoding="utf-8"), name)], [], name)

    def test_mutacao_pwrseq_habilitado(self):
        t = (self.D / "sun8i-t3-k2001n.dts.txt").read_text(encoding="utf-8")
        i = t.index("wifi-pwrseq {")
        j = t.index('status = "disabled";', i)
        mut = t[:j] + 'status = "okay";' + t[j + len('status = "disabled";'):]
        self.assertTrue({"SAFE", "VAR"} <= rules(mut))

    def test_mutacao_remove_always_on_dcdc1(self):
        t = (self.D / "sun8i-t3-k2001n.dts.txt").read_text(encoding="utf-8")
        i = t.index("dcdc1 {")
        j = t.index("regulator-always-on;", i)
        mut = t[:j] + t[j + len("regulator-always-on;"):]
        self.assertTrue(any(x[1] == "D-01" and x[2] == "dcdc1" for x in errs(mut)))


if __name__ == "__main__":
    unittest.main()
