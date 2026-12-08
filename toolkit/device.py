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
    # lookbehind: não casar nomes de caminho como /dev/block/platform/sunxi-mmc.2 (falso positivo que quebraria o 03)
    (r"(?<![\w.\-/])(flash_image|fastboot|flash|erase|format|wipe|blkdiscard|sgdisk|fdisk|parted|mmc)\b", "flash/erase/particionamento"),
    (r"\b(rm|mv|cp|ln|chmod|chown|chcon|truncate|tee|touch|mkdir|rmdir)\b", "alteração de arquivos"),
    (r"\b(setenforce|setprop|resetprop|settings\s+put|svc|input\s+(tap|swipe|text|keyevent)|sendevent|reboot|poweroff|halt|kill|killall|pkill)\b", "alteração de estado"),
    (r"\bmount\b|\bremount\b|\bumount\b", "montagem"),
    (r"\bpm\s+(install|uninstall|clear|disable|enable|hide|unhide|grant|revoke|set-|reset)", "pm destrutivo"),
    (r"\bam\s+(start|startservice|broadcast|force-stop|kill|stopservice)", "am com efeitos colaterais"),
    (r"\b(start|stop)\s+\w+", "start/stop de serviço init"),
    (r"(?<![0-9&])>(?!\s*/dev/null)", "redirecionamento de escrita"),
    (r"\becho\b.*\s/(sys|proc|dev)/", "escrita em sysfs/procfs/dev"),
]
REDACT_KEYS = re.compile(r"(?i)(serial|imei|meid|iccid|imsi|android_id|ssid|bssid|\bmac\b|mac_?addr|wifimac|btaddr|bt\.addr|bdaddr|ethaddr|vin|\bsn\b|cid|net\.hostname)")
MAC = re.compile(r"(?i)\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b")
# paridade com Protect-308Text (scripts/lib/Adb308.psm1); vetores em tests/redact_vectors.json
_NET_HOSTNAME = re.compile(r"(?i)(\bnet\.hostname\s*[=:]\s*)\S+")
_ANDROID_HOST = re.compile(r"(?i)\bandroid-[0-9a-f]{8,}\b")
_MAC12 = re.compile(r"(?i)(\b[\w.\-]*mac[\w.\-]*\s*[=:]\s*)[0-9a-f]{12}\b")
_IMEI = re.compile(r"(?<![0-9A-Fa-f])\d{15}(?![0-9A-Fa-f])")   # não morde dumps hex (quadros MCU)


class BlockedCommand(PermissionError):
    pass


# ---- Guarda por LISTA DE PERMISSÕES (camada 1); a lista DESTRUCTIVE acima é a camada 2.
# Espelho exato de Test-308SafeCommand (scripts/lib/Adb308.psm1); vetores compartilhados em tests/guard_vectors.json.
_ALLOWED_SUFFIXES = (" 2>/dev/null", " 2>&1")
_FORBIDDEN = re.compile(r"[;&|`$()<>\\\"'{}\[\]!#~\r\n\x00]")
_PATH = re.compile(r"^/[A-Za-z0-9_./+@*:,\-]*$")
_PATH_NOGLOB = re.compile(r"^/[A-Za-z0-9_./+@:,\-]+$")
_FLAG = re.compile(r"^-[A-Za-z0-9\-]+$")
_WORD = re.compile(r"^[A-Za-z0-9_.*+:,\-]+$")
_PROP = re.compile(r"^[A-Za-z0-9_.\-]+$")
_DD = re.compile(r"^dd if=/dev/block/[A-Za-z0-9_./\-]+ bs=[0-9]+( skip=[0-9]+)?( count=[0-9]+)?$")
_FIND_BAD = {"-delete", "-exec", "-execdir", "-ok", "-okdir", "-fprint", "-fprint0", "-fprintf", "-fls"}
_HASHERS = {"sha256sum", "sha1sum", "md5sum"}
_LOGCAT_BUF = {"main", "system", "radio", "events", "crash", "all"}
_LOGCAT_FMT = {"brief", "time", "threadtime"}


