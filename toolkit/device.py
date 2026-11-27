"""Device Manager — backends ADB real e simulado.

A mesma guarda de comandos destrutivos dos scripts PowerShell (scripts/lib/Adb308.psm1) é aplicada aqui.
Toda saída do backend simulado carrega simulated=True.
"""
from __future__ import annotations

import ipaddress
import json
import re
import shutil
import socket
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

from .fwlib import props as propslib

ROOT = Path(__file__).resolve().parent.parent
FIXTURES = ROOT / "simulation" / "fixtures"
EXPECTED_DEVICE = "t3-k2001-nwd"

DESTRUCTIVE = [
    (r"\bof=", "dd/escrita em destino (of=)"),
    (r"\b(mkfs|mke2fs|make_ext4fs|mkfs\.\w+|newfs_msdos)\b", "formatação"),
    (r"\b(flash_image|fastboot|flash|erase|format|wipe|blkdiscard|sgdisk|fdisk|parted|mmc)\b", "flash/erase/particionamento"),
    (r"\b(rm|mv|cp|ln|chmod|chown|chcon|truncate|tee|touch|mkdir|rmdir)\b", "alteração de arquivos"),
    (r"\b(setenforce|setprop|resetprop|settings\s+put|svc|input\s+(tap|swipe|text|keyevent)|sendevent|reboot|poweroff|halt|kill|killall|pkill)\b", "alteração de estado"),
    (r"\bmount\b|\bremount\b|\bumount\b", "montagem"),
    (r"\bpm\s+(install|uninstall|clear|disable|enable|hide|unhide|grant|revoke|set-|reset)", "pm destrutivo"),
    (r"\bam\s+(start|startservice|broadcast|force-stop|kill|stopservice)", "am com efeitos colaterais"),
    (r"\b(start|stop)\s+\w+", "start/stop de serviço init"),
    (r"(?<![0-9&])>(?!\s*/dev/null)", "redirecionamento de escrita"),
    (r"\becho\b.*\s/(sys|proc|dev)/", "escrita em sysfs/procfs/dev"),
]
REDACT_KEYS = re.compile(r"(?i)(serial|imei|meid|iccid|imsi|android_id|ssid|bssid|\bmac\b|mac_?addr|wifimac|btaddr|bt\.addr|bdaddr|ethaddr|vin|\bsn\b|cid)")
MAC = re.compile(r"(?i)\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b")


class BlockedCommand(PermissionError):
    pass


def check_command(cmd: str) -> tuple[bool, str]:
    for rx, why in DESTRUCTIVE:
        if re.search(rx, cmd):
            return False, why
    return True, ""


def redact(text: str) -> str:
    out = []
    for line in text.splitlines():
        m = re.match(r"^\[(?P<k>[^\]]+)\]:\s*\[(?P<v>.*)\]$", line)
        if m and m["v"] and REDACT_KEYS.search(m["k"]):
            out.append(f"[{m['k']}]: [REDACTED]")
            continue
        if re.match(r"^(Serial|Hardware ID)\s*:", line):
            out.append(line.split(":")[0] + ": REDACTED")
            continue
        line = MAC.sub("XX:XX:XX:XX:XX:XX", line)
        line = re.sub(r"(?i)(androidboot\.serialno|serialno|snum)=\S+", r"\1=REDACTED", line)
        out.append(line)
    return "\n".join(out)


def validate_ip(ip: str) -> str:
    addr = ipaddress.ip_address(ip)
    if addr.version != 4:
        raise ValueError("somente IPv4")
    return str(addr)


@dataclass
class Backend:
    simulated: bool = False
    serial: str | None = None
    log: list = field(default_factory=list)

    def shell(self, cmd: str, timeout: int = 60, raw: bool = False) -> str:
        ok, why = check_command(cmd)
        if not ok:
            self.log.append(f"BLOQUEADO ({why}): {cmd}")
            raise BlockedCommand(f"bloqueado pela proteção 308 OS ({why}): {cmd}")
        self.log.append(f"shell: {cmd}")
        out = self._shell(cmd, timeout).replace("\r\n", "\n")
        return out if raw else redact(out)

    def _shell(self, cmd: str, timeout: int) -> str:  # pragma: no cover - abstrato
        raise NotImplementedError


class SimulatedBackend(Backend):
    def __init__(self) -> None:
        super().__init__(simulated=True, serial="SIM-10.218.76.34:5555")
        self._map = json.loads((FIXTURES / "shell_map.json").read_text(encoding="utf-8"))["entries"]

    def _lookup(self, cmd: str) -> str:
        for e in self._map:
            if ("exact" in e and e["exact"] == cmd) or ("regex" in e and re.search(e["regex"], cmd)):
                if "text" in e:
                    return e["text"]
                return (FIXTURES / "shell" / e["file"]).read_text(encoding="utf-8")
        return ""

    def _shell(self, cmd: str, timeout: int) -> str:
        return self._lookup(cmd)

    def devices(self) -> list[dict]:
        return [{"serial": self.serial, "state": "device", "simulated": True,
                 "model": "QUAD_CORE_T3_k2001_nwd", "device": EXPECTED_DEVICE}]

    def connect(self, ip: str, port: int = 5555) -> dict:
        validate_ip(ip)
        self.serial = f"SIM-{ip}:{port}"
        return {"ok": True, "serial": self.serial, "tcp": True, "simulated": True}

    def pull(self, remote: str, local: Path) -> None:
        src = FIXTURES / "files" / remote.lstrip("/")
        local.parent.mkdir(parents=True, exist_ok=True)
        if src.exists():
            shutil.copyfile(src, local)
        else:
            local.write_bytes(f"SIMULATED placeholder for {remote}\n".encode())


