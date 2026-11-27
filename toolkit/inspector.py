"""Device Inspector — partições, kernel, bootloader/recovery, apps, serviços, drivers, libs, interfaces, segurança.
Somente leitura; usa a mesma guarda do backend.
"""
from __future__ import annotations

import re

from .device import Backend
from .fwlib import props as propslib


def partitions(b: Backend) -> dict:
    proc = b.shell("cat /proc/partitions")
    blocks = {}
    for line in proc.splitlines():
        m = re.match(r"^\s*(\d+)\s+(\d+)\s+(\d+)\s+(\S+)\s*$", line)
        if m:
            blocks[m[4]] = int(m[3]) * 1024
    dirs = [d.strip() for d in b.shell("ls -d /dev/block/by-name /dev/block/platform/*/by-name /dev/block/platform/*/*/by-name 2>/dev/null").splitlines()
            if re.match(r"^/dev/block/[\w/\.\-]*by-name$", d.strip())]
    named = []
    if dirs:
        for line in b.shell(f"ls -l {dirs[0]}").splitlines():
            m = re.search(r"(?P<n>[\w\-\.]+)\s+->\s+/dev/block/(?P<d>\S+)\s*$", line)
            if m:
                named.append({"name": m["n"], "dev": m["d"], "size_bytes": blocks.get(m["d"])})
    mounts = {}
    for line in b.shell("cat /proc/mounts").splitlines():
        f = line.split()
        if len(f) >= 3:
            mounts[f[0]] = (f[1], f[2])
    for n in named:
        mp = mounts.get(f"{dirs[0]}/{n['name']}") or mounts.get(f"/dev/block/{n['dev']}")
        n["mount"], n["fs"] = (mp if mp else (None, None))
    storage = "nand" if any(k.startswith("nand") for k in blocks) else ("emmc" if any(k.startswith("mmcblk") for k in blocks) else "desconhecido")
    return {"simulated": b.simulated, "by_name_dir": dirs[0] if dirs else None, "storage": storage, "partitions": named,
            "has_recovery_partition": any(n["name"].lower() == "recovery" for n in named),
            "bootloader_candidates": [n["name"] for n in named if re.search(r"(?i)boot0|uboot|bootloader|boot-resource|env|toc", n["name"])]}


def kernel(b: Backend) -> dict:
    ver = b.shell("cat /proc/version").strip()
    tty = [t.strip() for t in b.shell("ls /dev/tty* 2>/dev/null").splitlines() if re.match(r"^/dev/tty(S|HS|MT|USB|ACM)\d+", t.strip())]
    cmdline = b.shell("cat /proc/cmdline")
    console = re.search(r"console=(tty\w+)", cmdline)
    return {"simulated": b.simulated, "version": ver,
            "release": (re.search(r"Linux version (\S+)", ver) or [None, None])[1],
            "modules": [l.split()[0] for l in b.shell("cat /proc/modules").splitlines() if l.strip()],
            "uarts": tty, "console": console.group(1) if console else None,
            "uart_candidates_mcu": [t for t in tty if not console or not t.endswith(console.group(1))],
            "note": "UART do MCU: hipótese até correlacionar com serviços NWD"}


def apps(b: Backend) -> dict:
    def parse(t: str) -> list[dict]:
        return [{"package": m[2], "apk": m[1]} for m in re.finditer(r"(?m)^package:(/.+\.apk)=([\w\.]+)\s*$", t)]
    system = parse(b.shell("pm list packages -f -s"))
    third = parse(b.shell("pm list packages -f -3"))
    home = b.shell("cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN").strip().splitlines()
    return {"simulated": b.simulated, "system": system, "third_party": third,
            "nwd": [a for a in system if a["package"].startswith(("com.nwd.", "com.bt."))],
            "home": home[-1] if home else None}


def libraries(b: Backend) -> dict:
    hw = [l.split()[-1] for l in b.shell("ls -l /system/lib/hw").splitlines() if l.strip().endswith(".so")]
    libs = [l.strip() for l in b.shell("find /system/lib -type f 2>/dev/null").splitlines() if l.strip()]
    return {"simulated": b.simulated, "hals": hw,
            "egl": [l for l in libs if "/egl/" in l],
            "vendor_candidates": [l for l in libs if re.search(r"(?i)nwd|mcu|can|serial|uart|radio|cedar|mali|sunxi", l)]}


def security(b: Backend) -> dict:
    p = propslib.parse(b.shell("getprop"))
    sel = b.shell("getenforce 2>/dev/null").strip()
    return {"simulated": b.simulated, "build_type": p.get("ro.build.type"), "tags": p.get("ro.build.tags"),
            "debuggable": p.get("ro.debuggable"), "secure": p.get("ro.secure"), "selinux": sel or None,
            "security_patch": p.get("ro.build.version.security_patch"),
            "verity": p.get("ro.boot.veritymode"), "flash_locked": p.get("ro.boot.flash.locked"),
            "adb_root": "uid=0(" in b.shell("id"),
            "risks": [r for r, c in [
                ("ADB root sem autenticação adicional", "uid=0(" in b.shell("id")),
                ("Build assinada com test-keys (OTA/APKs de sistema podem ser assinados por qualquer um)", p.get("ro.build.tags") == "test-keys"),
                ("SELinux permissivo", sel.lower() == "permissive"),
                ("Patch de segurança de 2017", (p.get("ro.build.version.security_patch") or "9999") < "2018"),
            ] if c]}


def full(b: Backend) -> dict:
    return {"partitions": partitions(b), "kernel": kernel(b), "apps": apps(b), "libraries": libraries(b), "security": security(b),
            "simulated": b.simulated}