def _check_allowlist(cmd: str) -> str:
    """Retorna '' se permitido, senão o motivo."""
    if not cmd or not cmd.strip():
        return "comando vazio"
    if any(c in cmd for c in "\r\n\x00"):
        return "quebra de linha/NUL"
    core = cmd.strip()
    changed = True
    while changed:  # remove só os sufixos inofensivos, exatamente como escritos
        changed = False
        for s in _ALLOWED_SUFFIXES:
            if core.endswith(s):
                core, changed = core[: -len(s)].rstrip(), True
    if _FORBIDDEN.search(core):
        return "metacaractere de shell (; & | ` $ ( ) < > \\ aspas {} [] ! # ~)"
    if "dd" == core.split()[0]:
        return "" if _DD.match(core) else "dd fora do formato de leitura 'dd if=/dev/block/<x> bs=<n>'"
    if "=" in core:
        return "'=' fora do dd"
    tok = core.split()
    head, args = tok[0], tok[1:]
    if head in ("cat",):
        return "" if args and all(_PATH.match(a) for a in args) else "cat: só caminhos absolutos"
    if head in ("ls", "df", "stat", "readlink"):
        return "" if all(_FLAG.match(a) or _PATH.match(a) for a in args) else f"{head}: só flags e caminhos"
    if head == "getprop":
        return "" if len(args) == 0 or (len(args) == 1 and _PROP.match(args[0])) else "getprop: no máximo 1 nome de propriedade"
    if head in ("id", "getenforce", "dmesg"):
        return "" if not args else f"{head}: sem argumentos"
    if head == "uname":
        return "" if args in ([], ["-a"]) else "uname: só -a"
    if head == "wm":
        return "" if args in (["size"], ["density"]) else "wm: só 'wm size' ou 'wm density' (sem valores)"
    if head in _HASHERS:
        return "" if len(args) == 1 and _PATH_NOGLOB.match(args[0]) else f"{head}: exatamente 1 caminho"
    if head == "find":
        if not args or not _PATH.match(args[0]):
            return "find: precisa começar por caminho absoluto"
        if any(a in _FIND_BAD or a.startswith("-fprint") for a in args):
            return "find: ação de escrita/execução"
        return "" if all(_FLAG.match(a) or _PATH.match(a) or _WORD.match(a) for a in args[1:]) else "find: argumento inválido"
    if head == "pm":
        return "" if args[:2] == ["list", "packages"] and all(_FLAG.match(a) for a in args[2:]) else "pm: só 'pm list packages [-flags]'"
    if head == "cmd":
        return "" if args[:2] == ["package", "resolve-activity"] and all(_FLAG.match(a) or _WORD.match(a) for a in args[2:]) else "cmd: só 'cmd package resolve-activity'"
    if head == "dumpsys":
        if len(args) == 2 and args[0] == "package" and _PROP.match(args[1]):
            return ""
        if args[:2] == ["activity", "services"] and len(args) <= 3 and all(_PROP.match(a) for a in args[2:]):
            return ""
        if len(args) == 1 and args[0] in ("media_session", "audio", "media.audio_flinger", "media.audio_policy"):
            return ""
        return "dumpsys: só 'package <p>', 'activity services [p]', 'media_session', 'audio', 'media.audio_flinger' ou 'media.audio_policy' (sem argumentos extras)"
    if head == "ps":
        return "" if all(_FLAG.match(a) for a in args) else "ps: só flags"
    if head == "logcat":
        # só despejo (-d); recusa -c (limpa), -f/-r/-n (grava arquivo), -G/-P (altera buffer/prune)
        if "-d" not in args:
            return "logcat: exige -d (despejo, não contínuo)"
        i = 0
        while i < len(args):
            a = args[i]
            if a == "-d":
                i += 1
            elif a == "-b" and i + 1 < len(args) and args[i + 1] in _LOGCAT_BUF:
                i += 2
            elif a == "-v" and i + 1 < len(args) and args[i + 1] in _LOGCAT_FMT:
                i += 2
            elif a == "-t" and i + 1 < len(args) and args[i + 1].isdigit():
                i += 2
            else:
                return f"logcat: argumento não permitido {a!r}"
        return ""
    if head == "settings":
        return "" if len(args) == 3 and args[0] == "get" and args[1] in ("global", "system", "secure") and _PROP.match(args[2]) else "settings: só 'settings get <ns> <chave>'"
    if head == "iw":
        return "" if args in (["list"], ["dev"]) else "iw: só 'iw list' ou 'iw dev'"
    return f"comando '{head}' fora da lista de permissões"


def check_command(cmd: str) -> tuple[bool, str]:
    why = _check_allowlist(cmd)
    if why:
        return False, why
    for rx, why in DESTRUCTIVE:
        if re.search(rx, cmd):
            return False, why
    return True, ""


def check_remote_path(path: str) -> None:
    """Caminho para adb pull / hash: absoluto, sem glob nem metacaractere."""
    if not _PATH_NOGLOB.match(path or ""):
        raise BlockedCommand(f"caminho remoto inválido: {path!r}")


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
        line = _NET_HOSTNAME.sub(r"\g<1>REDACTED", line)
        line = _ANDROID_HOST.sub("android-REDACTED", line)
        line = _MAC12.sub(r"\g<1>REDACTED", line)
        line = _IMEI.sub("<IMEI>", line)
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
        check_remote_path(remote)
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
        try:
            r = self._run(["shell", cmd], timeout)
        except subprocess.TimeoutExpired:
            self.log.append(f"shell TIMEOUT {timeout}s: {cmd}")
            raise
        if r.returncode != 0 or r.stderr:   # não perder stderr/returncode silenciosamente (redigidos: podem citar o serial/IP)
            err = redact(r.stderr.decode("utf-8", "replace").strip())[:300]
            if self.serial:
                err = err.replace(self.serial, "<SERIAL>")
            err = re.sub(r"(?<![\d.])(\d{1,3}\.){3}\d{1,3}(?!\d)", "<IP>", err)
            self.log.append(f"shell rc={r.returncode} stderr={err!r}: {cmd}")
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
        check_remote_path(remote)
        local.parent.mkdir(parents=True, exist_ok=True)
        tmp = local.with_suffix(local.suffix + ".part")
        try:
            r = self._run(["pull", "-a", remote, str(tmp)], timeout=900)
        except subprocess.TimeoutExpired as ex:
            tmp.unlink(missing_ok=True)   # sem .part órfão
            raise OSError(f"adb pull excedeu o tempo limite (900 s): {remote}") from ex
        if r.returncode != 0:
            tmp.unlink(missing_ok=True)
            raise OSError(redact(r.stderr.decode("utf-8", "replace")))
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
