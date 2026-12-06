"""Laboratorio QEMU R40 (308 OS) -- OFFLINE: boot direto do kernel 6.12 no `bpim2u` + initramfs de inventario.

AVISO DE ESCOPO: boot direto do kernel (`-kernel`) NAO passa pelo boot0/U-Boot NWD/`boota`. Logo isto NAO valida o U-Boot NWD,
nem DRAM/PMIC/eMMC/display/MCU reais. Resultado = "testado em emulador"; NUNCA "validado no carro". Nada aqui toca a central.

Uso:
  python rom/a10/qemu/run_lab.py [--kernel Z] [--dtb D] [--initramfs I] [--ram 1G] [--timeout 120]      # -kernel/-dtb/-initrd
  python rom/a10/qemu/run_lab.py --bootimg boot_poc.img                                                  # extrai kernel+DTB anexado e ramdisk do boot.img de PoC
  python rom/a10/qemu/run_lab.py --probe-memory                                                          # tamanhos de RAM aceitos pelo bpim2u
  python rom/a10/qemu/run_lab.py --compare a.json b.json                                                 # compara duas execucoes
Saidas: console bruto em rom/a10/qemu/out/ (fora do Git); relatorios JSON+MD resumidos em rom/a10/qemu/reports/.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OUT_DIR = HERE / "out"
REPORTS_DIR = HERE / "reports"
DEFAULT_QEMU = Path("C:/Program Files/qemu/qemu-system-arm.exe")
KERNEL_DIR = ROOT / "firmware" / "builds" / "a10-kernel"
DEFAULT_KERNEL = KERNEL_DIR / "zImage"
DEFAULT_DTB = KERNEL_DIR / "sun8i-t3-k2001n.dtb"
DEFAULT_INITRAMFS = OUT_DIR / "initramfs-308os-lab.cpio.gz"
MARK = "@@308OS:"
MACHINE = "bpim2u"
APPEND = "console=ttyS0,115200 earlycon=uart8250,mmio32,0x01c28000 rdinit=/init loglevel=7 clk_ignore_unused regulator_ignore_unused"
SCOPE_NOTE = ("testado em emulador (QEMU bpim2u, boot direto do kernel); NAO valida o U-Boot NWD/boota, DRAM/PMIC/eMMC/display/MCU reais; "
              "NAO validado no carro")
KEY_RE = re.compile(r"^[A-Za-z0-9_]+$")
# chaves multi-valor (listas) x escalares no resumo
MULTI = ("cpuinfo", "meminfo", "iomem", "interrupts", "mounts", "devices", "partitions", "bus_device", "bus_driver", "driver_bound",
         "class", "dmesg_problem", "dmesg_key", "cmdline")


# ------------------------------------------------------------------------------------------------ parser do console
def parse_console(text: str) -> dict:
    """Extrai marcadores `@@308OS:<chave>:<valor>` do texto do console serial.

    Tolera `\\r`, lixo/mensagens de kernel antes do marcador na mesma linha e linhas sem marcador. `BOOT_OK`/`BOOT_START` nao tem valor.
    Retorna {"markers": {chave: [valores...]}, "marker_lines": n, "lines": n, "boot_start": bool, "boot_ok": bool}.
    """
    markers: dict[str, list[str]] = {}
    n_marker = 0
    lines = text.replace("\r", "").split("\n")
    for ln in lines:
        i = ln.find(MARK)
        if i < 0:
            continue
        rest = ln[i + len(MARK):]
        key, sep, val = rest.partition(":")
        key = key.strip()
        if not KEY_RE.match(key):
            continue
        n_marker += 1
        markers.setdefault(key, []).append(val if sep else "")
    return {"markers": markers, "marker_lines": n_marker, "lines": len(lines),
            "boot_start": "BOOT_START" in markers, "boot_ok": "BOOT_OK" in markers}


def _num(s: str) -> int | None:
    m = re.search(r"\d+", s or "")
    return int(m.group()) if m else None


def summarize(markers: dict[str, list[str]]) -> dict:
    """Resumo escalar/contagens a partir dos marcadores (base da comparacao entre execucoes)."""
    g = lambda k: (markers.get(k) or [""])[0]  # noqa: E731
    sysram = [v.strip() for v in markers.get("iomem", []) if "System RAM" in v]
    return {
        "uname": g("uname"), "uname_release": g("uname_release"), "uname_machine": g("uname_machine"),
        "cmdline": g("cmdline"),
        "cpu_count": _num(g("cpu_count")), "memtotal_kb": _num(g("memtotal_kb")),
        "iomem_system_ram": sysram,
        "bus_devices": len(markers.get("bus_device", [])), "bus_drivers": len(markers.get("bus_driver", [])),
        "drivers_bound": len(markers.get("driver_bound", [])),
        "classes": len(markers.get("class", [])),
        "dmesg_lines": _num(g("dmesg_lines")), "dmesg_problems": _num(g("dmesg_problems")),
        "block_devices_seen": [v for v in markers.get("partitions", []) if v.strip() and "major" not in v],
    }


# ------------------------------------------------------------------------------------------------ montagem do comando
def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as fh:
        for blk in iter(lambda: fh.read(1 << 20), b""):
            h.update(blk)
    return h.hexdigest()


def find_qemu() -> Path:
    env = os.environ.get("QEMU_SYSTEM_ARM")
    for c in ([Path(env)] if env else []) + [DEFAULT_QEMU]:
        if c.is_file():
            return c
    w = shutil.which("qemu-system-arm")
    if w:
        return Path(w)
    raise SystemExit("ERRO: qemu-system-arm nao encontrado (defina QEMU_SYSTEM_ARM)")


def build_argv(qemu: Path | str, *, kernel: Path | str, console: Path | str, ram: str, dtb: Path | str | None = None,
               initrd: Path | str | None = None, append: str | None = None, loader: tuple[str, int] | None = None) -> list[str]:
    """Linha de comando do QEMU como LISTA (caminhos com espacos). Sem disco, sem rede, sem display, sem monitor."""
    a = [str(qemu), "-M", MACHINE, "-m", ram, "-kernel", str(kernel)]
    if dtb:
        a += ["-dtb", str(dtb)]
    if initrd:
        a += ["-initrd", str(initrd)]
    if loader:  # ramdisk em endereco fixo (modo boot.img)
        a += ["-device", "loader,file=%s,addr=0x%x,force-raw=on" % (loader[0], loader[1])]
    if append:
        a += ["-append", append]
    a += ["-display", "none", "-monitor", "none", "-serial", "file:%s" % console, "-nic", "none", "-no-reboot"]
    return a


def qemu_version(qemu: Path) -> str:
    try:
        r = subprocess.run([str(qemu), "--version"], capture_output=True, text=True, timeout=15)
        return (r.stdout.splitlines() or [""])[0]
    except (OSError, subprocess.SubprocessError):
        return "desconhecida"


def run_qemu(argv: list[str], console: Path, timeout: float, grace: float = 8.0) -> dict:
    """Executa o QEMU, acompanha o arquivo de console e encerra o processo. Nunca deixa processo vivo."""
    console.parent.mkdir(parents=True, exist_ok=True)
    if console.exists():
        console.unlink()
    t0 = time.monotonic()
    proc = subprocess.Popen(argv, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    seen_ok_at: float | None = None
    how = "timeout"
    try:
        while True:
            rc = proc.poll()
            if rc is not None:
                how = "qemu_saiu_sozinho"
                break
            now = time.monotonic()
            if now - t0 > timeout:
                how = "timeout"
                break
            try:
                data = console.read_bytes() if console.exists() else b""
            except OSError:
                data = b""
            if seen_ok_at is None and b"@@308OS:BOOT_OK" in data:
                seen_ok_at = now
            if seen_ok_at is not None and now - seen_ok_at > grace:
                how = "encerrado_apos_BOOT_OK"
                break
            time.sleep(0.25)
    finally:
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)
    dur = time.monotonic() - t0
    err = proc.stderr.read().decode("utf-8", "replace") if proc.stderr else ""
    if proc.stderr:
        proc.stderr.close()
    return {"how": how, "returncode": proc.returncode, "duration_s": round(dur, 2), "boot_ok_after_s":
            round(seen_ok_at - t0, 2) if seen_ok_at is not None else None, "qemu_stderr": err[-2000:]}


# ------------------------------------------------------------------------------------------------ boot.img de PoC
def extract_bootimg(img: bytes, workdir: Path, ram_bytes: int) -> dict:
    """Extrai kernel(zImage+DTB anexado) e ramdisk do boot.img de PoC para arquivos de laboratorio.

    O DTB anexado declara a memoria da central (2 GiB); como o bpim2u so aceita 1 GiB, o campo `reg` do no memory e ajustado
    SOMENTE na copia extraida (registrado no relatorio).
    """
    sys.path.insert(0, str(ROOT))
    from toolkit.fwlib import bootchain as bc  # noqa: PLC0415
    h = bc.parse_android(img)
    kernel = bytearray(img[h["kernel_off"]:h["kernel_off"] + h["kernel_size"]])
    ramdisk = img[h["ramdisk_off"]:h["ramdisk_off"] + h["ramdisk_size"]]
    z = bc.parse_zimage(bytes(kernel))
    patched = None
    if z.get("appended_dtb"):
        off = z["appended_dtb"]["offset"]
        old = bytes.fromhex("4000000080000000")  # reg = <0x40000000 0x80000000> (2 GiB da central)
        new = (0x40000000).to_bytes(4, "big") + ram_bytes.to_bytes(4, "big")
        region = bytes(kernel[off:])
        if region.count(old) == 1:
            kernel[off + region.index(old):off + region.index(old) + 8] = new
            patched = {"memory_reg": "0x40000000+0x80000000 -> 0x40000000+0x%x" % ram_bytes}
        else:
            patched = {"memory_reg": "padrao 2 GiB nao encontrado exatamente 1 vez (%d); DTB nao ajustado" % region.count(old)}
    workdir.mkdir(parents=True, exist_ok=True)
    kf, rf = workdir / "bootimg_kernel_zImage_dtb.bin", workdir / "bootimg_ramdisk.cpio.gz"
    kf.write_bytes(bytes(kernel))
    rf.write_bytes(ramdisk)
    return {"kernel_file": kf, "ramdisk_file": rf, "ramdisk_addr": h["ramdisk_addr"], "kernel_addr_in_header": h["kernel_addr"],
            "dtb_patch": patched, "header": {k: h[k] for k in ("kernel_size", "kernel_addr", "ramdisk_size", "ramdisk_addr", "page_size", "name")}}


# ------------------------------------------------------------------------------------------------ memoria aceita
def probe_memory(qemu: Path, sizes=("256M", "512M", "768M", "1G", "1536M", "2G", "4G")) -> list[dict]:
    """Inicia o QEMU parado (-S) sem kernel para cada tamanho e registra aceite/recusa (mensagem literal)."""
    res = []
    for s in sizes:
        argv = [str(qemu), "-M", MACHINE, "-m", s, "-S", "-display", "none", "-monitor", "none", "-serial", "none", "-nic", "none"]
        p = subprocess.Popen(argv, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        try:
            p.wait(timeout=3)
            accepted = p.returncode == 0
        except subprocess.TimeoutExpired:
            accepted = True  # ainda vivo apos 3 s (parado por -S) = aceitou
            p.terminate()
            try:
                p.wait(timeout=5)
            except subprocess.TimeoutExpired:
                p.kill()
                p.wait(timeout=5)
        err = (p.stderr.read().decode("utf-8", "replace").strip() if p.stderr else "")
        if p.stderr:
            p.stderr.close()
        res.append({"ram": s, "accepted": accepted, "stderr": "" if accepted else err[-400:]})
    return res


# ------------------------------------------------------------------------------------------------ comparacao
_TS = re.compile(r"^\s*\[\s*\d+\.\d+\]\s*")


def _norm_irq(line: str) -> str:
    """`  38:  123  0  GIC  45 Level  1c28000.serial` -> 'GIC 45 Level 1c28000.serial' (sem contagens, que variam)."""
    t = line.split()
    if t and t[0].endswith(":"):
        t = t[1:]
    while t and t[0].isdigit():
        t = t[1:]
    return " ".join(t)


def comparable(report: dict) -> dict:
    """Subconjunto estavel de um relatorio para comparar (sem tempos/hashes de console/PIDs)."""
    m = report.get("markers", {})
    s = dict(report.get("summary", {}))
    s.pop("dmesg_lines", None)  # varia com tempo/ruido
    return {
        "summary": s,
        "sets": {
            "bus_device": sorted(set(m.get("bus_device", []))), "bus_driver": sorted(set(m.get("bus_driver", []))),
            "driver_bound": sorted(set(m.get("driver_bound", []))), "class": sorted(set(m.get("class", []))),
            "iomem": sorted(set(v.strip() for v in m.get("iomem", []))),
            "interrupts": sorted(set(_norm_irq(v) for v in m.get("interrupts", []) if v.strip())),
            "dmesg_problem": sorted(set(_TS.sub("", v) for v in m.get("dmesg_problem", []))),
        },
        "boot_ok": bool(report.get("boot_ok")),
    }


def compare_reports(a: dict, b: dict) -> dict:
    ca, cb = comparable(a), comparable(b)
    diff: dict = {"scalars": {}, "sets": {}}
    for k in sorted(set(ca["summary"]) | set(cb["summary"])):
        if ca["summary"].get(k) != cb["summary"].get(k):
            diff["scalars"][k] = {"a": ca["summary"].get(k), "b": cb["summary"].get(k)}
    if ca["boot_ok"] != cb["boot_ok"]:
        diff["scalars"]["boot_ok"] = {"a": ca["boot_ok"], "b": cb["boot_ok"]}
    for k in ca["sets"]:
        sa, sb = set(ca["sets"][k]), set(cb["sets"][k])
        if sa != sb:
            diff["sets"][k] = {"only_a": sorted(sa - sb), "only_b": sorted(sb - sa)}
    return {"identical": not diff["scalars"] and not diff["sets"], "differences": diff,
            "a": a.get("label") or a.get("run", {}).get("started_utc"), "b": b.get("label") or b.get("run", {}).get("started_utc"),
            "nota": SCOPE_NOTE}


def render_compare_md(c: dict) -> str:
    L = ["# Comparacao de execucoes do laboratorio QEMU", "", "- A: %s" % c["a"], "- B: %s" % c["b"],
         "- Identicas (campos estaveis): **%s**" % ("sim" if c["identical"] else "nao"), "- Escopo: " + c["nota"], ""]
    for k, v in c["differences"]["scalars"].items():
        L.append("- `%s`: A=`%s` B=`%s`" % (k, v["a"], v["b"]))
    for k, v in c["differences"]["sets"].items():
        L.append("\n## %s\n- so em A (%d): %s\n- so em B (%d): %s" % (k, len(v["only_a"]), ", ".join("`%s`" % x for x in v["only_a"][:40]) or "-",
                                                                   len(v["only_b"]), ", ".join("`%s`" % x for x in v["only_b"][:40]) or "-"))
    return "\n".join(L) + "\n"


# ------------------------------------------------------------------------------------------------ relatorio
def render_md(r: dict) -> str:
    s, run = r["summary"], r["run"]
    L = ["# Relatorio do laboratorio QEMU R40", "", "> %s" % r["classification"], "",
         "- Rotulo: `%s` | modo: `%s` | simulated: %s" % (r.get("label", ""), r["mode"], str(r["simulated"]).lower()),
         "- QEMU: `%s` | maquina `%s` | RAM `%s`" % (run["qemu_version"], MACHINE, run["ram"]),
         "- **BOOT_OK: %s** | tempo ate BOOT_OK: %s s | duracao total: %s s | termino: `%s` (rc=%s)" % (
             "SIM" if r["boot_ok"] else "NAO", run["boot_ok_after_s"], run["duration_s"], run["how"], run["returncode"]),
         "- Kernel: `%s`" % s["uname"], "- CPUs: %s | MemTotal: %s kB | System RAM: %s" % (s["cpu_count"], s["memtotal_kb"], "; ".join(s["iomem_system_ram"]) or "-"),
         "- Dispositivos de barramento: %s | drivers: %s | ligacoes driver->dispositivo: %s | classes: %s" % (
             s["bus_devices"], s["bus_drivers"], s["drivers_bound"], s["classes"]),
         "- dmesg: %s linhas, %s com erro/aviso (emulador: varios sao esperados, p.ex. mmc/regulatory)" % (s["dmesg_lines"], s["dmesg_problems"]), "",
         "## Artefatos"]
    for k, a in r["artifacts"].items():
        L.append("- %s: `%s` (%s B) SHA-256 `%s`" % (k, a.get("path"), a.get("bytes"), a.get("sha256")))
    L += ["", "## Console", "- `%s` (%s linhas, %s com marcador) SHA-256 `%s`" % (r["console"]["path"], r["console"]["lines"], r["console"]["marker_lines"], r["console"]["sha256"])]
    if r.get("bootimg"):
        L += ["", "## boot.img", "```json", json.dumps(r["bootimg"], indent=1, default=str), "```"]
    L += ["", "## Problemas no dmesg (amostra)"] + ["- `%s`" % v for v in r["markers"].get("dmesg_problem", [])[:15]]
    return "\n".join(L) + "\n"


def make_report(label: str, mode: str, ram: str, argv: list[str], res: dict, console: Path, artifacts: dict, qemu: Path, extra: dict | None = None) -> dict:
    text = console.read_bytes().decode("utf-8", "replace") if console.exists() else ""
    p = parse_console(text)
    rep = {
        "schema": 1, "label": label, "mode": mode, "simulated": True, "emulator_only": True, "classification": SCOPE_NOTE,
        "run": {"started_utc": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"), "qemu_version": qemu_version(qemu), "ram": ram,
                "argv": argv, **res},
        "artifacts": artifacts, "boot_ok": p["boot_ok"], "boot_start": p["boot_start"],
        "console": {"path": str(console), "lines": p["lines"], "marker_lines": p["marker_lines"],
                    "sha256": sha256_file(console) if console.exists() else None},
        "markers": p["markers"], "summary": summarize(p["markers"]),
    }
    if extra:
        rep.update(extra)
    return rep


def art(p: Path | str) -> dict:
    p = Path(p)
    return {"path": str(p), "bytes": p.stat().st_size, "sha256": sha256_file(p)}


def write_reports(rep: dict, stem: str) -> tuple[Path, Path]:
    REPORTS_DIR.mkdir(parents=True, exist_ok=True)
    j, m = REPORTS_DIR / (stem + ".json"), REPORTS_DIR / (stem + ".md")
    j.write_text(json.dumps(rep, indent=1, ensure_ascii=False), encoding="utf-8")
    m.write_text(render_md(rep), encoding="utf-8")
    return j, m


def parse_ram(s: str) -> int:
    m = re.fullmatch(r"(\d+)([MG])", s)
    if not m:
        raise SystemExit("ERRO: --ram deve ser como 1G ou 768M")
    return int(m.group(1)) * (1 << (20 if m.group(2) == "M" else 30))


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--kernel", default=str(DEFAULT_KERNEL))
    ap.add_argument("--dtb", default=str(DEFAULT_DTB))
    ap.add_argument("--initramfs", default=str(DEFAULT_INITRAMFS))
    ap.add_argument("--bootimg", help="boot.img de PoC (build_poc.py): extrai zImage+DTB anexado e ramdisk (carregado no ramdisk_addr do cabecalho)")
    ap.add_argument("--ram", default="1G", help="o bpim2u so aceita 1G (ver --probe-memory)")
    ap.add_argument("--timeout", type=float, default=120.0)
    ap.add_argument("--grace", type=float, default=8.0, help="espera apos BOOT_OK antes de encerrar o QEMU")
    ap.add_argument("--label", default="")
    ap.add_argument("--probe-memory", action="store_true")
    ap.add_argument("--compare", nargs=2, metavar=("A.json", "B.json"))
    a = ap.parse_args(argv)

    if a.compare:
        ra, rb = (json.loads(Path(p).read_text(encoding="utf-8")) for p in a.compare)
        c = compare_reports(ra, rb)
        REPORTS_DIR.mkdir(parents=True, exist_ok=True)
        stem = "compare-%s__%s" % (Path(a.compare[0]).stem, Path(a.compare[1]).stem)
        (REPORTS_DIR / (stem + ".json")).write_text(json.dumps(c, indent=1, ensure_ascii=False), encoding="utf-8")
        (REPORTS_DIR / (stem + ".md")).write_text(render_compare_md(c), encoding="utf-8")
        print(json.dumps({"identical": c["identical"], "scalars": list(c["differences"]["scalars"]), "sets": list(c["differences"]["sets"]),
                          "report": str(REPORTS_DIR / (stem + ".md"))}, indent=1))
        return 0 if c["identical"] else 1

    qemu = find_qemu()
    if a.probe_memory:
        res = probe_memory(qemu)
        REPORTS_DIR.mkdir(parents=True, exist_ok=True)
        out = REPORTS_DIR / "memory-probe.json"
        out.write_text(json.dumps({"qemu_version": qemu_version(qemu), "machine": MACHINE, "results": res}, indent=1, ensure_ascii=False), encoding="utf-8")
        print(json.dumps(res, indent=1, ensure_ascii=False))
        return 0

    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    console = OUT_DIR / ("console-%s.log" % stamp)
    ram_b = parse_ram(a.ram)
    extra: dict = {}
    if a.bootimg:
        info = extract_bootimg(Path(a.bootimg).read_bytes(), OUT_DIR / ("bootimg-" + stamp), ram_b)
        argv_q = build_argv(qemu, kernel=info["kernel_file"], console=console, ram=a.ram, loader=(str(info["ramdisk_file"]), info["ramdisk_addr"]))
        artifacts = {"bootimg": art(a.bootimg), "kernel(zImage+DTB anexado, copia de lab)": art(info["kernel_file"]), "ramdisk": art(info["ramdisk_file"])}
        mode = "bootimg"
        extra["bootimg"] = {k: info[k] for k in ("header", "dtb_patch", "ramdisk_addr", "kernel_addr_in_header")}
        extra["bootimg"]["nota"] = ("kernel carregado pelo QEMU na sua convencao (nao em kernel_addr=0x%x do cabecalho); ramdisk no ramdisk_addr do cabecalho; "
                                    "bootargs e initrd vem do DTB anexado" % info["kernel_addr_in_header"])
    else:
        for p in (a.kernel, a.dtb, a.initramfs):
            if not Path(p).is_file():
                print("ERRO: arquivo ausente: %s" % p, file=sys.stderr)
                return 2
        argv_q = build_argv(qemu, kernel=a.kernel, dtb=a.dtb, initrd=a.initramfs, append=APPEND, console=console, ram=a.ram)
        artifacts = {"kernel": art(a.kernel), "dtb": art(a.dtb), "initramfs": art(a.initramfs)}
        mode = "direct-kernel"
    res = run_qemu(argv_q, console, a.timeout, a.grace)
    rep = make_report(a.label or stamp, mode, a.ram, argv_q, res, console, artifacts, qemu, extra)
    j, m = write_reports(rep, "run-%s%s" % (stamp, ("-" + re.sub(r"[^A-Za-z0-9_.-]", "_", a.label)) if a.label else ""))
    print(json.dumps({"boot_ok": rep["boot_ok"], "boot_ok_after_s": res["boot_ok_after_s"], "how": res["how"], "duration_s": res["duration_s"],
                      "report_json": str(j), "report_md": str(m), "console": str(console)}, indent=1))
    return 0 if rep["boot_ok"] else 3


if __name__ == "__main__":
    sys.exit(main())