class AdbBackend(Backend):
    def __init__(self, adb: str | None = None, serial: str | None = None) -> None:
        super().__init__(simulated=False, serial=serial)
        self.adb = adb or shutil.which("adb") or str(Path.home() / "AppData/Local/Android/Sdk/platform-tools/adb.exe")

    def _run(self, args: list[str], timeout: int = 30) -> subprocess.CompletedProcess:
        base = [self.adb] + (["-s", self.serial] if self.serial else [])
        return subprocess.run(base + args, capture_output=True, timeout=timeout)

    def _shell(self, cmd: str, timeout: int) -> str:
        r = self._run(["shell", cmd], timeout)
        return r.stdout.decode("utf-8", "replace")

    def devices(self) -> list[dict]:
        r = subprocess.run([self.adb, "devices", "-l"], capture_output=True, timeout=15, text=True)
        out = []
        for line in r.stdout.splitlines()[1:]:
            parts = line.split()
            if len(parts) >= 2:
                d = {"serial": parts[0], "state": parts[1], "simulated": False}
                for kv in parts[2:]:
                    if ":" in kv:
                        k, v = kv.split(":", 1)
                        d[k] = v
                out.append(d)
        return out

    def connect(self, ip: str, port: int = 5555, attempts: int = 3) -> dict:
        ip = validate_ip(ip)
        tcp = False
        try:
            with socket.create_connection((ip, port), timeout=3):
                tcp = True
        except OSError:
            return {"ok": False, "tcp": False, "error": f"porta {port} inacessível em {ip}"}
        target = f"{ip}:{port}"
        for _ in range(attempts):
            subprocess.run([self.adb, "connect", target], capture_output=True, timeout=20)
            st = subprocess.run([self.adb, "-s", target, "get-state"], capture_output=True, timeout=10, text=True)
            if st.stdout.strip() == "device":
                self.serial = target
                return {"ok": True, "serial": target, "tcp": tcp}
            subprocess.run([self.adb, "disconnect", target], capture_output=True, timeout=10)
        return {"ok": False, "tcp": tcp, "error": "estado não 'device' (offline/unauthorized)"}

    def pull(self, remote: str, local: Path) -> None:
        local.parent.mkdir(parents=True, exist_ok=True)
        tmp = local.with_suffix(local.suffix + ".part")
        r = self._run(["pull", "-a", remote, str(tmp)], timeout=900)
        if r.returncode != 0:
            raise OSError(r.stderr.decode("utf-8", "replace"))
        tmp.replace(local)


class DeviceManager:
    def __init__(self, backend: Backend) -> None:
        self.b = backend

    @property
    def simulated(self) -> bool:
        return self.b.simulated

    def properties(self) -> dict[str, str]:
        return propslib.parse(self.b.shell("getprop"))

    def identify(self) -> dict:
        p = self.properties()
        ident = propslib.android_identity(p)
        idout = self.b.shell("id")
        size = self.b.shell("wm size").split(":")[-1].strip()
        dens = self.b.shell("wm density").split(":")[-1].strip()
        mem = re.search(r"MemTotal:\s+(\d+)", self.b.shell("cat /proc/meminfo"))
        cpu = self.b.shell("cat /proc/cpuinfo")
        return {
            "simulated": self.simulated, "serial": self.b.serial,
            "model": p.get("ro.product.model"), "device": p.get("ro.product.device"),
            "is_expected_device": p.get("ro.product.device") == EXPECTED_DEVICE,
            "board": p.get("ro.product.board"), "platform": p.get("ro.board.platform"),
            "hardware": p.get("ro.hardware"), "abi": p.get("ro.product.cpu.abilist"),
            "android": ident, "root": "uid=0(" in idout,
            "debuggable": p.get("ro.debuggable") == "1", "test_keys": p.get("ro.build.tags") == "test-keys",
            "screen": size, "density": dens, "mem_kb": int(mem.group(1)) if mem else None,
            "cores": len(re.findall(r"(?m)^processor\s*:", cpu)), "wifi": p.get("wlan.hardware.info"),
            "nwd": {k: v for k, v in p.items() if re.search(r"(?i)nwd|mcu|can|backcar", k)},
        }


def make_backend(simulate: bool, serial: str | None = None) -> Backend:
    return SimulatedBackend() if simulate else AdbBackend(serial=serial)
