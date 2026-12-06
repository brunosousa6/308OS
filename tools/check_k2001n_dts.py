#!/usr/bin/env python3
"""Checker estatico do DTS da K2001N (Marco C / Grupo 1). SOMENTE LEITURA, offline.

Entrada: DTS DECOMPILADO de um DTB compilado com `dtc -@` (saida de tools/compile_k2001n_dts.sh:
`dtc -I dtb -O dts`). Nesse formato os includes ja foram resolvidos, os phandles sao numeros e o
no `__symbols__` mapeia rotulo -> caminho. Nao depende de dtc nem do kernel para rodar; com `--ksrc`
valida tambem compatibles e (pino, funcao) contra a arvore 6.12 do WSL.

Regras (nivel ERRO salvo indicacao):
  REQ   nos obrigatorios (console, memoria 2 GiB, PMIC axp221 em i2c0, eMMC 8 bits, aliases, painel...).
  D-01  trilhos do AXP221s: os que estavam LIGADOS ao vivo exigem regulator-always-on e min==max==tensao
        lida; os DESLIGADOS ao vivo nao podem ser always-on/boot-on nem supply de no habilitado;
        cpu@0 sem cpu-supply (cpufreq-dt nao pode regravar a tensao).
  PIN   pino usado por dois consumidores habilitados (pinctrl, *-gpios/gpio, interrupts com parent=pio).
  COMP  compatible de no habilitado precisa existir no 6.12 (lista embutida ou --ksrc + patches).
  SAFE  no habilitado que COMANDA GPIO (mmc-pwrseq-simple, regulator-fixed com gpio) sem consumidor
        habilitado (ex.: pwrseq sem mmc3) => muda um pino sem necessidade.
  VAR   conjunto de nos habilitados/desabilitados esperado por variante (base/lab/pwm-pb2/pwm-pb3).
  FUNC  (so com --ksrc) funcao de pinmux existe para o pino no pinctrl-sun4i-a10.c (R40).
Codigo de saida: 0 sem ERRO, 1 com ERRO, 2 uso. Nada aqui prova a eletrica da placa.
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

# ---------------------------------------------------------------- parser de DTS decompilado
_TOK = re.compile(r'"(?:\\.|[^"\\])*"|<[^>]*>|\[[^\]]*\]|[{};=,]|[^\s{};=<\["]+')


class Node:
    def __init__(self, name: str, parent: "Node | None" = None):
        self.name, self.parent = name, parent
        self.props: dict[str, list] = {}
        self.children: dict[str, "Node"] = {}

    @property
    def path(self) -> str:
        if self.parent is None:
            return "/"
        p = self.parent.path
        return ("" if p == "/" else p) + "/" + self.name

    def walk(self):
        yield self
        for c in self.children.values():
            yield from c.walk()

    # --- acessores
    def strs(self, prop: str) -> list[str]:
        return [v for v in self.props.get(prop, []) if isinstance(v, str)]

    def cells(self, prop: str) -> list[int]:
        out: list[int] = []
        for v in self.props.get(prop, []):
            if isinstance(v, list):
                out += v
        return out

    @property
    def status(self) -> str:
        s = self.strs("status")
        return s[0] if s else "okay"


def _value(tok: str):
    if tok.startswith('"'):
        return bytes(tok[1:-1], "utf-8").decode("unicode_escape")
    if tok.startswith("<"):
        return [int(x, 0) for x in tok[1:-1].split()]
    if tok.startswith("["):
        return bytes.fromhex(tok[1:-1].replace(" ", ""))
    raise ValueError(f"valor DTS inesperado: {tok!r}")


def parse_dts(text: str) -> Node:
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"^\s*//.*$", "", text, flags=re.M)
    toks = _TOK.findall(text)
    root = Node("/")
    stack: list[Node] = []
    i = 0
    while i < len(toks):
        t = toks[i]
        if t == "/dts-v1/" or (t.startswith("/") and t.endswith("/") and len(t) > 1 and t != "/"):
            i += 2 if toks[i + 1] == ";" else 1
            continue
        if t == "}":
            if not stack:
                raise ValueError("'}' sem no aberto")
            stack.pop()
            i += 2 if toks[i + 1:i + 2] == [";"] else 1
            continue
        nxt = toks[i + 1] if i + 1 < len(toks) else ""
        if nxt == "{":                      # no (a raiz e "/")
            if not stack:
                node = root
            else:
                node = Node(t, stack[-1])
                stack[-1].children[t] = node
            stack.append(node)
            i += 2
            continue
        if not stack:
            raise ValueError(f"token fora de no: {t!r}")
        if nxt == ";":                      # propriedade booleana
            stack[-1].props[t] = []
            i += 2
            continue
        if nxt == "=":                      # propriedade com valores
            j, vals = i + 2, []
            while toks[j] != ";":
                if toks[j] != ",":
                    vals.append(_value(toks[j]))
                j += 1
            stack[-1].props[t] = vals
            i = j + 1
            continue
        raise ValueError(f"sintaxe inesperada perto de {t!r} {nxt!r}")
    if stack:
        raise ValueError("no sem fechar")
    return root


class Tree:
    """Visao resolvida: rotulos (__symbols__), phandles, enabled, pino."""

    def __init__(self, root: Node):
        self.root = root
        self.by_path = {n.path: n for n in root.walk()}
        self.labels: dict[str, str] = {}
        sym = root.children.get("__symbols__")
        if sym:
            for k, v in sym.props.items():
                if v and isinstance(v[0], str):
                    self.labels[k] = v[0]
        self.phandle: dict[int, Node] = {}
        for n in root.walk():
            c = n.cells("phandle")
            if c:
                self.phandle[c[0]] = n
        self.pio = next((n for n in root.walk()
                         if any(s.endswith("-pinctrl") and "sun8i-r40" in s for s in n.strs("compatible"))), None)

    def label(self, name: str) -> "Node | None":
        p = self.labels.get(name)
        return self.by_path.get(p) if p else None

    def enabled(self, n: Node) -> bool:
        while n is not None:
            if n.status in ("disabled", "reserved", "fail"):
                return False
            n = n.parent
        return True

    _REF_PROPS = {"mmc-pwrseq", "backlight", "power-supply", "pwms", "phys", "extcon", "remote-endpoint", "gpio",
                  "clocks", "resets", "interrupt-parent", "operating-points-v2", "cpu-supply", "memory-region"}

    def refs(self, n: Node):
        """(propriedade, no_destino) para propriedades que SAO phandles (nome conhecido). Nao basta o 1o valor
        coincidir com um phandle: `bus-width = <4>` nao e referencia."""
        for k, vals in n.props.items():
            if not (k in self._REF_PROPS or k.endswith("-supply") or k.endswith("-gpios") or re.fullmatch(r"pinctrl-\d+", k)):
                continue
            for v in vals:
                if isinstance(v, list) and v and v[0] in self.phandle and v[0] != 0:
                    yield k, self.phandle[v[0]]


def pin_name(bank: int, pin: int) -> str:
    return f"P{chr(65 + bank)}{pin}"


# ---------------------------------------------------------------- dados ao vivo (confirmado)
# Fonte: diagnostics/session_20261130_174049/hw_a10_readonly.txt, secao "regulators" (fora do Git).
# Chave = nome do no em axp22x.dtsi; valor = microvolt lido.
LIVE_ON = {"dcdc1": 3300000, "dcdc2": 1300000, "dcdc3": 1160000, "dcdc5": 1500000, "dc1sw": 3300000,
           "aldo1": 3300000, "aldo2": 1800000, "aldo3": 3000000, "dldo1": 3300000, "dldo2": 3300000,
           "dldo3": 3300000, "eldo1": 3000000, "eldo3": 3300000, "ldo_io0": 3300000, "ldo_io1": 3300000,
           "rtc_ldo": 3000000}
LIVE_OFF = ("dcdc4", "dldo4", "eldo2", "dc5ldo")

# Compatibles aceitos SEM --ksrc: SO o que o scan do 6.12.120 confirmou (tools/k2001n_compat_known.txt, gerado por --emit-known)
# mais os genericos do kernel abaixo (lidos em drivers/ no mesmo scan). NAO acrescentar nada a mao: um compatible que o 6.12
# nao tem (ex.: "allwinner,sun8i-r40-musb", ausente de musb/sunxi.c) tem de ser reprovado.
KNOWN_COMPAT: set[str] = {"generic-ehci", "generic-ohci", "regulator-fixed", "mmc-pwrseq-simple", "pwm-backlight", "panel-lvds",
                          "simple-bus", "fixed-clock", "mmio-sram", "operating-points-v2"}
# Binding existe no 6.12 (Documentation/.../allwinner,sun4i-a10-mbus.yaml) mas nao ha driver: no do dtsi upstream, inalterado.
BINDING_ONLY = {"allwinner,sun8i-r40-mbus"}
ROOT_COMPAT_OK = {"nwd,k2001n"} | BINDING_ONLY
_DATA = Path(__file__).resolve().parent / "k2001n_compat_known.txt"   # gerado por --emit-known (ver DRIVERS_GROUP1.md)
if _DATA.exists():
    KNOWN_COMPAT |= {l.strip() for l in _DATA.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")}


# ---------------------------------------------------------------- regras
class Finding(tuple):
    """(nivel, regra, local, mensagem)"""
    __slots__ = ()

    def __new__(cls, level, rule, where, msg):
        return super().__new__(cls, (level, rule, where, msg))

    def __str__(self):
        return f"[{self[0]}] {self[1]} {self[2]}: {self[3]}"


def variant_of(name: str) -> str:
    for v in ("pwm-pb2", "pwm-pb3", "lab-wifi", "lab"):
        if f"-{v}" in name:
            return v
    return "base"


def _eint_pio(tree: Tree, n: Node):
    """Pinos de `interrupts` quando o interrupt-parent do no (ou ancestral) e o pio."""
    if tree.pio is None:
        return []
    ph = tree.pio.cells("phandle")
    p = n
    while p is not None and "interrupt-parent" not in p.props:
        p = p.parent
    if p is None or not ph or p.cells("interrupt-parent")[:1] != ph[:1]:
        return []
    c = n.cells("interrupts")
    return [pin_name(c[i], c[i + 1]) for i in range(0, len(c) - 2, 3)] if len(c) % 3 == 0 else []


def pin_usage(tree: Tree) -> dict[str, list[str]]:
    """pino -> consumidores habilitados (descricao). Considera pinctrl-N, gpio/*-gpios e EINT do pio."""
    use: dict[str, list[str]] = {}
    pio_ph = tree.pio.cells("phandle")[0] if tree.pio and tree.pio.cells("phandle") else None
    for n in tree.root.walk():
        if n is tree.root or not tree.enabled(n) or n.path.startswith("/__"):
            continue
        # pinctrl-N -> grupos "pins"
        for k, vals in n.props.items():
            if re.fullmatch(r"pinctrl-\d+", k):
                for v in vals:
                    for ph in (v if isinstance(v, list) else []):
                        g = tree.phandle.get(ph)
                        if g is not None:
                            for p in g.strs("pins"):
                                use.setdefault(p, []).append(f"{n.path} (pinctrl {g.name})")
        # gpios
        for k, vals in n.props.items():
            if k == "gpio" or k.endswith("-gpios") or k.endswith("-gpio"):
                for v in vals:
                    if isinstance(v, list):
                        for i in range(0, len(v) - 3 + 1, 4 if len(v) % 4 == 0 else 3):
                            if v[i] == pio_ph and i + 2 < len(v):
                                use.setdefault(pin_name(v[i + 1], v[i + 2]), []).append(f"{n.path} ({k})")
        for p in _eint_pio(tree, n):
            use.setdefault(p, []).append(f"{n.path} (interrupts)")
    return use


def check_required(tree: Tree) -> list[Finding]:
    f: list[Finding] = []
    root = tree.root
    comp = root.strs("compatible")
    if "allwinner,sun8i-r40" not in comp or "allwinner,sun8i-t3" not in comp:
        f.append(Finding("ERRO", "REQ", "/", f"compatible da raiz sem sun8i-t3/sun8i-r40: {comp}"))
    ch = root.children.get("chosen")
    if not ch or ch.strs("stdout-path") != ["serial0:115200n8"]:
        f.append(Finding("ERRO", "REQ", "/chosen", "stdout-path deve ser serial0:115200n8"))
    mem = next((c for c in root.children.values() if c.strs("device_type") == ["memory"]), None)
    if not mem or mem.cells("reg") != [0x40000000, 0x80000000]:
        f.append(Finding("ERRO", "REQ", "/memory", f"reg deve ser <0x40000000 0x80000000> (2 GiB medidos): {mem and mem.cells('reg')}"))
    al = root.children.get("aliases")
    mmc2, mmc3, mmc0 = tree.label("mmc2"), tree.label("mmc3"), tree.label("mmc0")
    if not al:
        f.append(Finding("ERRO", "REQ", "/aliases", "ausente"))
    else:
        want = {"serial0": "uart0", "serial1": "uart1", "serial2": "uart2", "serial3": "uart3", "serial4": "uart4",
                "mmc0": "mmc2", "mmc1": "mmc0", "mmc2": "mmc3", "i2c0": "i2c0", "i2c2": "i2c2"}
        for a, lbl in want.items():
            tgt = tree.label(lbl)
            got = al.strs(a)
            if not tgt or got != [tgt.path]:
                f.append(Finding("ERRO", "REQ", f"/aliases/{a}", f"deve apontar para &{lbl} ({tgt and tgt.path}), obtido {got}"))
    for lbl in ("uart0", "uart1", "uart2", "uart3", "uart4", "i2c0", "i2c1", "i2c2", "i2c3", "mmc0", "mmc2", "de", "tcon_lcd0", "usbphy"):
        n = tree.label(lbl)
        if n is None or not tree.enabled(n):
            f.append(Finding("ERRO", "REQ", f"&{lbl}", "deve existir e estar habilitado"))
    u1 = tree.label("uart1")
    if u1 is not None and "uart-has-rtscts" not in u1.props:
        f.append(Finding("ERRO", "REQ", "&uart1", "BT XR829 exige uart-has-rtscts [prov]"))
    if mmc2 is not None:
        if mmc2.cells("bus-width") != [8] or "non-removable" not in mmc2.props:
            f.append(Finding("ERRO", "REQ", "&mmc2", "eMMC: bus-width <8> e non-removable"))
    i2c0 = tree.label("i2c0")
    pm = i2c0.children.get("pmic@34") if i2c0 else None
    if pm is None or pm.strs("compatible") != ["x-powers,axp221"] or pm.cells("reg") != [0x34]:
        f.append(Finding("ERRO", "REQ", "&i2c0/pmic@34", "PMIC x-powers,axp221 @0x34 obrigatorio"))
    panel = tree.label("panel")
    if panel is None or "panel-lvds" not in panel.strs("compatible"):
        f.append(Finding("ERRO", "REQ", "&panel", "panel-lvds ausente"))
    else:
        dc1 = tree.label("reg_dc1sw")
        ps = panel.cells("power-supply")
        if not dc1 or not ps or tree.phandle.get(ps[0]) is not dc1:
            f.append(Finding("ERRO", "REQ", "&panel", "power-supply deve ser reg_dc1sw (vcc-lcd)"))
        t = panel.children.get("panel-timing")
        if not t or t.cells("clock-frequency") != [52000000] or t.cells("hactive") != [1024] or t.cells("vactive") != [600]:
            f.append(Finding("ERRO", "REQ", "&panel/panel-timing", "1024x600 @52 MHz (DTB do BSP)"))
    return f


def check_regulators(tree: Tree) -> list[Finding]:
    f: list[Finding] = []
    i2c0 = tree.label("i2c0")
    pm = i2c0.children.get("pmic@34") if i2c0 else None
    regs = pm.children.get("regulators") if pm else None
    if regs is None:
        return [Finding("ERRO", "D-01", "&i2c0/pmic@34", "no 'regulators' ausente (axp22x.dtsi nao incluido?)")]
    present = {n.name: n for n in regs.children.values()}
    for name, uv in LIVE_ON.items():
        n = present.get(name)
        if n is None:
            f.append(Finding("ERRO", "D-01", name, "trilho ligado ao vivo nao existe na arvore"))
            continue
        if not tree.enabled(n):
            f.append(Finding("ERRO", "D-01", name, "trilho ligado ao vivo esta disabled (o kernel nao o gerenciaria)"))
            continue
        if "regulator-always-on" not in n.props:
            f.append(Finding("ERRO", "D-01", name, "sem regulator-always-on: o regulator_late_cleanup pode desliga-lo"))
        lo, hi = n.cells("regulator-min-microvolt"), n.cells("regulator-max-microvolt")
        if lo != [uv] or hi != [uv]:
            f.append(Finding("ERRO", "D-01", name, f"min/max devem ser {uv} (lido ao vivo); obtido {lo}/{hi}"))
    for name in LIVE_OFF:
        n = present.get(name)
        if n is None:
            continue
        for bad in ("regulator-always-on", "regulator-boot-on"):
            if bad in n.props:
                f.append(Finding("ERRO", "D-01", name, f"trilho DESLIGADO ao vivo nao pode ter {bad}"))
        for en in tree.root.walk():
            if en is n or not tree.enabled(en) or en.path.startswith("/__"):
                continue
            for k, tgt in tree.refs(en):
                if tgt is n and k.endswith("supply"):
                    f.append(Finding("ERRO", "D-01", en.path, f"{k} religaria {name} (desligado ao vivo)"))
    cpu0 = tree.label("cpu0")
    if cpu0 is not None and "cpu-supply" in cpu0.props:
        f.append(Finding("ERRO", "D-01", cpu0.path, "cpu-supply faria o cpufreq-dt regravar a tensao do dcdc2"))
    # nada pode derrubar min/max de trilho ligado via supply-voltage de consumidor: ja coberto (min==max).
    return f


def check_pins(tree: Tree) -> list[Finding]:
    f = []
    for pin, who in sorted(pin_usage(tree).items()):
        if len(who) > 1:
            f.append(Finding("ERRO", "PIN", pin, "pino usado por mais de um consumidor habilitado: " + "; ".join(who)))
    return f


def check_safety(tree: Tree) -> list[Finding]:
    """No habilitado que comanda GPIO mas cujo(s) consumidor(es) estao todos disabled."""
    f = []
    for n in tree.root.walk():
        if n is tree.root or not tree.enabled(n):
            continue
        comp = n.strs("compatible")
        drives = ("mmc-pwrseq-simple" in comp and "reset-gpios" in n.props) or \
                 ("regulator-fixed" in comp and "gpio" in n.props)
        if not drives:
            continue
        ph = n.cells("phandle")
        consumers = []
        if ph:
            for o in tree.root.walk():
                if o is n or o.path.startswith("/__") or not tree.enabled(o):
                    continue
                if any(t is n for _, t in tree.refs(o)):
                    consumers.append(o)
        if not consumers and "regulator-always-on" not in n.props:
            f.append(Finding("ERRO", "SAFE", n.path, "habilitado, comanda GPIO e nenhum consumidor habilitado o referencia"
                                                      " (o probe mudaria o pino sem necessidade)"))
    return f


_LAB_ON = ("ctp", "usb_otg", "ehci0", "ohci0")
_ALWAYS_OFF = ("pwm", "backlight", "mmc3", "wifi_pwrseq", "reg_lcd_1v8", "reg_arm5v")


def check_variant(tree: Tree, variant: str) -> list[Finding]:
    f = []

    def need(lbl: str, on: bool):
        n = tree.label(lbl)
        if n is None:
            f.append(Finding("ERRO", "VAR", f"&{lbl}", "rotulo inexistente"))
        elif tree.enabled(n) != on:
            f.append(Finding("ERRO", "VAR", f"&{lbl}", f"variante '{variant}': deve estar {'habilitado' if on else 'disabled'}"))

    for lbl in _LAB_ON:
        need(lbl, variant == "lab")
    for lbl in _ALWAYS_OFF:
        need(lbl, (variant.startswith("pwm") and lbl in ("pwm", "backlight"))
             or (variant == "lab-wifi" and lbl in ("mmc3", "wifi_pwrseq")))
    # mmc3 e wifi_pwrseq andam juntos
    m3, ws = tree.label("mmc3"), tree.label("wifi_pwrseq")
    if m3 is not None and ws is not None and tree.enabled(m3) != tree.enabled(ws):
        f.append(Finding("ERRO", "VAR", "&mmc3/&wifi_pwrseq", "devem ser habilitados/desabilitados juntos"))
    if variant == "lab-wifi" and m3 is not None:
        # o no Wi-Fi so existe como laboratorio: mmc3 deve CONSUMIR o pwrseq e ter vmmc/vqmmc
        if not any(t is ws for _, t in tree.refs(m3)):
            f.append(Finding("ERRO", "VAR", "&mmc3", "variante lab-wifi: mmc-pwrseq deve apontar para &wifi_pwrseq"))
        for prop in ("vmmc-supply", "vqmmc-supply"):
            if prop not in m3.props:
                f.append(Finding("ERRO", "VAR", "&mmc3", f"variante lab-wifi: falta {prop}"))
        # LPO/32 kHz e tempos NAO foram verificados: nao inventar clocks/delays no pwrseq
        if ws is not None and any(k in ws.props for k in ("clocks", "post-power-on-delay-ms", "power-off-delay-us")):
            f.append(Finding("ERRO", "VAR", "&wifi_pwrseq", "clocks/delays do pwrseq nao verificados: nao declarar sem fonte"))
    if variant.startswith("pwm"):
        ch = 0 if variant == "pwm-pb2" else 1
        pin = "PB2" if variant == "pwm-pb2" else "PB3"
        bl, pwm, panel = tree.label("backlight"), tree.label("pwm"), tree.label("panel")
        if bl is not None:
            c = bl.cells("pwms")
            if len(c) != 4 or c[1] != ch or c[2] != 20000:
                f.append(Finding("ERRO", "VAR", "&backlight", f"pwms deve ser <&pwm {ch} 20000 0>: {c}"))
        if pwm is not None:
            g = [tree.phandle.get(p) for p in pwm.cells("pinctrl-0")]
            pins = [p for x in g if x for p in x.strs("pins")]
            if pins != [pin]:
                f.append(Finding("ERRO", "VAR", "&pwm", f"pinctrl-0 deve mapear so {pin}: {pins}"))
        if panel is not None and bl is not None and panel.cells("backlight")[:1] != bl.cells("phandle")[:1]:
            f.append(Finding("ERRO", "VAR", "&panel", "backlight deve apontar para &backlight"))
    return f


def check_compat(tree: Tree, known: set[str]) -> list[Finding]:
    f = []
    for n in tree.root.walk():
        if n is tree.root or n.path.startswith("/__") or not tree.enabled(n):
            continue
        comp = [c for c in n.strs("compatible") if c not in ROOT_COMPAT_OK]
        if comp and not any(c in known for c in comp):
            f.append(Finding("ERRO", "COMP", n.path, f"nenhum compatible conhecido no 6.12/patches: {comp}"))
    return f


def load_ksrc_compat(ksrc: Path, patches: Path | None) -> set[str]:
    """Strings entre aspas com forma de compatible em drivers/, sound/ e arch/arm (so leitura) + linhas '+' dos patches.
    Aproximacao deliberada (inclui `.compatible`, `OF_DECLARE`, tabelas): serve para achar compatible INEXISTENTE."""
    rx = re.compile(r'"([A-Za-z0-9][A-Za-z0-9,._+-]{3,})"')
    out: set[str] = set()
    for sub in ("drivers", "sound", "arch/arm"):
        base = ksrc / sub
        if base.is_dir():
            for p in base.rglob("*.c"):
                try:
                    out.update(rx.findall(p.read_text(errors="ignore")))
                except OSError:
                    pass
    if patches and patches.is_dir():
        for p in patches.glob("*.patch"):
            for line in p.read_text(errors="ignore").splitlines():
                if line.startswith("+"):
                    out.update(rx.findall(line))
    return out


def load_pin_functions(ksrc: Path) -> dict[str, set[str]]:
    """pino -> funcoes validas no R40, de pinctrl-sun4i-a10.c (variantes sem PINCTRL_SUN8I_R40 sao ignoradas)."""
    src = (ksrc / "drivers/pinctrl/sunxi/pinctrl-sun4i-a10.c").read_text(errors="ignore")
    out: dict[str, set[str]] = {}
    for chunk in src.split("SUNXI_PIN(SUNXI_PINCTRL_PIN(")[1:]:
        m = re.match(r"(\w), (\d+)\)", chunk)
        if not m:
            continue
        funcs = {"gpio_in", "gpio_out"}
        for fm in re.finditer(r'SUNXI_FUNCTION\(0x[0-9a-fA-F]+,\s*"(\w+)"\)', chunk):
            funcs.add(fm.group(1))
        for fm in re.finditer(r'SUNXI_FUNCTION_VARIANT\(0x[0-9a-fA-F]+,\s*"(\w+)",([^)]*)\)', chunk):
            if "PINCTRL_SUN8I_R40" in fm.group(2):
                funcs.add(fm.group(1))
        out[f"P{m.group(1)}{m.group(2)}"] = funcs
    return out


def check_functions(tree: Tree, table: dict[str, set[str]]) -> list[Finding]:
    """So os grupos de pinos USADOS por no habilitado (o dtsi traz dezenas de grupos sem uso)."""
    f = []
    used: dict[int, Node] = {}
    for n in tree.root.walk():
        if n is tree.root or n.path.startswith("/__") or not tree.enabled(n):
            continue
        for k, vals in n.props.items():
            if re.fullmatch(r"pinctrl-\d+", k):
                for v in vals:
                    for ph in (v if isinstance(v, list) else []):
                        if ph in tree.phandle:
                            used[ph] = tree.phandle[ph]
    for g in used.values():
        fn = g.strs("function")
        if not fn:
            continue
        for p in g.strs("pins"):
            if p not in table:
                f.append(Finding("ERRO", "FUNC", g.path, f"pino {p} nao encontrado em pinctrl-sun4i-a10.c"))
            elif fn[0] not in table[p]:
                f.append(Finding("ERRO", "FUNC", g.path, f"{p} nao tem funcao '{fn[0]}' no R40 (tem {sorted(table[p])})"))
    return f


def run_all(text: str, name: str = "sun8i-t3-k2001n", known: set[str] | None = None,
            pin_table: dict[str, set[str]] | None = None) -> list[Finding]:
    tree = Tree(parse_dts(text))
    out = check_required(tree) + check_regulators(tree) + check_pins(tree) + check_safety(tree) \
        + check_variant(tree, variant_of(name)) + check_compat(tree, known if known is not None else KNOWN_COMPAT)
    if pin_table:
        out += check_functions(tree, pin_table)
    return out


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("dts", nargs="+", type=Path, help="*.dts.txt decompilado (dtc -I dtb -O dts) de uma variante")
    ap.add_argument("--ksrc", type=Path, help="arvore linux 6.12 (so leitura) para COMP/FUNC")
    ap.add_argument("--emit-known", type=Path, help="grava (com --ksrc) os compatibles habilitados achados no 6.12/patches")
    ap.add_argument("--patches", type=Path, default=Path(__file__).resolve().parent.parent / "rom/a10/kernel/patches")
    a = ap.parse_args(argv)
    known, table = set(KNOWN_COMPAT), None
    if a.ksrc:
        known = load_ksrc_compat(a.ksrc, a.patches) | {"nwd,k2001n"}
        table = load_pin_functions(a.ksrc)
    rc = 0
    if a.emit_known:
        if not a.ksrc:
            print("--emit-known exige --ksrc", file=sys.stderr)
            return 2
        found: set[str] = set()
        for p in a.dts:
            t = Tree(parse_dts(p.read_text(encoding="utf-8")))
            for n in t.root.walk():
                if n is not t.root and not n.path.startswith("/__") and t.enabled(n):
                    found |= {c for c in n.strs("compatible") if c in known}
        hdr = "# compatibles de nos HABILITADOS nas 4 variantes K2001N que existem em drivers/sound/arch do 6.12.120 ou nos patches"
        a.emit_known.write_text(hdr + chr(10) + "".join(c + chr(10) for c in sorted(found)), encoding="utf-8")
        print(f"{len(found)} compatibles gravados em {a.emit_known}")
    for p in a.dts:
        stem = p.name.split(".dts")[0]
        fs = run_all(p.read_text(encoding="utf-8"), stem, known, table)
        errs = [x for x in fs if x[0] == "ERRO"]
        print(f"{stem} (variante {variant_of(stem)}): {len(errs)} erro(s)")
        for x in fs:
            print("  " + str(x))
        rc |= 1 if errs else 0
    return rc


if __name__ == "__main__":
    sys.exit(main())
